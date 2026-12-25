package cz.honzasik.hontun.utils;

import meteordevelopment.meteorclient.systems.proxies.Proxies;
import meteordevelopment.meteorclient.systems.proxies.Proxy;
import meteordevelopment.meteorclient.systems.proxies.ProxyType;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.IDN;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class PackFetch {
    record Via(boolean socks5, String host, int port, String user, String password) {}

    record Rules(Via via, boolean guard, boolean local) {
        static final Rules BOT = new Rules(null, false, true);
    }

    record Body(InputStream in, long length) {}

    private record Reply(int code, String location, long length, InputStream in) {}

    private static final Duration CONNECT = Duration.ofSeconds(15);
    private static final Duration READ = Duration.ofSeconds(90);
    private static final int HOPS = 5;
    private static final int LINE = 8192;
    private static final int HEADERS = 128;
    private static final String AGENT = "Minecraft Java";

    private static HttpClient http;

    private PackFetch() {}

    static Via via() throws IOException {
        Proxy p = Proxies.get() == null ? null : Proxies.get().getEnabled();
        if (p == null) return null;
        String host = p.address.get();
        int port = p.port.get();
        if (host == null || host.isBlank() || port < 1 || port > 65535) throw new IOException("the proxy has no valid address");
        boolean five = p.type.get() != ProxyType.Socks4;
        return new Via(five, host.strip(), port, text(p.username.get()), five ? text(p.password.get()) : "");
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }

    static Body open(String url, Rules rules) throws Exception {
        URI at = URI.create(url);
        for (int hop = 0; hop <= HOPS; hop++) {
            check(at, rules);
            Reply r = rules.via() == null ? direct(at) : tunnelled(at, rules.via());
            if (r.code() / 100 == 2) return new Body(r.in(), r.length());
            r.in().close();
            if (r.code() / 100 != 3 || r.location() == null || r.location().isBlank()) throw new IOException("HTTP " + r.code());
            URI next = at.resolve(r.location().strip());
            if ("https".equalsIgnoreCase(at.getScheme()) && !"https".equalsIgnoreCase(next.getScheme())) throw new IOException("it redirects to an unsafe address");
            at = next;
        }
        throw new IOException("too many redirects");
    }

    private static void check(URI at, Rules rules) throws IOException {
        String scheme = at.getScheme(), host = at.getHost();
        if (host == null || !"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) throw new IOException("not a web address");
        if (!rules.guard() || rules.local()) return;
        boolean local = PackWords.localName(host);
        if (!local && rules.via() == null) {
            for (InetAddress a : InetAddress.getAllByName(host)) local |= PackWords.local(a);
        }
        if (local) throw new IOException("it is in your local network, so Hontun did not open it");
    }

    private static Reply direct(URI at) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(at).timeout(READ).header("User-Agent", AGENT).GET().build();
        HttpResponse<InputStream> r = http().send(req, HttpResponse.BodyHandlers.ofInputStream());
        return new Reply(r.statusCode(), r.headers().firstValue("Location").orElse(null), r.headers().firstValueAsLong("Content-Length").orElse(-1L), r.body());
    }

    private static Reply tunnelled(URI at, Via via) throws IOException {
        boolean tls = "https".equalsIgnoreCase(at.getScheme());
        int port = at.getPort() > 0 ? at.getPort() : tls ? 443 : 80;
        String host = at.getHost();
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : IDN.toASCII(host);
        Socket socket = new Socket(java.net.Proxy.NO_PROXY), raw = socket;
        CompletableFuture<Void> limit = CompletableFuture.runAsync(() -> close(raw), CompletableFuture.delayedExecutor(READ.toSeconds(), TimeUnit.SECONDS));
        try {
            socket.connect(new InetSocketAddress(via.host(), via.port()), (int) CONNECT.toMillis());
            socket.setSoTimeout((int) CONNECT.toMillis());
            if (via.socks5()) socks5(socket, via, bare, port);
            else socks4(socket, via, bare, port);
            socket.setSoTimeout((int) READ.toMillis());
            if (tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(socket, bare, port, true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(params);
                ssl.startHandshake();
                socket = ssl;
            }
            String path = at.getRawPath() == null || at.getRawPath().isEmpty() ? "/" : at.getRawPath();
            if (at.getRawQuery() != null) path += "?" + at.getRawQuery();
            String name = host + (at.getPort() > 0 ? ":" + at.getPort() : "");
            OutputStream out = socket.getOutputStream();
            out.write(("GET " + path + " HTTP/1.1\r\nHost: " + name + "\r\nUser-Agent: " + AGENT + "\r\nAccept: */*\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            return reply(socket);
        } catch (Throwable t) {
            socket.close();
            throw t;
        } finally {
            limit.cancel(false);
        }
    }

    private static void close(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private static Reply reply(Socket socket) throws IOException {
        InputStream in = new BufferedInputStream(socket.getInputStream(), 1 << 16);
        String[] status = line(in).split(" ", 3);
        if (status.length < 2 || !status[0].startsWith("HTTP/")) throw new IOException("not a web server");
        int code;
        try {
            code = Integer.parseInt(status[1]);
        } catch (NumberFormatException e) {
            throw new IOException("not a web server");
        }
        String location = null;
        long length = -1L;
        boolean chunked = false;
        for (int i = 0; ; i++) {
            if (i > HEADERS) throw new IOException("too many headers");
            String h = line(in);
            if (h.isEmpty()) break;
            int colon = h.indexOf(':');
            if (colon <= 0) continue;
            String value = h.substring(colon + 1).strip();
            switch (h.substring(0, colon).strip().toLowerCase(Locale.ROOT)) {
                case "location" -> location = value;
                case "transfer-encoding" -> chunked = value.toLowerCase(Locale.ROOT).contains("chunked");
                case "content-length" -> {
                    try {
                        length = Long.parseLong(value);
                    } catch (NumberFormatException e) {
                        length = -1L;
                    }
                }
                default -> {
                }
            }
        }
        InputStream body = chunked ? new Chunks(in, socket) : new Plain(in, socket, length);
        return new Reply(code, location, chunked ? -1L : length, body);
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(80);
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0) throw new EOFException("the connection ended early");
            if (out.size() >= LINE) throw new IOException("header too long");
            if (c != '\r') out.write(c);
        }
        return out.toString(StandardCharsets.ISO_8859_1);
    }

    private static void socks5(Socket s, Via via, String host, int port) throws IOException {
        DataInputStream in = new DataInputStream(s.getInputStream());
        OutputStream out = s.getOutputStream();
        boolean auth = !via.user().isEmpty();
        out.write(auth ? new byte[]{5, 2, 0, 2} : new byte[]{5, 1, 0});
        out.flush();
        if (in.readUnsignedByte() != 5) throw new IOException("the proxy does not speak SOCKS5");
        int method = in.readUnsignedByte();
        if (method == 2 && auth) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(1);
            field(b, via.user());
            field(b, via.password());
            out.write(b.toByteArray());
            out.flush();
            in.readUnsignedByte();
            if (in.readUnsignedByte() != 0) throw new IOException("the proxy refused the login");
        } else if (method != 0) {
            throw new IOException("the proxy wants a login");
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(5);
        b.write(1);
        b.write(0);
        if (cz.honzasik.hontun.serverlog.DnsLookup.literal(host)) {
            byte[] ip = InetAddress.getByName(host).getAddress();
            b.write(ip.length == 4 ? 1 : 4);
            b.write(ip);
        } else {
            b.write(3);
            field(b, host);
        }
        b.write(port >> 8);
        b.write(port);
        out.write(b.toByteArray());
        out.flush();
        in.readUnsignedByte();
        int code = in.readUnsignedByte();
        in.readUnsignedByte();
        int kind = in.readUnsignedByte();
        in.readFully(new byte[(kind == 1 ? 4 : kind == 4 ? 16 : in.readUnsignedByte()) + 2]);
        if (code != 0) throw new IOException("the proxy could not reach it");
    }

    private static void socks4(Socket s, Via via, String host, int port) throws IOException {
        boolean literal = cz.honzasik.hontun.serverlog.DnsLookup.literal(host);
        if (literal && host.indexOf(':') >= 0) throw new IOException("SOCKS4 has no IPv6");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(4);
        b.write(1);
        b.write(port >> 8);
        b.write(port);
        b.write(literal ? InetAddress.getByName(host).getAddress() : new byte[]{0, 0, 0, 1});
        b.write(via.user().getBytes(StandardCharsets.UTF_8));
        b.write(0);
        if (!literal) {
            b.write(host.getBytes(StandardCharsets.US_ASCII));
            b.write(0);
        }
        s.getOutputStream().write(b.toByteArray());
        s.getOutputStream().flush();
        byte[] r = new byte[8];
        new DataInputStream(s.getInputStream()).readFully(r);
        if (r[1] != 90) throw new IOException("the proxy could not reach it");
    }

    private static void field(ByteArrayOutputStream b, String s) throws IOException {
        byte[] v = s.getBytes(StandardCharsets.UTF_8);
        if (v.length > 255) throw new IOException("too long for the proxy");
        b.write(v.length);
        b.write(v);
    }

    private static synchronized HttpClient http() {
        if (http == null) http = HttpClient.newBuilder().connectTimeout(CONNECT).followRedirects(HttpClient.Redirect.NEVER).build();
        return http;
    }

    private static class Plain extends FilterInputStream {
        private final Socket socket;
        private long left;

        Plain(InputStream in, Socket socket, long length) {
            super(in);
            this.socket = socket;
            this.left = length < 0L ? Long.MAX_VALUE : length;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0L) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) {
                if (left < Long.MAX_VALUE >> 1) throw new EOFException("the download ended early");
                return -1;
            }
            left -= n;
            return n;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private static final class Chunks extends FilterInputStream {
        private final Socket socket;
        private long left;
        private boolean first = true;
        private boolean done;

        Chunks(InputStream in, Socket socket) {
            super(in);
            this.socket = socket;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (!done && left == 0L) {
                if (!first) line(in);
                first = false;
                String head = line(in);
                int semi = head.indexOf(';');
                try {
                    left = Long.parseLong((semi < 0 ? head : head.substring(0, semi)).strip(), 16);
                } catch (NumberFormatException e) {
                    throw new IOException("broken download");
                }
                if (left < 0L) throw new IOException("broken download");
                done = left == 0L;
            }
            if (done) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) throw new EOFException("the download ended early");
            left -= n;
            return n;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}

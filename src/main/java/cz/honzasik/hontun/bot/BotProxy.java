package cz.honzasik.hontun.bot;

import io.netty.channel.ChannelHandler;
import io.netty.handler.proxy.ProxyHandler;
import io.netty.handler.proxy.Socks4ProxyHandler;
import io.netty.handler.proxy.Socks5ProxyHandler;
import meteordevelopment.meteorclient.systems.proxies.Proxies;
import meteordevelopment.meteorclient.systems.proxies.Proxy;
import meteordevelopment.meteorclient.systems.proxies.ProxyType;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class BotProxy {
    public enum Type {
        SOCKS4,
        SOCKS5
    }

    private final Type type;
    private final String host;
    private final int port;
    private final String username;
    private final String password;
    private final String name;

    public BotProxy(Type type, String host, int port, String username, String password, String name) {
        this.type = Objects.requireNonNull(type);
        this.host = host == null ? "" : host.strip();
        this.port = port;
        this.username = blank(username) ? null : username;
        this.password = blank(password) ? null : password;
        this.name = blank(name) ? null : name;
    }

    public static BotProxy socks5(String host, int port) {
        return new BotProxy(Type.SOCKS5, host, port, null, null, null);
    }

    public static BotProxy socks4(String host, int port) {
        return new BotProxy(Type.SOCKS4, host, port, null, null, null);
    }

    public static BotProxy from(Proxy proxy) {
        if (proxy == null) return null;
        try {
            Type t = proxy.type.get() == ProxyType.Socks4 ? Type.SOCKS4 : Type.SOCKS5;
            return new BotProxy(t, proxy.address.get(), proxy.port.get(), proxy.username.get(),
                t == Type.SOCKS5 ? proxy.password.get() : null, proxy.name.get());
        } catch (Throwable t) {
            return null;
        }
    }

    public static BotProxy meteorEnabled() {
        try {
            return from(Proxies.get().getEnabled());
        } catch (Throwable t) {
            return null;
        }
    }

    public static BotProxy meteorNamed(String name) {
        if (blank(name)) return null;
        try {
            for (Proxy p : Proxies.get()) {
                if (label(p).equalsIgnoreCase(name.strip())) return from(p);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public record Entry(String label, BotProxy proxy, boolean enabled) {
    }

    public static String label(Proxy p) {
        String n = p.name.get();
        return blank(n) ? p.address.get() + ":" + p.port.get() : n;
    }

    public static List<Entry> meteorList() {
        List<Entry> out = new ArrayList<>();
        try {
            for (Proxy p : Proxies.get()) {
                out.add(new Entry(label(p), from(p), p.enabled.get()));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static List<String> meteorNames() {
        List<String> out = new ArrayList<>();
        try {
            for (Proxy p : Proxies.get()) out.add(label(p));
        } catch (Throwable ignored) {
        }
        return out;
    }

    public Type type() {
        return type;
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    public String name() {
        return name;
    }

    public boolean auth() {
        return username != null;
    }

    public String where() {
        return (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + port;
    }

    public boolean valid() {
        return !host.isEmpty() && port > 0 && port < 65536;
    }

    InetSocketAddress resolve() {
        return new InetSocketAddress(host, port);
    }

    ChannelHandler handler(InetSocketAddress resolved, long connectTimeoutMs) {
        ProxyHandler h = type == Type.SOCKS4
            ? new Socks4ProxyHandler(resolved, username)
            : new Socks5ProxyHandler(resolved, username, password);
        h.setConnectTimeoutMillis(Math.max(1000L, connectTimeoutMs));
        return h;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof BotProxy p)) return false;
        return type == p.type && port == p.port && host.equals(p.host) && Objects.equals(username, p.username) && Objects.equals(password, p.password);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, host, port, username);
    }

    @Override
    public String toString() {
        String where = (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + port;
        return (type == Type.SOCKS4 ? "SOCKS4 " : "SOCKS5 ") + (name == null ? where : name + " (" + where + ")");
    }
}

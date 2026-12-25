package cz.honzasik.hontun.copy.pack;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

final class Png {
    private static final byte[] HEAD = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    private static final int MAX_SIDE = 8192;
    private static final long MAX_DATA = 1L << 28;

    record Picture(int width, int height, int[] argb) {
        Picture cut(int x, int y, int w, int h) {
            int[] out = new int[w * h];
            for (int row = 0; row < h; row++) System.arraycopy(argb, (y + row) * width + x, out, row * w, w);
            return new Picture(w, h, out);
        }

        Object ink() {
            int left = width, right = -1, top = height, bottom = -1;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (argb[y * width + x] >>> 24 == 0) continue;
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = y;
                }
            }
            if (right < 0) return null;
            int[] out = cut(left, top, right - left + 1, bottom - top + 1).argb();
            for (int i = 0; i < out.length; i++) if (out[i] >>> 24 == 0) out[i] = 0;
            return Arrays.asList(right - left, bottom - top, Arrays.hashCode(out), Arrays.stream(out).asLongStream().reduce(17L, (a, b) -> a * 1_000_003L + b));
        }
    }

    private Png() {}

    static boolean png(byte[] b) {
        return b != null && b.length > 45 && Arrays.equals(b, 0, 8, HEAD, 0, 8);
    }

    static byte[] repair(byte[] b) {
        return !png(b) || sums(b) == b ? b : sums(data(b));
    }

    private static byte[] sums(byte[] b) {
        byte[] out = b;
        int at = 8;
        while (at + 12 <= b.length) {
            int n = u32(b, at);
            if (n < 0 || n > b.length - at - 12) break;
            CRC32 crc = new CRC32();
            crc.update(b, at + 4, n + 4);
            int want = (int) crc.getValue();
            if (u32(b, at + 8 + n) != want) {
                if (out == b) out = b.clone();
                put(out, at + 8 + n, want);
            }
            if (named(b, at, "IEND")) break;
            at += 12 + n;
        }
        return out;
    }

    private static byte[] data(byte[] b) {
        List<int[]> parts = new ArrayList<>();
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (int at = 8, n; at + 12 <= b.length && !named(b, at, "IEND"); at += 12 + n) {
            n = u32(b, at);
            if (n < 0 || n > b.length - at - 12) return b;
            if (!named(b, at, "IDAT")) continue;
            parts.add(new int[] {at + 8, n});
            joined.write(b, at + 8, n);
        }
        byte[] z = joined.toByteArray(), step = new byte[1 << 15];
        if (z.length < 6) return b;
        Inflater inflater = new Inflater(true);
        Adler32 sum = new Adler32();
        try {
            inflater.setInput(z, 2, z.length - 2);
            while (!inflater.finished()) {
                int n = inflater.inflate(step);
                if (n == 0 && !inflater.finished() || inflater.getBytesWritten() > MAX_DATA) return b;
                sum.update(step, 0, n);
            }
            int end = 2 + (int) inflater.getBytesRead(), want = (int) sum.getValue();
            if (end + 4 > z.length || u32(z, end) == want) return b;
            byte[] out = b.clone();
            for (int i = 0; i < 4; i++) out[place(parts, end + i)] = (byte) (want >>> 24 - 8 * i);
            return out;
        } catch (DataFormatException e) {
            return b;
        } finally {
            inflater.end();
        }
    }

    private static int place(List<int[]> parts, int at) {
        for (int[] p : parts) {
            if (at < p[1]) return p[0] + at;
            at -= p[1];
        }
        throw new IllegalStateException();
    }

    private static boolean named(byte[] b, int at, String type) {
        for (int i = 0; i < 4; i++) if (b[at + 4 + i] != type.charAt(i)) return false;
        return true;
    }

    static int width(byte[] b) {
        return png(b) ? u32(b, 16) : 0;
    }

    static int height(byte[] b) {
        return png(b) ? u32(b, 20) : 0;
    }

    static Picture read(byte[] b) {
        int w = width(b), h = height(b);
        if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE) return null;
        try (NativeImage image = NativeImage.read(b)) {
            return new Picture(image.getWidth(), image.getHeight(), image.getPixels());
        } catch (Exception e) {
            return null;
        }
    }

    static byte[] write(Picture p) {
        byte[] raw = new byte[p.height() * (1 + p.width() * 4)];
        int at = 0;
        for (int y = 0; y < p.height(); y++) {
            raw[at++] = 0;
            for (int x = 0; x < p.width(); x++) {
                int c = p.argb()[y * p.width() + x];
                raw[at++] = (byte) (c >> 16);
                raw[at++] = (byte) (c >> 8);
                raw[at++] = (byte) c;
                raw[at++] = (byte) (c >>> 24);
            }
        }
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try {
            deflater.setInput(raw);
            deflater.finish();
            byte[] part = new byte[8192];
            while (!deflater.finished()) data.write(part, 0, deflater.deflate(part));
        } finally {
            deflater.end();
        }
        byte[] info = new byte[13];
        put(info, 0, p.width());
        put(info, 4, p.height());
        info[8] = 8;
        info[9] = 6;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(HEAD);
        chunk(out, "IHDR", info);
        chunk(out, "IDAT", data.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] size = new byte[4], sum = new byte[4], name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        put(size, 0, data.length);
        put(sum, 0, (int) crc.getValue());
        out.writeBytes(size);
        out.writeBytes(name);
        out.writeBytes(data);
        out.writeBytes(sum);
    }

    private static int u32(byte[] b, int at) {
        return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
    }

    private static void put(byte[] b, int at, int v) {
        b[at] = (byte) (v >>> 24);
        b[at + 1] = (byte) (v >>> 16);
        b[at + 2] = (byte) (v >>> 8);
        b[at + 3] = (byte) v;
    }
}

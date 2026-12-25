package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.capture.ItemInfo;
import cz.honzasik.hontun.copy.capture.MenuItemInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

final class BukkitStack {
    private static final int BASE_HANDLE = 0x7E0000;

    private BukkitStack() {}

    static String base64(MenuItemInfo.Whole whole) {
        return base64(whole, true);
    }

    static String base64(MenuItemInfo.Whole whole, boolean gzip) {
        if (whole == null || whole.id() == null) return null;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("==", "org.bukkit.inventory.ItemStack");
        map.put("DataVersion", whole.dataVersion());
        map.put("id", whole.id());
        map.put("count", whole.count());
        if (whole.components() != null && !whole.components().isEmpty()) map.put("components", new LinkedHashMap<String, Object>(whole.components()));
        map.put("schema_version", 1);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(gzip ? new GZIPOutputStream(bytes) : bytes)) {
                new Writer(out).wrapper(map);
            }
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException e) {
            return null;
        }
    }

    static String itemMeta(ItemInfo info) {
        if (info == null || info.components().isEmpty()) return null;
        try {
            TagParser<Tag> parser = TagParser.create(NbtOps.INSTANCE);
            CompoundTag kept = new CompoundTag();
            for (Map.Entry<String, String> e : info.components().entrySet()) {
                if (!e.getKey().startsWith("!")) kept.put(e.getKey(), parser.parseFully(e.getValue()));
            }
            if (kept.isEmpty()) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(kept, bytes);
            return itemMeta(Base64.getEncoder().encodeToString(bytes.toByteArray()));
        } catch (Exception e) {
            return null;
        }
    }

    static String itemMeta(String unhandled) {
        if (unhandled == null || unhandled.isEmpty()) return null;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("==", "ItemMeta");
        map.put("meta-type", "UNSPECIFIC");
        map.put("unhandled", unhandled);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                new Writer(out).wrapper(map);
            }
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException e) {
            return null;
        }
    }

    private static final class Writer {
        private final DataOutputStream out;
        private int handles;
        private int integerDesc = -1;
        private int mapDesc = -1;

        Writer(DataOutputStream out) {
            this.out = out;
        }

        void wrapper(Map<String, Object> map) throws IOException {
            out.writeShort(0xACED);
            out.writeShort(5);
            out.writeByte(0x73);
            out.writeByte(0x72);
            name("org.bukkit.util.io.Wrapper");
            out.writeLong(-986209235411767547L);
            handles++;
            out.writeByte(0x02);
            out.writeShort(1);
            out.writeByte('L');
            name("map");
            string("Ljava/util/Map;");
            out.writeByte(0x78);
            out.writeByte(0x70);
            handles++;
            map(map);
        }

        private void value(Object v) throws IOException {
            if (v instanceof String s) string(s);
            else if (v instanceof Integer i) integer(i);
            else if (v instanceof Map<?, ?> m) map(m);
            else out.writeByte(0x70);
        }

        private void map(Map<?, ?> m) throws IOException {
            out.writeByte(0x73);
            if (mapDesc >= 0) {
                out.writeByte(0x71);
                out.writeInt(BASE_HANDLE + mapDesc);
            } else {
                out.writeByte(0x72);
                name("java.util.HashMap");
                out.writeLong(362498820763181265L);
                mapDesc = handles++;
                out.writeByte(0x03);
                out.writeShort(2);
                out.writeByte('F');
                name("loadFactor");
                out.writeByte('I');
                name("threshold");
                out.writeByte(0x78);
                out.writeByte(0x70);
            }
            handles++;
            int buckets = 16;
            while (buckets * 0.75f < m.size()) buckets <<= 1;
            out.writeFloat(0.75f);
            out.writeInt((int) (buckets * 0.75f));
            out.writeByte(0x77);
            out.writeByte(8);
            out.writeInt(buckets);
            out.writeInt(m.size());
            for (Map.Entry<?, ?> e : m.entrySet()) {
                value(e.getKey());
                value(e.getValue());
            }
            out.writeByte(0x78);
        }

        private void integer(int v) throws IOException {
            out.writeByte(0x73);
            if (integerDesc >= 0) {
                out.writeByte(0x71);
                out.writeInt(BASE_HANDLE + integerDesc);
            } else {
                out.writeByte(0x72);
                name("java.lang.Integer");
                out.writeLong(1360826667806852920L);
                integerDesc = handles++;
                out.writeByte(0x02);
                out.writeShort(1);
                out.writeByte('I');
                name("value");
                out.writeByte(0x78);
                out.writeByte(0x72);
                name("java.lang.Number");
                out.writeLong(-8742448824652078965L);
                handles++;
                out.writeByte(0x02);
                out.writeShort(0);
                out.writeByte(0x78);
                out.writeByte(0x70);
            }
            handles++;
            out.writeInt(v);
        }

        private void string(String s) throws IOException {
            byte[] b = utf(s);
            if (b.length <= 0xFFFF) {
                out.writeByte(0x74);
                out.writeShort(b.length);
            } else {
                out.writeByte(0x7C);
                out.writeLong(b.length);
            }
            out.write(b);
            handles++;
        }

        private void name(String s) throws IOException {
            byte[] b = utf(s);
            out.writeShort(b.length);
            out.write(b);
        }

        private static byte[] utf(String s) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(s.length() + 8);
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 0x01 && c <= 0x7F) {
                    b.write(c);
                } else if (c <= 0x7FF) {
                    b.write(0xC0 | (c >> 6));
                    b.write(0x80 | (c & 0x3F));
                } else {
                    b.write(0xE0 | (c >> 12));
                    b.write(0x80 | ((c >> 6) & 0x3F));
                    b.write(0x80 | (c & 0x3F));
                }
            }
            return b.toByteArray();
        }
    }
}

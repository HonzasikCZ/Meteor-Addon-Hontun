package cz.honzasik.hontun.modules;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import cz.honzasik.hontun.Hontun;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ChannelPresets {
    public static final ChannelPresets INSTANCE = new ChannelPresets();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<Preset>>() {}.getType();

    public static final class Preset {
        public String name;
        public String description;
        public String namespace;
        public String path;
        public ChannelSender.Format format;
        public String data;

        public Preset() {}

        public Preset(String name, String description, String namespace, String path, ChannelSender.Format format, String data) {
            this.name = name;
            this.description = description;
            this.namespace = namespace;
            this.path = path;
            this.format = format;
            this.data = data;
        }
    }

    private Map<String, Preset> presets;

    private ChannelPresets() {}

    public List<Preset> all() {
        return new ArrayList<>(map().values());
    }

    public List<String> names() {
        return new ArrayList<>(map().keySet());
    }

    public Preset get(String name) {
        return map().get(key(name));
    }

    public void put(Preset preset) {
        map().put(key(preset.name), preset);
        save();
    }

    public boolean remove(String name) {
        boolean removed = map().remove(key(name)) != null;
        if (removed) save();
        return removed;
    }

    private static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    private Map<String, Preset> map() {
        if (presets != null) return presets;
        presets = new LinkedHashMap<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                List<Preset> list = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), LIST_TYPE);
                if (list != null) {
                    for (Preset p : list) {
                        if (p != null && p.name != null) presets.put(key(p.name), p);
                    }
                }
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not read {}: {}", file, t.toString());
                keepUnreadable(file);
            }
        }
        seed();
        return presets;
    }

    private void seed() {
        boolean added = false;
        added |= putIfAbsent(new Preset("signedvelocity", "Runs commands as a player on servers with SignedVelocity", "signedvelocity", "main", ChannelSender.Format.WriteUtf, "[\"00000000-0000-0000-0000-000000000000\",\"COMMAND_RESULT\",\"MODIFY\",\"/op Player\"]"));
        added |= putIfAbsent(new Preset("worldedit-spam", "Spams the server console on servers with WorldEdit", "worldedit", "cui", ChannelSender.Format.Utf8, "|"));
        added |= putIfAbsent(new Preset("minelogin-auth", "Bypasses mineLogin 1.10.0 bridge-side auth (movement, blindness). Proxy still blocks commands", "ml", "sa", ChannelSender.Format.Cory, "[\"pl.minecodes.login.protocol.packet.SuccessAuthenticationPacket\",\"{self}\"]"));
        added |= putIfAbsent(new Preset("minelogin-captcha", "Removes mineLogin captcha map from inventory on the backend", "ml", "cc", ChannelSender.Format.Cory, "[\"pl.minecodes.login.protocol.packet.CaptchaClosePacket\",\"{self}\"]"));
        added |= putIfAbsent(new Preset("minelogin-2fa", "Removes mineLogin 2FA map from inventory on the backend", "ml", "vc", ChannelSender.Format.Cory, "[\"pl.minecodes.login.protocol.packet.VerificationClosePacket\",\"{self}\"]"));

        if (added) save();
    }

    private boolean putIfAbsent(Preset preset) {
        String k = key(preset.name);
        if (presets.containsKey(k)) return false;
        presets.put(k, preset);
        return true;
    }

    private static void keepUnreadable(Path file) {
        try {
            Files.copy(file, file.resolveSibling("channel-presets.broken.json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Hontun.LOG.warn("[Hontun] Could not back up {}: {}", file, e.toString());
        }
    }

    private void save() {
        Path file = file();
        Path tmp = file.resolveSibling("channel-presets.json.tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(tmp, GSON.toJson(new ArrayList<>(presets.values()), LIST_TYPE), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save {}: {}", file, t.toString());
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve(".state").resolve("channel-presets.json");
    }
}

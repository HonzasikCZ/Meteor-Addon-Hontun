package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.Hontun;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

public final class PluginNames {

    private static final String NAMESPACES = "/assets/hontun/plugins/namespaces.txt";
    private static final String CHANNELS = "/assets/hontun/plugins/channels.txt";
    private static final String DATA_PACKS = "/assets/hontun/plugins/datapacks.txt";
    private static final String COMMANDS = "/assets/hontun/plugins/commands.txt";

    private static volatile Map<String, String> namespaces;
    private static volatile Map<String, List<String>> channels;
    private static volatile Map<String, List<String>> channelsByNamespace;
    private static volatile Map<String, String> dataPacks;
    private static volatile Map<String, String> commands;

    private PluginNames() {}

    public static String namespace(String namespace) {
        if (namespace == null || namespace.isBlank()) return null;
        return namespaces().get(namespace.toLowerCase(Locale.ROOT));
    }

    public static String listed(String name) {
        String known = namespace(name);
        return known != null ? known : namespaces().containsValue(name) ? name : null;
    }

    public static List<String> channel(String channel) {
        if (channel == null || channel.isBlank()) return List.of();
        return channels().getOrDefault(channel.toLowerCase(Locale.ROOT), List.of());
    }

    public static List<String> channelsOf(String namespace) {
        if (namespace == null || namespace.isBlank()) return List.of();
        Map<String, List<String>> map = channelsByNamespace;
        if (map == null) {
            map = new HashMap<>();
            for (String c : new TreeSet<>(channels().keySet())) {
                int i = c.indexOf(':');
                if (i > 0) map.computeIfAbsent(c.substring(0, i), k -> new ArrayList<>()).add(c);
            }
            channelsByNamespace = map;
        }
        return map.getOrDefault(namespace.toLowerCase(Locale.ROOT), List.of());
    }

    public static String dataPack(String namespace) {
        if (namespace == null || namespace.isBlank()) return null;
        String ns = namespace.toLowerCase(Locale.ROOT);
        String name = dataPacks().get(ns);
        return name == null && ns.startsWith("gm4_") ? dataPacks().get("gm4") : name;
    }

    public static String command(String command) {
        if (command == null || command.isBlank()) return null;
        return commands().get(command.toLowerCase(Locale.ROOT));
    }

    private static Map<String, String> namespaces() {
        Map<String, String> map = namespaces;
        if (map != null) return map;
        synchronized (PluginNames.class) {
            if (namespaces == null) {
                Map<String, String> out = new HashMap<>(names(NAMESPACES));
                for (List<String> plugins : channels().values()) {
                    for (String p : plugins) if (p.indexOf(' ') < 0) out.putIfAbsent(p.toLowerCase(Locale.ROOT), p);
                }
                namespaces = Map.copyOf(out);
            }
            return namespaces;
        }
    }

    private static Map<String, String> dataPacks() {
        Map<String, String> map = dataPacks;
        if (map != null) return map;
        synchronized (PluginNames.class) {
            if (dataPacks == null) dataPacks = names(DATA_PACKS);
            return dataPacks;
        }
    }

    private static Map<String, String> commands() {
        Map<String, String> map = commands;
        if (map != null) return map;
        synchronized (PluginNames.class) {
            if (commands == null) commands = names(COMMANDS);
            return commands;
        }
    }

    private static Map<String, String> names(String resource) {
        Map<String, String> out = new HashMap<>();
        for (String[] e : read(resource)) out.putIfAbsent(e[0], e[1]);
        return Map.copyOf(out);
    }

    private static Map<String, List<String>> channels() {
        Map<String, List<String>> map = channels;
        if (map != null) return map;
        synchronized (PluginNames.class) {
            if (channels == null) {
                Map<String, List<String>> out = new HashMap<>();
                for (String[] e : read(CHANNELS)) {
                    List<String> plugins = new ArrayList<>();
                    for (String p : e[1].split(",")) {
                        String name = p.strip();
                        if (!name.isEmpty() && plugins.stream().noneMatch(name::equalsIgnoreCase)) plugins.add(name);
                    }
                    if (!plugins.isEmpty()) out.putIfAbsent(e[0], List.copyOf(plugins));
                }
                channels = Map.copyOf(out);
            }
            return channels;
        }
    }

    private static List<String[]> read(String resource) {
        List<String[]> out = new ArrayList<>();
        try (InputStream in = PluginNames.class.getResourceAsStream(resource)) {
            if (in == null) return out;
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).strip().toLowerCase(Locale.ROOT);
                String value = line.substring(eq + 1).strip();
                if (!key.isEmpty() && !value.isEmpty()) out.add(new String[]{key, value});
            }
        } catch (Exception e) {
            Hontun.LOG.warn("[Hontun] Could not read {}: {}", resource, e.toString());
        }
        return out;
    }
}

package cz.honzasik.hontun.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ChannelPlugins {

    public record Hit(String plugin, String namespace, List<String> channels, List<String> possible) {}

    private record Entry(String channel, String namespace, List<String> candidates) {}

    private static final Set<String> SKIP = Set.of(
        "minecraft", "brigadier", "c", "common", "mojang",
        "bukkit", "spigot", "paper", "folia", "purpur",
        "velocity", "bungeecord", "waterfall", "bungee", "gate",
        "forge", "fml", "neoforge", "sponge", "quilt", "overworld");

    private static final String LEGACY = "legacy";
    private static final String VOICE = "voicechat:";
    private static final String VOICE_CHAT = "Simple Voice Chat";
    private static final String OLD_PROXY_VOICE_CHAT = VOICE_CHAT + " (proxy)";
    static final String BADLION = "badlion";

    private static final Set<String> PROXY_VOICE = Set.of("voicechat:secret", "voicechat:request_secret");

    private static final Map<String, String> ALIASES = Map.ofEntries(
        Map.entry("vv", "ViaVersion"),
        Map.entry("geysermc", "Geyser"),
        Map.entry("fawe", "FastAsyncWorldEdit"),
        Map.entry("vc", VOICE_CHAT),
        Map.entry("plasmo", "Plasmo Voice"),
        Map.entry("sr", "SkinsRestorer"),
        Map.entry("papi", "PlaceholderAPI"),
        Map.entry("cmib", "CMI"),
        Map.entry("pat", "ProAntiTab"),
        Map.entry("clientcrystal", "FastCrystal"));

    private static final Map<String, String> CLIENT_MODS = Map.ofEntries(
        Map.entry("journeymap", "JourneyMap"),
        Map.entry("xaerominimap", "Xaero's Minimap"),
        Map.entry("xaeroworldmap", "Xaero's World Map"),
        Map.entry("voxelmap", "VoxelMap"),
        Map.entry("jade", "Jade"),
        Map.entry("jei", "JEI"),
        Map.entry("labymod", "LabyMod"),
        Map.entry("labymod3", "LabyMod"),
        Map.entry("lmc", "LabyMod"),
        Map.entry("feather", "Feather"),
        Map.entry("essential", "Essential"),
        Map.entry("polymer", "Polymer"));

    private ChannelPlugins() {}

    public static String known(String namespace) {
        if (namespace == null || namespace.isBlank()) return null;
        String ns = namespace.toLowerCase(Locale.ROOT), name = ALIASES.getOrDefault(ns, CLIENT_MODS.get(ns));
        return name != null ? name : PluginNames.namespace(ns);
    }

    public static String unlisted(String channel) {
        String lower = channel.trim().toLowerCase(Locale.ROOT), ns = lower.substring(0, Math.max(0, lower.indexOf(':')));
        if (ns.equals(LEGACY)) ns = lower.substring(LEGACY.length() + 1);
        return plugin(ns) && !ns.equals(BADLION) && known(ns) == null ? ns : null;
    }

    public static List<String> withoutChannelNames(List<String> plugins, Collection<String> channels) {
        Set<String> drop = new HashSet<>(Set.of("Aliases"));
        for (String channel : channels) {
            String ns = channel.substring(0, Math.max(0, channel.indexOf(':'))).toLowerCase(Locale.ROOT);
            if (ns.isEmpty() || known(ns) != null && !clientMod(ns)) continue;
            drop.add(humanize(ns));
            if (clientMod(ns)) drop.add(known(ns));
        }
        return plugins.stream().filter(p -> !drop.contains(p)).toList();
    }

    public static boolean pluginNamespace(String namespace) {
        return namespace != null && plugin(namespace.toLowerCase(Locale.ROOT));
    }

    public static boolean clientMod(String namespace) {
        return namespace != null && CLIENT_MODS.containsKey(namespace.toLowerCase(Locale.ROOT));
    }

    public static String canonical(String name) {
        if (OLD_PROXY_VOICE_CHAT.equals(name)) return VOICE_CHAT;
        String listed = PluginNames.namespace(name);
        return listed != null ? listed : name;
    }

    public static boolean voice(String channel) {
        return channel.toLowerCase(Locale.ROOT).startsWith(VOICE);
    }

    public static boolean serverVoice(Collection<String> channels) {
        for (String c : channels) if (voice(c) && !PROXY_VOICE.contains(c.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    public static Collection<String> withoutProxyVoice(Collection<String> channels) {
        return serverVoice(channels) ? channels : channels.stream().filter(c -> !voice(c)).toList();
    }

    public static List<Hit> resolve(Collection<String> channels) {
        return resolve(channels, List.of());
    }

    public static List<Hit> resolve(Collection<String> channels, Collection<String> known) {
        if (channels == null || channels.isEmpty()) return List.of();

        Set<String> sure = new HashSet<>();
        if (known != null) for (String k : known) if (k != null) sure.add(k.toLowerCase(Locale.ROOT));

        List<Entry> entries = new ArrayList<>();
        for (String raw : channels) {
            if (raw == null) continue;
            String channel = raw.trim();
            if (channel.isEmpty()) continue;
            String lower = channel.toLowerCase(Locale.ROOT);
            int colon = lower.indexOf(':');
            if (colon <= 0) continue;
            String namespace = lower.substring(0, colon);
            if (namespace.equals(BADLION) && !ChannelOrigin.sent(lower)) continue;
            List<String> candidates = PluginNames.channel(lower);
            if (namespace.equals(LEGACY)) {
                namespace = lower.substring(colon + 1);
                if (candidates.isEmpty() && known(namespace) == null) continue;
            } else if (!plugin(namespace)) {
                continue;
            }
            entries.add(new Entry(channel, namespace, candidates));
            if (candidates.size() == 1) sure.add(candidates.getFirst().toLowerCase(Locale.ROOT));
        }

        Map<String, List<String>> perPlugin = new LinkedHashMap<>();
        Map<String, String> namespaceOf = new HashMap<>();
        Map<String, String> displayOf = new LinkedHashMap<>();
        Map<String, Set<String>> possibleOf = new HashMap<>();

        for (Entry e : entries) {
            List<String> possible = List.of();
            String name;
            if (e.candidates().size() == 1) {
                name = e.candidates().getFirst();
            } else if (e.candidates().size() > 1) {
                name = pick(e.candidates(), sure, e.namespace());
                if (name == null) {
                    name = known(e.namespace());
                    possible = e.candidates();
                }
            } else {
                name = known(e.namespace());
            }
            if (name == null) continue;

            String key = name.toLowerCase(Locale.ROOT);
            displayOf.putIfAbsent(key, name);
            namespaceOf.putIfAbsent(key, e.namespace());
            perPlugin.computeIfAbsent(key, k -> new ArrayList<>()).add(e.channel());
            for (String p : possible) {
                if (!p.equalsIgnoreCase(name)) possibleOf.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(p);
            }
        }

        List<Hit> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : perPlugin.entrySet()) {
            List<String> list = e.getValue();
            list.sort(String.CASE_INSENSITIVE_ORDER);
            Set<String> possible = possibleOf.get(e.getKey());
            out.add(new Hit(displayOf.get(e.getKey()), namespaceOf.get(e.getKey()), List.copyOf(list),
                possible == null ? List.of() : List.copyOf(possible)));
        }
        out.sort((a, b) -> a.plugin().compareToIgnoreCase(b.plugin()));
        return out;
    }

    private static String pick(List<String> candidates, Set<String> sure, String namespace) {
        for (String c : candidates) if (sure.contains(c.toLowerCase(Locale.ROOT))) return c;
        for (String c : candidates) if (c.toLowerCase(Locale.ROOT).replace(' ', '_').equals(namespace)) return c;
        return null;
    }

    private static boolean plugin(String namespace) {
        if (namespace.isBlank() || SKIP.contains(namespace)) return false;
        return !namespace.startsWith("fabric");
    }

    private static String humanize(String namespace) {
        String[] parts = namespace.split("[_\\-.]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            if (part.length() <= 3 && part.chars().allMatch(Character::isLetter)) {
                sb.append(part.toUpperCase(Locale.ROOT));
            } else {
                sb.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) sb.append(part.substring(1));
            }
        }
        return sb.isEmpty() ? namespace : sb.toString();
    }
}

package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.serverlog.Changes;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class ChangeText {
    record Part(String text, int color) {}

    private ChangeText() {}

    static ServerInfoScreen.Page page(Changes.Kind kind) {
        return switch (kind) {
            case PLUGINS -> ServerInfoScreen.Page.PLUGINS;
            case ANTICHEAT -> ServerInfoScreen.Page.ANTICHEAT;
            case SOFTWARE -> ServerInfoScreen.Page.SOFTWARE;
            case VERSION -> ServerInfoScreen.Page.VERSION;
            case PROXY, PACK -> ServerInfoScreen.Page.CONNECTION;
            case CHANNELS -> ServerInfoScreen.Page.CHANNELS;
            case WORLDS, VIEW, SIMULATION, SLOTS, SECURE_CHAT, HARDCORE -> ServerInfoScreen.Page.WORLD;
        };
    }

    record Badge(int added, int removed, int values) {
        Badge and(Badge o) {
            return new Badge(added + o.added, removed + o.removed, values + o.values);
        }

        String text() {
            return added > 0 ? "+" + added : removed > 0 ? "-" + removed : "+" + values;
        }

        int color() {
            return added > 0 ? Paint.green() : removed > 0 ? Paint.red() : Paint.yellow();
        }
    }

    static Map<ServerInfoScreen.Page, Badge> pages(List<Changes.Change> changes) {
        Map<ServerInfoScreen.Page, Badge> out = new EnumMap<>(ServerInfoScreen.Page.class);
        for (Changes.Change c : changes) {
            int added = c.added().size(), removed = c.removed().size();
            out.merge(page(c.kind()), new Badge(added, removed, added + removed == 0 ? 1 : 0), Badge::and);
        }
        return out;
    }

    static String label(Changes.Kind kind) {
        return switch (kind) {
            case PLUGINS -> "Plugins";
            case ANTICHEAT -> "Anticheat";
            case SOFTWARE -> "Software";
            case VERSION -> "Version";
            case PROXY -> "Proxy";
            case PACK -> "Resource pack";
            case WORLDS -> "Worlds";
            case CHANNELS -> "Channels";
            case VIEW -> "View distance";
            case SIMULATION -> "Simulation";
            case SLOTS -> "Slots";
            case SECURE_CHAT -> "Secure chat";
            case HARDCORE -> "Hardcore";
        };
    }

    static List<Part> brief(Changes.Change c) {
        int yellow = Paint.yellow();
        List<Part> out = new ArrayList<>();
        switch (c.kind()) {
            case PLUGINS -> counts(out, c, "plugin", "plugins");
            case WORLDS -> counts(out, c, "world", "worlds");
            case CHANNELS -> counts(out, c, "channel", "channels");
            case ANTICHEAT -> {
                if (c.before().isEmpty()) out.add(new Part("anticheat " + c.after(), yellow));
                else if (c.after().isEmpty()) out.add(new Part(c.before() + " gone", yellow));
                else out.add(new Part(turn(c), yellow));
            }
            case SOFTWARE, VERSION, PROXY -> out.add(new Part(turn(c), yellow));
            case PACK -> out.add(new Part(pack(c), Paint.sub()));
            case VIEW, SIMULATION, SLOTS -> out.add(new Part(label(c.kind()) + " " + turn(c), yellow));
            case SECURE_CHAT, HARDCORE -> out.add(new Part(label(c.kind()) + " " + c.after(), yellow));
        }
        return out;
    }

    static String pack(Changes.Change c) {
        return c.added().size() > 1 ? c.added().size() + " new resource packs" : "new resource pack";
    }

    static String turn(Changes.Change c) {
        return c.before() + " → " + c.after();
    }

    private static void counts(List<Part> out, Changes.Change c, String one, String many) {
        if (!c.added().isEmpty()) out.add(new Part("+" + ServerPages.plural(c.added().size(), one, many), Paint.green()));
        if (!c.removed().isEmpty()) out.add(new Part("-" + ServerPages.plural(c.removed().size(), one, many), Paint.red()));
    }
}

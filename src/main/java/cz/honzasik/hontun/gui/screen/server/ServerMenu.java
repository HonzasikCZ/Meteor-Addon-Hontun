package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.serverlog.SeenOn;
import cz.honzasik.hontun.utils.ChannelPayloads;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.PluginFinds;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class ServerMenu {
    private record Entry(int icon, Component label, Runnable act, Doc.Tip tip) {}

    private static final int MIN_W = 160, HEAD_H = 22, ROW_H = 14;
    private static final int MAX_NAME_W = 220;
    private static final long ASK_MS = 250L;

    private final ServerInfoScreen screen;
    private final Doc.Subject subject;
    private final int mouseX, mouseY;
    private final List<Entry> entries = new ArrayList<>();
    private Component name = Component.empty(), side = Component.empty();
    private List<String> seen;
    private long askedAt;
    private int x, y, w, h;

    ServerMenu(ServerInfoScreen screen, Doc.Subject subject, int mouseX, int mouseY) {
        this.screen = screen;
        this.subject = subject;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        ask();
        build();
    }

    private void ask() {
        if (subject.of() != Doc.Of.PLUGIN) return;
        askedAt = Util.getMillis();
        ServerData s = screen.server();
        seen = SeenOn.servers(subject.name(), s == null ? "" : s.ip);
    }

    private void build() {
        entries.clear();
        String right = "";
        switch (subject.of()) {
            case PLUGIN -> {
                right = ServerPages.kind(subject.name());
                add(Paint.COPY, "Copy name", () -> screen.copied(subject.name(), mouseX, mouseY), null);
                Set<String> channels = channels(subject.name());
                if (channels.isEmpty()) add(Paint.CHANNELS, "No channels known", null, "Hontun has not seen a channel of this plugin here");
                else add(Paint.CHANNELS, channels.size() == 1 ? "Show its channel" : "Show its channels",
                        () -> screen.show(ServerInfoScreen.Page.CHANNELS, a -> a.of() == Doc.Of.CHANNEL && channels.contains(a.name())), null);
                add(Paint.SEARCH, "Find on Modrinth", this::modrinth, "Opens your browser after you confirm it");
                servers();
            }
            case PLAYER -> {
                add(Paint.COPY, "Copy name", () -> screen.copied(subject.name(), mouseX, mouseY), null);
                if (subject.id() == null) add(Paint.COPY, "UUID not known", null, "The server did not send the UUID of this player");
                else add(Paint.COPY, "Copy UUID", () -> screen.copied(subject.id().toString(), mouseX, mouseY), subject.id().toString());
            }
            case CHANNEL -> {
                String plugin = plugin(subject.name());
                right = plugin == null ? "" : plugin;
                add(Paint.COPY, "Copy channel", () -> screen.copied(subject.name(), mouseX, mouseY), null);
                String listed = listed(plugin);
                if (listed == null) add(Paint.PLUGINS, "Plugin not known", null, "Hontun does not know which plugin uses this channel");
                else add(Paint.PLUGINS, "Show the plugin", () -> screen.show(ServerInfoScreen.Page.PLUGINS, Doc.Subject.plugin(listed)::same), null);
                ChannelPayloads.Payload data = ChannelPayloads.get(subject.name());
                if (data == null) add(Paint.NOTE, "No data yet", null, "The channel is only registered, the server sent nothing on it");
                else add(Paint.NOTE, "Copy last data", () -> screen.copied(ServerPages.Shown.of(data.channel(), data.data()).all(), mouseX, mouseY), data.length() + " B");
            }
            case NAMESPACE -> {
                right = "namespace";
                add(Paint.COPY, "Copy name", () -> screen.copied(subject.name(), mouseX, mouseY), null);
                add(Paint.SEARCH, "Find on Modrinth", this::modrinth, "Opens your browser after you confirm it");
            }
        }
        side = Paint.c(right);
        int body = 0;
        for (Entry e : entries) body = Math.max(body, labelX(e) + Paint.w(e.label()) + 8);
        int sideW = (right.isEmpty() ? 0 : Math.min(MAX_NAME_W / 2, Paint.w(side)) + 12);
        side = Paint.clip(side, MAX_NAME_W / 2);
        name = Paint.clip(Paint.c(subject.name()), MAX_NAME_W);
        w = Math.min(screen.width - 8, Math.max(MIN_W, Math.max(body, 16 + Paint.w(name) + sideW)));
        name = Paint.clip(name, Math.max(20, w - 16 - sideW));
        h = HEAD_H + ROW_H * entries.size() + 2;
        x = Math.max(4, Math.min(mouseX, screen.width - 4 - w));
        y = mouseY + h > screen.height - 4 ? mouseY - h : mouseY;
        y = Math.max(4, Math.min(y, screen.height - 4 - h));
    }

    private void add(int icon, String label, Runnable act, String tip) {
        entries.add(new Entry(icon, Paint.c(label), act, tip == null ? null : Doc.Tip.of(List.of(Paint.c(tip)))));
    }

    private void servers() {
        if (seen == null) {
            add(Paint.NOTE, "Counting other servers", null, null);
            return;
        }
        if (seen.isEmpty()) {
            add(Paint.NOTE, "Not seen elsewhere", null, "Counted from the plugin scans saved on this computer");
            return;
        }
        List<Component> tip = new ArrayList<>();
        tip.add(Paint.c("Found by a scan on"));
        for (String s : seen.subList(0, Math.min(15, seen.size()))) tip.add(Paint.c(s));
        if (seen.size() > 15) tip.add(Paint.c((seen.size() - 15) + " more"));
        entries.add(new Entry(Paint.NOTE, Paint.c("Seen on " + seen.size() + (seen.size() == 1 ? " more server" : " more servers")), null, Doc.Tip.of(tip)));
    }

    private void modrinth() {
        String q = URLEncoder.encode(subject.name(), StandardCharsets.UTF_8);
        ConfirmLinkScreen.confirmLinkNow(screen, URI.create("https://modrinth.com/plugins?q=" + q));
    }

    static Set<String> channels(String plugin) {
        Set<String> out = new LinkedHashSet<>();
        List<String> all = ServerPages.channelNames();
        for (ChannelPlugins.Hit hit : ChannelPlugins.resolve(all, PluginScanner.INSTANCE.results())) {
            if (hit.plugin().equalsIgnoreCase(plugin)) out.addAll(hit.channels());
        }
        for (PluginFinds.Way way : PluginFinds.ways(plugin)) if (all.contains(way.channel())) out.add(way.channel());
        return out;
    }

    static String plugin(String channel) {
        for (ChannelPlugins.Hit hit : ChannelPlugins.resolve(ServerPages.channelNames(), PluginScanner.INSTANCE.results())) {
            if (hit.channels().contains(channel)) return hit.plugin();
        }
        return null;
    }

    private static String listed(String plugin) {
        if (plugin == null) return null;
        for (String p : PluginFinds.plugins()) if (p.equalsIgnoreCase(plugin)) return p;
        return null;
    }

    private static int labelX(Entry e) {
        int iw = Paint.iconW(e.icon());
        return iw > 0 ? 8 + Math.max(13, iw + 6) : 8;
    }

    boolean over(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int rowAt(double mx, double my) {
        if (!over(mx, my) || my < y + HEAD_H - 1) return -1;
        int i = (int) (my - (y + HEAD_H - 1)) / ROW_H;
        return i < entries.size() ? i : -1;
    }

    Runnable at(double mx, double my) {
        int i = rowAt(mx, my);
        return i < 0 ? null : entries.get(i).act();
    }

    void draw(GuiGraphicsExtractor g, int mx, int my) {
        if (subject.of() == Doc.Of.PLUGIN && seen == null && Util.getMillis() - askedAt > ASK_MS) {
            ask();
            if (seen != null) build();
        }
        g.nextStratum();
        Paint.tipFrame(g, x, y, w, h);
        Paint.text(g, name, x + 8, y + 5, Paint.acc());
        Paint.text(g, side, x + w - 8 - Paint.w(side), y + 5, Paint.dim());
        Paint.sep(g, x + 5, y + 18, w - 10);
        int hover = rowAt(mx, my);
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int ry = y + HEAD_H + i * ROW_H;
            boolean on = i == hover && e.act() != null;
            if (on) g.fill(x + 3, ry - 1, x + w - 2, ry + 12, Paint.fade(Paint.acc(), 0.25f));
            Paint.icon(g, e.icon(), x + 8, ry + 2, on ? Paint.acc() : Paint.dim());
            boolean plain = e.act() == null && !(subject.of() == Doc.Of.PLUGIN && e.icon() == Paint.NOTE && seen != null && !seen.isEmpty());
            Paint.text(g, e.label(), x + labelX(e), ry + 1, on ? Paint.acc() : plain ? Paint.dim() : Paint.sub());
        }
        if (hover >= 0 && entries.get(hover).tip() != null) {
            g.nextStratum();
            Paint.tooltip(g, entries.get(hover).tip(), mx, my, 4, 4, screen.width - 4, screen.height - 4);
        }
    }
}

package cz.honzasik.hontun.inspect;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.PackGlyphs;
import cz.honzasik.hontun.utils.PluginClues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public final class BossbarInspector {
    private static final int MAX_BARS = 12;

    private record Maker(String name, String why, boolean plugin) {
        String shown() {
            return plugin ? "probably " + name : name;
        }
    }

    private BossbarInspector() {}

    public static MutableComponent inspect() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        Collection<LerpingBossEvent> bars = mc.gui.hud.getBossOverlay().events.values();
        StringBuilder log = new StringBuilder("[Inspect] Boss bars\n");
        Out.Block block = new Out.Block(bars.size() > 1 ? bars.size() + " boss bars" : "Boss bar");
        if (bars.isEmpty()) {
            block.add(Out.muted("No boss bar is shown right now."));
            log.append("none\n");
        }
        boolean glyphsReady = PackGlyphs.ready(Raw.GLYPHS_MS);
        Set<String> glyphs = new LinkedHashSet<>();
        for (LerpingBossEvent bar : bars) glyphs.addAll(PackGlyphs.names(bar.getName()));
        int i = 1;
        for (LerpingBossEvent bar : bars) {
            if (i > MAX_BARS) {
                block.add(Out.muted((bars.size() - MAX_BARS) + " more are in the client log."));
                break;
            }
            bar(block, bar, i, bars.size());
            i++;
        }
        i = 1;
        for (LerpingBossEvent bar : bars) log(log, bar, i++);
        Raw.glyphs(block, log, glyphsReady, glyphs);
        if (!bars.isEmpty()) block.note("Hover a title for details, click to copy it. Full dump in the client log.");
        Hontun.LOG.info(log.toString());
        return block.render();
    }

    private static void bar(Out.Block block, LerpingBossEvent bar, int i, int all) {
        Component name = bar.getName();
        Maker maker = maker(name);
        if (maker != null && maker.plugin()) PluginClues.add(maker.name(), PluginClues.Source.BOSSBAR, maker.why(), false);
        String copy = Raw.mm(name), flags = flags(bar);
        String made = maker == null ? "unknown" : maker.shown(), why = maker == null ? "nothing in it tells the plugin" : maker.why();

        MutableComponent hover = Out.text(all > 1 ? "Boss bar " + i : "Boss bar").append(Component.literal("\n"));
        hover.append(Out.kv("MiniMessage", Out.value(copy))).append(Component.literal("\n"));
        hover.append(Out.kv("made by", Out.value(made))).append(Out.sep()).append(Out.muted(why)).append(Component.literal("\n"));
        hover.append(Out.kv("uuid", Out.value(bar.getId().toString())));
        Raw.glyphs(hover, name);

        MutableComponent title = Raw.looksEmpty(StyledText.of(name)) ? Out.muted("no title") : Raw.inert(name);
        MutableComponent line = (all > 1 ? Out.muted(i + ". ") : Out.label("Title")).append(title);
        Out.Entry entry = block.add(line.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)).withClickEvent(new ClickEvent.CopyToClipboard(copy))));
        MutableComponent look = Out.kv("Look", Out.value(lower(bar.getColor().name())))
            .append(Out.sep()).append(Out.value(division(bar)))
            .append(Out.sep()).append(Out.value(percent(bar.targetPercent)));
        if (!flags.isEmpty()) look.append(Out.sep()).append(Out.muted(flags));
        MutableComponent by = Out.kv("Made by", maker == null ? Out.muted("unknown") : Out.value(maker.shown()));
        if (maker != null) by.append(Out.sep()).append(Out.muted(maker.why()));
        if (all > 1) {
            entry.child(look).child(by);
        } else {
            block.add(look);
            block.add(by);
        }
    }

    private static void log(StringBuilder log, LerpingBossEvent bar, int i) {
        Maker maker = maker(bar.getName());
        log.append("bar ").append(i).append(": uuid=").append(bar.getId())
            .append(" color=").append(bar.getColor().name()).append(" overlay=").append(bar.getOverlay().name())
            .append(" progress=").append(bar.targetPercent)
            .append(" darken=").append(bar.shouldDarkenScreen()).append(" music=").append(bar.shouldPlayBossMusic()).append(" fog=").append(bar.shouldCreateWorldFog())
            .append(" plugin=").append(maker == null ? "unknown" : maker.shown()).append('\n');
        log.append("  title mm=").append(Raw.mm(bar.getName())).append("\n  json=").append(Raw.json(bar.getName())).append('\n');
    }

    private static String division(LerpingBossEvent bar) {
        String s = bar.getOverlay().name();
        return s.startsWith("NOTCHED_") ? s.substring("NOTCHED_".length()) + " notches" : "solid";
    }

    private static String percent(float progress) {
        String p = String.format(Locale.ROOT, "%.1f", progress * 100f);
        return (p.endsWith(".0") ? p.substring(0, p.length() - 2) : p) + " %";
    }

    private static String flags(LerpingBossEvent bar) {
        StringBuilder sb = new StringBuilder();
        if (bar.shouldDarkenScreen()) sb.append("darkens the sky");
        if (bar.shouldPlayBossMusic()) sb.append(sb.isEmpty() ? "" : ", ").append("boss music");
        if (bar.shouldCreateWorldFog()) sb.append(sb.isEmpty() ? "" : ", ").append("fog");
        return sb.toString();
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    private static Maker maker(Component name) {
        if (name.getContents() instanceof TranslatableContents t) {
            String key = t.getKey();
            if (key.startsWith("event.minecraft.raid")) return new Maker("Minecraft", "a village raid", false);
            if (key.equals("entity.minecraft.ender_dragon") || key.equals("entity.minecraft.wither")) return new Maker("Minecraft", "the game's own boss", false);
        }
        Set<String> fonts = new LinkedHashSet<>();
        for (StyledText.Run r : StyledText.of(name).runs()) {
            String font = r.look().font();
            if (font != null && font.indexOf(':') > 0 && !font.startsWith("minecraft:")) fonts.add(font);
        }
        for (String font : fonts) {
            String plugin = ChannelPlugins.known(font.substring(0, font.indexOf(':')));
            if (plugin != null) return new Maker(plugin, "it uses the font " + font, true);
        }
        return null;
    }
}

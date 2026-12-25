package cz.honzasik.hontun.inspect;

import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import cz.honzasik.hontun.utils.PackGlyphs;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Set;

final class Raw {
    static final long GLYPHS_MS = 400L;
    private static final int ROW_GLYPHS = 3;
    private static final int HOVER_GLYPHS = 6;
    private static final int ALL_GLYPHS = 24;

    private Raw() {}

    static String mm(Component c) {
        if (c == null) return "";
        return MiniMessageWriter.write(StyledText.of(c), null);
    }

    static String json(Component c) {
        if (c == null) return "null";
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return "?";
        try {
            return ComponentSerialization.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), c)
                .result().map(Object::toString).orElse("?");
        } catch (Throwable t) {
            return "?";
        }
    }

    static String escape(String s) {
        if (s == null) return "(none)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§') sb.append('&');
            else if (c < 0x20 || c == 0x7F || PackGlyphs.hidden(c)) sb.append(String.format("\\u%04X", (int) c));
            else sb.append(c);
        }
        return sb.isEmpty() ? "(empty)" : sb.toString();
    }

    static MutableComponent inert(Component c) {
        if (c == null) return Component.empty();
        MutableComponent out = MutableComponent.create(c.getContents())
            .setStyle(c.getStyle().withClickEvent(null).withHoverEvent(null).withInsertion(null));
        for (Component sibling : c.getSiblings()) out.append(inert(sibling));
        return out;
    }

    static boolean looksEmpty(StyledText text) {
        for (StyledText.Run r : text.runs()) {
            if (!r.text().isBlank() || r.look().visibleOnSpace()) return false;
        }
        return true;
    }

    static void glyphs(MutableComponent hover, Component source) {
        if (!PackGlyphs.known()) return;
        List<String> names = PackGlyphs.names(source);
        if (!names.isEmpty()) hover.append(Component.literal("\n")).append(Out.kv("Glyphs", Out.value(first(names, HOVER_GLYPHS))));
    }

    static void glyphs(Out.Block block, StringBuilder log, boolean ready, Set<String> names) {
        if (names.isEmpty()) return;
        List<String> all = List.copyOf(names);
        log.append("glyphs: ").append(ready ? String.join(", ", all) : "not read yet").append('\n');
        if (!ready) {
            block.add(Out.kv("Glyphs", Out.muted("still reading the packs, run this again in a moment")));
            return;
        }
        MutableComponent hover = Out.text("Glyphs of the loaded packs");
        for (String name : all.subList(0, Math.min(ALL_GLYPHS, all.size()))) hover.append(Component.literal("\n")).append(Out.value(name));
        if (all.size() > ALL_GLYPHS) hover.append(Component.literal("\n")).append(Out.muted("and " + (all.size() - ALL_GLYPHS) + " more (in the client log)"));
        block.add(Out.kv("Glyphs", Out.value(first(all, ROW_GLYPHS)).withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)))));
    }

    private static String first(List<String> names, int max) {
        String s = String.join(", ", names.subList(0, Math.min(max, names.size())));
        return names.size() > max ? s + " and " + (names.size() - max) + " more" : s;
    }

    static MutableComponent copyable(MutableComponent shown, Component source, String what) {
        String copy = mm(source);
        MutableComponent hover = Out.text(what).append(Component.literal("\n"))
            .append(Out.kv("MiniMessage", Out.value(PackGlyphs.readable(copy))));
        glyphs(hover, source);
        return shown.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)).withClickEvent(new ClickEvent.CopyToClipboard(copy)));
    }
}

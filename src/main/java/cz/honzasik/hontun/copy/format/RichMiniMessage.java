package cz.honzasik.hontun.copy.format;

import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class RichMiniMessage {
    private static final int MAX_DEPTH = 6;

    private record Part(ClickEvent click, HoverEvent hover, String insertion, List<StyledText.Run> runs) {}

    private RichMiniMessage() {}

    public static String write(Component text) {
        return write(text, 0);
    }

    private static String write(Component text, int depth) {
        StringBuilder sb = new StringBuilder();
        for (Part part : parts(text)) {
            List<String> close = new ArrayList<>();
            String click = click(part.click());
            if (click != null) {
                sb.append("<click:").append(click).append('>');
                close.add("</click>");
            }
            String hover = depth >= MAX_DEPTH ? null : hover(part.hover(), depth);
            if (hover != null) {
                sb.append("<hover:").append(hover).append('>');
                close.add("</hover>");
            }
            if (part.insertion() != null) {
                sb.append("<insert:").append(quote(part.insertion())).append('>');
                close.add("</insert>");
            }
            styled(sb, new StyledText(List.copyOf(part.runs())).withoutObjects());
            for (int i = close.size() - 1; i >= 0; i--) sb.append(close.get(i));
        }
        return sb.toString();
    }

    private static List<Part> parts(Component text) {
        List<Part> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        Style[] now = {null};
        StringDecomposer.iterateFormatted(text, Style.EMPTY, (index, style, codepoint) -> {
            if (now[0] != null && !now[0].equals(style)) {
                add(out, now[0], sb.toString());
                sb.setLength(0);
            }
            now[0] = style;
            sb.appendCodePoint(codepoint);
            return true;
        });
        if (now[0] != null) add(out, now[0], sb.toString());
        return out;
    }

    private static void add(List<Part> out, Style style, String text) {
        if (text.isEmpty()) return;
        Part last = out.isEmpty() ? null : out.getLast();
        if (last == null || !Objects.equals(last.click(), style.getClickEvent()) || !Objects.equals(last.hover(), style.getHoverEvent())
            || !Objects.equals(last.insertion(), style.getInsertion())) {
            last = new Part(style.getClickEvent(), style.getHoverEvent(), style.getInsertion(), new ArrayList<>());
            out.add(last);
        }
        StyledText.Look look = StyledText.Look.of(style);
        StyledText.Run run = last.runs().isEmpty() ? null : last.runs().getLast();
        if (run != null && run.look().equals(look)) last.runs().set(last.runs().size() - 1, new StyledText.Run(run.text() + text, look));
        else last.runs().add(new StyledText.Run(text, look));
    }

    private static void styled(StringBuilder sb, StyledText text) {
        List<String> open = new ArrayList<>();
        for (GradientFit.Piece piece : GradientFit.split(text, Curves.MINI_MESSAGE)) {
            if (piece.gradient()) {
                List<String> want = tags(piece.look(), false);
                want.add("gradient:#" + LegacyWriter.hex6(piece.from()) + ":#" + LegacyWriter.hex6(piece.to()));
                move(sb, open, want);
                sb.append(escape(piece.text()));
                move(sb, open, want.subList(0, want.size() - 1));
                continue;
            }
            for (StyledText.Run run : piece.runs()) {
                if (run.text().isEmpty()) continue;
                move(sb, open, tags(run.look(), true));
                sb.append(escape(run.text()));
            }
        }
        move(sb, open, List.of());
    }

    private static void move(StringBuilder sb, List<String> open, List<String> want) {
        int same = 0;
        while (same < open.size() && same < want.size() && open.get(same).equals(want.get(same))) same++;
        while (open.size() > same) {
            String tag = open.removeLast();
            int colon = tag.indexOf(':');
            sb.append("</").append(colon < 0 ? tag : tag.substring(0, colon)).append('>');
        }
        for (int i = same; i < want.size(); i++) {
            sb.append('<').append(want.get(i)).append('>');
            open.add(want.get(i));
        }
    }

    private static List<String> tags(StyledText.Look look, boolean color) {
        List<String> out = new ArrayList<>();
        if (look.font() != null) out.add("font:" + look.font());
        if (look.hasShadow()) out.add("shadow:#" + LegacyWriter.hex6(look.shadow()) + String.format("%02X", (look.shadow() >>> 24) & 0xFF));
        if (look.bold()) out.add("b");
        if (look.italic()) out.add("i");
        if (look.underlined()) out.add("u");
        if (look.strikethrough()) out.add("st");
        if (look.obfuscated()) out.add("obf");
        if (color && look.hasColor()) {
            ChatFormatting named = LegacyWriter.named(look.color());
            String name = named == null ? null : LegacyWriter.colorName(named);
            out.add(name != null ? name : "#" + LegacyWriter.hex6(look.color()));
        }
        return out;
    }

    private static String click(ClickEvent click) {
        return switch (click) {
            case ClickEvent.RunCommand run -> "run_command:" + quote(run.command());
            case ClickEvent.SuggestCommand suggest -> "suggest_command:" + quote(suggest.command());
            case ClickEvent.OpenUrl url -> "open_url:" + quote(url.uri().toString());
            case ClickEvent.CopyToClipboard copy -> "copy_to_clipboard:" + quote(copy.value());
            case ClickEvent.ChangePage page -> "change_page:" + page.page();
            case null, default -> null;
        };
    }

    private static String hover(HoverEvent hover, int depth) {
        return switch (hover) {
            case HoverEvent.ShowText text -> "show_text:" + quote(write(text.value(), depth + 1));
            case HoverEvent.ShowItem item -> {
                var stack = item.item().create();
                yield "show_item:" + quote(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()) + ":" + stack.getCount();
            }
            case HoverEvent.ShowEntity entity -> "show_entity:" + quote(BuiltInRegistries.ENTITY_TYPE.getKey(entity.entity().type).toString()) + ":" + entity.entity().uuid
                + entity.entity().name.map(n -> ":" + quote(write(n, depth + 1))).orElse("");
            case null, default -> null;
        };
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("<", "\\<");
    }

    private static String quote(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }
}

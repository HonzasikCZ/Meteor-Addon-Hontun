package cz.honzasik.hontun.gui.disconnect;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReasonLinks {
    private static final int MAX_TEXT = 16_384;
    private static final int MAX_LINKS = 16;
    private static final Pattern URL = Pattern.compile("(?i)(?<![a-z0-9.@-])(https?://)?(?:[a-z0-9][a-z0-9-]{0,62}\\.){1,8}([a-z]{2,24})(?::\\d{1,5})?(/\\S*)?");
    private static final Set<String> ENDINGS = Set.of("com", "net", "org", "gg", "eu", "cz", "sk", "io", "me", "xyz", "pl", "de", "fr",
            "uk", "us", "co", "dev", "app", "shop", "store", "online", "fun", "club", "pro", "info", "games", "network", "world", "live",
            "site", "cc", "tv", "ru", "nl", "es", "it", "hu", "at", "ch", "se", "no", "fi", "dk", "ro", "br", "lt", "lv", "ee", "tk",
            "gq", "ga", "in", "id", "ph", "vn", "tr", "ua", "be", "pt", "gr", "bg", "rs", "hr", "si", "ca", "au", "nz", "jp", "kr",
            "cn", "link", "wiki", "website", "space", "top", "host", "social", "community", "support", "help", "team", "zone", "city");

    private static final class Flat {
        final StringBuilder text = new StringBuilder();
        final List<Style> styles = new ArrayList<>();
        boolean cut;

        boolean add(Style style, int codepoint) {
            if (text.length() >= MAX_TEXT) {
                cut = true;
                return false;
            }
            int before = text.length();
            text.appendCodePoint(codepoint);
            for (int i = before; i < text.length(); i++) styles.add(style);
            return true;
        }
    }

    private ReasonLinks() {}

    public static Component apply(Component reason) {
        Flat flat = new Flat();
        reason.visit((style, part) -> {
            StringDecomposer.iterateFormatted(part, style, (pos, st, codepoint) -> flat.add(st, codepoint));
            return flat.cut ? Optional.of(Boolean.TRUE) : Optional.empty();
        }, Style.EMPTY);
        if (flat.cut) return reason;

        String text = flat.text.toString();
        URI[] links = new URI[text.length()];
        int found = 0;
        Matcher m = URL.matcher(text);
        while (found < MAX_LINKS && m.find()) {
            int start = m.start(), end = trim(text, start, m.end());
            URI uri = uri(text.substring(start, end), m.group(1) != null, m.group(2), m.group(3) != null);
            if (uri == null) continue;
            found++;
            for (int i = start; i < end; i++) links[i] = uri;
        }
        if (found == 0) return reason;

        MutableComponent out = Component.empty();
        int from = 0;
        for (int i = 1; i <= text.length(); i++) {
            if (i < text.length() && links[i] == links[from] && flat.styles.get(i).equals(flat.styles.get(from))) continue;
            Style style = flat.styles.get(from);
            if (links[from] != null) {
                style = style.withUnderlined(true);
                if (style.getClickEvent() == null) style = style.withClickEvent(new ClickEvent.OpenUrl(links[from]));
            }
            out.append(Component.literal(text.substring(from, i)).setStyle(style));
            from = i;
        }
        return out;
    }

    public static String plain(Component reason) {
        StringBuilder out = new StringBuilder();
        reason.visit(part -> {
            StringDecomposer.iterateFormatted(part, Style.EMPTY, (pos, st, codepoint) -> {
                out.appendCodePoint(codepoint);
                return true;
            });
            return Optional.empty();
        });
        return out.toString();
    }

    private static int trim(String text, int start, int end) {
        while (end > start) {
            char c = text.charAt(end - 1);
            if (".,;:!?'\"*>".indexOf(c) >= 0) {
                end--;
            } else if (c == ')' && text.substring(start, end).indexOf('(') < 0 || c == ']' && text.substring(start, end).indexOf('[') < 0) {
                end--;
            } else {
                break;
            }
        }
        return end;
    }

    private static URI uri(String token, boolean scheme, String ending, boolean path) {
        if (!scheme && !path && !token.toLowerCase(Locale.ROOT).startsWith("www.") && !ENDINGS.contains(ending.toLowerCase(Locale.ROOT))) return null;
        try {
            URI uri = new URI(scheme ? token : "https://" + token);
            return uri.getHost() == null ? null : uri;
        } catch (Exception e) {
            return null;
        }
    }
}

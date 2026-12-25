package cz.honzasik.hontun.gui.disconnect;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DisconnectReason {
    public enum Kind { VERSION, SESSION, PACK, DOWN, BLOCKED, OTHER }

    public record Info(Kind kind, String version, boolean restart) {}

    private static final int MAX_NODES = 96;
    private static final int MAX_DEPTH = 12;
    private static final int MAX_TEXT = 4096;

    private static final Set<String> VERSION = Set.of("multiplayer.disconnect.incompatible",
            "multiplayer.disconnect.outdated_client", "multiplayer.disconnect.outdated_server");
    private static final Set<String> SESSION = Set.of("disconnect.loginFailedInfo.invalidSession",
            "multiplayer.disconnect.unverified_username");
    private static final Set<String> DOWN = Set.of("multiplayer.disconnect.server_shutdown", "disconnect.timeout",
            "disconnect.endOfStream", "velocity.error.no-available-servers", "velocity.error.connecting-server-error",
            "velocity.error.connected-server-error");
    private static final String PACK = "multiplayer.requiredTexturePrompt.disconnect";
    private static final Set<String> BLOCKED = Set.of("multiplayer.disconnect.banned", "multiplayer.disconnect.banned.reason",
            "multiplayer.disconnect.banned_ip.reason", "multiplayer.disconnect.ip_banned", "multiplayer.disconnect.not_whitelisted",
            "multiplayer.disconnect.server_full", "multiplayer.disconnect.duplicate_login", "multiplayer.disconnect.name_taken",
            "multiplayer.disconnect.code_of_conduct", "disconnect.loginFailedInfo.userBanned",
            "disconnect.loginFailedInfo.insufficientPrivileges", "disconnect.unknownHost", "multiplayer.disconnect.kicked");

    private static final Pattern OUTDATED = Pattern.compile("(?i)outdated (?:client|server)\\b[^\\n]{0,80}?(\\d{1,2}(?:\\.\\d{1,3}){1,2})");
    private static final Pattern NO = Pattern.compile("(?i)\\bbann?(?:ed)?\\b|zabanov|whitelist|white-list|server is full|you have been kicked for");
    private static final Pattern RESTART = Pattern.compile("(?i)restart|reboot");
    private static final Pattern GONE = Pattern.compile("(?i)restart|reboot|shut(?:ting)? ?down|server (?:has |was |is )?(?:been )?closed|went down"
            + "|be (?:right |back )(?:back|soon|shortly)|back (?:soon|shortly|in a )|no available servers?|fallback server"
            + "|connection (?:refused|reset|timed out|was reset|was aborted|closed)|timed out|broken pipe|forcibly closed"
            + "|closedchannel|no route to host|network is unreachable|readtimeout");

    private DisconnectReason() {}

    public static Info of(Component reason) {
        if (reason == null) return new Info(Kind.OTHER, "", false);
        List<TranslatableContents> keys = new ArrayList<>();
        collect(reason, keys, new int[]{MAX_NODES}, 0);
        String text = reason.getString(MAX_TEXT);
        for (TranslatableContents t : keys) {
            String key = t.getKey();
            if (VERSION.contains(key)) return new Info(Kind.VERSION, argument(t), false);
            if (SESSION.contains(key)) return new Info(Kind.SESSION, "", false);
            if (PACK.equals(key)) return new Info(Kind.PACK, "", false);
        }
        for (TranslatableContents t : keys) {
            if (BLOCKED.contains(t.getKey())) return new Info(Kind.BLOCKED, "", false);
        }
        Matcher m = OUTDATED.matcher(text);
        if (m.find()) return new Info(Kind.VERSION, m.group(1), false);
        if (NO.matcher(text).find()) return new Info(Kind.BLOCKED, "", false);
        boolean down = GONE.matcher(text).find();
        for (TranslatableContents t : keys) down |= DOWN.contains(t.getKey());
        return new Info(down ? Kind.DOWN : Kind.OTHER, "", down && RESTART.matcher(text).find());
    }

    public static Set<String> keys(Component reason) {
        List<TranslatableContents> found = new ArrayList<>();
        collect(reason, found, new int[]{MAX_NODES}, 0);
        Set<String> out = new HashSet<>();
        for (TranslatableContents t : found) out.add(t.getKey());
        return out;
    }

    private static void collect(Component c, List<TranslatableContents> out, int[] left, int depth) {
        if (c == null || depth > MAX_DEPTH || left[0]-- <= 0) return;
        if (c.getContents() instanceof TranslatableContents t) {
            out.add(t);
            for (Object arg : t.getArgs()) {
                if (arg instanceof Component inner) collect(inner, out, left, depth + 1);
            }
        }
        for (Component s : c.getSiblings()) {
            if (left[0] <= 0) return;
            collect(s, out, left, depth + 1);
        }
    }

    private static String argument(TranslatableContents t) {
        Object[] args = t.getArgs();
        if (args.length == 0 || args[0] == null) return "";
        String s = args[0] instanceof Component c ? c.getString(64) : String.valueOf(args[0]);
        s = s.strip();
        return s.length() > 32 ? "" : s.toLowerCase(Locale.ROOT).startsWith("minecraft ") ? s.substring(10).strip() : s;
    }
}

package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.commands.PluginScanner;

import java.util.Locale;
import java.util.regex.Pattern;

public final class CommandOwners {
    private static final Pattern NAMESPACE = Pattern.compile("[^\\s\\p{Cntrl}§]+");

    private CommandOwners() {}

    public static String space(String command) {
        int colon = command == null ? -1 : command.indexOf(':');
        if (colon <= 0) return null;
        String space = command.substring(0, colon).toLowerCase(Locale.ROOT);
        return NAMESPACE.matcher(space).matches() && !PluginScanner.excluded(space) ? space : null;
    }

    public static String plugin(String command) {
        return PluginNames.namespace(space(command));
    }
}

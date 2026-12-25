package cz.honzasik.hontun.copy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public enum Target {
    TAB("TAB", true, true, false, false, false, false),
    DECENT_HOLOGRAMS("DecentHolograms", false, false, true, false, false, false),
    FANCY_HOLOGRAMS("FancyHolograms", false, false, true, false, false, false),
    CMI("CMI", true, false, true, false, false, false),
    DELUXE_MENUS("DeluxeMenus", false, false, false, true, false, false),
    ZMENU("zMenu", false, false, false, true, false, false),
    SERVER_PROPERTIES("server.properties", false, false, false, false, true, false),
    MINIMOTD("MiniMOTD", false, false, false, false, true, false),
    VELOCITY("Velocity", false, false, false, false, true, false),
    CUSTOM("Custom", false, false, false, false, true, false),
    FANCY_NPCS("FancyNpcs", false, false, false, false, false, true),
    CITIZENS("Citizens", false, false, false, false, false, true),
    PHOENIX_HOLOGRAMS("PhoenixHolograms", false, false, true, false, false, false),
    PHOENIX_NPCS("PhoenixNPCs", false, false, false, false, false, true),
    NEXO("Nexo", false, false, false, false, false, false),
    ITEMSADDER("ItemsAdder", false, false, false, false, false, false);

    public final String label;
    public final boolean tab;
    public final boolean scoreboard;
    public final boolean holograms;
    public final boolean menus;
    public final boolean motd;
    public final boolean npcs;

    Target(String label, boolean tab, boolean scoreboard, boolean holograms, boolean menus, boolean motd, boolean npcs) {
        this.label = label;
        this.tab = tab;
        this.scoreboard = scoreboard;
        this.holograms = holograms;
        this.menus = menus;
        this.motd = motd;
        this.npcs = npcs;
    }

    public static Target parse(String s) {
        if (s == null) return null;
        String k = s.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return switch (k) {
            case "tab" -> TAB;
            case "decentholograms", "decent", "dh" -> DECENT_HOLOGRAMS;
            case "fancyholograms", "fancy", "fh" -> FANCY_HOLOGRAMS;
            case "cmi" -> CMI;
            case "deluxemenus", "deluxe", "dm" -> DELUXE_MENUS;
            case "zmenu", "zm" -> ZMENU;
            case "fancynpcs", "fancynpc", "fnpc", "fn" -> FANCY_NPCS;
            case "citizens", "citizen", "cit" -> CITIZENS;
            case "phoenixholograms", "phoenixhologram", "pholo", "ph" -> PHOENIX_HOLOGRAMS;
            case "phoenixnpcs", "phoenixnpc", "pnpc", "pn" -> PHOENIX_NPCS;
            case "nexo" -> NEXO;
            case "itemsadder", "ia" -> ITEMSADDER;
            default -> null;
        };
    }

    public static List<String> labels(Kind kind) {
        List<String> out = new ArrayList<>();
        for (Target t : values()) if (t.supports(kind)) out.add(t.label);
        return out;
    }

    public static List<Target> all(Kind kind) {
        List<Target> out = new ArrayList<>();
        for (Target t : values()) if (t.supports(kind)) out.add(t);
        return out;
    }

    public boolean supports(Kind kind) {
        return switch (kind) {
            case TAB -> tab;
            case SCOREBOARD -> scoreboard;
            case HOLOGRAMS -> holograms;
            case MENU -> menus;
            case MOTD -> motd;
            case NPCS -> npcs;
            case BOSSBAR -> this == TAB;
            case PACK -> this == NEXO || this == ITEMSADDER;
        };
    }

    public enum Kind { TAB, SCOREBOARD, HOLOGRAMS, MENU, MOTD, NPCS, BOSSBAR, PACK }
}

package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.gui.hud.HudText;
import cz.honzasik.hontun.seed.SeedMemory;
import meteordevelopment.meteorclient.utils.misc.MeteorStarscript;
import org.meteordev.starscript.value.Value;
import org.meteordev.starscript.value.ValueMap;

import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

public final class HontunStarscript {
    private static final String NONE = "none";
    private static final String UNKNOWN = "unknown";

    private HontunStarscript() {}

    public static void init() {
        MeteorStarscript.ss.set("hontun", new ValueMap()
            .set("_toString", text(HudText::software))
            .set("software", new ValueMap()
                .set("_toString", text(HudText::software))
                .set("name", text(ServerFacts.Facts::software)))
            .set("version", text(ServerFacts.Facts::version))
            .set("anticheat", text(f -> f.named() ? f.anticheat() : f.anticheatDone() ? "none found" : ""))
            .set("confidence", text(f -> f.confidence().toLowerCase(Locale.ROOT).replace("confidence", "").strip()))
            .set("plugins", HontunStarscript::plugins)
            .set("proxy", text(f -> String.join(", ", HudText.proxies(f))))
            .set("server", text(f -> f.server() > 0 ? "Server " + f.server() : ""))
            .set("time", text(f -> HudText.span(System.currentTimeMillis() - f.since())))
            .set("seed", text(f -> seed())));
    }

    private static String seed() {
        SeedMemory.Known k = SeedMemory.now();
        return k == null ? "" : k.verified() ? String.valueOf(k.seed()) : "probably " + k.seed();
    }

    private static Value plugins() {
        ServerFacts.Facts f = ServerFacts.now();
        if (f == null) return Value.string(NONE);
        return f.scanned() || f.plugins() > 0 ? Value.number(f.plugins()) : Value.string(UNKNOWN);
    }

    private static Supplier<Value> text(Function<ServerFacts.Facts, String> read) {
        return () -> {
            ServerFacts.Facts f = ServerFacts.now();
            if (f == null) return Value.string(NONE);
            String s = read.apply(f);
            return Value.string(s == null || s.isBlank() ? UNKNOWN : s);
        };
    }
}

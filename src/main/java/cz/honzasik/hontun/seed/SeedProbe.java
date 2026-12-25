package cz.honzasik.hontun.seed;

import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

public final class SeedProbe {
    private SeedProbe() {}

    public static void pause() {
        SeedCollector.INSTANCE.setPaused(true);
        SeedSolver.INSTANCE.cancelAll();
        if (SeedInfo.crackState() == SeedInfo.CrackState.RUNNING) SeedInfo.setCrackState(SeedInfo.CrackState.IDLE, "");
        ChatUtils.sendMsg(HontunChat.light("Seed collector ").append(HontunChat.value("paused")));
    }

    public static void resume() {
        SeedCollector.INSTANCE.setPaused(false);
        ChatUtils.sendMsg(HontunChat.light("Seed collector ").append(HontunChat.value("resumed")));
    }

    public static void toggle() {
        if (SeedCollector.INSTANCE.paused()) resume(); else pause();
    }

    public static void run() {
        if (MCUtil.getPlayNetHandler() == null) {
            ChatUtils.error("Not connected to a server.");
            return;
        }
        Defenses.Verdict hv = Defenses.hashed();
        MutableComponent msg = HontunChat.light("Hashed seed: ");
        if (SeedInfo.hashedPresent() && SeedInfo.hashedSeed() != 0L) {
            msg.append(HontunChat.value(String.valueOf(SeedInfo.hashedSeed())))
                    .append(HontunChat.dim(" (" + hv.label() + ")"));
        } else {
            msg.append(HontunChat.value(hv.label()));
        }
        msg.append(HontunChat.light("\nProtection: "));
        Defenses.Verdict prot = Defenses.protection();
        msg.append(prot.tone() == Defenses.Tone.BAD ? HontunChat.value(prot.label()) : HontunChat.light(prot.label()))
                .append(HontunChat.dim(" - " + prot.detail()));
        for (int b = 0; b < SeedInfo.BANDS; b++) {
            if (SeedInfo.cols(b) < 256) continue;
            Defenses.Verdict v = Defenses.bedrock(b);
            msg.append(HontunChat.light("\n" + Defenses.label(b) + " bedrock: "))
                    .append(HontunChat.value(v.label()))
                    .append(HontunChat.dim(" - " + v.detail()));
        }

        SeedInfo.CrackState cs = SeedInfo.stateHere();
        SeedMemory.Known known = SeedMemory.now();
        if (known != null) {
            msg.append(HontunChat.light("\nWorld seed: ")).append(HontunChat.value(String.valueOf(known.seed())))
                    .append(HontunChat.light(" (" + (known.verified() ? "" : "probably, ") + known.when() + ")"));
        } else if (cs == SeedInfo.CrackState.IDLE && SeedInfo.hashedPresent()) {
            boolean started = SeedSolver.INSTANCE.start();
            cs = SeedInfo.crackState();
            if (started) msg.append(HontunChat.light("\nWorld seed: "))
                    .append(HontunChat.value("Solving..."))
                    .append(HontunChat.dim(" (background)"));
            else msg.append(HontunChat.light("\nWorld seed: "))
                    .append(HontunChat.value(SeedInfo.crackDetail().isEmpty() ? "Not solvable" : SeedInfo.crackDetail()));
        } else {
            msg.append(HontunChat.light("\nWorld seed: "));
            if (cs == SeedInfo.CrackState.RUNNING) {
                msg.append(HontunChat.value("Solving..."))
                        .append(HontunChat.dim(" " + SeedInfo.crackProgress() + "/" + SeedInfo.crackTotal()));
            } else if (cs == SeedInfo.CrackState.NARROWED) {
                msg.append(HontunChat.value("Narrowed " + SeedInfo.narrowedCount()));
            } else {
                msg.append(HontunChat.value(cs.name().toLowerCase(Locale.ROOT)))
                        .append(HontunChat.dim(" " + SeedInfo.crackDetail()));
            }
        }

        ChatUtils.sendMsg(msg);
    }
}

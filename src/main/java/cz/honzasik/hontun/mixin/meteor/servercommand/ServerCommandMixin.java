package cz.honzasik.hontun.mixin.meteor.servercommand;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import cz.honzasik.hontun.commands.AnticheatProbe;
import cz.honzasik.hontun.gui.screen.server.ServerInfoScreen;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.SoftwareProbe;
import cz.honzasik.hontun.commands.VersionProbe;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.seed.SeedProbe;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.commands.commands.ServerCommand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Mixin(value = ServerCommand.class, remap = false)
public abstract class ServerCommandMixin {
    @Shadow @Final private List<String> plugins;
    @Shadow private boolean tick;
    @Shadow private int ticks;

    @Shadow public abstract String formatPerms();

    @Inject(method = "basicInfo", at = @At("HEAD"), cancellable = true)
    private void hontun$basicInfo(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) return;
        ServerData server = mc.getCurrentServer();
        if (server == null) return;

        ci.cancel();
        hontun$open(ServerInfoScreen.Page.OVERVIEW);
    }

    private boolean hontun$open(ServerInfoScreen.Page page) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer() || mc.getCurrentServer() == null) return false;
        String perms;
        try {
            perms = formatPerms();
        } catch (Throwable t) {
            perms = "unknown";
        }
        ServerInfoScreen.open(page, perms);
        return true;
    }

    @Inject(method = "printPlugins", at = @At("HEAD"), cancellable = true)
    private void hontun$filterAndFallback(CallbackInfo ci) {
        plugins.removeIf(p -> PluginScanner.EXCLUDE_NS.contains(p.toLowerCase(Locale.ROOT)));

        if (plugins.isEmpty()) {
            tick = false;
            ticks = 0;
            plugins.clear();
            PluginScanner.INSTANCE.run(false, false, true, false);
            ci.cancel();
        }
    }

    @Inject(method = "build", at = @At("TAIL"))
    private void hontun$addPluginMethods(LiteralArgumentBuilder builder, CallbackInfo ci) {
        builder.then(LiteralArgumentBuilder.literal("plugins")
            .executes(c -> { PluginScanner.INSTANCE.runAll(); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; })
            .then(LiteralArgumentBuilder.literal("default")
                .executes(c -> { PluginScanner.INSTANCE.runOnly(PluginScanner.Method.DEFAULT); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; }))
            .then(LiteralArgumentBuilder.literal("namespace")
                .executes(c -> { PluginScanner.INSTANCE.runOnly(PluginScanner.Method.NAMESPACE); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; }))
            .then(LiteralArgumentBuilder.literal("bypass")
                .executes(c -> { PluginScanner.INSTANCE.runOnly(PluginScanner.Method.BYPASS); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; }))
            .then(LiteralArgumentBuilder.literal("query")
                .executes(c -> { PluginScanner.INSTANCE.runOnly(PluginScanner.Method.QUERY); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; }))
            .then(LiteralArgumentBuilder.literal("channels")
                .executes(c -> { PluginScanner.INSTANCE.runOnly(PluginScanner.Method.CHANNELS); hontun$open(ServerInfoScreen.Page.PLUGINS); return 1; })));

        builder.then(LiteralArgumentBuilder.literal("channels")
            .executes(c -> { if (!hontun$open(ServerInfoScreen.Page.CHANNELS)) hontun$printChannels(); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("traffic")
            .executes(c -> { hontun$need(ServerInfoScreen.Page.TRAFFIC); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("activity")
            .executes(c -> { hontun$need(ServerInfoScreen.Page.ACTIVITY); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("players")
            .executes(c -> { PlayerRoster.INSTANCE.run(); hontun$open(ServerInfoScreen.Page.PLAYERS); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("software")
            .executes(c -> { if (!hontun$open(ServerInfoScreen.Page.SOFTWARE)) SoftwareProbe.INSTANCE.run(); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("anticheat")
            .executes(c -> { if (!hontun$open(ServerInfoScreen.Page.ANTICHEAT)) AnticheatProbe.run(); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("version")
            .executes(c -> { if (!hontun$open(ServerInfoScreen.Page.VERSION)) VersionProbe.run(); return 1; }));

        builder.then(LiteralArgumentBuilder.literal("seed")
            .executes(c -> { if (!hontun$open(ServerInfoScreen.Page.SEED)) SeedProbe.run(); return 1; })
            .then(LiteralArgumentBuilder.literal("on")
                .executes(c -> { SeedProbe.resume(); return 1; }))
            .then(LiteralArgumentBuilder.literal("off")
                .executes(c -> { SeedProbe.pause(); return 1; }))
            .then(LiteralArgumentBuilder.literal("pause")
                .executes(c -> { SeedProbe.pause(); return 1; }))
            .then(LiteralArgumentBuilder.literal("resume")
                .executes(c -> { SeedProbe.resume(); return 1; }))
            .then(LiteralArgumentBuilder.literal("toggle")
                .executes(c -> { SeedProbe.toggle(); return 1; })));
    }

    private void hontun$need(ServerInfoScreen.Page page) {
        if (!hontun$open(page)) ((Command) (Object) this).error("Join a server first.");
    }

    private void hontun$printChannels() {
        Command self = (Command) (Object) this;
        Set<String> all = ChannelFetcher.names();
        if (all.isEmpty()) {
            self.info("Plugin channels: none detected.");
            return;
        }
        self.info("Plugin channels (%d):", all.size());
        for (String ch : all) {
            self.info(" - %s", ch);
        }
    }
}

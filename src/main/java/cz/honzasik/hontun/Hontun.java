package cz.honzasik.hontun;

import cz.honzasik.hontun.bot.AuthAutomator;
import cz.honzasik.hontun.commands.BotSettingsCommand;
import cz.honzasik.hontun.commands.CenterCommand;
import cz.honzasik.hontun.commands.ChannelSenderCommand;
import cz.honzasik.hontun.commands.CmdProbe;
import cz.honzasik.hontun.commands.CopyCommand;
import cz.honzasik.hontun.commands.InspectCommand;
import cz.honzasik.hontun.commands.ForEach;
import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.commands.Reconnect;
import cz.honzasik.hontun.commands.SlotIdCommand;
import cz.honzasik.hontun.commands.SoftwareProbe;
import cz.honzasik.hontun.commands.ToggleTab;
import cz.honzasik.hontun.modules.AnticheatDetect;
import cz.honzasik.hontun.modules.CaptchaSolver;
import cz.honzasik.hontun.modules.AntiExploit;
import cz.honzasik.hontun.modules.BypassESP;
import cz.honzasik.hontun.modules.DeathFreecam;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.modules.ChannelSender;
import cz.honzasik.hontun.modules.FreeInteract;
import cz.honzasik.hontun.modules.GamemodeNotify;
import cz.honzasik.hontun.gui.api.render.RoundedRect;
import cz.honzasik.hontun.gui.tabs.HontunTab;
import cz.honzasik.hontun.gui.theme.HontunGuiTheme;
import cz.honzasik.hontun.serverlog.SnapshotCollector;
import cz.honzasik.hontun.gui.render.HontunRenderer;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class Hontun extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("Hontun");

    public static HontunGuiTheme THEME;
    public static Hontun ADDON;

    @Override
    public void onInitialize() {
        ADDON = this;
        addCommands();
        addModules();

        MeteorClient.EVENT_BUS.subscribe(new ChannelFetcher.Cleaner());
        MeteorClient.EVENT_BUS.subscribe(AnticheatDetect.COLLECTOR);
        PluginScanner.INSTANCE.onFinish(AnticheatDetect.COLLECTOR::onPluginScan);

        MeteorClient.EVENT_BUS.subscribe(PluginScanner.INSTANCE);
        MeteorClient.EVENT_BUS.subscribe(PlayerRoster.INSTANCE);
        MeteorClient.EVENT_BUS.subscribe(SoftwareProbe.INSTANCE);
        SnapshotCollector.init();
        AuthAutomator.install();

        THEME = new HontunGuiTheme();
        GuiThemes.add(THEME);
        selectThemeByDefault();
        HontunTab.register();
        RoundedRect.get().registerRenderer(HontunRenderer.get());
    }

    private static void selectThemeByDefault() {
        try {
            GuiTheme active = GuiThemes.get();
            if (active == null || "Meteor".equals(active.name)) {
                GuiThemes.select(THEME.name);
                GuiThemes.save();
                LOG.info("[Hontun] Hontun GUI theme selected automatically (was Meteor default).");
            }
        } catch (Throwable t) {
            LOG.warn("[Hontun] Could not select the Hontun GUI theme automatically: {}", t.toString());
        }
    }

    @Override
    public String getWebsite() {
        return "https://github.com/HonzasikCZ/Meteor-Addon-Hontun";
    }

    private void addCommands() {
        Commands.add(new ForEach());
        Commands.add(new Reconnect());
        Commands.add(new CmdProbe());
        Commands.add(new CenterCommand());
        Commands.add(new ToggleTab());
        Commands.add(new CopyCommand());
        Commands.add(new InspectCommand());
        Commands.add(new BotSettingsCommand());
        Commands.add(new SlotIdCommand());
        Commands.add(new ChannelSenderCommand());
    }

    private void addModules() {
        Modules modules = Modules.get();

        modules.add(new ChannelSender());
        modules.add(new ChannelFetcher());
        modules.add(new AnticheatDetect());
        modules.add(new AntiExploit());
        modules.add(new FreeInteract());
        modules.add(new GamemodeNotify());
        modules.add(new CaptchaSolver());
        modules.add(new BypassESP());
        modules.add(new DeathFreecam());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "cz.honzasik.hontun";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("HonzasikCZ", "Hontun");
    }
}

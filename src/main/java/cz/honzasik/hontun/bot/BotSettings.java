package cz.honzasik.hontun.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.bot.squad.Squad;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ProvidedStringSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.settings.StringSetting;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

public final class BotSettings {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final long MAX_FILE = 256L << 10;
    private static volatile BotSettings instance;

    public enum AccountMode {
        OFFLINE("Offline name"),
        CURRENT("Current account");

        private final String label;

        AccountMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum NameMode {
        RANDOM("Random"),
        CUSTOM("Custom");

        private final String label;

        NameMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum ProxyMode {
        NONE("None"),
        METEOR("Meteor active proxy"),
        NAMED("Meteor proxy"),
        CUSTOM("Custom"),
        FILE("Proxy list file");

        private final String label;

        ProxyMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum PackMode {
        BYPASS("Bypass"),
        DECLINE("Decline");

        private final String label;

        PackMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum PickMode {
        RANDOM("Random"),
        ORDER("In order");

        private final String label;

        PickMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum FollowMode {
        OFF("Off"),
        ME("Me"),
        PLAYER("Player");

        private final String label;

        FollowMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum PvpMode {
        LEGACY("1.8"),
        MODERN("1.9");

        private final String label;

        PvpMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public final Settings settings = new Settings();
    private final SettingGroup sgAccount = settings.createGroup("Account");
    private final SettingGroup sgConnection = settings.createGroup("Connection");
    private final SettingGroup sgServer = settings.createGroup("On the server");
    private final SettingGroup sgScans = settings.createGroup("Active scans");
    private final SettingGroup sgBots = settings.createGroup("Bots");

    private boolean loading;
    private volatile boolean scheduled;
    private final java.util.concurrent.atomic.AtomicInteger fileCursor = new java.util.concurrent.atomic.AtomicInteger();

    public final Setting<AccountMode> account = sgAccount.add(new EnumSetting.Builder<AccountMode>()
        .name("account")
        .description("Offline name for cracked servers, or the current Minecraft account for online-mode servers.")
        .defaultValue(AccountMode.OFFLINE)
        .onChanged(v -> changed())
        .build());

    public final Setting<NameMode> nameMode = sgAccount.add(new EnumSetting.Builder<NameMode>()
        .name("name")
        .description("A random name that looks like a real player, kept per server, or your own name.")
        .defaultValue(NameMode.RANDOM)
        .visible(() -> account.get() == AccountMode.OFFLINE)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> customName = sgAccount.add(new StringSetting.Builder()
        .name("custom-name")
        .description("Offline name, 3 to 16 letters, digits or underscores.")
        .defaultValue("")
        .filter((text, c) -> BotNames.isAllowedChar(c) && text.length() < 16)
        .visible(() -> account.get() == AccountMode.OFFLINE && nameMode.get() == NameMode.CUSTOM)
        .onChanged(v -> changed())
        .build());

    public final Setting<ProxyMode> proxyMode = sgConnection.add(new EnumSetting.Builder<ProxyMode>()
        .name("proxy")
        .description("Connect the bot directly, through Meteor's active proxy, through a proxy from Meteor's Proxies list, or through a custom proxy.")
        .defaultValue(ProxyMode.NONE)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> proxyName = sgConnection.add(new ProvidedStringSetting.Builder()
        .name("proxy-name")
        .description("Name of the proxy in Meteor's Proxies list.")
        .defaultValue("")
        .supplier(() -> BotProxy.meteorNames().toArray(new String[0]))
        .visible(() -> proxyMode.get() == ProxyMode.NAMED)
        .onChanged(v -> changed())
        .build());

    public final Setting<BotProxy.Type> customType = sgConnection.add(new EnumSetting.Builder<BotProxy.Type>()
        .name("custom-type")
        .description("Type of the custom proxy.")
        .defaultValue(BotProxy.Type.SOCKS5)
        .visible(() -> proxyMode.get() == ProxyMode.CUSTOM)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> customHost = sgConnection.add(new StringSetting.Builder()
        .name("custom-host")
        .description("Host of the custom proxy.")
        .defaultValue("")
        .visible(() -> proxyMode.get() == ProxyMode.CUSTOM)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> customPort = sgConnection.add(new IntSetting.Builder()
        .name("custom-port")
        .description("Port of the custom proxy.")
        .defaultValue(1080)
        .range(1, 65535)
        .visible(() -> proxyMode.get() == ProxyMode.CUSTOM)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> customUser = sgConnection.add(new StringSetting.Builder()
        .name("custom-username")
        .description("Username for the custom proxy, or empty.")
        .defaultValue("")
        .visible(() -> proxyMode.get() == ProxyMode.CUSTOM)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> customPassword = sgConnection.add(new StringSetting.Builder()
        .name("custom-password")
        .description("Password for the custom SOCKS5 proxy, or empty.")
        .defaultValue("")
        .visible(() -> proxyMode.get() == ProxyMode.CUSTOM && customType.get() == BotProxy.Type.SOCKS5)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> proxyFile = sgConnection.add(new StringSetting.Builder()
        .name("proxy-file")
        .description("Path to a text file of proxies, one per line (host:port, host:port:user:pass or socks5://user:pass@host:port).")
        .defaultValue("")
        .visible(() -> proxyMode.get() == ProxyMode.FILE)
        .onChanged(v -> changed())
        .build());

    public final Setting<BotProxy.Type> proxyFileType = sgConnection.add(new EnumSetting.Builder<BotProxy.Type>()
        .name("proxy-file-type")
        .description("Type for file lines that do not name a scheme.")
        .defaultValue(BotProxy.Type.SOCKS5)
        .visible(() -> proxyMode.get() == ProxyMode.FILE)
        .onChanged(v -> changed())
        .build());

    public final Setting<PickMode> proxyPick = sgConnection.add(new EnumSetting.Builder<PickMode>()
        .name("proxy-pick")
        .description("Pick a random proxy from the file for each join, or go through them in order.")
        .defaultValue(PickMode.RANDOM)
        .visible(() -> proxyMode.get() == ProxyMode.FILE)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> joinTimeout = sgConnection.add(new IntSetting.Builder()
        .name("join-timeout")
        .description("Seconds the server may take to let the bot into the world.")
        .defaultValue(20)
        .range(5, 120)
        .sliderRange(5, 60)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> followTransfers = sgConnection.add(new BoolSetting.Builder()
        .name("follow-transfers")
        .description("Follow transfer packets to another server.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> autoAuth = sgServer.add(new BoolSetting.Builder()
        .name("auto-auth")
        .description("Answer /register and /login prompts with a random password stored per server, and type captchas the bot can read.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<PackMode> resourcePack = sgServer.add(new EnumSetting.Builder<PackMode>()
        .name("resource-pack")
        .description("Bypass answers server resource packs as accepted, downloaded and loaded without downloading anything. Decline declines them.")
        .defaultValue(PackMode.BYPASS)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> maxTime = sgServer.add(new IntSetting.Builder()
        .name("max-time")
        .description("Seconds the bot stays after the last useful event.")
        .defaultValue(45)
        .range(10, 300)
        .sliderRange(10, 120)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> scanPlugins = sgScans.add(new BoolSetting.Builder()
        .name("plugins")
        .description("Scan plugins with tab-complete and /version.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> scanBypass = sgScans.add(new BoolSetting.Builder()
        .name("bypass")
        .description("Try to get around plugin hiders.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> scanRoster = sgScans.add(new BoolSetting.Builder()
        .name("roster")
        .description("Collect the player roster.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> scanQuery = sgScans.add(new BoolSetting.Builder()
        .name("query")
        .description("Ask the server over GameSpy4 Query.")
        .defaultValue(true)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> joinCount = sgBots.add(new IntSetting.Builder()
        .name("join-count")
        .description("How many bots join the server you are on.")
        .defaultValue(1)
        .range(1, 32)
        .sliderRange(1, 32)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> joinDelay = sgBots.add(new IntSetting.Builder()
        .name("join-delay")
        .description("Milliseconds before the next bot joins when several bots join. Many servers throttle joins 4 seconds or less apart.")
        .defaultValue(4200)
        .range(0, 30000)
        .sliderRange(0, 30000)
        .onChanged(v -> changed())
        .build());

    public final Setting<FollowMode> copyMove = sgBots.add(new EnumSetting.Builder<FollowMode>()
        .name("copy-move")
        .description("Bots follow you or a player in range and copy the movement.")
        .defaultValue(FollowMode.OFF)
        .onChanged(v -> changed())
        .build());

    public final Setting<String> copyPlayer = sgBots.add(new StringSetting.Builder()
        .name("copy-player")
        .description("Name of the player the bots follow.")
        .defaultValue("")
        .filter((text, c) -> Squad.playerNameChar(c) && text.length() < 16)
        .visible(() -> copyMove.get() == FollowMode.PLAYER)
        .onChanged(v -> changed())
        .build());

    public final Setting<Integer> space = sgBots.add(new IntSetting.Builder()
        .name("space")
        .description("Gap in blocks the bots keep from the player they follow.")
        .defaultValue(2)
        .range(1, 16)
        .sliderRange(1, 8)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> copyActions = sgBots.add(new BoolSetting.Builder()
        .name("copy-actions")
        .description("While copying movement, bots also hit what the player hits and mine what the player mines, if they have the tool.")
        .defaultValue(false)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> hostile = sgBots.add(new BoolSetting.Builder()
        .name("hostile")
        .description("Bots go after whoever the player hits and whatever hurts the player.")
        .defaultValue(false)
        .onChanged(v -> changed())
        .build());

    public final Setting<PvpMode> pvp = sgBots.add(new EnumSetting.Builder<PvpMode>()
        .name("pvp")
        .description("1.8 clicks fast and strafes, 1.9 waits for the cooldown and jumps for crits.")
        .defaultValue(PvpMode.MODERN)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> copyChat = sgBots.add(new BoolSetting.Builder()
        .name("copy-chat")
        .description("Bots send every chat message you send.")
        .defaultValue(false)
        .onChanged(v -> changed())
        .build());

    public final Setting<Boolean> copyCommands = sgBots.add(new BoolSetting.Builder()
        .name("copy-commands")
        .description("Bots run every command you run, except login commands.")
        .defaultValue(false)
        .onChanged(v -> changed())
        .build());

    private BotSettings() {
    }

    public static BotSettings get() {
        BotSettings s = instance;
        if (s == null) {
            synchronized (BotSettings.class) {
                s = instance;
                if (s == null) {
                    s = new BotSettings();
                    s.load();
                    instance = s;
                }
            }
        }
        return s;
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve("bot");
    }

    public static Path file() {
        return dir().resolve("settings.json");
    }

    public String offlineName(String address) {
        if (nameMode.get() == NameMode.CUSTOM) {
            String n = customName.get() == null ? "" : customName.get().strip();
            if (BotNames.valid(n)) return n;
        }
        return BotPasswords.get().nameFor(address);
    }

    public BotProxy proxy() {
        return switch (proxyMode.get()) {
            case NONE -> null;
            case METEOR -> BotProxy.meteorEnabled();
            case NAMED -> BotProxy.meteorNamed(proxyName.get());
            case CUSTOM -> customProxy();
            case FILE -> fileProxy();
        };
    }

    public BotProxy customProxy() {
        BotProxy.Type t = customType.get() == null ? BotProxy.Type.SOCKS5 : customType.get();
        BotProxy p = new BotProxy(t, customHost.get(), customPort.get(), customUser.get(),
            t == BotProxy.Type.SOCKS5 ? customPassword.get() : null, null);
        return p.valid() ? p : null;
    }

    public BotProxyFile.Loaded proxyFileLoaded() {
        return BotProxyFile.of(proxyFile.get(), proxyFileType.get());
    }

    public BotProxy fileProxy() {
        List<BotProxy> list = proxyFileLoaded().proxies();
        if (list.isEmpty()) return null;
        if (proxyPick.get() == PickMode.ORDER) return list.get(Math.floorMod(fileCursor.getAndIncrement(), list.size()));
        return list.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(list.size()));
    }

    public String proxyStatus() {
        return BotProxyFile.status(proxyFileLoaded());
    }

    public BotProxy peekProxy() {
        if (proxyMode.get() != ProxyMode.FILE) return proxy();
        List<BotProxy> list = proxyFileLoaded().proxies();
        if (list.isEmpty()) return null;
        return list.get(proxyPick.get() == PickMode.ORDER ? Math.floorMod(fileCursor.get(), list.size()) : 0);
    }

    public boolean proxyMissing() {
        return proxyMode.get() != ProxyMode.NONE && peekProxy() == null;
    }

    public BotClient.Builder options(String address) {
        BotProxy p = proxy();
        if (proxyMode.get() != ProxyMode.NONE && p == null) {
            throw new IllegalStateException(switch (proxyMode.get()) {
                case METEOR -> "No Meteor proxy is active";
                case CUSTOM -> "The custom proxy needs a host and a port";
                case FILE -> "No proxies loaded from the file (" + proxyStatus() + ")";
                default -> "The proxy \"" + proxyName.get() + "\" is not in Meteor's Proxies list";
            });
        }
        BotClient.Builder b = BotClient.Options.builder(address);
        if (account.get() == AccountMode.CURRENT) b.currentAccount();
        else b.offline(offlineName(address));
        return b.proxy(p)
            .acceptPacks(resourcePack.get() != PackMode.DECLINE)
            .followTransfers(followTransfers.get())
            .joinTimeout(joinTimeout.get() * 1000L);
    }

    public long maxTimeMs() {
        return maxTime.get() * 1000L;
    }

    public void save() {
        if (loading || scheduled) return;
        scheduled = true;
        try {
            BotThreads.io().execute(this::flush);
        } catch (RejectedExecutionException e) {
            scheduled = false;
        }
    }

    public synchronized void flush() {
        scheduled = false;
        JsonObject root = new JsonObject();
        root.addProperty("version", 2);
        JsonObject values = new JsonObject();
        for (SettingGroup group : settings) {
            for (Setting<?> s : group) {
                Object v = s.get();
                values.addProperty(s.name, v instanceof Enum<?> e ? e.name() : String.valueOf(v));
            }
        }
        root.add("settings", values);
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.warn("[Hontun] Could not save the bot settings: {}", e.toString());
        }
    }

    public static String delayText(int ms) {
        return BigDecimal.valueOf(ms, 3).stripTrailingZeros().toPlainString() + " s";
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String raw) {
        String r = raw.strip();
        for (E e : type.getEnumConstants()) {
            if (e.name().equalsIgnoreCase(r) || e.toString().equalsIgnoreCase(r)) return e;
        }
        return null;
    }

    private void changed() {
        save();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void load() {
        loading = true;
        try {
            Path f = file();
            if (!Files.isRegularFile(f) || Files.size(f) > MAX_FILE) return;
            JsonElement root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            if (!root.isJsonObject()) return;
            JsonObject values = root.getAsJsonObject().getAsJsonObject("settings");
            if (values == null) return;
            for (Map.Entry<String, JsonElement> e : values.entrySet()) {
                Setting<?> s = settings.get(e.getKey());
                if (s == null || !e.getValue().isJsonPrimitive()) continue;
                String raw = e.getValue().getAsString();
                if (s == resourcePack && raw.strip().equalsIgnoreCase("accept")) {
                    resourcePack.set(PackMode.BYPASS);
                } else if (s instanceof EnumSetting<?> es && es.get() instanceof Enum<?> current) {
                    Enum<?> v = enumValue((Class) current.getDeclaringClass(), raw);
                    if (v != null) ((Setting) es).set(v);
                } else {
                    s.parse(raw);
                }
            }
        } catch (Exception e) {
            LOG.warn("[Hontun] Could not read the bot settings: {}", e.toString());
        } finally {
            loading = false;
        }
    }
}

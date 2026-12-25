package cz.honzasik.hontun.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.honzasik.hontun.serverlog.LogModel;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

public final class BotPasswords {
    public static final int SQUAD_SLOTS = 32;
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final BotPasswords INSTANCE = new BotPasswords();
    private static final int SERVER_CAP = 2048;
    private static final int ACCOUNT_CAP = SQUAD_SLOTS * 2;
    private static final long MAX_FILE = 4L << 20;
    private static final int NAME_GEN = 2;
    private static final int NAME_TRIES = 128;
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String DIGITS = "23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Object lock = new Object();
    private final Object writeLock = new Object();
    private final Map<String, Server> servers = new LinkedHashMap<>();
    private boolean loaded;
    private boolean scheduled;

    private BotPasswords() {
    }

    public static BotPasswords get() {
        return INSTANCE;
    }

    public static Path file() {
        return BotSettings.dir().resolve("passwords.json");
    }

    public static String key(String address) {
        return LogModel.normalise(address);
    }

    public String nameFor(String address) {
        String k = key(address);
        synchronized (lock) {
            load();
            Server s = server(k);
            if (s.name == null || !BotNames.valid(s.name) || s.gen < NAME_GEN && !registered(s, s.name)) {
                String n = BotNames.random();
                for (int i = 1; i < NAME_TRIES && inSquad(s, n, -1); i++) n = BotNames.random();
                s.name = n;
                s.gen = NAME_GEN;
                save();
            }
            return s.name;
        }
    }

    public String squadName(String address, int slot) {
        if (slot < 0 || slot >= SQUAD_SLOTS) throw new IllegalArgumentException("Squad slot out of range: " + slot);
        String k = key(address);
        synchronized (lock) {
            load();
            Server s = server(k);
            if (s.squad == null) s.squad = new String[SQUAD_SLOTS];
            String n = s.squad[slot];
            if (n == null || !BotNames.valid(n) || squadClash(s, n, slot)) {
                n = freshSquadName(s, slot);
                s.squad[slot] = n;
                save();
            }
            return n;
        }
    }

    public Credentials credentials(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = server(k);
            Account a = s.accounts.get(u);
            long now = System.currentTimeMillis();
            if (a == null || a.password == null || a.password.isEmpty()) {
                a = new Account();
                a.name = username;
                a.password = generate(12);
                a.created = now;
                s.accounts.remove(u);
                s.accounts.put(u, a);
                trim(s, u);
            }
            a.used = now;
            s.used = now;
            save();
            return new Credentials(k, a.name, a.password, a.registered, a.created, a.used);
        }
    }

    public String password(String address, String username) {
        return credentials(address, username).password();
    }

    public String peek(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = servers.get(k);
            Account a = s == null ? null : s.accounts.get(u);
            return a == null ? null : a.password;
        }
    }

    public boolean known(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = servers.get(k);
            return s != null && s.accounts.containsKey(u);
        }
    }

    public boolean registered(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = servers.get(k);
            Account a = s == null ? null : s.accounts.get(u);
            return a != null && a.registered;
        }
    }

    public void markRegistered(String address, String username, boolean registered) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = server(k);
            Account a = s.accounts.get(u);
            if (a == null) return;
            if (a.registered == registered) return;
            a.registered = registered;
            save();
        }
    }

    public String rotate(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = server(k);
            Account a = s.accounts.computeIfAbsent(u, x -> new Account());
            a.name = username;
            a.password = generate(12);
            a.registered = false;
            a.created = System.currentTimeMillis();
            a.used = a.created;
            save();
            return a.password;
        }
    }

    public void forget(String address, String username) {
        String k = key(address);
        String u = account(username);
        synchronized (lock) {
            load();
            Server s = servers.get(k);
            if (s != null && s.accounts.remove(u) != null) save();
        }
    }

    public void forgetServer(String address) {
        String k = key(address);
        synchronized (lock) {
            load();
            if (servers.remove(k) != null) save();
        }
    }

    public void flush() {
        synchronized (writeLock) {
            String json;
            synchronized (lock) {
                if (!loaded) return;
                json = GSON.toJson(serialize());
                scheduled = false;
            }
            write(json);
        }
    }

    static String generate(int length) {
        String all = LOWER + UPPER + DIGITS;
        char[] out = new char[Math.max(8, length)];
        out[0] = UPPER.charAt(RANDOM.nextInt(UPPER.length()));
        out[1] = LOWER.charAt(RANDOM.nextInt(LOWER.length()));
        out[2] = DIGITS.charAt(RANDOM.nextInt(DIGITS.length()));
        for (int i = 3; i < out.length; i++) out[i] = all.charAt(RANDOM.nextInt(all.length()));
        for (int i = out.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char t = out[i];
            out[i] = out[j];
            out[j] = t;
        }
        return new String(out);
    }

    private static String account(String username) {
        return username == null ? "" : username.toLowerCase(Locale.ROOT);
    }

    private static boolean registered(Server s, String username) {
        Account a = s.accounts.get(account(username));
        return a != null && a.registered;
    }

    private static void trim(Server s, String keep) {
        Iterator<String> it = s.accounts.keySet().iterator();
        while (s.accounts.size() > ACCOUNT_CAP && it.hasNext()) {
            String u = it.next();
            if (!u.equals(keep) && !assigned(s, u)) it.remove();
        }
    }

    private static boolean assigned(Server s, String username) {
        return s.name != null && s.name.equalsIgnoreCase(username) || inSquad(s, username, -1);
    }

    private static boolean inSquad(Server s, String name, int skip) {
        if (s.squad == null) return false;
        for (int i = 0; i < s.squad.length; i++) {
            String n = s.squad[i];
            if (i != skip && n != null && n.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private static boolean squadClash(Server s, String name, int slot) {
        return s.name != null && s.name.equalsIgnoreCase(name) || inSquad(s, name, slot);
    }

    private static String freshSquadName(Server s, int slot) {
        for (int i = 0; i < NAME_TRIES; i++) {
            String n = BotNames.random();
            if (BotNames.valid(n) && !squadClash(s, n, slot)) return n;
        }
        for (int i = 0; ; i++) {
            String n = "Squad" + slot + "_" + i;
            if (!squadClash(s, n, slot)) return n;
        }
    }

    private Server server(String key) {
        Server s = servers.get(key);
        if (s == null) {
            s = new Server();
            servers.put(key, s);
            while (servers.size() > SERVER_CAP) {
                String oldest = null;
                long at = Long.MAX_VALUE;
                for (Map.Entry<String, Server> e : servers.entrySet()) {
                    if (e.getValue() != s && e.getValue().used < at) {
                        at = e.getValue().used;
                        oldest = e.getKey();
                    }
                }
                if (oldest == null) break;
                servers.remove(oldest);
            }
        }
        return s;
    }

    private void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        try {
            if (!Files.isRegularFile(f)) return;
            if (Files.size(f) > MAX_FILE) {
                LOG.warn("[Hontun] Bot password store is too large, starting a new one");
                Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            JsonElement root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            if (!root.isJsonObject()) return;
            JsonObject all = root.getAsJsonObject().getAsJsonObject("servers");
            if (all == null) return;
            for (Map.Entry<String, JsonElement> e : all.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                Server s = new Server();
                s.name = str(o, "name");
                s.gen = (int) num(o, "gen");
                s.used = num(o, "used");
                JsonObject accounts = o.getAsJsonObject("accounts");
                if (accounts != null) {
                    for (Map.Entry<String, JsonElement> ae : accounts.entrySet()) {
                        if (!ae.getValue().isJsonObject()) continue;
                        JsonObject ao = ae.getValue().getAsJsonObject();
                        Account a = new Account();
                        a.name = str(ao, "name");
                        a.password = str(ao, "password");
                        a.registered = ao.has("registered") && ao.get("registered").getAsBoolean();
                        a.created = num(ao, "created");
                        a.used = num(ao, "used");
                        if (a.password != null && !a.password.isEmpty()) s.accounts.put(ae.getKey().toLowerCase(Locale.ROOT), a);
                        if (s.accounts.size() >= ACCOUNT_CAP) break;
                    }
                }
                JsonElement squad = o.get("squad");
                if (squad != null && squad.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> se : squad.getAsJsonObject().entrySet()) {
                        int slot = slot(se.getKey());
                        JsonElement v = se.getValue();
                        if (slot < 0 || v == null || !v.isJsonPrimitive()) continue;
                        String n = v.getAsString();
                        if (!BotNames.valid(n) || squadClash(s, n, slot)) continue;
                        if (s.squad == null) s.squad = new String[SQUAD_SLOTS];
                        s.squad[slot] = n;
                    }
                }
                servers.put(e.getKey(), s);
                if (servers.size() >= SERVER_CAP) break;
            }
        } catch (Exception e) {
            LOG.warn("[Hontun] Could not read the bot password store: {}", e.getClass().getSimpleName());
            try {
                Files.move(f, f.resolveSibling(f.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
        }
    }

    private JsonObject serialize() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject all = new JsonObject();
        for (Map.Entry<String, Server> e : servers.entrySet()) {
            Server s = e.getValue();
            JsonObject o = new JsonObject();
            if (s.name != null) {
                o.addProperty("name", s.name);
                o.addProperty("gen", s.gen);
            }
            o.addProperty("used", s.used);
            JsonObject accounts = new JsonObject();
            for (Map.Entry<String, Account> ae : s.accounts.entrySet()) {
                Account a = ae.getValue();
                JsonObject ao = new JsonObject();
                if (a.name != null) ao.addProperty("name", a.name);
                ao.addProperty("password", a.password);
                ao.addProperty("registered", a.registered);
                ao.addProperty("created", a.created);
                ao.addProperty("used", a.used);
                accounts.add(ae.getKey(), ao);
            }
            o.add("accounts", accounts);
            if (s.squad != null) {
                JsonObject squad = new JsonObject();
                for (int i = 0; i < s.squad.length; i++) {
                    if (s.squad[i] != null) squad.addProperty(String.valueOf(i), s.squad[i]);
                }
                if (squad.size() > 0) o.add("squad", squad);
            }
            all.add(e.getKey(), o);
        }
        root.add("servers", all);
        return root;
    }

    private void save() {
        if (scheduled) return;
        scheduled = true;
        try {
            BotThreads.io().execute(this::flush);
        } catch (RejectedExecutionException e) {
            scheduled = false;
        }
    }

    private static void write(String json) {
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(tmp, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException | IOException ignored) {
            }
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.warn("[Hontun] Could not save the bot password store: {}", e.getClass().getSimpleName());
        }
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static int slot(String key) {
        try {
            int i = Integer.parseInt(key);
            return i >= 0 && i < SQUAD_SLOTS ? i : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static long num(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? 0L : e.getAsLong();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    public record Credentials(String server, String username, String password, boolean registered, long created, long used) {
        @Override
        public String toString() {
            return "Credentials[" + server + ", " + username + ", registered=" + registered + "]";
        }
    }

    private static final class Server {
        String name;
        int gen;
        long used;
        String[] squad;
        final Map<String, Account> accounts = new LinkedHashMap<>();
    }

    private static final class Account {
        String name;
        String password;
        boolean registered;
        long created;
        long used;
    }
}

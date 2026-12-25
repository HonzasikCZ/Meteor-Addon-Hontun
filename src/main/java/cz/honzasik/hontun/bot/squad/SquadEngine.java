package cz.honzasik.hontun.bot.squad;

import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.bot.AuthAutomator;
import cz.honzasik.hontun.bot.BotClient;
import cz.honzasik.hontun.bot.BotDisconnect;
import cz.honzasik.hontun.bot.BotPasswords;
import cz.honzasik.hontun.bot.BotPhase;
import cz.honzasik.hontun.bot.BotSettings;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.WorldInfo;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class SquadEngine {
    static final SquadEngine INSTANCE = new SquadEngine();
    static final int CAP = BotPasswords.SQUAD_SLOTS;

    private static final Logger LOG = LogUtils.getLogger();
    private static final long RETRY_NS = TimeUnit.SECONDS.toNanos(6L);
    private static final int EVENT_CAP = 256;

    private record Pending(int slot, int tries, long notBefore) {
    }

    private record Event(int kind, int a, int b, int c, BlockPos pos, String text) {
    }

    final List<SquadBot> members = new ArrayList<>();
    final Frame frame = new Frame();
    private final List<BotClient> ticking = new ArrayList<>();
    private final ArrayDeque<Pending> queue = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();
    private final AtomicInteger eventCount = new AtomicInteger();
    private final Map<String, SquadBot> byName = new HashMap<>();
    private volatile boolean live;
    private boolean subscribed;
    private long lastJoinAt = System.nanoTime() - TimeUnit.MINUTES.toNanos(1L);
    private int version;
    private String address;
    private String target;
    private int hostileId = -1;
    private Entity lastLeader;
    private double hx, hz, ply, pdy;
    private float heading;
    private ResourceKey<Level> dimKey;
    private String lostName;
    private String lostLabel;
    private long warnedAt;
    private boolean onlineWarned;

    private SquadEngine() {
    }

    String blocked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) return "Join a server first";
        ServerData data = mc.getCurrentServer();
        if (mc.getSingleplayerServer() != null || data == null || data.ip == null || data.ip.isBlank()) return "Bots can only join multiplayer servers";
        if (data.isRealm()) return "Bots cannot join Realms";
        return null;
    }

    String join(int count) {
        String no = blocked();
        if (no != null) return no;
        onlineWarned = false;
        String addr = Minecraft.getInstance().getCurrentServer().ip.strip();
        if (address != null && (!members.isEmpty() || !queue.isEmpty()) && !address.equalsIgnoreCase(addr)) {
            return "Your bots are still on another server";
        }
        int free = free();
        if (free <= 0) return "The squad is full (" + CAP + " bots)";
        address = addr;
        boolean[] used = new boolean[CAP];
        for (SquadBot sb : members) used[sb.slot] = true;
        for (Pending p : queue) used[p.slot()] = true;
        int n = Math.min(Math.max(1, count), free), queued = n;
        for (int s = 0; s < CAP && n > 0; s++) {
            if (used[s]) continue;
            queue.add(new Pending(s, 0, 0L));
            n--;
        }
        version++;
        start();
        int ms = BotSettings.get().joinDelay.get();
        log(Squad.Mark.WAIT, 0, queued == 1 ? "1 bot is joining" : queued + " bots are joining" + (ms == 0 ? " at once" : ", one every " + BotSettings.delayText(ms)));
        return null;
    }

    int free() {
        return Math.max(0, CAP - members.size() - queue.size());
    }

    boolean isBot(String name) {
        if (name == null || name.isEmpty()) return false;
        for (SquadBot sb : members) if (!sb.leaving && name.equalsIgnoreCase(sb.name)) return true;
        return false;
    }

    int pending() {
        return queue.size();
    }

    int version() {
        return version;
    }

    SquadBot find(int id) {
        for (SquadBot sb : members) if (sb.id == id && !sb.leaving) return sb;
        return null;
    }

    boolean leave(int id) {
        SquadBot sb = find(id);
        if (sb != null) {
            sb.leaving = true;
            sb.bot.stop("Left");
            version++;
            log(Squad.Mark.LEFT, id, "Left");
            return true;
        }
        for (Iterator<Pending> it = queue.iterator(); it.hasNext(); ) {
            if (it.next().slot() + 1 == id) {
                it.remove();
                version++;
                log(Squad.Mark.LEFT, id, "Will not join");
                return true;
            }
        }
        return false;
    }

    int leaveAll() {
        int n = queue.size();
        queue.clear();
        for (SquadBot sb : members) {
            if (sb.leaving) continue;
            sb.leaving = true;
            sb.bot.stop("Left");
            n++;
        }
        version++;
        if (n > 0) log(Squad.Mark.LEFT, 0, n == 1 ? "1 bot is leaving" : n + " bots are leaving");
        return n;
    }

    List<Integer> queuedIds() {
        List<Integer> out = new ArrayList<>(queue.size());
        for (Pending p : queue) out.add(p.slot() + 1);
        return out;
    }

    boolean afk(int id, boolean on) {
        SquadBot sb = find(id);
        if (sb == null) return false;
        if (sb.afk != on) {
            sb.afk = on;
            version++;
            log(Squad.Mark.NOTE, id, on ? "AFK" : "Back with the others");
        }
        return true;
    }

    Squad.Sent send(Collection<Integer> ids, String text) {
        String s = text == null ? "" : text.strip();
        if (s.isEmpty()) return new Squad.Sent(0, 0, "Type a message first");
        boolean command = s.startsWith("/");
        if (command && s.substring(1).isBlank()) return new Squad.Sent(0, 0, "Type a command after the slash");
        List<SquadBot> to = new ArrayList<>();
        for (SquadBot sb : members) if (!sb.leaving && (ids == null || ids.contains(sb.id))) to.add(sb);
        if (to.isEmpty()) {
            String err = ids == null ? "You have no bots on this server"
                : ids.size() == 1 ? "Bot " + ids.iterator().next() + " is not on the server" : "None of the chosen bots is on the server";
            return new Squad.Sent(0, 0, err);
        }
        long now = System.currentTimeMillis();
        int sent = 0, only = -1;
        String why = null;
        boolean mixed = false;
        for (SquadBot sb : to) {
            String no = busy(sb, now);
            if (no == null && !(command ? sb.bot.command(s) : sb.bot.chat(s))) no = "too many messages are waiting";
            if (no != null) {
                log(Squad.Mark.WARN, sb.id, "Did not send, " + no);
                if (why == null) why = no;
                else if (!why.equals(no)) mixed = true;
                continue;
            }
            sent++;
            only = sb.id;
        }
        int skipped = to.size() - sent;
        if (sent == 0) {
            String err = to.size() == 1 ? "Bot " + to.get(0).id + " could not send it, " + why
                : mixed ? "No bot could send it, the console shows why" : "No bot could send it, " + why.replace("it is ", "they are ");
            return new Squad.Sent(0, skipped, err);
        }
        String shown = command && AuthAutomator.authCommand(s) ? "/" + root(s.substring(1)) + " …" : s;
        if (sent == 1) log(Squad.Mark.CHAT, only, command ? "Ran " + shown : "Said: " + shown);
        else log(Squad.Mark.CHAT, 0, sent + " bots " + (command ? "ran " + shown : "said: " + shown));
        return new Squad.Sent(sent, skipped, null);
    }

    private static String busy(SquadBot sb, long now) {
        BotClient b = sb.bot;
        if (!sb.announced || b.phase() != BotPhase.PLAY || !b.playerLoaded()) return "it is still joining";
        if (sb.verifier.isActive()) return "it is in the antibot check";
        if (now < sb.authUntil) return "it is logging in";
        return null;
    }

    private void copy(boolean command, String text, BotSettings s) {
        if (text == null || text.isBlank() || !(command ? s.copyCommands.get() : s.copyChat.get())) return;
        if (command && AuthAutomator.authCommand(text)) {
            log(Squad.Mark.NOTE, 0, "Did not copy /" + root(text) + ", bots log in with their own passwords");
            return;
        }
        long now = System.currentTimeMillis();
        int n = 0;
        for (SquadBot sb : members) {
            if (sb.leaving || sb.afk || busy(sb, now) != null) continue;
            if (command ? sb.bot.command("/" + text) : sb.bot.chat(text)) n++;
        }
        if (n == 0) return;
        String who = n == 1 ? "1 bot" : n + " bots";
        log(Squad.Mark.CHAT, 0, command ? "Copied /" + text + " to " + who : "Copied to " + who + ": " + text);
    }

    private static String root(String command) {
        String c = command.strip();
        int sp = c.indexOf(' ');
        return sp < 0 ? c : c.substring(0, sp);
    }

    void log(Squad.Mark mark, int bot, String text) {
        SquadLog.INSTANCE.add(mark, bot, text);
    }

    String target() {
        return target;
    }

    String target(String name) {
        if (name == null || name.isBlank()) {
            if (target != null) {
                version++;
                log(Squad.Mark.NOTE, 0, "Target cleared");
            }
            target = null;
            return null;
        }
        String n = name.strip();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && n.equalsIgnoreCase(mc.player.getGameProfile().name())) return "You cannot make the bots go after you";
        if (bot(n)) return n + " is one of your bots";
        if (!Squad.playerName(n)) return n + " is not a valid player name";
        if (n.equals(target)) return null;
        target = n;
        version++;
        log(Squad.Mark.NOTE, 0, "Going after " + n);
        return null;
    }

    boolean bot(String name) {
        for (SquadBot sb : members) if (sb.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    List<String> players() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return List.of();
        List<String> out = new ArrayList<>();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player) continue;
            String n = p.getGameProfile().name();
            if (!bot(n)) out.add(n);
        }
        return out;
    }

    List<Squad.View> views() {
        List<Squad.View> out = new ArrayList<>(members.size());
        long now = System.currentTimeMillis();
        for (SquadBot sb : members) {
            boolean ready = sb.announced && !sb.leaving && sb.bot.phase() == BotPhase.PLAY;
            out.add(new Squad.View(sb.id, sb.name, sb.bot.address(), sb.status, ready, sb.afk, !sb.leaving && busy(sb, now) == null));
        }
        return out;
    }

    Squad.Card card(int id) {
        SquadBot sb = find(id);
        return sb == null ? null : card(sb);
    }

    List<Squad.Card> cards() {
        List<Squad.Card> out = new ArrayList<>(members.size());
        for (SquadBot sb : members) if (!sb.leaving) out.add(card(sb));
        return out;
    }

    private Squad.Card card(SquadBot sb) {
        List<ItemStack> bar = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) bar.add(sb.slotItem(i));
        boolean ready = sb.announced && sb.bot.phase() == BotPhase.PLAY;
        return new Squad.Card(sb.id, sb.name, sb.status, ready, sb.dead, sb.dead ? 0.0f : sb.health, sb.maxHealth, sb.food, world(sb.dimension), away(sb), bar, sb.held);
    }

    private double away(SquadBot sb) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return -1.0;
        if (sb.entity != null) return Math.sqrt(sb.entity.distanceToSqr(me));
        if (!sb.pilot.ready || !frame.sameWorld(sb)) return -1.0;
        Body b = sb.pilot.body;
        return Math.sqrt(me.distanceToSqr(b.x, b.y, b.z));
    }

    private static String world(String dimension) {
        if (dimension == null) return "";
        return switch (dimension) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "The End";
            default -> {
                String s = dimension.substring(dimension.indexOf(':') + 1);
                yield s.length() > 40 ? s.substring(0, 40) : s;
            }
        };
    }

    int aimedId() {
        if (members.isEmpty()) return 0;
        SquadBot sb = aimed();
        return sb == null ? 0 : sb.id;
    }

    int nearest(int afk) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return -1;
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (SquadBot sb : members) {
            if (sb.leaving || afk == 0 && sb.afk || afk == 1 && !sb.afk) continue;
            double d;
            if (sb.entity != null) {
                d = sb.entity.distanceToSqr(me);
            } else if (sb.pilot.ready && frame.sameWorld(sb)) {
                Body b = sb.pilot.body;
                d = me.distanceToSqr(b.x, b.y, b.z);
            } else {
                continue;
            }
            if (d < bd) {
                bd = d;
                best = sb.id;
            }
        }
        return best;
    }

    SquadBot aimed() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return null;
        Vec3 from = me.getEyePosition(1.0f);
        Vec3 to = from.add(me.getViewVector(1.0f).scale(64.0));
        SquadBot best = null;
        double bd = Double.MAX_VALUE;
        for (SquadBot sb : members) {
            AbstractClientPlayer e = sb.entity;
            if (e == null || sb.leaving) continue;
            Optional<Vec3> hit = e.getBoundingBox().inflate(0.15).clip(from, to);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(from);
            if (d < bd) {
                bd = d;
                best = sb;
            }
        }
        return best;
    }

    private void start() {
        if (!subscribed) {
            MeteorClient.EVENT_BUS.subscribe(this);
            subscribed = true;
        }
        live = true;
    }

    private void stop() {
        SquadLog.INSTANCE.tick(members, System.currentTimeMillis(), true);
        if (live) log(Squad.Mark.NOTE, 0, "No bots left on the server");
        live = false;
        events.clear();
        eventCount.set(0);
        if (subscribed) {
            MeteorClient.EVENT_BUS.unsubscribe(this);
            subscribed = false;
        }
        Frame f = frame;
        f.hit = null;
        f.mine = null;
        f.fight = null;
        f.leader = null;
        f.level = null;
        f.me = null;
        f.paths.forget();
        hostileId = -1;
        lastLeader = null;
        dimKey = null;
        byName.clear();
        address = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        try {
            tick();
        } catch (Throwable t) {
            warn("Squad tick failed", t);
        }
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (!live) return;
        Packet<?> p = event.packet;
        if (p instanceof ServerboundAttackPacket a) {
            push(new Event(0, a.entityId(), 0, 0, null, null));
        } else if (p instanceof ServerboundPlayerActionPacket a) {
            int k = switch (a.getAction()) {
                case START_DESTROY_BLOCK -> 0;
                case ABORT_DESTROY_BLOCK -> 1;
                case STOP_DESTROY_BLOCK -> 2;
                default -> -1;
            };
            if (k >= 0) push(new Event(1, k, 0, 0, a.getPos().immutable(), null));
        } else if (p instanceof ServerboundChatPacket c) {
            push(new Event(4, 0, 0, 0, null, c.message()));
        } else if (p instanceof ServerboundChatCommandPacket c) {
            push(new Event(5, 0, 0, 0, null, c.command()));
        } else if (p instanceof ServerboundChatCommandSignedPacket c) {
            push(new Event(5, 0, 0, 0, null, c.command()));
        }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!live) return;
        Packet<?> p = event.packet;
        if (p instanceof ClientboundDamageEventPacket d) {
            push(new Event(2, d.entityId(), d.sourceCauseId(), d.sourceDirectId(), null, null));
        } else if (p instanceof ClientboundBlockDestructionPacket d) {
            push(new Event(3, d.getId(), d.getProgress(), 0, d.getPos(), null));
        } else {
            SquadLog.INSTANCE.mine(p);
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        queue.clear();
        for (SquadBot sb : members) {
            if (sb.leaving) continue;
            sb.leaving = true;
            sb.bot.stop("Left");
        }
        version++;
    }

    private void push(Event e) {
        if (eventCount.incrementAndGet() > EVENT_CAP) {
            eventCount.decrementAndGet();
            return;
        }
        events.add(e);
    }

    private void tick() {
        Minecraft mc = Minecraft.getInstance();
        Frame f = frame;
        f.tick++;
        f.level = mc.level;
        f.me = mc.player;
        joins();
        SquadLog.INSTANCE.tick(members, System.currentTimeMillis(), false);
        if (members.isEmpty()) {
            if (queue.isEmpty()) stop();
            return;
        }
        BotSettings s = BotSettings.get();
        f.legacy = s.pvp.get() == BotSettings.PvpMode.LEGACY;
        f.plans = 2;
        f.paths.fresh();
        world(f);
        leader(f, s);
        drain(f, s);
        targets(f);
        int n = 0;
        for (SquadBot sb : members) if (!sb.afk && !sb.leaving) n++;
        f.bots = n;
        f.layout(n, s.space.get());
        long now = System.currentTimeMillis();
        int index = 0;
        ticking.clear();
        try {
            for (int i = 0; i < members.size(); i++) {
                SquadBot sb = members.get(i);
                if (sb.bot.closed()) {
                    SquadLog.INSTANCE.tick(members, now, true);
                    members.remove(i--);
                    gone(sb);
                    version++;
                    continue;
                }
                int slot = !sb.afk && !sb.leaving ? index++ : -1;
                if (!sb.leaving) {
                    try {
                        sb.pilot.tick(f, slot);
                    } catch (Throwable t) {
                        warn("Bot " + sb.id + " could not move", t);
                    }
                }
                ticking.add(sb.bot);
                status(sb, f, now);
            }
        } finally {
            BotClient.tickAll(ticking);
            ticking.clear();
        }
        if (members.isEmpty() && queue.isEmpty()) stop();
    }

    private void joins() {
        Pending p = queue.peek();
        if (p == null) return;
        long now = System.nanoTime();
        long gap = TimeUnit.MILLISECONDS.toNanos(Math.max(0, BotSettings.get().joinDelay.get()));
        if (now - lastJoinAt < gap || now - p.notBefore() < 0L) return;
        queue.poll();
        lastJoinAt = now;
        launch(p);
    }

    private void launch(Pending p) {
        String addr = address;
        if (addr == null) return;
        BotClient bot;
        try {
            String name = BotPasswords.get().squadName(addr, p.slot());
            bot = new BotClient(BotSettings.get().options(addr).offline(name).manualTicks(true).lean(true).viewDistance(2).brand("quilt").bindSharedRegistries(false).build());
        } catch (Throwable t) {
            queue.clear();
            String why = t.getMessage() == null ? t.toString() : t.getMessage();
            say(Component.empty().append(HontunChat.light("Bots could not join: ")).append(HontunChat.value(why)));
            log(Squad.Mark.FAIL, 0, "Bots could not join: " + why);
            version++;
            return;
        }
        SquadBot sb = new SquadBot(p.slot() + 1, p.slot(), p.tries(), addr, bot);
        bot.observe(sb);
        bot.movement(sb);
        sb.verifier.attach(bot);
        AuthAutomator.attach(sb);
        bot.leanGate(sb::leanReady);
        int at = 0;
        while (at < members.size() && members.get(at).id < sb.id) at++;
        members.add(at, sb);
        byName.put(sb.name, sb);
        version++;
        bot.start();
    }

    private void world(Frame f) {
        for (SquadBot sb : members) sb.entity = null;
        ClientLevel level = f.level;
        if (level == null) {
            f.dim = null;
            dimKey = null;
            return;
        }
        ResourceKey<Level> key = level.dimension();
        if (key != dimKey) {
            dimKey = key;
            f.dim = key.identifier().toString();
        }
        f.seedKnown = WorldInfo.captured;
        f.seed = WorldInfo.hashedSeed;
        for (AbstractClientPlayer p : level.players()) {
            SquadBot sb = byName.get(p.getGameProfile().name());
            if (sb != null) sb.entity = p;
        }
    }

    private void leader(Frame f, BotSettings s) {
        BotSettings.FollowMode mode = s.copyMove.get();
        f.following = mode != BotSettings.FollowMode.OFF;
        f.copy = f.following && s.copyActions.get();
        f.leaderName = mode == BotSettings.FollowMode.PLAYER ? s.copyPlayer.get() : null;
        Entity leader = null;
        if (mode == BotSettings.FollowMode.ME) leader = f.me;
        else if (mode == BotSettings.FollowMode.PLAYER) leader = player(f, s.copyPlayer.get(), true);
        f.leader = leader;
        if (leader == null) {
            lastLeader = null;
            return;
        }
        double x = leader.getX(), y = leader.getY(), z = leader.getZ();
        if (leader != lastLeader) {
            lastLeader = leader;
            heading = leader.getYRot();
            hx = x;
            hz = z;
            ply = y;
            pdy = 0.0;
        }
        double ax = x - hx, az = z - hz, a2 = ax * ax + az * az;
        if (a2 > 64.0) {
            heading = leader.getYRot();
            hx = x;
            hz = z;
        } else if (leader == f.me && !driven(f.me)) {
            hx = x;
            hz = z;
        } else if (a2 > 0.5625) {
            double a = Math.sqrt(a2);
            heading = Mth.wrapDegrees(heading + Mth.wrapDegrees(Aim.yaw(ax, az) - heading) * 0.35f);
            hx = x - ax / a * 0.75;
            hz = z - az / a * 0.75;
        }
        double dy = y - ply;
        f.leaderJump = dy > 0.12 && pdy <= 0.02;
        pdy = dy;
        ply = y;
        f.lx = x;
        f.ly = y;
        f.lz = z;
        f.leaderEye = leader.getEyeY();
        f.heading = heading;
        f.leaderSprint = leader.isSprinting();
        f.leaderSneak = leader.isShiftKeyDown();
    }

    private static boolean driven(LocalPlayer p) {
        if (p.isPassenger() || p.isFallFlying()) return true;
        Vec2 v = p.input.getMoveVector();
        return v.x != 0.0f || v.y != 0.0f;
    }

    private Entity player(Frame f, String name, boolean allowMe) {
        if (name == null || name.isBlank() || f.level == null) return null;
        for (AbstractClientPlayer p : f.level.players()) {
            String n = p.getGameProfile().name();
            if (!n.equalsIgnoreCase(name)) continue;
            if (byName.containsKey(n) || p == f.me && !allowMe) return null;
            return p;
        }
        return null;
    }

    private void drain(Frame f, BotSettings s) {
        boolean hostile = s.hostile.get();
        if (!hostile) hostileId = -1;
        ClientLevel level = f.level;
        int meId = f.me == null ? Integer.MIN_VALUE : f.me.getId();
        int leaderId = f.leader == null ? Integer.MIN_VALUE : f.leader.getId();
        boolean meLeads = f.leader != null && f.leader == f.me;
        Event e;
        while ((e = events.poll()) != null) {
            eventCount.decrementAndGet();
            if (level == null && e.kind() < 4) continue;
            switch (e.kind()) {
                case 0 -> struck(f, level.getEntity(e.a()), f.copy && meLeads, hostile);
                case 1 -> {
                    if (f.copy && meLeads) dig(f, e.a() == 0, e.pos(), Tools.kind(f.me.getMainHandItem()));
                }
                case 2 -> {
                    int cause = e.b() >= 0 ? e.b() : e.c();
                    int victim = e.a();
                    if (cause < 0) break;
                    if (hostile && (victim == meId || victim == leaderId) && cause != meId && cause != leaderId) {
                        Entity c = level.getEntity(cause);
                        if (enemy(f, c) && c instanceof LivingEntity) hostileId = cause;
                    }
                    if (!meLeads && f.leader != null && cause == leaderId && victim != meId) struck(f, level.getEntity(victim), f.copy, hostile);
                }
                case 3 -> {
                    if (f.copy && !meLeads && f.leader instanceof Player lp && e.a() == leaderId) {
                        int stage = e.b();
                        dig(f, stage >= 0 && stage < 10, e.pos(), Tools.kind(lp.getMainHandItem()));
                    }
                }
                case 4 -> copy(false, e.text(), s);
                case 5 -> copy(true, e.text(), s);
                default -> {
                }
            }
        }
    }

    private void struck(Frame f, Entity e, boolean copy, boolean hostile) {
        if (!enemy(f, e) || e == f.leader) return;
        if (hostile && e instanceof LivingEntity) hostileId = e.getId();
        if (copy) {
            f.hit = e;
            f.hitSerial++;
            f.hitTick = f.tick;
        }
    }

    private void dig(Frame f, boolean start, BlockPos pos, Tools.Kind kind) {
        if (start) {
            if (!pos.equals(f.mine)) {
                f.mine = pos.immutable();
                f.mineKind = kind;
            }
        } else if (pos.equals(f.mine)) {
            f.mine = null;
        }
    }

    private boolean enemy(Frame f, Entity e) {
        if (e == null || e.isRemoved() || !e.isAlive() || e == f.me || !e.isAttackable()) return false;
        return !(e instanceof Player p && byName.containsKey(p.getGameProfile().name()));
    }

    private void targets(Frame f) {
        Entity fight = null;
        String t = target;
        if (t != null) {
            fight = player(f, t, false);
            if (fight != null && !enemy(f, fight)) fight = null;
        }
        if (fight == null && hostileId >= 0) {
            Entity e = f.level == null ? null : f.level.getEntity(hostileId);
            Entity anchor = f.leader != null ? f.leader : f.me;
            if (enemy(f, e) && e != f.leader && e instanceof LivingEntity le && !le.isDeadOrDying() && (anchor == null || e.distanceToSqr(anchor) < 1024.0)) {
                fight = e;
            } else {
                hostileId = -1;
            }
        }
        f.fight = fight;
        Entity hit = f.hit;
        if (hit != null && (hit.isRemoved() || !hit.isAlive() || f.tick - f.hitTick > 60)) f.hit = null;
        if (!f.copy) {
            f.hit = null;
            f.mine = null;
        } else if (f.mine != null && (f.level == null || f.level.getBlockState(f.mine).isAir())) {
            f.mine = null;
        }
    }

    private void status(SquadBot sb, Frame f, long now) {
        BotClient b = sb.bot;
        BotPhase phase = b.phase();
        boolean loaded = phase == BotPhase.PLAY && b.playerLoaded();
        String st;
        if (sb.leaving) st = "Leaving";
        else if (phase == BotPhase.CLOSED) st = "Left";
        else if (phase == BotPhase.LOGIN) st = "Logging in";
        else if (phase == BotPhase.CONFIGURATION) st = "Configuring";
        else if (phase != BotPhase.PLAY) st = "Connecting";
        else if (!loaded) st = "Loading";
        else if (sb.verifier.isActive()) st = "Verifying";
        else if (now < sb.authUntil && sb.authText != null) st = sb.authText.length() <= 40 ? sb.authText : "Logging in";
        else if (sb.dead) st = "Dead";
        else if (sb.pilot.state == Pilot.State.LOST) st = lost(f.leaderName);
        else st = sb.pilot.state.label;
        if (!st.equals(sb.status)) {
            sb.status = st;
            version++;
        }
        boolean checking = sb.verifier.isActive();
        if (sb.verifier.isLimbo()) sb.limbo = true;
        if (checking && !sb.checking) {
            String sys = sb.verifier.detectedSystem();
            log(Squad.Mark.NOTE, sb.id, sys == null || sys.isBlank() ? "In the antibot check" : "In the " + sys + " antibot check");
        }
        sb.checking = checking;
        if (loaded && sb.firstLoaded == 0L) sb.firstLoaded = now;
        if (loaded && !sb.leaving && !sb.announced && (!sb.verifier.isLimbo() || !checking && now - sb.firstLoaded > 10_000L)) {
            sb.announced = true;
            sb.loadedAt = now;
            version++;
            say(Component.empty().append(HontunChat.light("Bot ")).append(HontunChat.value(String.valueOf(sb.id)))
                .append(HontunChat.light(" joined as ")).append(HontunChat.value(sb.name)));
            log(Squad.Mark.OK, sb.id, "Joined as " + sb.name);
        }
        sb.lean = loaded && !sb.leaving && !sb.verifier.isActive() && now >= sb.authUntil && now - sb.loadedAt > 3000L;
    }

    private String lost(String name) {
        if (name == null || name.isBlank()) return Pilot.State.LOST.label;
        if (!name.equals(lostName)) {
            lostName = name;
            lostLabel = "Waiting for " + name;
        }
        return lostLabel;
    }

    private void gone(SquadBot sb) {
        byName.remove(sb.name);
        if (sb.leaving) return;
        BotDisconnect r = sb.bot.closeReason();
        String full = r == null || r.text() == null ? "" : r.text().replace('\n', ' ').replace('\r', ' ').strip();
        String why = full.isEmpty() ? "Disconnected" : full;
        if (why.length() > 90) why = why.substring(0, 90) + "…";
        String low = fold(full);
        MutableComponent head = Component.empty().append(HontunChat.light("Bot ")).append(HontunChat.value(String.valueOf(sb.id)));
        if (r != null && r.kind() == BotDisconnect.Kind.ONLINE_MODE) {
            queue.clear();
            log(Squad.Mark.FAIL, sb.id, "Could not join: the server is in online mode");
            if (!onlineWarned) {
                onlineWarned = true;
                log(Squad.Mark.WARN, 0, "This server is in online mode. Offline bots cannot join — set the bot account to your Minecraft account.");
                say(head.append(HontunChat.light(" could not join: the server is in online mode. Set the bot account to your Minecraft account.")));
            }
            return;
        }
        boolean kicked = r != null && r.kind() == BotDisconnect.Kind.KICKED;
        boolean failed = low.contains("fail") || low.contains("denied") || low.contains("banned") || low.contains("blacklist")
            || low.contains("neprosl") || low.contains("neuspes") || low.contains("odepren") || low.contains("cernou listin");
        if (kicked && !failed && address != null && sb.tries < 3) {
            if (!sb.announced && throttled(low)) {
                queue.add(new Pending(sb.slot, sb.tries + 1, System.nanoTime() + RETRY_NS));
                say(head.append(HontunChat.light(" was throttled by the server and tries again in a few seconds")));
                log(Squad.Mark.WAIT, sb.id, "Throttled by the server, trying again in a few seconds");
                return;
            }
            boolean rejoin = low.contains("reconnect") || low.contains("rejoin") || low.contains("join again") || low.contains("passed") || low.contains("success")
                || low.contains("uspesne") || low.contains("opetovnem pripojeni") || low.contains("znovu pripoj");
            if (rejoin && (sb.limbo || !sb.announced)) {
                queue.add(new Pending(sb.slot, sb.tries + 1, System.nanoTime() + RETRY_NS));
                say(head.append(HontunChat.light(" passed the antibot check and joins again")));
                log(Squad.Mark.WAIT, sb.id, "Passed the antibot check, joining again");
                return;
            }
        }
        say(head.append(HontunChat.light(sb.announced ? " was disconnected: " : " could not join: ")).append(HontunChat.value(why)));
        log(Squad.Mark.FAIL, sb.id, (sb.announced ? "Disconnected: " : "Could not join: ") + (full.isEmpty() ? "no reason given" : full));
    }

    private static boolean throttled(String s) {
        return s.contains("throttl") || s.contains("too fast") || s.contains("before reconnecting") || s.contains("logging in too")
            || s.contains("being verified") || s.contains("queued for verification")
            || s.contains("prilis rychle") || s.contains("prave overovan") || s.contains("ve fronte na overeni");
    }

    private static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private void warn(String what, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - warnedAt < 10_000L) return;
        warnedAt = now;
        LOG.warn("[Hontun] {}", what, t);
    }

    static void say(Component message) {
        ChatUtils.sendMsg(0, "Bots", ChatFormatting.LIGHT_PURPLE, message);
    }

    static final class Frame {
        int tick;
        ClientLevel level;
        LocalPlayer me;
        String dim;
        boolean seedKnown;
        long seed;
        boolean following;
        boolean copy;
        Entity leader;
        String leaderName;
        double lx, ly, lz, leaderEye;
        float heading;
        boolean leaderSprint, leaderSneak, leaderJump;
        Entity fight;
        Entity hit;
        int hitSerial;
        int hitTick;
        BlockPos mine;
        Tools.Kind mineKind = Tools.Kind.NONE;
        double slotX, slotZ;
        boolean legacy;
        int plans;
        int bots;
        final Paths paths = new Paths();
        private int rows;
        private final double[] rowRadius = new double[48];
        private final double[] rowStep = new double[48];
        private final int[] rowCount = new int[48];
        private final int[] rowStart = new int[48];

        boolean sameWorld(SquadBot sb) {
            String d = sb.dimension;
            if (d == null || dim == null || !d.equals(dim)) return false;
            AbstractClientPlayer e = sb.entity;
            if (e != null) {
                Body b = sb.pilot.body;
                double dx = e.getX() - b.x, dy = e.getY() - b.y, dz = e.getZ() - b.z;
                if (dx * dx + dy * dy + dz * dz < 64.0) return true;
            }
            return seedKnown && sb.seed == seed;
        }

        void layout(int n, int space) {
            rows = 0;
            int placed = 0;
            double r = Math.max(1, space);
            while (placed < n && rows < rowRadius.length) {
                double step = 2.0 * Math.asin(Math.min(1.0, 0.55 / r));
                int per = 1 + (int) Math.floor(Math.PI / step);
                int count = Math.min(per, n - placed);
                rowRadius[rows] = r;
                rowStep[rows] = step;
                rowCount[rows] = count;
                rowStart[rows] = placed;
                placed += count;
                rows++;
                r += 1.0;
            }
        }

        boolean slot(int index) {
            for (int i = 0; i < rows; i++) {
                if (index >= rowStart[i] + rowCount[i]) continue;
                int k = index - rowStart[i];
                double a = Math.toRadians(heading + 180.0) + (k - (rowCount[i] - 1) * 0.5) * rowStep[i];
                slotX = lx - Math.sin(a) * rowRadius[i];
                slotZ = lz + Math.cos(a) * rowRadius[i];
                return true;
            }
            return false;
        }
    }
}

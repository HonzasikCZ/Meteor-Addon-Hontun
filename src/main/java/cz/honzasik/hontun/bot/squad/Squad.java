package cz.honzasik.hontun.bot.squad;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.IntConsumer;

public final class Squad {
    public static final int CAP = SquadEngine.CAP;

    public enum Mark { OK, FAIL, WAIT, NOTE, CHAT, WARN, LEFT, GOT, MENU }

    public record View(int id, String name, String server, String status, boolean ready, boolean afk, boolean talks) {
    }

    public record Line(long at, Mark mark, int bot, String text, Component rich, int who, boolean shared) {
        public boolean about(int id) {
            return bot == id || (who & SquadLog.bit(id)) != 0;
        }
    }

    public record Sent(int sent, int skipped, String error) {
    }

    public record Card(int id, String name, String status, boolean ready, boolean dead, float health, float maxHealth, int food,
                       String world, double distance, List<ItemStack> hotbar, int held) {
    }

    private Squad() {
    }

    public static String blocked() {
        return SquadEngine.INSTANCE.blocked();
    }

    public static String join(int count) {
        return SquadEngine.INSTANCE.join(count);
    }

    public static List<View> members() {
        return SquadEngine.INSTANCE.views();
    }

    public static int size() {
        int n = 0;
        for (SquadBot sb : SquadEngine.INSTANCE.members) if (!sb.leaving) n++;
        return n;
    }

    public static int free() {
        return SquadEngine.INSTANCE.free();
    }

    public static int pending() {
        return SquadEngine.INSTANCE.pending();
    }

    public static int version() {
        return SquadEngine.INSTANCE.version();
    }

    public static boolean exists(int id) {
        return SquadEngine.INSTANCE.find(id) != null;
    }

    public static boolean isAfk(int id) {
        SquadBot sb = SquadEngine.INSTANCE.find(id);
        return sb != null && sb.afk;
    }

    public static List<Integer> ids() {
        List<Integer> out = new ArrayList<>();
        for (SquadBot sb : SquadEngine.INSTANCE.members) if (!sb.leaving) out.add(sb.id);
        return out;
    }

    public static boolean leave(int id) {
        return SquadEngine.INSTANCE.leave(id);
    }

    public static int leaveAll() {
        return SquadEngine.INSTANCE.leaveAll();
    }

    public static boolean afk(int id, boolean on) {
        return SquadEngine.INSTANCE.afk(id, on);
    }

    public static Card card(int id) {
        return SquadEngine.INSTANCE.card(id);
    }

    public static List<Card> cards() {
        return SquadEngine.INSTANCE.cards();
    }

    public static int aimed() {
        return SquadEngine.INSTANCE.aimedId();
    }

    public static int nearest() {
        return SquadEngine.INSTANCE.nearest(-1);
    }

    public static int nearest(boolean afk) {
        return SquadEngine.INSTANCE.nearest(afk ? 1 : 0);
    }

    public static List<Integer> queuedIds() {
        return SquadEngine.INSTANCE.queuedIds();
    }

    public static Sent send(Collection<Integer> ids, String text) {
        return SquadEngine.INSTANCE.send(ids, text);
    }

    public static List<Line> console() {
        return SquadLog.INSTANCE.lines();
    }

    public static int consoleVersion() {
        return SquadLog.INSTANCE.version();
    }

    public static void clearConsole() {
        SquadLog.INSTANCE.clear();
    }

    public static boolean playerName(String name) {
        if (name == null || name.isEmpty() || name.length() > 16) return false;
        for (int i = 0; i < name.length(); i++) if (!playerNameChar(name.charAt(i))) return false;
        return true;
    }

    public static boolean playerNameChar(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.' || c == '+';
    }

    public static void pick(IntConsumer action) {
        SquadPicker.INSTANCE.start(action);
    }

    public static boolean picking() {
        return SquadPicker.INSTANCE.active();
    }

    public static boolean pickAimed() {
        return SquadPicker.INSTANCE.aiming();
    }

    public static int pickSeconds() {
        return SquadPicker.INSTANCE.seconds();
    }

    public static Component pickHint() {
        return SquadPicker.hint();
    }

    public static String target() {
        return SquadEngine.INSTANCE.target();
    }

    public static String target(String name) {
        return SquadEngine.INSTANCE.target(name);
    }

    public static List<String> players() {
        return SquadEngine.INSTANCE.players();
    }

    public static boolean isBot(String name) {
        return SquadEngine.INSTANCE.isBot(name);
    }
}

package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.copy.StyledText;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public record MenuSnapshot(String type, int size, StyledText title, List<Slot> slots, String id, List<Sound> sounds, List<Link> links) {
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final float SAME_PAGE = 0.25f;

    public record Slot(int index, MenuItemInfo item) {}

    public record Sound(String id, String source, float volume, float pitch, int delay) {}

    public record Link(int slot, String click, String target) {}

    public MenuSnapshot {
        slots = slots == null ? List.of() : slots;
        id = id == null ? "" : id;
        sounds = sounds == null ? List.of() : sounds;
        links = links == null ? List.of() : links;
    }

    public MenuSnapshot(String type, int size, StyledText title, List<Slot> slots) {
        this(type, size, title, slots, "", List.of(), List.of());
    }

    public MenuSnapshot with(String id, List<Sound> sounds, List<Link> links) {
        return new MenuSnapshot(type, size, title, slots, id, List.copyOf(sounds), List.copyOf(links));
    }

    public boolean chest() {
        return "CHEST".equals(type);
    }

    public boolean sameMenu(MenuSnapshot other) {
        return other != null && type.equals(other.type) && size == other.size && title.key().equals(other.title.key());
    }

    public boolean samePage(MenuSnapshot other) {
        return sameMenu(other) && difference(other) <= SAME_PAGE;
    }

    public boolean samePlace(MenuSnapshot other) {
        return other != null && type.equals(other.type) && size == other.size
            && title.plain().equals(other.title.plain()) && difference(other) <= SAME_PAGE;
    }

    public boolean sameItem(int a, int b) {
        MenuItemInfo first = null, second = null;
        for (Slot s : slots) {
            if (s.index() == a) first = s.item();
            if (s.index() == b) second = s.item();
        }
        return first != null && first.equals(second);
    }

    public int closest(List<MenuSnapshot> menus, Set<Integer> taken) {
        int best = -1;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < menus.size(); i++) {
            MenuSnapshot m = menus.get(i);
            if (taken.contains(i) || !samePage(m)) continue;
            float d = difference(m);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    public float difference(MenuSnapshot other) {
        Map<Integer, String> mine = marks(), theirs = other.marks();
        Set<Integer> all = new HashSet<>(mine.keySet());
        all.addAll(theirs.keySet());
        if (all.isEmpty()) return 0f;
        int changed = 0;
        for (Integer i : all) if (!Objects.equals(mine.get(i), theirs.get(i))) changed++;
        return changed / (float) all.size();
    }

    public boolean onlySlotChanged(MenuSnapshot other, int slot) {
        if (!sameMenu(other)) return false;
        Map<Integer, String> mine = marks(), theirs = other.marks();
        mine.remove(slot);
        theirs.remove(slot);
        return mine.equals(theirs);
    }

    private Map<Integer, String> marks() {
        Map<Integer, String> out = new HashMap<>();
        for (Slot s : slots) if (!filler(s.item())) out.put(s.index(), mark(s.item()));
        return out;
    }

    public static boolean filler(MenuItemInfo item) {
        return item == null || item.id().endsWith("glass_pane") && (item.name() == null || item.name().plain().isBlank());
    }

    private static String mark(MenuItemInfo item) {
        String name = item.name() == null ? "" : DIGITS.matcher(item.name().plain()).replaceAll("#").toLowerCase(Locale.ROOT);
        return item.id() + '|' + item.itemModel() + '|' + item.modelFloats() + item.modelStrings() + '|' + item.headTexture() + '|' + name;
    }
}

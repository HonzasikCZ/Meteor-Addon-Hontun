package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.copy.StyledText;

import java.util.List;

public record MenuSnapshot(String type, int size, StyledText title, List<Slot> slots) {
    public record Slot(int index, MenuItemInfo item) {}

    public boolean chest() {
        return "CHEST".equals(type);
    }

    public boolean sameMenu(MenuSnapshot other) {
        return other != null && type.equals(other.type) && size == other.size && title.key().equals(other.title.key());
    }
}

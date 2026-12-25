package cz.honzasik.hontun.gui.pack;

import cz.honzasik.hontun.gui.widget.HontunDotButton;

final class PackButton extends HontunDotButton {
    private boolean primary;

    PackButton(String text, int w, int h, Runnable press) {
        super(0, 0, w, h, text, false, b -> press.run());
    }

    void primary(boolean on) {
        primary = on;
    }

    @Override
    public boolean selected() {
        return primary;
    }
}

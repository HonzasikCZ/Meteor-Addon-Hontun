package cz.honzasik.hontun.gui.widget;

import cz.honzasik.hontun.gui.screen.server.PastedServer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;

import java.util.List;

public final class HontunServerForm {
    public static final int LABEL_GAP = 12;
    private static final int TITLE_GAP = 14;
    private static final int FIELD_GAP = 8;
    private static final int SECTION_GAP = 16;
    private static final int BUTTON_GAP = 4;
    private static final int ACTION_GAP = 12;
    private static final int PASTED_W = 240;

    private HontunServerForm() {}

    public static void layout(int width, int height, List<EditBox> fields, List<AbstractWidget> options, List<AbstractWidget> actions) {
        int total = 9 + TITLE_GAP;
        for (int i = 0; i < fields.size(); i++) total += LABEL_GAP + fields.get(i).getHeight() + (i + 1 < fields.size() ? FIELD_GAP : 0);
        total += SECTION_GAP;
        for (int i = 0; i < options.size(); i++) total += options.get(i).getHeight() + (i + 1 < options.size() ? BUTTON_GAP : 0);
        if (!options.isEmpty()) total += ACTION_GAP;
        for (int i = 0; i < actions.size(); i++) total += actions.get(i).getHeight() + (i + 1 < actions.size() ? BUTTON_GAP : 0);

        int x = width / 2 - 100;
        int y = Math.max(8, (height - total) / 2) + 9 + TITLE_GAP;
        for (EditBox field : fields) {
            y += LABEL_GAP;
            field.setX(x);
            field.setY(y);
            y += field.getHeight() + FIELD_GAP;
        }
        y += SECTION_GAP - FIELD_GAP;
        for (AbstractWidget w : options) {
            w.setX(x);
            w.setY(y);
            y += w.getHeight() + BUTTON_GAP;
        }
        if (!options.isEmpty()) y += ACTION_GAP - BUTTON_GAP;
        for (AbstractWidget w : actions) {
            w.setX(x);
            w.setY(y);
            y += w.getHeight() + BUTTON_GAP;
        }
    }

    public static void pasted(int width, int height, List<EditBox> fields, PastedServer pasted, List<AbstractWidget> options, List<AbstractWidget> actions) {
        int w = Math.min(PASTED_W, width - 16), x = (width - w) / 2;
        int fieldGap = FIELD_GAP + 2, optionGap = BUTTON_GAP, sectionGap = ACTION_GAP;
        int total = pastedHeight(fields, pasted, options, fieldGap, optionGap, sectionGap);
        if (total > height - 16) {
            fieldGap = 4;
            optionGap = 2;
            sectionGap = 6;
            total = pastedHeight(fields, pasted, options, fieldGap, optionGap, sectionGap);
        }
        int y = Math.max(4, (height - total) / 2) + 9 + TITLE_GAP;
        for (int i = 0; i < fields.size(); i++) {
            EditBox field = fields.get(i);
            y += LABEL_GAP;
            field.setWidth(w);
            field.setX(x);
            field.setY(y);
            y += field.getHeight() + (i + 1 < fields.size() ? fieldGap : 0);
        }
        pasted.place(x, y, w);
        y += pasted.space() + 10;
        for (int i = 0; i < options.size(); i++) {
            AbstractWidget o = options.get(i);
            o.setWidth(w);
            o.setX(x);
            o.setY(y);
            y += o.getHeight() + (i + 1 < options.size() ? optionGap : sectionGap);
        }
        int bw = (w - 6) / 2;
        for (int i = 0; i < actions.size(); i++) {
            AbstractWidget a = actions.get(i);
            a.setWidth(bw);
            a.setX(x + i * (w - bw));
            a.setY(y);
        }
    }

    private static int pastedHeight(List<EditBox> fields, PastedServer pasted, List<AbstractWidget> options, int fieldGap, int optionGap, int sectionGap) {
        int total = 9 + TITLE_GAP + pasted.space() + 10 + 20;
        for (int i = 0; i < fields.size(); i++) total += LABEL_GAP + fields.get(i).getHeight() + (i > 0 ? fieldGap : 0);
        for (int i = 0; i < options.size(); i++) total += options.get(i).getHeight() + (i > 0 ? optionGap : sectionGap);
        return total;
    }

    public static int titleY(EditBox first) {
        return first.getY() - LABEL_GAP - TITLE_GAP - 9;
    }
}

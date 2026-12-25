package cz.honzasik.hontun.gui.screen;

import cz.honzasik.hontun.utils.HontunUpdate;
import cz.honzasik.hontun.utils.ReleaseNotes;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.render.color.Color;

import java.util.function.Consumer;

public class HontunInfoScreen extends WindowScreen {
    private static final String WEBSITE = "https://hontun.xyz";
    private static final String GITHUB = "https://github.com/HonzasikCZ/Meteor-Addon-Hontun";
    private static final String DISCORD = "https://discord.gg/KvfJnpnBjT";
    private static final String RELEASES = "https://github.com/HonzasikCZ/Meteor-Addon-Hontun/releases/latest";

    private static final Color NEW = new Color(70, 200, 120);
    private static final Color FIXED = new Color(255, 170, 60);
    private static final Color QUIET = new Color(150, 150, 150);

    private final Consumer<String> open;

    public HontunInfoScreen(GuiTheme theme, Consumer<String> open) {
        super(theme, "Hontun");
        this.open = open;
    }

    @Override
    public void initWidgets() {
        String version = HontunUpdate.current();
        add(theme.label("Version " + (version.isEmpty() ? "unknown" : version))).expandX();

        WLabel status = add(theme.label(statusText())).expandX().widget();
        status.color(statusColor());

        WHorizontalList links = add(theme.horizontalList()).expandX().widget();
        link(links, "Website", WEBSITE);
        link(links, "GitHub", GITHUB);
        link(links, "Discord", DISCORD);

        if (HontunUpdate.state() == HontunUpdate.State.OUTDATED) {
            WButton download = add(theme.button("Download " + HontunUpdate.latest())).expandX().widget();
            download.action = () -> open.accept(RELEASES);
        }
        whatIsNew();
    }

    private void whatIsNew() {
        ReleaseNotes notes = HontunUpdate.notes();
        if (notes == null) return;
        HontunUpdate.markSeen();
        add(theme.horizontalSeparator()).expandX();
        WHorizontalList head = add(theme.horizontalList()).expandX().widget();
        head.add(theme.label("What is new"));
        String before = HontunUpdate.before();
        head.add(theme.label(before.isEmpty() ? "in " + notes.version() : "since " + before).color(QUIET));
        for (ReleaseNotes.Point point : notes.points()) {
            WHorizontalList row = add(theme.horizontalList()).expandX().widget();
            row.add(theme.label(point.fix() ? "~" : "+").color(point.fix() ? FIXED : NEW));
            row.add(theme.label(point.text()));
            if (!point.detail().isEmpty()) row.add(theme.label(point.detail()).color(QUIET));
        }
        if (notes.more() > 0) add(theme.label(notes.more() + " more").color(QUIET)).expandX();
        WHorizontalList buttons = add(theme.horizontalList()).expandX().widget();
        WButton full = buttons.add(theme.button("Full notes on GitHub")).expandX().widget();
        full.action = () -> open.accept(notes.url().isEmpty() ? RELEASES : notes.url());
        WButton close = buttons.add(theme.button("Close")).expandX().widget();
        close.action = this::onClose;
    }

    private void link(WHorizontalList list, String label, String url) {
        WButton button = list.add(theme.button(label)).expandX().widget();
        button.action = () -> open.accept(url);
    }

    private String statusText() {
        return switch (HontunUpdate.state()) {
            case UP_TO_DATE -> "Up to date";
            case OUTDATED -> "Update available: " + HontunUpdate.latest();
            default -> "Checking for updates...";
        };
    }

    private Color statusColor() {
        return switch (HontunUpdate.state()) {
            case UP_TO_DATE -> new Color(70, 200, 120);
            case OUTDATED -> new Color(255, 170, 60);
            default -> new Color(150, 150, 150);
        };
    }
}

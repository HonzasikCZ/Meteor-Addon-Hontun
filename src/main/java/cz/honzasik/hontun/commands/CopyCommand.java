package cz.honzasik.hontun.commands;

import cz.honzasik.hontun.inspect.Out;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import cz.honzasik.hontun.copy.Copier;
import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.HologramPicker;
import cz.honzasik.hontun.copy.MenuButton;
import cz.honzasik.hontun.copy.MenuRecorder;
import cz.honzasik.hontun.copy.NpcPicker;
import cz.honzasik.hontun.copy.Recorder;
import cz.honzasik.hontun.copy.SoundReport;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.capture.BossbarCapture;
import cz.honzasik.hontun.copy.capture.MotdPing;
import cz.honzasik.hontun.copy.capture.SidebarCapture;
import cz.honzasik.hontun.copy.capture.TabCapture;
import cz.honzasik.hontun.copy.item.ItemChest;
import cz.honzasik.hontun.copy.item.ItemCopy;
import cz.honzasik.hontun.copy.pack.PackCopy;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.List;

public class CopyCommand extends Command {
    public CopyCommand() {
        super("copy", "Copies the tab list, sidebar scoreboard, boss bars, holograms, menus, NPCs or MOTD into configs for TAB, DecentHolograms, FancyHolograms, PhoenixHolograms, CMI, DeluxeMenus, zMenu, FancyNpcs, Citizens, PhoenixNPCs, server.properties, MiniMOTD and Velocity, and the MOTD also as MiniMessage and hex color text. Items go into a client-side item chest, the last sounds the server played can be copied as /playsound, and the server's resource pack can be saved for Nexo and ItemsAdder with its items, glyphs and blocks.");
    }

    @Override
    public void build(LiteralArgumentBuilder builder) {
        builder.then(literal("tab")
            .executes(ctx -> {
                tab(null);
                return SINGLE_SUCCESS;
            })
            .then(config(Target.Kind.TAB).executes(ctx -> {
                tab(StringArgumentType.getString(ctx, "config"));
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("scoreboard")
            .executes(ctx -> {
                scoreboard(null);
                return SINGLE_SUCCESS;
            })
            .then(config(Target.Kind.SCOREBOARD).executes(ctx -> {
                scoreboard(StringArgumentType.getString(ctx, "config"));
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("bossbar")
            .executes(ctx -> {
                bossbar(null);
                return SINGLE_SUCCESS;
            })
            .then(config(Target.Kind.BOSSBAR).executes(ctx -> {
                bossbar(StringArgumentType.getString(ctx, "config"));
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("holograms")
            .then(literal("on")
                .executes(ctx -> {
                    holograms(null);
                    return SINGLE_SUCCESS;
                })
                .then(config(Target.Kind.HOLOGRAMS).executes(ctx -> {
                    holograms(StringArgumentType.getString(ctx, "config"));
                    return SINGLE_SUCCESS;
                })))
            .then(literal("off").executes(ctx -> {
                if (!HologramPicker.INSTANCE.active()) {
                    warning("Hologram copy mode is not on.");
                } else {
                    HologramPicker.INSTANCE.stop();
                    info("Hologram copy mode is off.");
                }
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("npc")
            .then(literal("on")
                .executes(ctx -> {
                    npc(null);
                    return SINGLE_SUCCESS;
                })
                .then(config(Target.Kind.NPCS).executes(ctx -> {
                    npc(StringArgumentType.getString(ctx, "config"));
                    return SINGLE_SUCCESS;
                })))
            .then(literal("off").executes(ctx -> {
                if (!NpcPicker.INSTANCE.active()) {
                    warning("NPC copy mode is not on.");
                } else {
                    NpcPicker.INSTANCE.stop();
                    info("NPC copy mode is off.");
                }
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("menu")
            .then(literal("on").executes(ctx -> {
                if (MenuButton.INSTANCE.enabled()) {
                    warning("The Copy menu button is already on.");
                } else {
                    MenuButton.INSTANCE.setEnabled(true);
                    info("The Copy menu button is on, it shows in menus opened by the server.");
                }
                return SINGLE_SUCCESS;
            }))
            .then(literal("off").executes(ctx -> {
                if (!MenuButton.INSTANCE.enabled()) {
                    warning("The Copy menu button is already off.");
                } else {
                    MenuButton.INSTANCE.setEnabled(false);
                    info("The Copy menu button is off.");
                }
                return SINGLE_SUCCESS;
            }))
            .then(literal("record").executes(ctx -> {
                recordMenus();
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("sound").executes(ctx -> {
            if (mc.level == null || mc.getConnection() == null) error("Not connected to a server.");
            else info(SoundReport.build());
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("item")
            .then(literal("this").executes(ctx -> {
                ItemCopy.INSTANCE.copyHeld();
                return SINGLE_SUCCESS;
            }))
            .then(literal("on").executes(ctx -> {
                ItemCopy.INSTANCE.setEnabled(true);
                return SINGLE_SUCCESS;
            }))
            .then(literal("off").executes(ctx -> {
                ItemCopy.INSTANCE.setEnabled(false);
                return SINGLE_SUCCESS;
            }))
            .then(literal("toggle").executes(ctx -> {
                ItemCopy.INSTANCE.toggle();
                return SINGLE_SUCCESS;
            }))
            .then(literal("load").executes(ctx -> {
                ItemCopy.INSTANCE.loadLast();
                return SINGLE_SUCCESS;
            }))
            .then(literal("menu").executes(ctx -> {
                ItemChest.get().open();
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("pack")
            .executes(ctx -> {
                pack(null);
                return SINGLE_SUCCESS;
            })
            .then(config(Target.Kind.PACK).executes(ctx -> {
                pack(StringArgumentType.getString(ctx, "config"));
                return SINGLE_SUCCESS;
            })));

        builder.then(literal("motd").executes(ctx -> {
            motd();
            return SINGLE_SUCCESS;
        }));
    }

    private static RequiredArgumentBuilder config(Target.Kind kind) {
        return argument("config", StringArgumentType.word())
            .suggests((ctx, sb) -> SharedSuggestionProvider.suggest(Target.labels(kind), sb));
    }

    private List<Target> targets(Target.Kind kind, String raw) {
        if (raw == null) return Target.all(kind);
        Target t = Target.parse(raw);
        if (t == null) {
            error("Unknown config %s. Use one of: %s.", raw, String.join(", ", Target.labels(kind)));
            return null;
        }
        if (!t.supports(kind)) {
            String what = switch (kind) {
                case TAB -> "tab list";
                case SCOREBOARD -> "sidebar scoreboard";
                case HOLOGRAMS -> "holograms";
                case MENU -> "menus";
                case MOTD -> "MOTD";
                case NPCS -> "NPC";
                case BOSSBAR -> "boss bar";
                case PACK -> "resource pack";
            };
            error("%s has no %s config. Use one of: %s.", t.label, what, String.join(", ", Target.labels(kind)));
            return null;
        }
        return List.of(t);
    }

    private boolean record(Target.Kind kind, String what) {
        if (mc.level == null || mc.getConnection() == null) {
            error("Not connected to a server.");
            return false;
        }
        if (Recorder.INSTANCE.busy()) {
            error("Already recording, wait a few seconds.");
            return false;
        }
        info("Recording the %s for a few seconds to catch animations...", what);
        return true;
    }

    private void tab(String raw) {
        List<Target> targets = targets(Target.Kind.TAB, raw);
        if (targets == null || !record(Target.Kind.TAB, "tab list")) return;
        Recorder.INSTANCE.start(Target.Kind.TAB, result -> {
            if (result.error() != null) {
                error(result.error());
                return;
            }
            Copier.Report report = Copier.tab(targets, TabCapture.take(), result.tab());
            Recorder.INSTANCE.exported(report);
            if (report.error() != null) {
                error(report.error());
                return;
            }
            info(Copier.describe("Tab list copied", report));
        });
    }

    private void scoreboard(String raw) {
        List<Target> targets = raw == null ? List.of(Target.TAB, Target.CMI) : targets(Target.Kind.SCOREBOARD, raw);
        if (targets == null || !record(Target.Kind.SCOREBOARD, "sidebar scoreboard")) return;
        Recorder.INSTANCE.start(Target.Kind.SCOREBOARD, result -> {
            if (result.error() != null) {
                error(result.error());
                return;
            }
            Copier.Report report = Copier.scoreboard(targets, SidebarCapture.take(), result.sidebar());
            Recorder.INSTANCE.exported(report);
            if (report.error() != null) {
                error(report.error());
                return;
            }
            info(Copier.describe("Scoreboard copied", report));
        });
    }

    private void bossbar(String raw) {
        List<Target> targets = targets(Target.Kind.BOSSBAR, raw);
        if (targets == null) return;
        if (mc.level == null || mc.getConnection() == null) {
            error("Not connected to a server.");
            return;
        }
        BossbarCapture.Snapshot snap = BossbarCapture.take();
        Copier.Report report = Copier.bossbar(targets, snap);
        if (report.error() != null) {
            error(report.error());
            return;
        }
        int bars = snap.bars().size();
        info(Copier.describe(bars == 1 ? "Boss bar copied" : bars + " boss bars copied", report));
    }

    private void holograms(String raw) {
        List<Target> targets = targets(Target.Kind.HOLOGRAMS, raw);
        if (targets == null) return;
        if (mc.level == null) {
            error("Not connected to a server.");
            return;
        }
        HologramPicker.INSTANCE.start(targets);
        info(hint(HologramPicker.hint(), targets));
    }

    private void npc(String raw) {
        List<Target> targets = targets(Target.Kind.NPCS, raw);
        if (targets == null) return;
        if (mc.level == null) {
            error("Not connected to a server.");
            return;
        }
        NpcPicker.INSTANCE.start(targets);
        info(hint(NpcPicker.hint(), targets));
    }

    private static Component hint(Component text, List<Target> targets) {
        Component hover = Out.kv("For", Out.value(names(targets)));
        return text.copy().withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)));
    }

    private static String names(List<Target> targets) {
        StringBuilder names = new StringBuilder();
        for (Target t : targets) {
            if (!names.isEmpty()) names.append(", ");
            names.append(t.label);
        }
        return names.toString();
    }

    private void recordMenus() {
        if (MenuRecorder.INSTANCE.active()) {
            MenuRecorder.INSTANCE.stop();
            return;
        }
        if (mc.level == null || mc.getConnection() == null) {
            error("Not connected to a server.");
            return;
        }
        MenuRecorder.INSTANCE.start();
        info("Recording menus. Walk through them as usual, the buttons you click get linked. Run the command again to save them.");
    }

    private void pack(String raw) {
        List<Target> targets = targets(Target.Kind.PACK, raw);
        if (targets == null) return;
        if (mc.level == null || mc.getConnection() == null) {
            error("Not connected to a server.");
            return;
        }
        List<ResourcePackInfo.Pack> packs = PackCopy.loaded();
        if (packs.isEmpty()) {
            error("No resource pack from the server is loaded.");
            return;
        }
        boolean started = PackCopy.start(packs, targets, result -> {
            if (result.error() != null) error("Could not copy the resource pack (%s).", result.error());
            else info(Copier.describe(result.what(), result.report()));
        });
        if (started) info("Copying the resource pack for %s, it can take a while...", names(targets).replace(", ", " and "));
        else error("Already copying the resource pack, wait a moment.");
    }

    private void motd() {
        if (mc.level == null || mc.getConnection() == null) {
            error("Not connected to a server.");
            return;
        }
        ServerData server = mc.getCurrentServer();
        if (server == null) {
            error("Singleplayer worlds have no MOTD.");
            return;
        }
        if (server.isRealm()) {
            error("Realms show no MOTD in the server list.");
            return;
        }
        if (server.ip == null || server.ip.isBlank()) {
            error("The server address is unknown, so its MOTD can't be read.");
            return;
        }
        String key = CopyStore.saveKey();
        boolean started = MotdPing.start(server.ip, mc.options.useNativeTransport(), result -> {
            if (result.error() != null) {
                error("Could not get the MOTD (%s).", result.error());
                return;
            }
            Copier.Report report = Copier.motd(key, result.motd());
            if (report.error() != null) {
                error(report.error());
                return;
            }
            info(Copier.describe(report.wrote() ? "MOTD copied" : "Nothing was copied", report));
        });
        if (!started) error("Already reading the MOTD, wait a moment.");
    }
}

package cz.honzasik.hontun.copy;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.capture.BossbarCapture;
import cz.honzasik.hontun.copy.capture.Hologram;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.copy.capture.Motion;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.capture.SidebarCapture;
import cz.honzasik.hontun.copy.capture.TabCapture;
import cz.honzasik.hontun.copy.export.CitizensExport;
import cz.honzasik.hontun.copy.export.CmiExport;
import cz.honzasik.hontun.copy.export.DecentExport;
import cz.honzasik.hontun.copy.export.DeluxeMenusExport;
import cz.honzasik.hontun.copy.export.FancyExport;
import cz.honzasik.hontun.copy.export.FancyNpcsExport;
import cz.honzasik.hontun.copy.export.MotdExport;
import cz.honzasik.hontun.copy.export.PhoenixHologramsExport;
import cz.honzasik.hontun.copy.export.PhoenixNpcsExport;
import cz.honzasik.hontun.copy.export.TabExport;
import cz.honzasik.hontun.copy.export.ZMenuExport;
import cz.honzasik.hontun.inspect.Out;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Copier {
    public record Report(List<Output> outputs, Path dir, String error, boolean wrote, List<String> names) {
        static Report failed(String error) {
            return new Report(List.of(), null, error, false, List.of());
        }
    }

    private Copier() {}

    public static Report tab(List<Target> targets) {
        return tab(targets, TabCapture.take(), null);
    }

    public static Report tab(List<Target> targets, TabCapture.Snapshot snap, Motion.Tab motion) {
        if (snap == null) return Report.failed("Not connected to a server.");
        if (snap.isEmpty()) return Report.failed("The tab list is empty, there is nothing to copy.");
        String key = CopyStore.saveKey();
        CopyStore.State state = CopyStore.load(key);
        state.tab = snap;
        state.tabMotion = motion;
        List<Output> outputs = new ArrayList<>();
        for (Target t : targets) {
            outputs.add(switch (t) {
                case TAB -> TabExport.export(state);
                case CMI -> CmiExport.tab(state);
                default -> new Output(t).fail("no tab list settings");
            });
        }
        return finish(key, state, outputs);
    }

    public static Report scoreboard(List<Target> targets) {
        return scoreboard(targets, SidebarCapture.take(), null);
    }

    public static Report scoreboard(List<Target> targets, SidebarCapture.Snapshot snap, Motion.Sidebar motion) {
        if (snap == null) return Report.failed("No sidebar scoreboard is shown right now.");
        String key = CopyStore.saveKey();
        CopyStore.State state = CopyStore.load(key);
        state.sidebar = snap;
        state.sidebarMotion = motion;
        List<Output> outputs = new ArrayList<>();
        for (Target t : targets) {
            outputs.add(t == Target.TAB ? TabExport.export(state) : new Output(t).fail("no sidebar scoreboard"));
        }
        return finish(key, state, outputs);
    }

    public static Report bossbar(List<Target> targets, BossbarCapture.Snapshot snap) {
        if (snap == null) return Report.failed("Not connected to a server.");
        if (snap.bars().isEmpty()) return Report.failed("No boss bar is shown right now.");
        String key = CopyStore.saveKey();
        CopyStore.State state = CopyStore.load(key);
        state.bossbars = snap;
        List<Output> outputs = new ArrayList<>();
        for (Target t : targets) {
            outputs.add(t == Target.TAB ? TabExport.export(state) : new Output(t).fail("no boss bars"));
        }
        return finish(key, state, outputs);
    }

    public static Report hologram(Hologram h, List<Target> targets) {
        String key = CopyStore.saveKey();
        CopyStore.State state = CopyStore.load(key);
        List<Output> outputs = new ArrayList<>();
        for (Target t : targets) {
            String reason = switch (t) {
                case DECENT_HOLOGRAMS -> DecentExport.unsupported(h);
                case CMI -> CmiExport.unsupported(h);
                case PHOENIX_HOLOGRAMS -> PhoenixHologramsExport.unsupported(h);
                default -> null;
            };
            if (reason != null) {
                outputs.add(new Output(t).fail(reason));
                continue;
            }
            List<Hologram> list = state.holograms(t);
            int index = -1;
            for (int i = 0; i < list.size(); i++) {
                if (h.sameSpot(list.get(i))) {
                    index = i;
                    break;
                }
            }
            if (index >= 0) list.set(index, h);
            else list.add(h);
            List<Npc> npcs = t == Target.FANCY_HOLOGRAMS ? state.npcs(Target.FANCY_NPCS) : List.of();
            Output all = exportHolograms(t, list, npcs);
            all.notes.replaceWith(exportHolograms(t, List.of(h), List.of()).notes);
            outputs.add(all);
        }
        return finish(key, state, outputs);
    }

    public static Report menu(MenuSnapshot snap) {
        if (snap == null) return Report.failed("This menu can't be copied.");
        return menus(CopyStore.saveKey(), List.of(snap));
    }

    public static Report menus(String key, List<MenuSnapshot> found) {
        CopyStore.State state = CopyStore.load(key);
        List<MenuSnapshot> list = state.menus();
        List<Integer> at = merge(list, found);
        List<String> all = Names.menus(list), names = new ArrayList<>();
        List<MenuSnapshot> focus = new ArrayList<>();
        for (int i : at) {
            focus.add(list.get(i));
            names.add(all.get(i));
        }
        Report r = finish(key, state, List.of(DeluxeMenusExport.export(list, focus), ZMenuExport.export(list, focus)));
        return new Report(r.outputs(), r.dir(), r.error(), r.wrote(), names);
    }

    public static List<String> names(List<MenuSnapshot> saved, List<MenuSnapshot> found) {
        List<MenuSnapshot> list = new ArrayList<>(saved);
        List<Integer> at = merge(list, found);
        List<String> all = Names.menus(list), out = new ArrayList<>();
        for (int i : at) out.add(all.get(i));
        return out;
    }

    private static List<Integer> merge(List<MenuSnapshot> list, List<MenuSnapshot> found) {
        Set<Integer> taken = new HashSet<>();
        Map<String, String> ids = new HashMap<>();
        List<Integer> at = new ArrayList<>();
        for (MenuSnapshot m : found) {
            int index = m.closest(list, taken);
            MenuSnapshot old = index < 0 ? null : list.get(index);
            String id = old == null || old.id().isEmpty() ? m.id() : old.id();
            ids.put(m.id(), id);
            MenuSnapshot next = m.with(id, m.sounds().isEmpty() && old != null ? old.sounds() : m.sounds(),
                m.links().isEmpty() && old != null ? old.links() : m.links());
            if (old == null) {
                index = list.size();
                list.add(next);
            } else {
                list.set(index, next);
            }
            taken.add(index);
            at.add(index);
        }
        for (int i : at) {
            MenuSnapshot m = list.get(i);
            if (m.links().isEmpty()) continue;
            List<MenuSnapshot.Link> links = new ArrayList<>();
            for (MenuSnapshot.Link l : m.links()) links.add(new MenuSnapshot.Link(l.slot(), l.click(), ids.getOrDefault(l.target(), l.target())));
            list.set(i, m.with(m.id(), m.sounds(), links));
        }
        return at;
    }

    public static Report motd(String key, Component motd) {
        List<String> notes = new ArrayList<>();
        List<StyledText> lines = MotdExport.lines(StyledText.of(motd), notes);
        if (lines.isEmpty()) return Report.failed("The server has no MOTD.");
        return finish(key, CopyStore.load(key), MotdExport.export(lines, notes));
    }

    public static Report npc(Npc npc, List<Target> targets) {
        if (npc == null) return Report.failed("This NPC can't be copied.");
        String key = CopyStore.saveKey();
        CopyStore.State state = CopyStore.load(key);
        List<Output> outputs = new ArrayList<>();
        for (Target t : targets) {
            String reason = switch (t) {
                case FANCY_NPCS -> FancyNpcsExport.unsupported(npc);
                case CITIZENS -> CitizensExport.unsupported(npc);
                case PHOENIX_NPCS -> PhoenixNpcsExport.unsupported(npc);
                default -> null;
            };
            if (reason != null) {
                outputs.add(new Output(t).fail(reason));
                continue;
            }
            List<Npc> list = state.npcs(t);
            int index = -1;
            for (int i = 0; i < list.size(); i++) {
                if (npc.sameNpc(list.get(i))) {
                    index = i;
                    break;
                }
            }
            if (index >= 0) list.set(index, npc);
            else list.add(npc);
            List<Hologram> holograms = t == Target.FANCY_NPCS ? state.holograms(Target.FANCY_HOLOGRAMS) : List.of();
            Output all = exportNpcs(t, list, holograms);
            if (all.error == null) all.notes.replaceWith(exportNpcs(t, List.of(npc), List.of()).notes);
            outputs.add(all);
        }
        return finish(key, state, outputs);
    }

    private static Output exportHolograms(Target t, List<Hologram> list, List<Npc> npcs) {
        return switch (t) {
            case DECENT_HOLOGRAMS -> DecentExport.export(list);
            case FANCY_HOLOGRAMS -> FancyExport.export(list, npcs);
            case CMI -> CmiExport.holograms(list);
            case PHOENIX_HOLOGRAMS -> PhoenixHologramsExport.export(list);
            default -> new Output(t).fail("no holograms");
        };
    }

    private static Output exportNpcs(Target t, List<Npc> list, List<Hologram> holograms) {
        return switch (t) {
            case FANCY_NPCS -> FancyNpcsExport.export(list, holograms);
            case CITIZENS -> CitizensExport.export(list);
            case PHOENIX_NPCS -> PhoenixNpcsExport.export(list);
            default -> new Output(t).fail("no NPCs");
        };
    }

    private static Report finish(String key, CopyStore.State state, List<Output> outputs) {
        Path dir = CopyStore.serverDir(key);
        boolean wrote = false;
        for (Output o : outputs) {
            if (o.error != null || o.files.isEmpty()) continue;
            try {
                if (o.target == Target.DECENT_HOLOGRAMS) CopyStore.prune(key, "DecentHolograms/holograms", o.files.keySet());
                if (o.target == Target.DELUXE_MENUS) CopyStore.prune(key, "DeluxeMenus/gui_menus", o.files.keySet());
                if (o.target == Target.ZMENU) CopyStore.prune(key, "zMenu/inventories", o.files.keySet());
                if (o.target == Target.FANCY_NPCS) CopyStore.prune(key, "FancyHolograms", o.files.keySet(), name -> name.equals("holograms.yml"));
                if (o.target == Target.PHOENIX_HOLOGRAMS) CopyStore.prune(key, "PhoenixHolograms/holograms", o.files.keySet(), name -> !name.startsWith("npc_"));
                if (o.target == Target.PHOENIX_NPCS) {
                    CopyStore.prune(key, "PhoenixNPCs/npcs", o.files.keySet());
                    CopyStore.prune(key, "PhoenixHolograms/holograms", o.files.keySet(), name -> name.startsWith("npc_"));
                }
                CopyStore.write(key, o.files);
                wrote = true;
            } catch (IOException e) {
                Hontun.LOG.warn("[Hontun] Could not write the copied {} files: {}", o.target.label, e.toString());
                o.error = "could not write the files";
            }
        }
        if (wrote) CopyStore.save(key, state);
        return new Report(outputs, dir, null, wrote, List.of());
    }

    public static MutableComponent describe(String what, Report report) {
        List<String> copied = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Map<String, List<String>> notes = new LinkedHashMap<>();
        StringBuilder log = new StringBuilder("[Copy] ").append(what);
        for (Output o : report.outputs()) {
            if (o.error != null) {
                skipped.add(o.target.label + " (" + o.error + ")");
                log.append("\n  ").append(o.target.label).append(": skipped, ").append(o.error);
                continue;
            }
            copied.add(o.target.label);
            log.append("\n  ").append(o.target.label).append(": ").append(String.join(", ", o.files.keySet()));
            for (String note : o.notes.lines()) {
                notes.computeIfAbsent(note, n -> new ArrayList<>()).add(o.target.label);
                log.append("\n    - ").append(note);
            }
        }
        if (report.dir() != null) log.append("\n  folder: ").append(report.dir().toAbsolutePath());
        Hontun.LOG.info(log.toString());

        MutableComponent details = Component.empty();
        boolean anyNote = false;
        for (Map.Entry<String, List<String>> note : notes.entrySet()) {
            if (anyNote) details.append(Component.literal("\n"));
            List<String> labels = note.getValue();
            if (copied.size() < 2 || labels.size() < copied.size()) details.append(Out.value(String.join(", ", labels))).append(Out.punct(": "));
            details.append(Out.text(note.getKey()));
            anyNote = true;
        }

        MutableComponent msg = Out.header(what);
        if (!copied.isEmpty()) msg.append(Out.punct(" → ")).append(Out.value(String.join(", ", copied)));
        if (anyNote) {
            MutableComponent hover = details;
            msg.append(Out.sep()).append(Out.muted("details").withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover))));
        }
        if (!skipped.isEmpty()) msg.append(Component.literal("\n  ")).append(Out.kv("Skipped", Out.muted(String.join(", ", skipped))));
        if (report.dir() != null && report.wrote()) {
            Path dir = report.dir();
            String shown = CopyStore.root().relativize(dir).toString().replace('\\', '/');
            MutableComponent link = Out.value(shown).withStyle(s -> s
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenFile(dir.toFile()))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(dir.toAbsolutePath().toString()))));
            msg.append(Component.literal("\n  ")).append(Out.kv("Saved to", link));
        }
        return msg;
    }
}

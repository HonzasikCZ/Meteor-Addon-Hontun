package cz.honzasik.hontun.copy.pack;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.Copier;
import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.PackSeen;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

public final class PackCopy {
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final int MAX_NAME = 32;
    private static final int MAX_VANILLA = 4 << 20;
    private static final String ASSETS = "assets/minecraft/";

    public record Result(String what, Copier.Report report, String error) {}

    private PackCopy() {}

    public static List<ResourcePackInfo.Pack> loaded() {
        List<ResourcePackInfo.Pack> out = new ArrayList<>();
        for (ResourcePackInfo.Pack p : ResourcePackInfo.packs()) if (p.state() == ResourcePackInfo.State.LOADED && !p.popped()) out.add(p);
        return out;
    }

    public static boolean start(List<ResourcePackInfo.Pack> packs, List<Target> targets, Consumer<Result> done) {
        if (!RUNNING.compareAndSet(false, true)) return false;
        Path dir = CopyStore.serverDir(CopyStore.saveKey());
        String server = CopyStore.serverKey().replaceFirst("_\\d{1,5}$", "");
        String clean = Namer.clean(server), name = PackExport.safe(clean.length() > MAX_NAME ? Namer.clean(clean.substring(0, MAX_NAME)) : clean);
        PackResources vanilla = Minecraft.getInstance().getResourceManager().listPacks().filter(p -> p.packId().equals("vanilla")).findFirst().orElse(null);
        List<PackSeen.Item> seen = PackSeen.items();
        Thread thread = new Thread(() -> run(packs, targets, dir, name, game(vanilla), seen, done), "Hontun pack copy");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        return true;
    }

    private static void run(List<ResourcePackInfo.Pack> packs, List<Target> targets, Path dir, String name, Function<String, byte[]> game,
                            List<PackSeen.Item> seen, Consumer<Result> done) {
        Result result;
        try {
            List<Path> files = new ArrayList<>();
            for (ResourcePackInfo.Pack p : packs) files.add(file(p));
            PackExport.Result r = PackExport.run(files, name, targets, dir, game, seen);
            if (r.error() != null) Hontun.LOG.warn("[Hontun] Copying the resource pack failed for one config", r.error());
            result = new Result(what(r), new Copier.Report(r.outputs(), dir, null, true, List.of()), null);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Copying the resource pack failed", t);
            result = new Result(null, null, PackScan.shown(t instanceof IOException && t.getMessage() != null ? t.getMessage() : t.toString()));
        }
        RUNNING.set(false);
        Result r = result;
        Minecraft.getInstance().execute(() -> {
            try {
                done.accept(r);
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Showing the copied resource pack failed", t);
            }
        });
    }

    private static Path file(ResourcePackInfo.Pack p) throws IOException, InterruptedException {
        PackScan.Result r = PackScan.get(p.url(), p.hash());
        if (r == null || r.state() == PackScan.State.FAILED) {
            PackScan.check(p.id(), p.url(), p.hash());
            r = PackScan.get(p.url(), p.hash());
        }
        while (r != null && (r.state() == PackScan.State.QUEUED || r.state() == PackScan.State.DOWNLOADING)) {
            Thread.sleep(100L);
            r = PackScan.get(p.url(), p.hash());
        }
        if (r == null || r.state() != PackScan.State.DONE || r.localPath() == null) throw new IOException(r == null ? "the pack file is missing" : PackScan.shown(r.error()));
        Path file = Path.of(r.localPath());
        if (!Files.isRegularFile(file)) throw new IOException("the pack file is missing");
        return file;
    }

    private static Function<String, byte[]> game(PackResources vanilla) {
        return path -> {
            Identifier id = path.startsWith(ASSETS) ? Identifier.tryBuild("minecraft", path.substring(ASSETS.length())) : null;
            IoSupplier<InputStream> open = id == null || vanilla == null ? null : vanilla.getResource(PackType.CLIENT_RESOURCES, id);
            if (open == null) return null;
            try (InputStream in = open.get()) {
                return in.readNBytes(MAX_VANILLA);
            } catch (IOException e) {
                return null;
            }
        };
    }

    private static String what(PackExport.Result r) {
        List<String> parts = new ArrayList<>();
        if (r.items() > 0) parts.add(PackExport.count(r.items(), "item"));
        if (r.glyphs() > 0) parts.add(PackExport.count(r.glyphs(), "glyph"));
        if (r.blocks() > 0) parts.add(PackExport.count(r.blocks(), "block"));
        if (parts.isEmpty()) return "Resource pack copied";
        String last = parts.removeLast();
        return (parts.isEmpty() ? last : String.join(", ", parts) + " and " + last) + " copied";
    }
}

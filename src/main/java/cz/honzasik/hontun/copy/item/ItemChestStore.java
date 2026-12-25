package cz.honzasik.hontun.copy.item;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.inspect.Out;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

final class ItemChestStore {
    static final int PAGES = 100;
    static final int MAX_PAGE_NAME_LENGTH = 64;

    private static final String PAGE_PREFIX = "page";
    private static final String PAGE_SUFFIX = ".nbt";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long FILE_LISTING_TTL_MILLIS = 2000;

    record Session(ClientPacketListener connection, HolderLookup.Provider registries) {}

    private final Path folder;
    private final Path namesFile;
    private final Path lastFile;
    private final PageLock lock = new PageLock();
    private final ExecutorService io;

    private final Map<Integer, ItemChestPage> cache = new HashMap<>();
    private volatile Session session;

    private final Map<String, Integer> nameToPage = new LinkedHashMap<>();
    private final Map<Integer, String> pageToName = new HashMap<>();

    private final Object saveLock = new Object();
    private final Map<Integer, CompoundTag> pendingSaves = new HashMap<>();
    private final Map<Integer, CompletableFuture<Void>> runningSaves = new HashMap<>();

    private final Object lastWriteLock = new Object();
    private final AtomicReference<CompoundTag> pendingLast = new AtomicReference<>();
    private CompoundTag lastTag;
    private boolean lastTagRead;
    private ItemStack lastStack = ItemStack.EMPTY;
    private Session lastSession;

    private volatile long fileListingTime;
    private volatile TreeSet<Integer> fileListing = new TreeSet<>();
    private volatile boolean warnedAboutCorruption;

    ItemChestStore(Path folder) {
        this.folder = folder;
        this.namesFile = folder.resolve("page_names.json");
        this.lastFile = folder.resolve("last.nbt");
        this.io = Executors.newFixedThreadPool(2, daemonFactory());
        loadNames();
    }

    private static ThreadFactory daemonFactory() {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "Hontun-ItemChest-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    Path folder() {
        return folder;
    }

    Session session() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (mc.player == null || connection == null) {
            endSession();
            return null;
        }
        Session current = session;
        if (current != null && current.connection() == connection) return current;
        current = new Session(connection, connection.registryAccess());
        synchronized (cache) {
            cache.clear();
            session = current;
        }
        preload(current);
        warnIfCorrupt();
        return current;
    }

    void endSession() {
        if (session == null) return;
        synchronized (cache) {
            session = null;
            cache.clear();
        }
    }

    boolean isBusy(int page) {
        synchronized (saveLock) {
            if (pendingSaves.containsKey(page) || runningSaves.containsKey(page)) return true;
        }
        return lock.isBusy(page);
    }

    void shutdown() {
        synchronized (cache) {
            session = null;
            cache.clear();
        }
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) Hontun.LOG.warn("[Hontun] The item chest did not finish saving in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    ItemChestPage cachedOrNull(int page) {
        synchronized (cache) {
            return cache.get(page);
        }
    }

    private void cachePut(Session owner, int page, ItemChestPage contents) {
        synchronized (cache) {
            if (session == owner) cache.put(page, contents);
        }
    }

    private void invalidate(Session owner, int page) {
        synchronized (cache) {
            if (session == owner) cache.remove(page);
        }
    }

    CompletableFuture<ItemChestPage> getPage(int page) {
        Session owner = session();
        if (owner == null) return CompletableFuture.completedFuture(ItemChestPage.unloaded());
        ItemChestPage cached = cachedOrNull(page);
        if (cached != null && cached.isLoaded()) return CompletableFuture.completedFuture(cached);
        try {
            return CompletableFuture.supplyAsync(() -> loadLocked(page, owner), io);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.completedFuture(ItemChestPage.unloaded());
        }
    }

    CompletableFuture<ItemChestPage> reloadPage(int page) {
        Session owner = session();
        if (owner == null) return CompletableFuture.completedFuture(ItemChestPage.unloaded());
        CompletableFuture<Void> inFlight;
        synchronized (saveLock) {
            inFlight = runningSaves.get(page);
        }
        CompletableFuture<Void> flushed = inFlight == null
            ? CompletableFuture.completedFuture(null)
            : inFlight.exceptionally(error -> null);
        try {
            return flushed.thenApplyAsync(ignored -> {
                invalidate(owner, page);
                return loadLocked(page, owner);
            }, io);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.completedFuture(ItemChestPage.unloaded());
        }
    }

    private ItemChestPage loadLocked(int page, Session owner) {
        lock.lock(page);
        try {
            if (session != owner) return ItemChestPage.unloaded();
            ItemChestPage cached = cachedOrNull(page);
            if (cached != null && cached.isLoaded()) return cached;
            CompoundTag pending;
            synchronized (saveLock) {
                pending = pendingSaves.get(page);
            }
            ItemChestPage contents = pending != null ? decode(page, pending, owner.registries()) : readPage(page, owner.registries());
            cachePut(owner, page, contents);
            return contents;
        } catch (Exception e) {
            Hontun.LOG.error("[Hontun] Error loading item chest page {}", page + 1, e);
            ItemChestPage fallback = backupCorruptPage(page, e) ? ItemChestPage.empty() : ItemChestPage.notReadable();
            cachePut(owner, page, fallback);
            return fallback;
        } finally {
            lock.unlock(page);
        }
    }

    boolean savePage(int page, ItemChestPage contents) {
        if (!contents.isWritable()) return false;
        Session owner = session();
        if (owner == null) return false;
        CompoundTag root;
        try {
            root = encode(contents, owner.registries());
        } catch (RuntimeException e) {
            Hontun.LOG.error("[Hontun] Could not encode item chest page {}", page + 1, e);
            ItemChest.say(Component.literal("Could not save item chest page " + (page + 1) + ", see the log.").withStyle(ChatFormatting.RED));
            return false;
        }
        cachePut(owner, page, contents);
        invalidateFileListing();
        boolean start;
        synchronized (saveLock) {
            pendingSaves.put(page, root);
            start = !runningSaves.containsKey(page);
            if (start) runningSaves.put(page, new CompletableFuture<>());
        }
        if (start) runIo(() -> drainSaves(page));
        return true;
    }

    private void drainSaves(int page) {
        boolean done = false;
        CompletableFuture<Void> finished = null;
        while (!done) {
            lock.lock(page);
            try {
                CompoundTag root;
                synchronized (saveLock) {
                    root = pendingSaves.remove(page);
                    if (root == null) {
                        done = true;
                        finished = runningSaves.remove(page);
                    }
                }
                if (root != null) writePage(page, root);
            } catch (Throwable e) {
                Hontun.LOG.error("[Hontun] Error saving item chest page {}", page + 1, e);
                ItemChest.say(Component.literal("Could not save item chest page " + (page + 1) + ", see the log.").withStyle(ChatFormatting.RED));
            } finally {
                lock.unlock(page);
            }
        }
        invalidateFileListing();
        if (finished != null) finished.complete(null);
    }

    private void runIo(Runnable task) {
        try {
            io.execute(task);
        } catch (RejectedExecutionException e) {
            task.run();
        }
    }

    private void preload(Session owner) {
        try {
            io.execute(() -> {
                for (int page = 0; page < PAGES && session == owner; page++) loadLocked(page, owner);
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    private Path pageFile(int page) {
        return folder.resolve(PAGE_PREFIX + page + PAGE_SUFFIX);
    }

    private ItemChestPage readPage(int page, HolderLookup.Provider registries) throws IOException {
        Path file = pageFile(page);
        if (!Files.exists(file)) return ItemChestPage.empty();
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        return decode(page, root, registries);
    }

    private static ItemChestPage decode(int page, CompoundTag root, HolderLookup.Provider registries) {
        int currentVersion = ItemNbt.dataVersion();
        int dataVersion = root.getIntOr("DataVersion", currentVersion);
        if (dataVersion > currentVersion) {
            Hontun.LOG.warn("[Hontun] Item chest page {} was written by a newer Minecraft version ({} > {})", page + 1, dataVersion, currentVersion);
            return ItemChestPage.fromNewerVersion();
        }

        ItemStack[] items = ItemChestPage.emptyItems();
        Map<Integer, CompoundTag> unreadable = new HashMap<>();
        RegistryOps<Tag> ops = ItemNbt.ops(registries);
        ListTag list = root.getListOrEmpty("items");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompoundOrEmpty(i);
            int slot = entry.getIntOr("slot", i);
            CompoundTag itemTag = entry.getCompound("item").orElse(entry);
            if (slot < 0 || slot >= ItemChestPage.SIZE || itemTag.isEmpty()) continue;

            CompoundTag stripped = itemTag.copy();
            stripped.remove("slot");
            stripped.remove("dynamic");
            if (dataVersion < currentVersion) stripped = ItemNbt.update(stripped, dataVersion, currentVersion);

            Optional<ItemStack> stack = ItemNbt.tryLoad(stripped, ops);
            if (stack.isPresent()) items[slot] = stack.get();
            else unreadable.put(slot, stripped);
        }
        if (!unreadable.isEmpty()) {
            Hontun.LOG.warn("[Hontun] Item chest page {} has {} item(s) that cannot be read here", page + 1, unreadable.size());
        }
        return new ItemChestPage(items, unreadable, ItemChestPage.Status.OK);
    }

    private static CompoundTag encode(ItemChestPage contents, HolderLookup.Provider registries) {
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", ItemNbt.dataVersion());
        RegistryOps<Tag> ops = ItemNbt.ops(registries);
        ListTag list = new ListTag();
        for (int slot = 0; slot < ItemChestPage.SIZE; slot++) {
            CompoundTag itemTag = contents.unreadable().get(slot);
            if (itemTag == null) {
                ItemStack stack = contents.items()[slot];
                if (stack.isEmpty()) continue;
                itemTag = ItemNbt.save(stack, ops);
            } else {
                itemTag = itemTag.copy();
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("slot", slot);
            entry.put("item", itemTag);
            list.add(entry);
        }
        root.put("items", list);
        return root;
    }

    private void writePage(int page, CompoundTag root) throws IOException {
        Path file = pageFile(page);
        if (root.getListOrEmpty("items").isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        writeAtomically(root, file, folder.resolve(PAGE_PREFIX + page + ".tmp"));
    }

    private void writeAtomically(CompoundTag root, Path file, Path temp) throws IOException {
        Files.createDirectories(folder);
        try {
            NbtIo.writeCompressed(root, temp);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    ItemChest.Stored add(ItemStack stack) {
        return add(stack, true);
    }

    ItemChest.Stored keep(ItemStack stack) {
        return add(stack, false);
    }

    private ItemChest.Stored add(ItemStack stack, boolean remember) {
        Session owner = session();
        if (owner == null) return ItemChest.Stored.failed("Join a world first.");
        ItemStack copy = stack.copy();
        CompoundTag itemTag;
        try {
            itemTag = ItemNbt.save(copy, ItemNbt.ops(owner.registries()));
        } catch (RuntimeException e) {
            Hontun.LOG.warn("[Hontun] Could not store {} in the item chest: {}", copy, e.toString());
            return ItemChest.Stored.failed(ItemNbt.tooManyInside(copy)
                ? "An item inside holds more than 99, so this item can't be saved."
                : "This item could not be saved, see the log.");
        }
        boolean loading = false;
        for (int page = 0; page < PAGES; page++) {
            ItemChestPage contents = cachedOrNull(page);
            if (contents == null || !contents.isLoaded()) {
                if (remember) return ItemChest.Stored.failed("The item chest is still loading, try again in a moment.");
                loading = true;
                continue;
            }
            if (!contents.isWritable()) continue;
            int slot = contents.freeSlot();
            if (slot < 0) continue;
            ItemStack[] items = contents.copyItems();
            items[slot] = copy.copy();
            if (!savePage(page, new ItemChestPage(items, contents.unreadable(), ItemChestPage.Status.OK))) {
                return ItemChest.Stored.failed("This item could not be saved, see the log.");
            }
            ItemChestScreen.refresh(page);
            if (remember) rememberLast(owner, copy, itemTag);
            return ItemChest.Stored.at(page + 1, slot + 1);
        }
        return ItemChest.Stored.failed(loading ? "The item chest is still loading." : "The item chest is full.");
    }

    ItemStack last() {
        Session owner = session();
        if (!lastTagRead) {
            lastTag = readLast();
            lastTagRead = true;
        }
        if (owner == null || owner != lastSession) {
            lastSession = owner;
            lastStack = ItemStack.EMPTY;
            if (owner != null && lastTag != null) lastStack = ItemNbt.tryLoad(lastTag, ItemNbt.ops(owner.registries())).orElse(ItemStack.EMPTY);
        }
        return lastStack.copy();
    }

    private void rememberLast(Session owner, ItemStack stack, CompoundTag itemTag) {
        lastTag = itemTag;
        lastTagRead = true;
        lastStack = stack.copy();
        lastSession = owner;
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", ItemNbt.dataVersion());
        root.put("item", itemTag.copy());
        if (pendingLast.getAndSet(root) == null) runIo(this::drainLast);
    }

    private void drainLast() {
        synchronized (lastWriteLock) {
            CompoundTag root;
            while ((root = pendingLast.getAndSet(null)) != null) {
                try {
                    writeAtomically(root, lastFile, folder.resolve("last.tmp"));
                } catch (IOException | RuntimeException e) {
                    Hontun.LOG.warn("[Hontun] Could not save the last copied item: {}", e.toString());
                }
            }
        }
    }

    private CompoundTag readLast() {
        if (!Files.isRegularFile(lastFile)) return null;
        try {
            CompoundTag root = NbtIo.readCompressed(lastFile, NbtAccounter.unlimitedHeap());
            int currentVersion = ItemNbt.dataVersion();
            int dataVersion = root.getIntOr("DataVersion", currentVersion);
            if (dataVersion > currentVersion) return null;
            CompoundTag itemTag = root.getCompound("item").orElse(null);
            if (itemTag == null || itemTag.isEmpty()) return null;
            return dataVersion < currentVersion ? ItemNbt.update(itemTag, dataVersion, currentVersion) : itemTag;
        } catch (IOException | RuntimeException e) {
            Hontun.LOG.warn("[Hontun] Could not read the last copied item: {}", e.toString());
            return null;
        }
    }

    private void loadNames() {
        nameToPage.clear();
        pageToName.clear();
        if (!Files.exists(namesFile)) return;
        try (Reader reader = Files.newBufferedReader(namesFile, StandardCharsets.UTF_8)) {
            Map<String, Integer> loaded = GSON.fromJson(reader, new TypeToken<Map<String, Integer>>() {}.getType());
            if (loaded != null) {
                loaded.forEach((name, page) -> {
                    if (name != null && page != null && page >= 0) {
                        nameToPage.put(name, page);
                        pageToName.put(page, name);
                    }
                });
            }
        } catch (Exception e) {
            Hontun.LOG.error("[Hontun] Could not read the item chest page names", e);
            try {
                Files.move(namesFile, folder.resolve("page_names.broken.json"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
        }
    }

    private void saveNames() {
        try {
            Files.createDirectories(folder);
            Path temp = folder.resolve("page_names.tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                JsonObject object = new JsonObject();
                nameToPage.forEach(object::addProperty);
                GSON.toJson(object, writer);
            }
            Files.move(temp, namesFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Hontun.LOG.error("[Hontun] Could not save the item chest page names", e);
        }
    }

    synchronized String nameOf(int page) {
        return pageToName.getOrDefault(page, "");
    }

    synchronized boolean isNameTakenByOther(String name, int page) {
        Integer owner = nameToPage.get(name);
        return owner != null && owner != page;
    }

    static boolean isNumericName(String name) {
        if (name == null || name.isEmpty()) return false;
        for (int i = 0; i < name.length(); i++) {
            if (!Character.isDigit(name.charAt(i))) return false;
        }
        return true;
    }

    synchronized boolean setName(int page, String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.length() > MAX_PAGE_NAME_LENGTH) name = name.substring(0, MAX_PAGE_NAME_LENGTH);
        if (Objects.equals(nameOf(page), name)) return true;
        if (isNumericName(name)) return false;
        if (!name.isEmpty() && isNameTakenByOther(name, page)) return false;

        String previous = pageToName.remove(page);
        if (previous != null) nameToPage.remove(previous);
        if (!name.isEmpty()) {
            nameToPage.put(name, page);
            pageToName.put(page, name);
        }
        saveNames();
        return true;
    }

    int[] nearestPagesOfInterest(int page) {
        TreeSet<Integer> interesting = new TreeSet<>();
        for (Integer stored : listStoredPages()) {
            if (stored < PAGES) interesting.add(stored);
        }
        synchronized (this) {
            for (Integer named : pageToName.keySet()) {
                if (named < PAGES) interesting.add(named);
            }
        }
        Integer previous = interesting.lower(page);
        Integer next = interesting.higher(page);
        return new int[] {previous == null ? -1 : previous, next == null ? -1 : next};
    }

    private TreeSet<Integer> listStoredPages() {
        long now = System.currentTimeMillis();
        if (now - fileListingTime < FILE_LISTING_TTL_MILLIS) return fileListing;

        TreeSet<Integer> pages = new TreeSet<>();
        if (Files.isDirectory(folder)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, PAGE_PREFIX + "*" + PAGE_SUFFIX)) {
                for (Path path : stream) {
                    Integer page = parsePageNumber(path.getFileName().toString());
                    if (page != null) pages.add(page);
                }
            } catch (IOException e) {
                Hontun.LOG.warn("[Hontun] Could not list the item chest folder: {}", e.toString());
            }
        }
        fileListing = pages;
        fileListingTime = now;
        return pages;
    }

    private void invalidateFileListing() {
        fileListingTime = 0;
    }

    private static Integer parsePageNumber(String fileName) {
        if (!fileName.startsWith(PAGE_PREFIX) || !fileName.endsWith(PAGE_SUFFIX)) return null;
        String digits = fileName.substring(PAGE_PREFIX.length(), fileName.length() - PAGE_SUFFIX.length());
        if (digits.isEmpty() || digits.length() > 9) return null;
        for (int i = 0; i < digits.length(); i++) {
            if (!Character.isDigit(digits.charAt(i))) return null;
        }
        return Integer.valueOf(digits);
    }

    private boolean backupCorruptPage(int page, Exception cause) {
        Path file = pageFile(page);
        if (!Files.exists(file)) return true;
        if (cause instanceof FileSystemException) return false;
        Path backup = folder.resolve("corrupt_" + PAGE_PREFIX + page + "_" + System.currentTimeMillis() + PAGE_SUFFIX);
        try {
            Files.move(file, backup);
            warnCorrupt();
            return true;
        } catch (IOException e) {
            Hontun.LOG.error("[Hontun] Could not back up the corrupt item chest page {}", page + 1, e);
            return false;
        }
    }

    void warnIfCorrupt() {
        if (warnedAboutCorruption || !Files.isDirectory(folder)) return;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "corrupt_*")) {
            if (stream.iterator().hasNext()) warnCorrupt();
        } catch (IOException e) {
            Hontun.LOG.warn("[Hontun] Could not check the item chest folder for corrupt pages: {}", e.toString());
        }
    }

    private void warnCorrupt() {
        warnedAboutCorruption = true;
        Path dir = folder.toAbsolutePath();
        ItemChest.say(Component.literal("Some item chest pages could not be read and were backed up separately. ")
            .withStyle(ChatFormatting.RED)
            .append(Out.value("Open the folder").withStyle(style -> style
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenFile(dir.toFile()))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(dir.toString()))))));
    }
}

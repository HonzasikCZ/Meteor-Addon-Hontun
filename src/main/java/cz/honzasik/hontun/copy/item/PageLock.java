package cz.honzasik.hontun.copy.item;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

final class PageLock {
    private static final class Entry {
        private final ReentrantLock lock = new ReentrantLock(true);
        private int refs;
    }

    private final Map<Integer, Entry> entries = new HashMap<>();

    void lock(int page) {
        Entry entry;
        synchronized (entries) {
            entry = entries.computeIfAbsent(page, key -> new Entry());
            entry.refs++;
        }
        entry.lock.lock();
    }

    void unlock(int page) {
        Entry entry;
        synchronized (entries) {
            entry = entries.get(page);
        }
        if (entry == null) throw new IllegalMonitorStateException("Page " + page + " is not locked");
        entry.lock.unlock();
        synchronized (entries) {
            if (--entry.refs <= 0) entries.remove(page);
        }
    }

    boolean isBusy(int page) {
        synchronized (entries) {
            Entry entry = entries.get(page);
            return entry != null && entry.refs > 0;
        }
    }
}

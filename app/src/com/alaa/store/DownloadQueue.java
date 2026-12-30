package com.alaa.store;

import java.util.ArrayList;
import java.util.List;

/**
 * FIFO download queue with at most one active item.
 * Survives screen changes because the activity owns this object, not a view.
 */
public final class DownloadQueue {

    public static final int QUEUED = 0;
    public static final int DOWNLOADING = 1;
    public static final int VERIFYING = 2;
    public static final int INSTALLING = 3;
    public static final int DONE = 4;
    public static final int FAILED = 5;
    public static final int CANCELLED = 6;

    public static final class Item {
        public final AppEntry entry;
        public int state;
        public long done;
        public long total;
        public String errorCode;

        Item(AppEntry entry) {
            this.entry = entry;
            this.state = QUEUED;
            this.total = entry != null ? entry.sizeBytes : 0L;
        }

        public int percent() {
            if (total <= 0) {
                return 0;
            }
            long p = done * 100L / total;
            if (p < 0) return 0;
            if (p > 100) return 100;
            return (int) p;
        }

        public boolean isActive() {
            return state == DOWNLOADING || state == VERIFYING || state == INSTALLING;
        }

        public boolean isFinished() {
            return state == DONE || state == FAILED || state == CANCELLED;
        }
    }

    private final List<Item> items = new ArrayList<Item>();

    public synchronized Item enqueue(AppEntry entry) {
        if (entry == null) {
            return null;
        }
        Item existing = findOpen(entry.id);
        if (existing != null) {
            return existing;
        }
        Item item = new Item(entry);
        items.add(item);
        return item;
    }

    public synchronized Item find(String entryId) {
        if (entryId == null) {
            return null;
        }
        for (int i = items.size() - 1; i >= 0; i--) {
            if (entryId.equals(items.get(i).entry.id)) {
                return items.get(i);
            }
        }
        return null;
    }

    public synchronized Item findOpen(String entryId) {
        Item item = find(entryId);
        if (item != null && !item.isFinished()) {
            return item;
        }
        return null;
    }

    public synchronized Item active() {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isActive()) {
                return items.get(i);
            }
        }
        return null;
    }

    /** Next queued item, or null if something is already active. */
    public synchronized Item startNext() {
        if (active() != null) {
            return null;
        }
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.state == QUEUED) {
                item.state = DOWNLOADING;
                return item;
            }
        }
        return null;
    }

    public synchronized boolean cancel(String entryId) {
        Item item = findOpen(entryId);
        if (item == null) {
            return false;
        }
        item.state = CANCELLED;
        return true;
    }

    public synchronized void mark(String entryId, int state, String errorCode) {
        Item item = find(entryId);
        if (item == null) {
            return;
        }
        item.state = state;
        item.errorCode = errorCode;
    }

    public synchronized void progress(String entryId, long done, long total) {
        Item item = find(entryId);
        if (item == null) {
            return;
        }
        item.done = done;
        if (total > 0) {
            item.total = total;
        }
    }

    public synchronized Item retry(String entryId) {
        Item item = find(entryId);
        if (item == null || item.state != FAILED) {
            return null;
        }
        item.state = QUEUED;
        item.done = 0;
        item.errorCode = null;
        return item;
    }

    public synchronized List<Item> snapshot() {
        return new ArrayList<Item>(items);
    }

    public synchronized int openCount() {
        int n = 0;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).isFinished()) {
                n++;
            }
        }
        return n;
    }

    public synchronized boolean hasActiveOrQueued() {
        return openCount() > 0;
    }

    public synchronized void clearFinished() {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).isFinished()) {
                items.remove(i);
            }
        }
    }
}

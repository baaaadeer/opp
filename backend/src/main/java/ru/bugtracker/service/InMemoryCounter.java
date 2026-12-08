package ru.bugtracker.service;

import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class InMemoryCounter {

    private static final long CLEANUP_INTERVAL_MINUTES = 5;
    private static final long TTL_MINUTES = 10;

    private record AtomicLongEntry(AtomicInteger value, long lastAccessed) {}

    private final ConcurrentHashMap<String, AtomicLongEntry> store = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "counter-cleanup");
        t.setDaemon(true);
        return t;
    });

    public InMemoryCounter() {
        scheduler.scheduleWithFixedDelay(this::cleanup, CLEANUP_INTERVAL_MINUTES, CLEANUP_INTERVAL_MINUTES, TimeUnit.MINUTES);
    }

    public int incrementAndGet(String key) {
        long now = System.currentTimeMillis();
        return store.compute(key, (k, entry) -> {
            if (entry == null) {
                return new AtomicLongEntry(new AtomicInteger(1), now);
            }
            entry.value.incrementAndGet();
            return new AtomicLongEntry(entry.value, now);
        }).value.get();
    }

    public int get(String key) {
        AtomicLongEntry entry = store.get(key);
        return entry != null ? entry.value.get() : 0;
    }

    private void cleanup() {
        long cutoff = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(TTL_MINUTES);
        store.entrySet().removeIf(e -> e.getValue().lastAccessed < cutoff);
    }
}

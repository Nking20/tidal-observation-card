package com.trs.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Bounded, ordered disk writer. No player, world, or registry objects cross into this thread. */
public final class AnalyticsWriter implements AutoCloseable {
    private static final String HEADER = "uuid,player,observe,redeem,abandon,spin,last_seen\n";
    private final Path statsFile;
    private final Path observationsFile;
    private final Consumer<IOException> errors;
    private final Map<UUID, String> rows;
    private final ArrayBlockingQueue<Entry> queue = new ArrayBlockingQueue<>(4096);
    private final Thread worker;
    private volatile boolean closing;
    private long lastError;

    public AnalyticsWriter(Path statsFile, Path observationsFile, Map<UUID, String> initial,
                           Consumer<IOException> errors) {
        this.statsFile = statsFile;
        this.observationsFile = observationsFile;
        this.rows = new HashMap<>(initial);
        this.errors = errors;
        worker = new Thread(this::run, "TRS-analytics");
        worker.setDaemon(true);
        worker.start();
    }

    public synchronized boolean append(UUID player, String statsRow, String observation) {
        return !closing && queue.offer(new Entry(player, statsRow, observation));
    }

    private void run() {
        StringBuilder pending = new StringBuilder();
        ArrayList<Entry> batch = new ArrayList<>(128);
        boolean dirty = false;
        long lastFlush = System.nanoTime();
        try {
            while (!closing || !queue.isEmpty() || pending.length() > 0) {
                if (pending.length() == 0) {
                    Entry first = queue.poll(250, TimeUnit.MILLISECONDS);
                    if (first != null) {
                        batch.clear();
                        batch.add(first);
                        queue.drainTo(batch, 127);
                        for (Entry entry : batch) {
                            rows.put(entry.player(), entry.statsRow());
                            pending.append(entry.observation());
                        }
                        dirty = true;
                    }
                }
                if (pending.length() > 0) {
                    try {
                        Files.writeString(observationsFile, pending, StandardCharsets.UTF_8,
                                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        pending.setLength(0);
                    } catch (IOException error) {
                        report(error);
                        if (closing) break;
                        Thread.sleep(500L);
                        continue;
                    }
                }
                if (dirty && ((closing && queue.isEmpty()) || System.nanoTime() - lastFlush >= TimeUnit.SECONDS.toNanos(5))) {
                    try {
                        writeStats();
                        dirty = false;
                        lastFlush = System.nanoTime();
                    } catch (IOException error) {
                        report(error);
                    }
                }
            }
            if (dirty) {
                try { writeStats(); } catch (IOException error) { report(error); }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            report(new IOException("TRS analytics writer interrupted", interrupted));
        }
    }

    private void writeStats() throws IOException {
        StringBuilder text = new StringBuilder(HEADER);
        rows.values().forEach(row -> text.append(row).append('\n'));
        Path temporary = Files.createTempFile(statsFile.getParent(), "trs-stats-", ".tmp");
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, statsFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, statsFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void report(IOException error) {
        long now = System.nanoTime();
        if (lastError == 0L || now - lastError >= TimeUnit.SECONDS.toNanos(5)) {
            lastError = now;
            errors.accept(error);
        }
    }

    @Override
    public void close() {
        synchronized (this) {
            closing = true;
        }
        try {
            worker.join(5000L);
            if (worker.isAlive()) errors.accept(new IOException("TRS analytics shutdown flush timed out"));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private record Entry(UUID player, String statsRow, String observation) {}
}

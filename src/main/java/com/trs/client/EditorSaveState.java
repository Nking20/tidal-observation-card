package com.trs.client;

import java.util.concurrent.atomic.AtomicLong;

/** Tracks draft ownership independently from GUI widgets and network delivery order. */
public final class EditorSaveState {
    private static final AtomicLong NEXT_REQUEST = new AtomicLong();
    private String revision;
    private boolean dirty;
    private long pending;

    public EditorSaveState(String revision) { this.revision = revision; }
    public boolean isDirty() { return dirty; }
    public boolean isPending() { return pending != 0L; }
    public void markDirty() { dirty = true; }

    public Attempt beginSave() {
        if (isPending()) throw new IllegalStateException("Save already in progress");
        pending = NEXT_REQUEST.incrementAndGet();
        return new Attempt(pending, revision);
    }

    public boolean complete(long requestId, boolean success, String newRevision) {
        if (pending == 0L || pending != requestId) return false;
        pending = 0L;
        if (success) {
            revision = newRevision;
            dirty = false;
        }
        return true;
    }

    public record Attempt(long id, String revision) {}
}

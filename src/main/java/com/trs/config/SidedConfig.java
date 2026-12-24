package com.trs.config;

import java.util.Objects;

/** Keeps authoritative settings independent from a remote server's display snapshot. */
public final class SidedConfig<T> {
    private volatile T local;
    private volatile T remote;

    public SidedConfig() {}

    public SidedConfig(T local) {
        setLocal(local);
    }

    public void setLocal(T value) { local = Objects.requireNonNull(value); }
    public void setRemote(T value) { remote = Objects.requireNonNull(value); }
    public void clearRemote() { remote = null; }

    public T get(boolean remoteView) {
        T snapshot = remoteView ? remote : null;
        return snapshot != null ? snapshot : Objects.requireNonNull(local, "Configuration not loaded");
    }
}

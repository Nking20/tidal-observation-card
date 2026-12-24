package com.trs.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SidedConfigTest {
    @Test
    void remoteServerCannotChangeIntegratedServerSettings() {
        SidedConfig<String> settings = new SidedConfig<>("local");
        settings.setRemote("server");
        assertEquals("server", settings.get(true));
        assertEquals("local", settings.get(false));
        settings.clearRemote();
        assertEquals("local", settings.get(true));
    }

    @Test
    void localReloadKeepsConnectedServersDisplaySnapshot() {
        SidedConfig<String> settings = new SidedConfig<>("local");
        settings.setRemote("server");
        settings.setLocal("reloaded");
        assertEquals("server", settings.get(true));
        assertEquals("reloaded", settings.get(false));
        settings.clearRemote();
        settings.setRemote("another server");
        assertEquals("another server", settings.get(true));
        assertEquals("reloaded", settings.get(false));
    }
}

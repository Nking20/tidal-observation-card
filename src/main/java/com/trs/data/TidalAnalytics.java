package com.trs.data;

import com.trs.config.TrsSetConfig;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Lightweight server-side analytics for operator commands and export. */
public final class TidalAnalytics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, Stats> STATS = new HashMap<>();
    private static Path statsFile;
    private static Path observationsFile;
    private static boolean loaded;
    private static AnalyticsWriter writer;
    private static long lastQueueWarning;

    private TidalAnalytics() {}

    public static synchronized void init(Path configDir) {
        shutdown();
        STATS.clear();
        lastQueueWarning = 0L;
        Path analyticsDir = configDir.resolve("analytics");
        statsFile = analyticsDir.resolve("player_stats.csv");
        observationsFile = analyticsDir.resolve("observations.csv");
        try {
            Files.createDirectories(analyticsDir);
            ensureHeader(statsFile, "uuid,player,observe,redeem,abandon,spin,last_seen\n");
            ensureHeader(observationsFile, "time,uuid,player,action,mode,card_index,level,item,count,price,spin_hand\n");
            loadStats();
            Map<UUID, String> initial = new HashMap<>();
            STATS.forEach((id, value) -> initial.put(id, statsRow(value)));
            writer = new AnalyticsWriter(statsFile, observationsFile, initial,
                    error -> LOGGER.error("TRS analytics persistence failed; gameplay remains enabled", error));
            loaded = true;
        } catch (IOException e) {
            loaded = true;
            LOGGER.error("TRS analytics persistence is unavailable; gameplay remains enabled", e);
        }
    }

    public static synchronized void recordObserve(ServerPlayer player, int cardIndex, int level, ItemStack stack, int count, int price) {
        Stats stats = stats(player);
        stats.observe++;
        stats.lastSeen = Instant.now().toString();
        appendObservation(player, "observe", cardIndex, level, stack, count, price, -1);
    }

    public static synchronized void recordRedeem(ServerPlayer player, int cardIndex, int level, ItemStack stack, int count, int price) {
        Stats stats = stats(player);
        stats.redeem++;
        stats.lastSeen = Instant.now().toString();
        appendObservation(player, "redeem", cardIndex, level, stack, count, price, -1);
    }

    public static synchronized void recordAbandon(ServerPlayer player, int cardIndex, int level, ItemStack stack, int count) {
        Stats stats = stats(player);
        stats.abandon++;
        stats.lastSeen = Instant.now().toString();
        appendObservation(player, "abandon", cardIndex, level, stack, count, 0, -1);
    }

    public static synchronized void recordSpin(ServerPlayer player, int cardIndex, int level, ItemStack stack, int count, int hand) {
        Stats stats = stats(player);
        stats.spin++;
        stats.lastSeen = Instant.now().toString();
        appendObservation(player, "spin", cardIndex, level, stack, count, 0, hand);
    }

    public static synchronized Stats getStats(ServerPlayer player) {
        return stats(player).copy();
    }

    public static synchronized Path observationsPath() {
        ensureLoaded();
        return observationsFile;
    }

    private static Stats stats(ServerPlayer player) {
        ensureLoaded();
        UUID uuid = player.getUUID();
        Stats stats = STATS.computeIfAbsent(uuid, ignored -> new Stats(uuid, player.getGameProfile().getName()));
        stats.playerName = player.getGameProfile().getName();
        return stats;
    }

    private static void appendObservation(ServerPlayer player, String action, int cardIndex, int level, ItemStack stack, int count, int price, int spinHand) {
        ensureLoaded();
        ResourceLocation id = stack == null || stack.isEmpty()
                ? ResourceLocation.fromNamespaceAndPath("minecraft", "air")
                : BuiltInRegistries.ITEM.getKey(stack.getItem());
        String line = csv(
                Instant.now().toString(),
                player.getUUID().toString(),
                player.getGameProfile().getName(),
                action,
                TrsSetConfig.getObserveMode(),
                Integer.toString(cardIndex),
                Integer.toString(level),
                id.toString(),
                Integer.toString(count),
                Integer.toString(price),
                Integer.toString(spinHand)
        ) + "\n";
        if (writer != null && !writer.append(player.getUUID(), statsRow(stats(player)), line)) {
            long now = System.currentTimeMillis();
            if (now - lastQueueWarning >= 5000L) {
                lastQueueWarning = now;
                LOGGER.warn("TRS analytics queue is full; skipping records to keep the server responsive");
            }
        }
    }

    private static void loadStats() throws IOException {
        STATS.clear();
        List<String> lines = Files.readAllLines(statsFile, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            String[] cols = parseCsvLine(line);
            if (cols.length < 7) continue;
            try {
                UUID uuid = UUID.fromString(cols[0]);
                Stats stats = new Stats(uuid, cols[1]);
                stats.observe = Integer.parseInt(cols[2]);
                stats.redeem = Integer.parseInt(cols[3]);
                stats.abandon = Integer.parseInt(cols[4]);
                stats.spin = Integer.parseInt(cols[5]);
                stats.lastSeen = cols[6];
                STATS.put(uuid, stats);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static String statsRow(Stats stats) {
        return csv(stats.uuid.toString(), stats.playerName, Integer.toString(stats.observe),
                Integer.toString(stats.redeem), Integer.toString(stats.abandon), Integer.toString(stats.spin),
                stats.lastSeen);
    }

    public static synchronized void shutdown() {
        if (writer != null) {
            writer.close();
            writer = null;
        }
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TRS analytics not initialized");
        }
    }

    private static void ensureHeader(Path file, String header) throws IOException {
        if (!Files.exists(file) || Files.size(file) == 0L) {
            Files.writeString(file, header, StandardCharsets.UTF_8);
        }
    }

    private static String csv(String... values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.append(',');
            String value = values[i] == null ? "" : values[i];
            if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0) {
                out.append('"').append(value.replace("\"", "\"\"")).append('"');
            } else {
                out.append(value);
            }
        }
        return out.toString();
    }

    private static String[] parseCsvLine(String line) {
        java.util.ArrayList<String> cols = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                } else {
                    current.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                cols.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        cols.add(current.toString());
        return cols.toArray(String[]::new);
    }

    public static final class Stats {
        public final UUID uuid;
        public String playerName;
        public int observe;
        public int redeem;
        public int abandon;
        public int spin;
        public String lastSeen = "";

        private Stats(UUID uuid, String playerName) {
            this.uuid = uuid;
            this.playerName = playerName;
        }

        private Stats copy() {
            Stats copy = new Stats(uuid, playerName);
            copy.observe = observe;
            copy.redeem = redeem;
            copy.abandon = abandon;
            copy.spin = spin;
            copy.lastSeen = lastSeen;
            return copy;
        }
    }
}

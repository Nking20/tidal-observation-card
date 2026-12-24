package com.trs.data;

import com.trs.reward.SpinRewardPlan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.concurrent.ThreadLocalRandom;

/** The paid session and its deterministic reward plan live in the player's NBT. */
public final class SpinSession {
    public int cardIndex = newToken();
    public final int spinMode;
    public final int moonPhase;
    public final int symbolCount;
    public final SpinRewardPlan rewardPlan;
    public final int entryPaid;
    public final int[] symbols = new int[5];
    public final boolean[] locked = new boolean[5];
    public final boolean[] rollingSlots = new boolean[5];
    public final int[] orbs = new int[4];
    public final int[] orbRanges = new int[4];
    public final boolean[] orbRangeVisible = new boolean[4];
    public int points;
    public int lockActions;
    public int fullRefreshUses;
    public int doubleUses;
    public int tripleUses;
    public int edgeUses;

    public SpinSession(int mode, int moon, int symbolCount, int points, int entryPaid, SpinRewardPlan rewardPlan) {
        this.spinMode = mode;
        this.moonPhase = moon;
        this.symbolCount = symbolCount;
        this.points = points;
        this.entryPaid = entryPaid;
        this.rewardPlan = rewardPlan;
    }

    public static int newToken() {
        return ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", 1);
        tag.putInt("Mode", spinMode);
        tag.putInt("Moon", moonPhase);
        tag.putInt("SymbolCount", symbolCount);
        tag.putInt("Points", points);
        tag.putInt("EntryPaid", entryPaid);
        tag.putIntArray("Symbols", symbols);
        tag.putIntArray("Locked", flags(locked));
        tag.putIntArray("Orbs", orbs);
        tag.putIntArray("Ranges", orbRanges);
        tag.putIntArray("Visible", flags(orbRangeVisible));
        tag.putIntArray("Uses", new int[]{lockActions, fullRefreshUses, doubleUses, tripleUses, edgeUses});
        tag.putIntArray("Rewards", rewardPlan.encode());
        return tag;
    }

    public static SpinSession fromTag(CompoundTag tag) {
        integer(tag, "Version", 1, 1);
        int mode = integer(tag, "Mode", 1, 3);
        int moon = integer(tag, "Moon", 0, 7);
        int count = integer(tag, "SymbolCount", 3, 7);
        int points = integer(tag, "Points", 0, 1998);
        int paid = integer(tag, "EntryPaid", 0, 9999);
        if (!tag.contains("Rewards", Tag.TAG_INT_ARRAY)) throw new IllegalArgumentException("Missing reward plan");
        SpinSession session = new SpinSession(mode, moon, count, points, paid,
                SpinRewardPlan.decode(tag.getIntArray("Rewards")));
        int[] symbols = array(tag, "Symbols", 5, count - 1);
        int[] locked = array(tag, "Locked", 5, 1);
        int[] orbs = array(tag, "Orbs", 4, 4);
        int[] ranges = array(tag, "Ranges", 4, 3);
        int[] visible = array(tag, "Visible", 4, 1);
        int[] uses = array(tag, "Uses", 5, Integer.MAX_VALUE);
        System.arraycopy(symbols, 0, session.symbols, 0, symbols.length);
        System.arraycopy(orbs, 0, session.orbs, 0, orbs.length);
        System.arraycopy(ranges, 0, session.orbRanges, 0, ranges.length);
        for (int i = 0; i < locked.length; i++) session.locked[i] = locked[i] == 1;
        for (int i = 0; i < orbs.length; i++) {
            int maxRange = switch (orbs[i]) { case 1 -> 3; case 2 -> 2; case 3 -> 1; default -> 0; };
            if (ranges[i] > maxRange) throw new IllegalArgumentException("Invalid orb range");
            session.orbRangeVisible[i] = visible[i] == 1;
        }
        session.lockActions = uses[0];
        session.fullRefreshUses = uses[1];
        session.doubleUses = uses[2];
        session.tripleUses = uses[3];
        session.edgeUses = uses[4];
        return session;
    }

    public static int recoverableDebit(CompoundTag tag) {
        if (!tag.contains("EntryPaid", Tag.TAG_INT) || tag.getInt("Version") != 1) return 0;
        int paid = tag.getInt("EntryPaid");
        return paid >= 0 && paid <= 9999 ? paid : 0;
    }

    private static int integer(CompoundTag tag, String key, int min, int max) {
        int value = tag.getInt(key);
        if (!tag.contains(key, Tag.TAG_INT) || value < min || value > max) throw new IllegalArgumentException("Invalid " + key);
        return value;
    }

    private static int[] array(CompoundTag tag, String key, int length, int max) {
        int[] values = tag.getIntArray(key);
        if (values.length != length) throw new IllegalArgumentException("Invalid " + key + " length");
        for (int value : values) {
            if (value < 0 || value > max) throw new IllegalArgumentException("Invalid " + key + " value");
        }
        return values;
    }

    private static int[] flags(boolean[] values) {
        int[] flags = new int[values.length];
        for (int i = 0; i < values.length; i++) flags[i] = values[i] ? 1 : 0;
        return flags;
    }
}

package com.trs.reward;

import java.util.List;
import java.util.Random;

/** A session's immutable reward choices, shared by every preview and settlement. */
public final class SpinRewardPlan {
    private static final Reward EMPTY = new Reward(0, false, 0);
    private final Reward[] rewards = new Reward[7];

    public SpinRewardPlan(List<Integer> levels, Random random) {
        if (levels.size() != rewards.length || levels.get(0) != 0) {
            throw new IllegalArgumentException("Expected seven reward levels starting at zero");
        }
        for (int hand = 0; hand < rewards.length; hand++) {
            int level = levels.get(hand);
            if (level < 0 || level > 5) throw new IllegalArgumentException("Invalid reward level: " + level);
            boolean redeem = hand == 2 || hand == 5 || ((hand == 4 || hand == 6) && random.nextBoolean());
            rewards[hand] = level == 0 ? EMPTY : new Reward(level, redeem, hand >= 4 ? 2 : 1);
        }
    }

    public Reward reward(int hand) {
        if (hand < 0 || hand >= rewards.length) throw new IllegalArgumentException("Invalid spin hand: " + hand);
        return rewards[hand];
    }

    private SpinRewardPlan(int[] encoded) {
        if (encoded.length != rewards.length || encoded[0] != 0) throw new IllegalArgumentException("Invalid spin reward plan");
        for (int hand = 0; hand < encoded.length; hand++) {
            int code = encoded[hand];
            if (code < 0 || code == 1 || code > 11) throw new IllegalArgumentException("Invalid spin reward");
            boolean redeem = (code & 1) != 0;
            if (code != 0 && hand != 4 && hand != 6 && redeem != (hand == 2 || hand == 5)) {
                throw new IllegalArgumentException("Invalid spin reward type");
            }
            rewards[hand] = code == 0 ? EMPTY : new Reward(code >>> 1, redeem, hand >= 4 ? 2 : 1);
        }
    }

    public int[] encode() {
        int[] encoded = new int[rewards.length];
        for (int hand = 0; hand < rewards.length; hand++) {
            Reward reward = rewards[hand];
            encoded[hand] = reward.level() * 2 + (reward.redeem() ? 1 : 0);
        }
        return encoded;
    }

    public static SpinRewardPlan decode(int[] encoded) {
        return new SpinRewardPlan(encoded);
    }

    public record Reward(int level, boolean redeem, int amount) {}
}

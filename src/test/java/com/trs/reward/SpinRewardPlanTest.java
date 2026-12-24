package com.trs.reward;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SpinRewardPlanTest {
    @Test
    void previewsAndSettlementReuseTheSameRandomChoice() {
        CountingRandom random = new CountingRandom();
        SpinRewardPlan plan = new SpinRewardPlan(List.of(0, 1, 2, 3, 4, 5, 5), random);
        SpinRewardPlan.Reward preview = plan.reward(4);
        for (int i = 0; i < 100; i++) {
            assertSame(preview, plan.reward(4));
            assertSame(plan.reward(6), plan.reward(6));
        }
        assertEquals(2, random.choices, "Reading previews must not draw more randomness");
    }

    @Test
    void zeroLevelDisablesRewardEvenForAWinningHand() {
        SpinRewardPlan plan = new SpinRewardPlan(List.of(0, 0, 0, 0, 0, 0, 0), new Random(1));
        for (int hand = 0; hand < 7; hand++) {
            assertEquals(0, plan.reward(hand).level());
            assertEquals(0, plan.reward(hand).amount());
        }
    }

    @Test
    void configurationReloadCannotChangeAnExistingSessionsRewards() {
        List<Integer> levels = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 5));
        SpinRewardPlan plan = new SpinRewardPlan(levels, new Random(1));
        levels.set(4, 0);
        assertEquals(4, plan.reward(4).level());
        assertEquals(2, plan.reward(4).amount());
    }

    @Test
    void ordinaryHandsKeepTheirVoucherTypesAndAmounts() {
        SpinRewardPlan plan = new SpinRewardPlan(List.of(0, 1, 2, 3, 4, 5, 5), new Random(1));
        assertFalse(plan.reward(1).redeem());
        assertFalse(plan.reward(3).redeem());
        assertTrue(plan.reward(2).redeem());
        assertTrue(plan.reward(5).redeem());
        assertEquals(1, plan.reward(2).amount());
        assertEquals(2, plan.reward(5).amount());
        assertThrows(IllegalArgumentException.class, () -> plan.reward(-1));
        assertThrows(IllegalArgumentException.class, () -> plan.reward(7));
    }

    @Test
    void encodedPlanRoundTripsWithoutDrawingAgain() {
        SpinRewardPlan original = new SpinRewardPlan(List.of(0, 1, 2, 3, 4, 5, 5), new Random(8));
        SpinRewardPlan reloaded = SpinRewardPlan.decode(original.encode());
        for (int i = 0; i < 7; i++) assertEquals(original.reward(i), reloaded.reward(i));
        assertThrows(IllegalArgumentException.class, () -> SpinRewardPlan.decode(new int[]{0, 7}));
    }

    private static final class CountingRandom extends Random {
        int choices;

        @Override
        public boolean nextBoolean() {
            return ++choices % 2 == 0;
        }
    }
}

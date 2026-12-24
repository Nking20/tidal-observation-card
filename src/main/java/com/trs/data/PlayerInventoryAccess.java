package com.trs.data;

import com.trs.registry.ModItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

public final class PlayerInventoryAccess {
    private PlayerInventoryAccess() {}

    public static boolean hasObservationCard(Player player) {
        return hasItem(player, ModItems.TIDAL_OBSERVATION_CARD.get());
    }

    public static boolean hasItem(Player player, ItemLike item) {
        return hasMatching(player, stack -> stack.is(item.asItem()));
    }

    public static boolean hasMatching(Player player, Predicate<ItemStack> matcher) {
        return hasMatchingVanilla(player, matcher);
    }

    public static boolean consumeOne(Player player, Predicate<ItemStack> matcher) {
        return !takeOne(player, matcher).isEmpty();
    }

    public static int countMatching(Player player, Predicate<ItemStack> matcher) {
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        return countMatchingVanilla(player, matcher, seen);
    }

    public static int consumeMany(Player player, Predicate<ItemStack> matcher, int amount) {
        if (amount < 0 || countMatching(player, matcher) < amount) return 0;
        int consumed = 0;
        for (int i = 0; i < amount; i++) {
            if (!consumeOne(player, matcher)) {
                return consumed;
            }
            consumed++;
        }
        return consumed;
    }

    private static boolean hasMatchingVanilla(Player player, Predicate<ItemStack> matcher) {
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().armor) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return true;
            }
        }
        return false;
    }

    /** Only owned inventory storage is eligible; result and foreign container slots are excluded. */
    public static ItemStack takeOne(Player player, Predicate<ItemStack> matcher) {
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return takeOne(player, stack);
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return takeOne(player, stack);
            }
        }
        for (ItemStack stack : player.getInventory().armor) {
            if (!stack.isEmpty() && matcher.test(stack)) {
                return takeOne(player, stack);
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack takeOne(Player player, ItemStack stack) {
        ItemStack taken = stack.split(1);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        return taken;
    }

    private static int countMatchingVanilla(Player player, Predicate<ItemStack> matcher, Set<ItemStack> seen) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            count += countStack(stack, matcher, seen);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            count += countStack(stack, matcher, seen);
        }
        for (ItemStack stack : player.getInventory().armor) {
            count += countStack(stack, matcher, seen);
        }
        return count;
    }

    private static int countStack(ItemStack stack, Predicate<ItemStack> matcher, Set<ItemStack> seen) {
        if (stack.isEmpty() || !matcher.test(stack) || !seen.add(stack)) {
            return 0;
        }
        return stack.getCount();
    }

}

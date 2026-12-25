package com.trs.compat;

import com.trs.data.PaymentTransaction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** One reachable network can cover the portion the player's inventory cannot pay. */
public final class WirelessItemPayment {
    private WirelessItemPayment() {}

    public static boolean mayPayFromTerminal(Player player) {
        return Ae2ItemPayment.mayPayFromTerminal(player) || RsItemPayment.mayPayFromTerminal(player);
    }

    public static int available(ServerPlayer player, ItemStack item) {
        return Math.max(Ae2ItemPayment.available(player, item), RsItemPayment.available(player, item));
    }

    public static PaymentTransaction withdraw(ServerPlayer player, ItemStack item, int amount) {
        var ae2 = Ae2ItemPayment.withdraw(player, item, amount);
        return ae2.attemptedDebit() ? ae2.payment() : RsItemPayment.withdraw(player, item, amount);
    }
}

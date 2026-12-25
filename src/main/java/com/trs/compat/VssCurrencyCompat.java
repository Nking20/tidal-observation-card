package com.trs.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/** Optional bridge to ViScriptShop. No VSS classes are linked at compile time. */
public final class VssCurrencyCompat {
    public static final ResourceLocation MONEY_ID = ResourceLocation.fromNamespaceAndPath("viscript_shop", "money");
    private static final ResourceLocation SHORT_MONEY_ID = ResourceLocation.fromNamespaceAndPath("vss", "money");
    private static Method getMoney;
    private static Method removeMoney;
    private static Method addMoney;
    private static boolean resolved;

    private VssCurrencyCompat() {}

    public static boolean isCurrency(ResourceLocation id) {
        return MONEY_ID.equals(id) || SHORT_MONEY_ID.equals(id);
    }

    public static boolean isAvailable() {
        if (!ModList.get().isLoaded("viscript_shop")) {
            return false;
        }
        resolve();
        return getMoney != null && removeMoney != null;
    }

    public static int getBalance(ServerPlayer player) {
        if (!isAvailable()) {
            return 0;
        }
        try {
            return Math.max(0, (int) getMoney.invoke(null, player));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    public static boolean consume(ServerPlayer player, int amount) {
        if (amount <= 0) {
            return true;
        }
        if (getBalance(player) < amount) {
            return false;
        }
        try {
            Object result = removeMoney.invoke(null, player, amount);
            if (result instanceof Number removed) {
                if (removed.intValue() == amount) return true;
                if (removed.intValue() == 0) return false;
                throw new IllegalStateException("ViScriptShop only debited " + removed + " of " + amount);
            }
            return !(result instanceof Boolean success) || success;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("ViScriptShop currency debit outcome is unknown", e);
        }
    }

    public static boolean canGrant() {
        return isAvailable() && addMoney != null;
    }

    public static boolean grant(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        if (!canGrant()) return false;
        try {
            int balance = ((Number) getMoney.invoke(null, player)).intValue();
            if (balance < 0 || balance > Integer.MAX_VALUE - amount) return false;
            Object result = addMoney.invoke(null, player, amount);
            return !(result instanceof Boolean success) || success;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("ViScriptShop currency credit outcome is unknown", e);
        }
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> utility = Class.forName("com.viscriptshop.util.ViScriptShopServerUtil");
            getMoney = utility.getMethod("getMoney", ServerPlayer.class);
            removeMoney = utility.getMethod("removeMoney", ServerPlayer.class, int.class);
            try {
                addMoney = utility.getMethod("addMoney", ServerPlayer.class, int.class);
            } catch (NoSuchMethodException ignored) {
                addMoney = null;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            getMoney = null;
            removeMoney = null;
            addMoney = null;
        }
    }
}

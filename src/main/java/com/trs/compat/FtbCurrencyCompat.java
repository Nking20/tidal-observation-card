package com.trs.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/** Optional bridge to the active FTB Library currency provider. */
public final class FtbCurrencyCompat {
    private static Object helper;
    private static Method getProvider;
    private static Method isValidProvider;
    private static Method getTotalCurrency;
    private static Method takeCurrency;
    private static Method giveCurrency;
    private static Method setCurrency;
    private static boolean resolved;

    private FtbCurrencyCompat() {}

    public static boolean isAvailable() {
        if (!ModList.get().isLoaded("ftblibrary")) return false;
        resolve();
        Object provider = provider();
        if (provider == null) return false;
        try {
            return Boolean.TRUE.equals(isValidProvider.invoke(provider));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public static int getBalance(ServerPlayer player) {
        Object provider = provider();
        if (provider == null || !isAvailable()) return 0;
        try {
            return Math.max(0, (int) Math.min(Integer.MAX_VALUE, rawBalance(provider, player)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    public static boolean consume(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        Object provider = provider();
        if (provider == null || !isAvailable()) return false;
        try {
            return Boolean.TRUE.equals(takeCurrency.invoke(provider, player, amount));
        } catch (ReflectiveOperationException | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("FTB currency operation failed for {}", player.getUUID(), e);
            return false;
        }
    }

    public static boolean canGrant() {
        resolve();
        return isAvailable() && (giveCurrency != null || setCurrency != null);
    }

    public static boolean grant(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        Object provider = provider();
        if (provider == null || !canGrant()) return false;
        try {
            long balance = rawBalance(provider, player);
            if (balance < 0 || balance > Integer.MAX_VALUE - amount) return false;
            if (giveCurrency != null) {
                Object result = giveCurrency.invoke(provider, player, amount);
                return !(result instanceof Boolean bool) || bool;
            }
            Object result = setCurrency.invoke(provider, player, (int) (balance + amount));
            return !(result instanceof Boolean bool) || bool;
        } catch (ReflectiveOperationException | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("FTB currency operation failed for {}", player.getUUID(), e);
            return false;
        }
    }

    private static long rawBalance(Object provider, ServerPlayer player) throws ReflectiveOperationException {
        return ((Number) getTotalCurrency.invoke(provider, player)).longValue();
    }

    private static Object provider() {
        resolve();
        if (helper == null || getProvider == null) return null;
        try {
            return getProvider.invoke(helper);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> helperClass = Class.forName("dev.ftb.mods.ftblibrary.integration.currency.CurrencyHelper");
            Class<?> providerClass = Class.forName("dev.ftb.mods.ftblibrary.integration.currency.CurrencyProvider");
            helper = helperClass.getMethod("getInstance").invoke(null);
            getProvider = helperClass.getMethod("getProvider");
            isValidProvider = providerClass.getMethod("isValidProvider");
            getTotalCurrency = providerClass.getMethod("getTotalCurrency", Player.class);
            takeCurrency = providerClass.getMethod("takeCurrency", Player.class, int.class);
            giveCurrency = findMethod(providerClass, new String[]{"giveCurrency", "addCurrency"}, Player.class, int.class);
            setCurrency = findMethod(providerClass, new String[]{"setCurrency"}, Player.class, int.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            helper = null;
            getProvider = null;
            isValidProvider = null;
            getTotalCurrency = null;
            takeCurrency = null;
            giveCurrency = null;
            setCurrency = null;
        }
    }

    private static Method findMethod(Class<?> owner, String[] names, Class<?>... parameters) {
        for (String name : names) {
            try {
                return owner.getMethod(name, parameters);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }
}

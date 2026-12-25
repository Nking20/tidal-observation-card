package com.trs.test;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;

/** Plain JUnit exercises native registries, not the transformed Forge network event bus.
 * Forge 47.4.0 initializes the event bus after completing all native registries.
 * The dedicated GameTest run exercises the full ModLauncher bootstrap separately.
 */
public final class NativeRegistryTestBootstrap {
    private static boolean ready;
    private NativeRegistryTestBootstrap() {}

    public static synchronized void init() {
        if (ready) return;
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError failure) {
            // Only the known untransformed NetworkEvent ctor failure is acceptable here.
            // In an actual Forge launch, this initializer must succeed.
            Throwable root = failure;
            while (root.getCause() != null) root = root.getCause();
            if (!(root instanceof NoSuchMethodException)
                    || !"net.minecraftforge.network.NetworkEvent.<init>()".equals(root.getMessage())) {
                throw failure;
            }
            System.err.println("Plain JUnit registry bootstrap: Forge networking requires ModLauncher; tested in runGameTestServer.");
        }
        if (!new ResourceLocation("minecraft", "diamond").equals(BuiltInRegistries.ITEM.getKey(Items.DIAMOND))) {
            throw new IllegalStateException("Minecraft item registry initialization failed");
        }
        ready = true;
    }
}

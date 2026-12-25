package com.trs.client;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraftforge.fml.ModList;

public final class InventoryBottomTabLayout {
    public static final String TRS = "trs";
    public static final String TC = "tidalcommission";
    public static final String RE = "reveal";

    public static final int TAB_WIDTH = 22;
    public static final int TAB_HEIGHT = 22;
    public static final int TAB_GAP = 2;
    public static final int TAB_STEP = TAB_WIDTH + TAB_GAP;
    public static final int RIGHT_INSET = 2;

    private static final String[] ORDER = {TRS, TC, RE};

    private InventoryBottomTabLayout() {
    }

    public static int slotsToRight(String selfModId) {
        int selfIndex = -1;
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i].equals(selfModId)) {
                selfIndex = i;
                break;
            }
        }
        if (selfIndex < 0) {
            throw new IllegalArgumentException("Unknown inventory tab owner: " + selfModId);
        }

        int count = 0;
        for (int i = selfIndex + 1; i < ORDER.length; i++) {
            if (ModList.get().isLoaded(ORDER[i])) count++;
        }
        return count;
    }

    public static int rightmostX(InventoryScreen screen) {
        return screen.getGuiLeft() + screen.getXSize() - RIGHT_INSET - TAB_WIDTH;
    }

    public static int x(InventoryScreen screen, String selfModId) {
        return rightmostX(screen) - slotsToRight(selfModId) * TAB_STEP;
    }

    public static int y(InventoryScreen screen) {
        return screen.getGuiTop() + screen.getYSize();
    }
}

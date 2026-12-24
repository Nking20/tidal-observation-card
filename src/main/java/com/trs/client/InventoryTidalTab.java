package com.trs.client;

import com.trs.network.InteractCardPayload;
import com.trs.registry.ModItems;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.time.Duration;

public final class InventoryTidalTab {
    private static final int COLLAPSED_HEIGHT = 4;
    private static final int EXTENSION = InventoryBottomTabLayout.TAB_HEIGHT - COLLAPSED_HEIGHT;
    private static final long SLIDE_DURATION_MS = 180L;
    private static final long MAX_FRAME_DELTA_MS = 50L;

    private InventoryTidalTab() {
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen screen)) return;

        Button button = Button.builder(Component.empty(), ignored ->
                        PacketDistributor.sendToServer(new InteractCardPayload(0, 0, 0)))
                .createNarration(ignored -> Component.translatable("button.trs.open_tidal_observation"))
                .tooltip(Tooltip.create(Component.translatable("tooltip.trs.open_tidal_observation")))
                .bounds(
                        InventoryBottomTabLayout.x(screen, InventoryBottomTabLayout.TRS),
                        InventoryBottomTabLayout.y(screen),
                        InventoryBottomTabLayout.TAB_WIDTH,
                        InventoryBottomTabLayout.TAB_HEIGHT
                )
                .build(builder -> new TidalTabButton(builder, screen));
        button.setTooltipDelay(Duration.ofMillis(SLIDE_DURATION_MS + 40L));
        event.addListener(button);
    }

    private static final class TidalTabButton extends Button {
        private final ItemStack icon = new ItemStack(ModItems.TIDAL_OBSERVATION_CARD.get());
        private final InventoryScreen parent;
        private long lastFrameAt = Util.getMillis();
        private float extension;

        private TidalTabButton(Builder builder, InventoryScreen parent) {
            super(builder);
            this.parent = parent;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            updatePosition();
            updateExtension();
            int extensionPixels = Math.round(extension);
            int visibleHeight = COLLAPSED_HEIGHT + extensionPixels;
            int offsetY = extensionPixels - EXTENSION;

            graphics.enableScissor(getX(), getY(), getX() + getWidth(), getY() + visibleHeight);
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, offsetY, 0.0F);
            drawVanillaTab(graphics, getX(), getY());
            graphics.renderItem(icon, getX() + 3, getY() + 3);
            graphics.pose().popPose();
            graphics.disableScissor();
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            updatePosition();
            return super.isMouseOver(mouseX, mouseY);
        }

        private void updatePosition() {
            setX(InventoryBottomTabLayout.x(parent, InventoryBottomTabLayout.TRS));
            setY(InventoryBottomTabLayout.y(parent));
        }

        private void updateExtension() {
            long now = Util.getMillis();
            long elapsed = Math.min(MAX_FRAME_DELTA_MS, Math.max(0L, now - lastFrameAt));
            lastFrameAt = now;
            float step = elapsed * EXTENSION / (float) SLIDE_DURATION_MS;
            extension = isHovered()
                    ? Math.min(EXTENSION, extension + step)
                    : Math.max(0.0F, extension - step);
        }

        private void drawVanillaTab(GuiGraphics graphics, int x, int y) {
            int width = getWidth();
            int face = isHovered() ? 0xFFD2D2D2 : 0xFFC6C6C6;
            graphics.fill(x, y, x + width, y + 20, 0xFF373737);
            graphics.fill(x + 1, y + 20, x + width - 1, y + 21, 0xFF373737);
            graphics.fill(x + 2, y + 21, x + width - 2, y + 22, 0xFF373737);
            graphics.fill(x + 1, y + 1, x + width - 1, y + 19, face);
            graphics.fill(x + 2, y + 19, x + width - 2, y + 20, face);
            graphics.fill(x + 1, y + 1, x + width - 1, y + 2, 0xFFFFFFFF);
            graphics.fill(x + 1, y + 2, x + 2, y + 19, 0xFFFFFFFF);
            graphics.fill(x + width - 2, y + 2, x + width - 1, y + 19, 0xFF555555);
            graphics.fill(x + 2, y + 19, x + width - 2, y + 20, 0xFF555555);
            graphics.fill(x + 3, y + 20, x + width - 3, y + 21, 0xFF8B8B8B);
        }
    }
}

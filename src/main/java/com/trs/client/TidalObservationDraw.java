package com.trs.client;

import com.mojang.math.Axis;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.network.OpenScreenPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.Font;

/** Owns the queued observation results and their client-only reveal overlay. */
final class TidalObservationDraw {
    private final TidalScreen owner;

    TidalObservationDraw(TidalScreen owner) { this.owner = owner; }

    boolean hasPending() { return !pendingDrawQueue.isEmpty(); }

    private static final int DRAW_STRIP_COUNT = 78;
    private static final int DRAW_TARGET_INDEX = 62;
    private static final int DRAW_OVERLAY_WIDTH = 620;
    private static final int DRAW_OVERLAY_HEIGHT = 380;
    private static final float DRAW_ITEM_SCALE = 1.5F;
    // A jade-and-gold bookmark pointer rasterized in overlay pixels. The odd width
    // places the final one-pixel tip at exactly the selected tile's horizontal center.
    private static final int[] DRAW_POINTER_HALF_WIDTHS = {
            3, 5, 6, 6, 6, 6, 6, 7, 8, 9, 9, 9,
            8, 8, 7, 7, 6, 5, 5, 4, 3, 2, 1, 1, 0
    };
    private static final ResourceLocation NAUTILUS_SHELL_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "nautilus_shell");
    private int drawCardIndex = -1;
    private long drawStartTime;
    private long drawFinishedAtMs;
    private long drawLastFrameMs;
    private int drawLastSoundSlot = -1;
    private long drawLastSoundMs;
    private int drawResultHoldMs;
    private float drawSpinnerAngle;
    private OpenScreenPayload.CardPayload pendingDrawReveal;
    private final List<ItemStack> drawStrip = new ArrayList<>(DRAW_STRIP_COUNT);
    private final ArrayDeque<PendingObservationDraw> pendingDrawQueue = new ArrayDeque<>();
    private record PendingObservationDraw(int index, OpenScreenPayload.CardPayload card) {}

    void start(int index, OpenScreenPayload.CardPayload revealCard, boolean localObserveDrawEnabled) {
        if (index < 0 || index >= Math.min(TidalScreen.MAX_CARD_COUNT, owner.getTotalCardCount()) || revealCard == null) {
            return;
        }
        if (!TrsSetConfig.observeDrawEnabled() || !localObserveDrawEnabled) {
            TidalClientData.updateCard(index, revealCard);
            TidalUiSounds.reveal(revealCard.revealedLevel());
            return;
        }
        this.pendingDrawQueue.addLast(new PendingObservationDraw(index, revealCard));
        if (!isActive()) {
            startNextObservationDraw();
        }
    }

    private void startNextObservationDraw() {
        PendingObservationDraw next = this.pendingDrawQueue.pollFirst();
        if (next == null) {
            return;
        }
        this.drawCardIndex = next.index();
        this.pendingDrawReveal = next.card();
        this.drawStartTime = System.currentTimeMillis();
        this.drawFinishedAtMs = 0L;
        this.drawLastFrameMs = this.drawStartTime;
        this.drawLastSoundSlot = -1;
        this.drawLastSoundMs = this.drawStartTime;
        this.drawResultHoldMs = TrsSetConfig.getFeedback().drawResultHoldMs();
        this.drawSpinnerAngle = 0.0F;
        owner.closeCardMenuForDraw();
        buildObservationDrawStrip(this.pendingDrawReveal);
        owner.setTransientHeaderTip(Component.translatable("screen.trs.draw_spinning"));
        TidalUiSounds.play("minecraft:block.enchantment_table.use", 0.21F, 0.98F);
    }

    void finish() {
        if (!isActive()) {
            return;
        }
        int index = this.drawCardIndex;
        OpenScreenPayload.CardPayload reveal = this.pendingDrawReveal;
        this.drawCardIndex = -1;
        this.drawStartTime = 0L;
        this.pendingDrawReveal = null;
        this.drawLastSoundSlot = -1;
        this.drawStrip.clear();
        if (reveal != null && index >= 0 && index < Math.min(TidalScreen.MAX_CARD_COUNT, owner.getTotalCardCount())) {
            TidalClientData.updateCard(index, reveal);
            owner.setTransientHeaderTip(Component.translatable("screen.trs.draw_finished"));
            if (this.drawFinishedAtMs == 0L) TidalUiSounds.reveal(reveal.revealedLevel());
        }
        startNextObservationDraw();
    }

    boolean isActive() {
        return this.drawCardIndex >= 0 && this.pendingDrawReveal != null;
    }

    void flush() {
        if (this.pendingDrawReveal != null && this.drawCardIndex >= 0 && this.drawCardIndex < Math.min(TidalScreen.MAX_CARD_COUNT, owner.getTotalCardCount())) {
            TidalClientData.updateCard(this.drawCardIndex, this.pendingDrawReveal);
        }
        this.drawCardIndex = -1;
        this.drawStartTime = 0L;
        this.pendingDrawReveal = null;
        while (!this.pendingDrawQueue.isEmpty()) {
            PendingObservationDraw pending = this.pendingDrawQueue.pollFirst();
            if (pending.index() >= 0 && pending.index() < Math.min(TidalScreen.MAX_CARD_COUNT, owner.getTotalCardCount())) {
                TidalClientData.updateCard(pending.index(), pending.card());
            }
        }
        this.drawStrip.clear();
    }

    private void buildObservationDrawStrip(OpenScreenPayload.CardPayload revealCard) {
        this.drawStrip.clear();
        Random random = new Random(System.nanoTime() ^ revealCard.itemTag().hashCode());
        this.drawStrip.addAll(TidalPoolsConfig.sampleRewardPreviewStacks(revealCard.revealedLevel(), DRAW_STRIP_COUNT, random));
        ItemStack finalStack = TidalClientData.displayItem(revealCard.itemTag());
        finalStack.setCount(Math.max(1, revealCard.revealedCount()));
        while (this.drawStrip.size() < DRAW_STRIP_COUNT) {
            this.drawStrip.add(finalStack.copy());
        }
        while (this.drawStrip.size() <= DRAW_TARGET_INDEX) {
            this.drawStrip.add(finalStack.copy());
        }
        this.drawStrip.set(DRAW_TARGET_INDEX, finalStack);
    }

    void render(GuiGraphics graphics, Font font) {
        if (!isActive()) {
            return;
        }
        long now = System.currentTimeMillis();
        long elapsed = now - this.drawStartTime;
        long duration = Math.max(250L, TrsSetConfig.getObserveDrawDurationMs(this.pendingDrawReveal.revealedLevel()));
        boolean stopped = elapsed >= duration;
        if (stopped && this.drawFinishedAtMs == 0L) {
            this.drawFinishedAtMs = now;
            TidalUiSounds.reveal(this.pendingDrawReveal.revealedLevel());
        }
        if (stopped && now - this.drawFinishedAtMs >= this.drawResultHoldMs) {
            finish();
            return;
        }

        float overlayScale = owner.getOverlayScale(DRAW_OVERLAY_WIDTH, DRAW_OVERLAY_HEIGHT);
        int overlayOriginX = owner.getOverlayOriginX(DRAW_OVERLAY_WIDTH, overlayScale);
        int overlayOriginY = owner.getOverlayOriginY(DRAW_OVERLAY_HEIGHT, overlayScale);
        int overlayW = DRAW_OVERLAY_WIDTH;
        int overlayH = DRAW_OVERLAY_HEIGHT;
        int overlayX = 0;
        int overlayY = 0;

        float progress = Math.max(0.0F, Math.min(1.0F, elapsed / (float) duration));
        float eased = drawTravelCurve(progress);
        int centerX = overlayX + overlayW / 2;
        int stripY = overlayY + overlayH / 2;
        int spacing = 64;
        float travel = DRAW_TARGET_INDEX * spacing * eased;
        playDrawTickSound(Math.round(travel / spacing), stopped, now, progress);

        graphics.pose().pushPose();
        graphics.fill(0, 0, owner.width, owner.height, 0x9A000000);
        graphics.pose().translate(overlayOriginX, overlayOriginY, 450.0F);
        graphics.pose().scale(overlayScale, overlayScale, 1.0F);
        graphics.fill(overlayX - 4, overlayY - 4, overlayX + overlayW + 4, overlayY + overlayH + 4, 0xEE050507);
        graphics.fill(overlayX, overlayY, overlayX + overlayW, overlayY + overlayH, 0xF20B0B10);
        graphics.fill(overlayX + 8, overlayY + 8, overlayX + overlayW - 8, overlayY + overlayH - 8, 0xF016141B);
        owner.drawOutline(graphics, overlayX, overlayY, overlayW, overlayH, 0xFF14110D);
        owner.drawOutline(graphics, overlayX + 8, overlayY + 8, overlayW - 16, overlayH - 16, owner.getLevelAccent(this.pendingDrawReveal.revealedLevel()));
        renderDrawSpinner(graphics, centerX, overlayY + 82, now, stopped);
        if (TrsSetConfig.observeDrawSkipKeyEnabled()) {
            owner.drawCenteredText(graphics, Component.translatable("screen.trs.draw_skip").getString(), centerX, overlayY + overlayH - 36, 0xFF9F9687, false);
        }

        int stripTop = stripY - 36;
        int stripBottom = stripY + 56;
        graphics.fill(overlayX + 22, stripTop, overlayX + overlayW - 22, stripBottom, 0xA00A0A0F);
        graphics.fill(overlayX + 22, stripTop, overlayX + overlayW - 22, stripTop + 1, 0x55E8D39A);
        graphics.fill(overlayX + 22, stripBottom - 1, overlayX + overlayW - 22, stripBottom, 0x44211A10);

        graphics.enableScissor(
                overlayOriginX + Math.round((overlayX + 22) * overlayScale),
                overlayOriginY + Math.round(stripTop * overlayScale),
                overlayOriginX + Math.round((overlayX + overlayW - 22) * overlayScale),
                overlayOriginY + Math.round(stripBottom * overlayScale));
        for (int i = 0; i < this.drawStrip.size(); i++) {
            ItemStack stack = this.drawStrip.get(i);
            if (stack.isEmpty()) {
                continue;
            }
            float itemX = centerX + i * spacing - travel - 12.0F;
            if (itemX < overlayX - 48 || itemX > overlayX + overlayW + 32) {
                continue;
            }
            int roundedX = Math.round(itemX);
            int distance = Math.abs(Math.round(itemX + 12.0F) - centerX);
            int cardColor = distance < 20 ? 0x77433222 : 0x44242830;
            graphics.fill(roundedX - 15, stripY - 17, roundedX + 40, stripY + 45, cardColor);
            owner.drawOutline(graphics, roundedX - 15, stripY - 17, 55, 62, distance < 24 ? TidalScreen.GOLD_ACCENT : 0x665A5147);
            owner.renderScaledItem(graphics, stack, itemX, stripY, DRAW_ITEM_SCALE);
        }
        graphics.disableScissor();
        // The tile's outline starts at stripY - 17. Draw the marker above it,
        // outside the scissor: the tip touches that edge without hiding the reward.
        renderObservationPointer(graphics, centerX, stripY - 17);

        if (stopped) {
            ItemStack finalStack = TidalClientData.displayItem(this.pendingDrawReveal.itemTag());
            finalStack.setCount(Math.max(1, this.pendingDrawReveal.revealedCount()));
            String result = Component.translatable("screen.trs.draw_observed",
                    finalStack.getHoverName().getString(), finalStack.getCount()).getString();
            String tip = owner.trimToWidth(Component.translatable("screen.trs.header_prefix", result).getString(), overlayW / 2);
            graphics.drawString(font, tip, overlayX + 18, overlayY + 20,
                    owner.getHeaderColor(this.pendingDrawReveal.revealedLevel(), "text", TidalScreen.TEXT_GLOW), false);
        }
        graphics.pose().popPose();
    }

    private float drawTravelCurve(float progress) {
        float clamped = Math.max(0.0F, Math.min(1.0F, progress));
        return 1.0F - (float) Math.pow(1.0F - clamped, 4.2D);
    }

    private void renderObservationPointer(GuiGraphics graphics, int centerX, int tipY) {
        int top = tipY - DRAW_POINTER_HALF_WIDTHS.length;
        for (int row = 0; row < DRAW_POINTER_HALF_WIDTHS.length; row++) {
            int radius = DRAW_POINTER_HALF_WIDTHS[row];
            int left = centerX - radius;
            int right = centerX + radius + 1;
            int y = top + row;

            // Bottom and right facets are darker brass; the left edge catches light.
            int rim = row == 0 || row >= DRAW_POINTER_HALF_WIDTHS.length - 2
                    ? 0xFFF2D79A : 0xFFB98A44;
            graphics.fill(left, y, right, y + 1, rim);
            if (radius > 1) {
                graphics.fill(left, y, left + 1, y + 1, 0xFFF2D79A);
                graphics.fill(right - 1, y, right, y + 1, 0xFF71512B);
            }
            if (row > 1 && radius >= 3) {
                int jade = row < 8 ? 0xFF2D806D : row < 15 ? 0xFF348D72 : 0xFF235D51;
                graphics.fill(left + 2, y, right - 2, y + 1, jade);
                if (radius >= 5) {
                    graphics.fill(left + 2, y, left + 3, y + 1, 0xFF81C6A5);
                    graphics.fill(right - 3, y, right - 2, y + 1, 0xFF18483F);
                }
            }
        }
        // Small central jade glint, confined to the straight upper stem.
        graphics.fill(centerX - 1, top + 4, centerX + 2, top + 5, 0xFF95D6B2);
        graphics.fill(centerX, top + 3, centerX + 1, top + 7, 0xFF95D6B2);
    }

    private void renderDrawSpinner(GuiGraphics graphics, int centerX, int centerY, long now, boolean stopped) {
        long delta = Math.max(0L, Math.min(50L, now - this.drawLastFrameMs));
        this.drawLastFrameMs = now;
        float stopProgress = stopped ? Math.max(0.0F, Math.min(1.0F, (now - this.drawFinishedAtMs) / 900.0F)) : 0.0F;
        float speed = stopped ? 1.0F - smoothStep(stopProgress) : 1.0F;
        this.drawSpinnerAngle = (this.drawSpinnerAngle + delta * 1.55F * speed) % 360.0F;

        var item = BuiltInRegistries.ITEM.get(NAUTILUS_SHELL_ID);
        ItemStack shell = new ItemStack(item);
        if (shell.isEmpty()) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, centerY, 0.0F);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(this.drawSpinnerAngle));
        graphics.pose().scale(2.0F, 2.0F, 1.0F);
        graphics.renderItem(shell, -8, -8);
        graphics.pose().popPose();
    }

    private float smoothStep(float value) {
        float clamped = Math.max(0.0F, Math.min(1.0F, value));
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }

    private void playDrawTickSound(int slot, boolean stopped, long now, float progress) {
        if (stopped || slot == drawLastSoundSlot) return;
        drawLastSoundSlot = slot;
        if (now - drawLastSoundMs < 75L) return;
        TidalUiSounds.drawTick(progress);
        drawLastSoundMs = now;
    }
}

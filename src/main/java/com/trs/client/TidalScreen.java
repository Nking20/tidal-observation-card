package com.trs.client;

import com.trs.config.TidalLevelsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.network.InteractCardPayload;
import com.trs.network.OpenScreenPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class TidalScreen extends Screen {
    private static final int CARD_COLUMNS = 6;
    private static final int CARD_ROWS = 2;
    private static final int CARD_COUNT = 12;

    private static final int PANEL_MARGIN_X = 14;
    private static final int PANEL_MARGIN_Y = 18;
    private static final int PANEL_INNER_PADDING = 12;
    private static final int HEADER_HEIGHT = 34;
    private static final int CARD_GAP_X = 8;
    private static final int CARD_GAP_Y = 10;
    private static final int CARD_MIN_WIDTH = 68;
    private static final int CARD_MIN_HEIGHT = 112;
    private static final int SCRIM = 0xAA090C12;
    private static final int PANEL_OUTER = 0xFF1B1814;
    private static final int PANEL_INNER = 0xFF2A2D35;
    private static final int PANEL_CORE = 0xFF363942;
    private static final int HEADER_BG = 0xA0181C24;
    private static final int TEXT_DARK = 0xFF433729;
    private static final int TEXT_LIGHT = 0xFFE8E3D9;
    private static final int GOLD_ACCENT = 0xFFB99A63;
    private static final int GRAY_BUTTON = 0xFF6C737A;
    private static final int DANGER_BUTTON = 0xFF8B4C48;
    private static final int SUCCESS_BUTTON = 0xFF557F4D;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int panelRenderX;
    private int panelRenderY;
    private int cardWidth;
    private int cardHeight;
    private int gridStartX;
    private int gridStartY;
    private float layoutScale = 1.0F;
    private boolean compactGuiLayout;

    private int lastMouseX;
    private int lastMouseY;
    private int hoveredCardIndex = -1;
    private int hoveredItemCardIndex = -1;
    private int openMenuIndex = -1;
    private Component transientHeaderTip;
    private long transientHeaderTipUntilMs;

    private final long[] flipStartTime = new long[CARD_COUNT];
    private final int[] lastState = new int[CARD_COUNT];
    private final int[] flipFromState = new int[CARD_COUNT];
    private final int[] flipToState = new int[CARD_COUNT];

    public TidalScreen() {
        super(Component.translatable("screen.trs.title"));
    }

    @Override
    protected void init() {
        super.init();
        syncAnimationBaseline();
        hoveredCardIndex = -1;
        hoveredItemCardIndex = -1;
        openMenuIndex = -1;
    }

    private void syncAnimationBaseline() {
        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        for (int i = 0; i < CARD_COUNT; i++) {
            OpenScreenPayload.CardPayload card = i < cards.size() ? cards.get(i) : null;
            lastState[i] = card == null ? 0 : card.state();
            flipStartTime[i] = 0L;
            flipFromState[i] = lastState[i];
            flipToState[i] = lastState[i];
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        this.lastMouseX = toLogicalX(mouseX);
        this.lastMouseY = toLogicalY(mouseY);
        this.hoveredCardIndex = getCardIndex(this.lastMouseX, this.lastMouseY);
        this.hoveredItemCardIndex = getItemHoverCardIndex(this.lastMouseX, this.lastMouseY);

        graphics.fill(0, 0, this.width, this.height, SCRIM);
        graphics.pose().pushPose();
        graphics.pose().translate(panelRenderX, panelRenderY, 0.0F);
        graphics.pose().scale(layoutScale, layoutScale, 1.0F);

        renderFrame(graphics);
        renderHeaderBar(graphics);

        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        for (int i = 0; i < CARD_COUNT; i++) {
            int[] bounds = getCardBounds(i);
            OpenScreenPayload.CardPayload card = i < cards.size() ? cards.get(i) : null;
            renderCard(graphics, i, card, bounds[0], bounds[1], bounds[2], bounds[3]);
        }
        graphics.pose().popPose();

        renderItemTooltip(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void computeLayout() {
        this.compactGuiLayout = this.width >= 1200 || this.height >= 700;
        int maxWidth = compactGuiLayout ? 1360 : 1040;
        int maxHeight = compactGuiLayout ? 760 : 560;
        float widthRatio = compactGuiLayout ? 0.96f : 0.84f;
        float heightRatio = compactGuiLayout ? 0.90f : 0.72f;
        int desiredWidth = Math.min(maxWidth, (int) (this.width * widthRatio));
        int desiredHeight = Math.min(maxHeight, (int) (this.height * heightRatio));

        this.panelWidth = clamp(desiredWidth, 640, maxWidth);
        this.panelHeight = clamp(desiredHeight, 300, maxHeight);

        float availableWidth = Math.max(1, this.width - PANEL_MARGIN_X * 2);
        float availableHeight = Math.max(1, this.height - PANEL_MARGIN_Y * 2);
        float maxScale = compactGuiLayout ? 1.26F : 1.0F;
        this.layoutScale = Math.min(maxScale, Math.min(availableWidth / this.panelWidth, availableHeight / this.panelHeight));

        int scaledPanelWidth = Math.round(this.panelWidth * this.layoutScale);
        int scaledPanelHeight = Math.round(this.panelHeight * this.layoutScale);
        this.panelRenderX = Math.max(PANEL_MARGIN_X, (this.width - scaledPanelWidth) / 2);
        this.panelRenderY = Math.max(PANEL_MARGIN_Y, (this.height - scaledPanelHeight) / 2);
        this.panelX = 0;
        this.panelY = 0;

        int effectivePadding = compactGuiLayout ? 8 : PANEL_INNER_PADDING;
        int effectiveHeaderHeight = compactGuiLayout ? 28 : HEADER_HEIGHT;
        int effectiveGapX = compactGuiLayout ? 5 : CARD_GAP_X;
        int effectiveGapY = compactGuiLayout ? 6 : CARD_GAP_Y;
        int gridWidth = panelWidth - effectivePadding * 2;
        int gridHeight = panelHeight - effectiveHeaderHeight - effectivePadding * 2 - 8;
        int availableW = gridWidth - (CARD_COLUMNS - 1) * effectiveGapX;
        int availableH = gridHeight - (CARD_ROWS - 1) * effectiveGapY;
        this.cardWidth = Math.max(CARD_MIN_WIDTH, availableW / CARD_COLUMNS);
        this.cardHeight = Math.max(CARD_MIN_HEIGHT, availableH / CARD_ROWS);
        int usedGridWidth = this.cardWidth * CARD_COLUMNS + effectiveGapX * (CARD_COLUMNS - 1);
        int usedGridHeight = this.cardHeight * CARD_ROWS + effectiveGapY * (CARD_ROWS - 1);
        this.gridStartX = panelX + effectivePadding + Math.max(0, (gridWidth - usedGridWidth) / 2);
        this.gridStartY = panelY + effectiveHeaderHeight + effectivePadding + Math.max(0, (gridHeight - usedGridHeight) / 2);
    }

    private void renderFrame(GuiGraphics graphics) {
        graphics.fill(panelX - 7, panelY - 7, panelX + panelWidth + 7, panelY + panelHeight + 7, PANEL_OUTER);
        graphics.fill(panelX - 3, panelY - 3, panelX + panelWidth + 3, panelY + panelHeight + 3, 0xFF2F261D);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, PANEL_INNER);
        graphics.fill(panelX + 10, panelY + 10, panelX + panelWidth - 10, panelY + panelHeight - 10, PANEL_CORE);
        int dividerY = panelY + (compactGuiLayout ? 28 : HEADER_HEIGHT) + 6;
        graphics.fill(panelX + 10, dividerY, panelX + panelWidth - 10, dividerY + 1, 0x365B6370);
        graphics.fill(panelX + 14, panelY + panelHeight - 16, panelX + panelWidth - 14, panelY + panelHeight - 15, 0x22000000);
    }

    private void renderHeaderBar(GuiGraphics graphics) {
        int headerX = panelX + 10;
        int headerY = panelY + 10;
        int headerW = panelWidth - 20;
        int headerHeight = compactGuiLayout ? 24 : HEADER_HEIGHT - 4;
        graphics.fill(headerX, headerY, headerX + headerW, headerY + headerHeight, HEADER_BG);
        graphics.fill(headerX + 1, headerY + 1, headerX + headerW - 1, headerY + 2, 0x28FFFFFF);
        graphics.fill(headerX + 10, headerY + headerHeight - 6, headerX + headerW - 10, headerY + headerHeight - 5, 0x1F000000);

        String count = Component.translatable("screen.trs.opened_count", getOpenedCount(), CARD_COUNT).getString();
        int countX = headerX + headerW - 12 - this.font.width(count);
        int tipMaxWidth = Math.max(80, countX - (headerX + 16));
        Component headerTip = getHeaderTip();
        String tip = trimToWidth(Component.translatable("screen.trs.header_prefix", headerTip.getString()).getString(), tipMaxWidth);

        int textY = compactGuiLayout ? headerY + 6 : headerY + 9;
        graphics.drawString(this.font, tip, headerX + 12, textY, TEXT_LIGHT, false);
        graphics.drawString(this.font, count, countX, textY, 0xFFD0C6AF, false);
    }

    private Component getHeaderTip() {
        if (transientHeaderTip != null && System.currentTimeMillis() < transientHeaderTipUntilMs) {
            return transientHeaderTip;
        }
        transientHeaderTip = null;
        if (isAnyAnimating()) {
            return Component.translatable("screen.trs.hint_animating");
        }
        if (openMenuIndex >= 0) {
            Component actionHint = getExpandedActionHeaderHint(openMenuIndex);
            if (actionHint != null) {
                return actionHint;
            }
            OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
            if (card != null && !card.itemTag().isEmpty() && card.state() == 1) {
                return getBuyHeaderHint(card);
            }
            return Component.translatable("screen.trs.hint_buy_menu");
        }
        for (int i = 0; i < TidalClientData.getCards().size(); i++) {
            OpenScreenPayload.CardPayload card = TidalClientData.getCards().get(i);
            if (card != null && card.state() == 0 && card.previewLevel() > 0) {
                Component actionHint = getPreviewActionHeaderHint(i, card.previewLevel());
                if (actionHint != null) {
                    return actionHint;
                }
                return getPreviewHeaderHint(card.previewLevel());
            }
        }
        if (hoveredItemCardIndex >= 0) {
            return Component.translatable("screen.trs.hint_hover_item");
        }
        return Component.translatable("screen.trs.hint_default");
    }

    private int getOpenedCount() {
        int count = 0;
        for (OpenScreenPayload.CardPayload card : TidalClientData.getCards()) {
            if (card != null && card.state() > 0) {
                count++;
            }
        }
        return count;
    }

    private void setTransientHeaderTip(Component tip) {
        this.transientHeaderTip = tip;
        this.transientHeaderTipUntilMs = System.currentTimeMillis() + 2200L;
    }

    private void renderCard(GuiGraphics graphics, int index, OpenScreenPayload.CardPayload card, int cx, int cy, int cw, int ch) {
        int state = 0;
        int previewLevel = 0;
        int revealedLevel = 0;
        net.minecraft.nbt.CompoundTag itemTag = new net.minecraft.nbt.CompoundTag();
        int revealedCount = 0;
        int buyPrice = 0;
        if (card != null) {
            state = card.state();
            previewLevel = card.previewLevel();
            revealedLevel = card.revealedLevel();
            itemTag = card.itemTag();
            revealedCount = card.revealedCount();
            buyPrice = card.buyPrice();
        }

        int prevState = lastState[index];
        if (prevState != state) {
            if ((prevState == 0 && state == 1 || prevState == 1 && state > 1)
                    && TrsSetConfig.enableFlipAnimation() && getFlipDurationMs() > 0L) {
                flipStartTime[index] = System.currentTimeMillis();
                flipFromState[index] = prevState;
                flipToState[index] = state;
            }
            if (state == 0) {
                flipStartTime[index] = 0L;
            }
        }
        lastState[index] = state;
        if (state != 1 && openMenuIndex == index) {
            openMenuIndex = -1;
        }

        long start = flipStartTime[index];
        long now = System.currentTimeMillis();
        long flipDuration = getFlipDurationMs();
        boolean animating = start > 0 && flipDuration > 0L && now - start < flipDuration;
        boolean hovered = hoveredCardIndex == index || hoveredItemCardIndex == index;

        if (animating) {
            float progress = (now - start) / (float) flipDuration;
            boolean firstHalf = progress < 0.5f;
            float scaleX = Math.max(0.06f, firstHalf ? 1.0f - progress * 1.95f : (progress - 0.5f) * 1.95f);
            graphics.pose().pushPose();
            graphics.pose().translate(cx + cw / 2.0f, cy + ch / 2.0f, 0.0f);
            graphics.pose().scale(scaleX, 1.0f, 1.0f);
            graphics.pose().translate(-(cx + cw / 2.0f), -(cy + ch / 2.0f), 0.0f);
            if (firstHalf) {
                renderStaticCardFace(graphics, index, flipFromState[index], previewLevel, revealedLevel, itemTag, revealedCount, buyPrice, cx, cy, cw, ch);
            } else {
                renderStaticCardFace(graphics, index, flipToState[index], previewLevel, revealedLevel, itemTag, revealedCount, buyPrice, cx, cy, cw, ch);
            }
            graphics.pose().popPose();
            return;
        }

        if (state == 0) {
            if (previewLevel > 0) {
                renderGrayCardPreview(graphics, cx, cy, cw, ch, previewLevel, hovered);
            } else {
                renderGrayCardIdle(graphics, cx, cy, cw, ch, -1, hovered);
            }
        } else if (state == 1) {
            if (openMenuIndex == index) {
                renderWhiteCardExpanded(graphics, index, cx, cy, cw, ch, revealedLevel, itemTag, revealedCount, buyPrice, hovered);
            } else {
                renderWhiteCardSummary(graphics, index, cx, cy, cw, ch, revealedLevel, itemTag, revealedCount, buyPrice, hovered);
            }
        } else {
            renderBlackCard(graphics, index, state, revealedLevel, itemTag, revealedCount, cx, cy, cw, ch, hovered);
        }
    }

    private void renderGrayCardIdle(GuiGraphics graphics, int cx, int cy, int cw, int ch, int selectedLevel, boolean hovered) {
        renderCardShell(graphics, cx, cy, cw, ch, 0xFF6C5337, 0xFFD1CABD, 0xFFD9D2C3, hovered);
        renderLevelMarkers(graphics, cx, cy, cw, ch, selectedLevel);
        int titleY = cy + Math.min(42, ch / 3);
        graphics.drawCenteredString(this.font, tr("screen.trs.unobserved"), cx + cw / 2, titleY, TEXT_DARK);
        graphics.drawCenteredString(this.font, tr("screen.trs.select_level"), cx + cw / 2, titleY + 16, 0xFF71614E);
        graphics.fill(cx + 12, cy + ch - 15, cx + cw - 12, cy + ch - 14, 0x2D7A6B57);
    }

    private void renderGrayCardPreview(GuiGraphics graphics, int cx, int cy, int cw, int ch, int previewLevel, boolean hovered) {
        renderCardShell(graphics, cx, cy, cw, ch, 0xFF735A3C, 0xFFD5CEC0, 0xFFDCD5C7, hovered);
        renderLevelMarkers(graphics, cx, cy, cw, ch, previewLevel);

        int bodyX = cx + 10;
        int bodyY = cy + 30;
        int bodyW = cw - 20;
        int bodyH = ch - 48;
        graphics.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, 0x22FFFFFF);
        graphics.fill(bodyX, bodyY + 1, bodyX + bodyW, bodyY + 2, 0x28FFFFFF);

        int titleY = cy + Math.min(40, ch / 3);
        graphics.drawCenteredString(this.font, tr("screen.trs.observe_cost"), cx + cw / 2, titleY, getHeaderColor(previewLevel, "confirm_panel_header", TEXT_DARK));
        graphics.drawCenteredString(this.font, trimToWidth(getCurrencyDisplay(previewLevel), cw - 26), cx + cw / 2, titleY + 16, GOLD_ACCENT);
        graphics.drawCenteredString(this.font, tr("screen.trs.confirm_flip"), cx + cw / 2, titleY + 32, 0xFF6A6258);

        int[] yesRect = getPreviewButtonRect(cx, cy, cw, ch, true);
        int[] noRect = getPreviewButtonRect(cx, cy, cw, ch, false);
        drawButton(graphics, yesRect[0], yesRect[1], yesRect[2], yesRect[3], GOLD_ACCENT, tr("screen.trs.button_yes"),
                isMouseOver(lastMouseX, lastMouseY, yesRect[0], yesRect[1], yesRect[2], yesRect[3]), false);
        drawButton(graphics, noRect[0], noRect[1], noRect[2], noRect[3], GRAY_BUTTON, tr("screen.trs.button_no"),
                isMouseOver(lastMouseX, lastMouseY, noRect[0], noRect[1], noRect[2], noRect[3]), false);
    }

    private void renderWhiteCardSummary(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                        int revealedLevel, net.minecraft.nbt.CompoundTag itemTag, int count, int price, boolean hovered) {
        renderCardShell(graphics, cx, cy, cw, ch, 0xFF7C6547, 0xFFE6DDCB, 0xFFF0E7D7, hovered);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        graphics.fill(cx + 10, cy + 10, cx + cw - 10, cy + 24, 0x1EFFFFFF);
        graphics.drawCenteredString(this.font, tr("screen.trs.observed"), cx + cw / 2, cy + 14, getHeaderColor(revealedLevel, "menu_panel_header", TEXT_DARK));
        renderItemBlock(graphics, index, cx, cy, cw, itemTag, count, 38, TEXT_DARK, false);
        drawPricePanel(graphics, cx + 10, cy + ch - 44, cw - 20, 32, tr("screen.trs.buy_cost"), getBuyCurrencyDisplay(revealedLevel, price), false);
    }

    private void renderWhiteCardExpanded(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                         int revealedLevel, net.minecraft.nbt.CompoundTag itemTag, int count, int price, boolean hovered) {
        renderCardShell(graphics, cx, cy, cw, ch, 0xFF7C6547, 0xFFE4DAC8, 0xFFEEE4D3, hovered);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        graphics.fill(cx + 10, cy + 10, cx + cw - 10, cy + 11, 0x22FFFFFF);
        renderExpandedItemIconOnly(graphics, index, cx, cy, cw, ch, itemTag, count);
        drawPricePanel(graphics, cx + 10, getExpandedPriceY(cy, ch), cw - 20, getExpandedPriceHeight(), tr("screen.trs.buy_cost"),
                getBuyCurrencyDisplay(revealedLevel, price), false);

        int[] buyRect = getExpandedButtonRect(cx, cy, cw, ch, 0);
        int[] backRect = getExpandedButtonRect(cx, cy, cw, ch, 1);
        int[] abandonRect = getExpandedButtonRect(cx, cy, cw, ch, 2);
        drawButton(graphics, buyRect[0], buyRect[1], buyRect[2], buyRect[3], SUCCESS_BUTTON, tr("screen.trs.button_buy"),
                isMouseOver(lastMouseX, lastMouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3]), false);
        drawButton(graphics, backRect[0], backRect[1], backRect[2], backRect[3], GRAY_BUTTON, tr("screen.trs.button_back"),
                isMouseOver(lastMouseX, lastMouseY, backRect[0], backRect[1], backRect[2], backRect[3]), false);
        drawButton(graphics, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3], DANGER_BUTTON, tr("screen.trs.button_abandon"),
                isMouseOver(lastMouseX, lastMouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3]), true);
    }

    private void renderBlackCard(GuiGraphics graphics, int index, int state, int revealedLevel, net.minecraft.nbt.CompoundTag itemTag,
                                 int count, int cx, int cy, int cw, int ch, boolean hovered) {
        int footer = state == 2 ? 0xFF90926A : 0xFF8A5850;
        int outer = state == 2 ? 0xFF3D3829 : 0xFF432C2A;
        int inner = state == 2 ? 0xFF28251C : 0xFF291B1B;
        int core = state == 2 ? 0xFF141310 : 0xFF141012;
        renderCardShell(graphics, cx, cy, cw, ch, outer, inner, core, hovered);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        renderBlackCardContent(graphics, index, cx, cy, cw, ch, itemTag, count, state == 2);
        drawDarkStatusPanel(graphics, cx + 10, cy + ch - 38, cw - 20, 20,
                state == 2 ? tr("screen.trs.redeemed") : tr("screen.trs.abandoned"), footer);
    }

    private void renderCardShell(GuiGraphics graphics, int cx, int cy, int cw, int ch, int outer, int inner, int core, boolean hovered) {
        int border = hovered ? brighten(outer, 18) : outer;
        int fill = hovered ? brighten(core, 10) : core;
        graphics.fill(cx, cy, cx + cw, cy + ch, 0xB40B0E13);
        graphics.fill(cx + 1, cy + 1, cx + cw - 1, cy + ch - 1, border);
        graphics.fill(cx + 4, cy + 4, cx + cw - 4, cy + ch - 4, inner);
        graphics.fill(cx + 7, cy + 7, cx + cw - 7, cy + ch - 7, fill);
        graphics.fill(cx + 8, cy + 8, cx + cw - 8, cy + 9, 0x24FFFFFF);
        graphics.fill(cx + 10, cy + ch - 12, cx + cw - 10, cy + ch - 11, 0x21000000);
    }

    private void renderLevelMarkers(GuiGraphics graphics, int cx, int cy, int cw, int ch, int selectedLevel) {
        for (int level = 1; level <= 5; level++) {
            int[] marker = getChipRect(cx, cy, cw, ch, level);
            boolean hovered = selectedLevel <= 0 && isMouseOver(lastMouseX, lastMouseY, marker[0], marker[1], marker[2], marker[3]);
            int color = getLevelColor(level, "level_selector_chips", 0xFF9A876C);
            graphics.fill(marker[0], marker[1], marker[0] + marker[2], marker[1] + marker[3], darken(color, 22));
            graphics.fill(marker[0] + 1, marker[1] + 1, marker[0] + marker[2] - 1, marker[1] + marker[3] - 1, color);
            if (selectedLevel == level || hovered) {
                graphics.fill(marker[0] - 1, marker[1] - 1, marker[0] + marker[2] + 1, marker[1] + marker[3] + 1, 0x60FFFFFF);
            }
        }
    }

    private void drawLevelCorner(GuiGraphics graphics, int level, int cx, int cy, int cw) {
        if (level <= 0) {
            return;
        }
        int size = 14;
        int startX = cx + cw - size - 6;
        int startY = cy + 6;
        int color = getLevelColor(level, "card_corner_marker", 0xFF8A7C68);
        for (int i = 0; i < size; i++) {
            graphics.fill(startX + i, startY + i, startX + size, startY + i + 1, color);
        }
        graphics.fill(startX + 3, startY + 3, startX + size - 2, startY + 4, 0x35FFFFFF);
    }

    private void renderItemBlock(GuiGraphics graphics, int index, int cx, int cy, int cw, net.minecraft.nbt.CompoundTag itemTag,
                                 int count, int offsetY, int textColor, boolean expanded) {
        if (itemTag.isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(itemTag);
        stack.setCount(count);
        String itemName = trimToWidth(stack.getHoverName().getString(), cw - 20);
        graphics.drawCenteredString(this.font, itemName, cx + cw / 2, cy + offsetY, textColor);
        int[] itemRect = getItemRect(index, cx, cy, cw, expanded);
        int itemX = itemRect[0];
        int itemY = itemRect[1];
        graphics.renderItem(stack, itemX, itemY);
        graphics.renderItemDecorations(this.font, stack, itemX, itemY);
    }

    private void renderExpandedItemIconOnly(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                            net.minecraft.nbt.CompoundTag itemTag, int count) {
        if (itemTag.isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(itemTag);
        stack.setCount(count);
        int[] itemRect = getItemRect(index, cx, cy, cw, true);
        int itemX = itemRect[0];
        int itemY = itemRect[1];
        graphics.renderItem(stack, itemX, itemY);
        graphics.renderItemDecorations(this.font, stack, itemX, itemY);
    }

    private void renderBlackCardContent(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                        net.minecraft.nbt.CompoundTag itemTag, int count, boolean redeemed) {
        if (itemTag.isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(itemTag);
        stack.setCount(count);
        int nameColor = redeemed ? 0xFFE4DFC9 : 0xFFE8D8D4;
        graphics.drawCenteredString(this.font, trimToWidth(stack.getHoverName().getString(), cw - 20), cx + cw / 2, cy + 26, nameColor);
        int[] itemRect = getItemRect(index, cx, cy, cw, false);
        int itemX = itemRect[0];
        int itemY = itemRect[1];
        graphics.renderItem(stack, itemX, itemY);
        graphics.renderItemDecorations(this.font, stack, itemX, itemY);
    }

    private void drawPricePanel(GuiGraphics graphics, int x, int y, int w, int h, String title, String value, boolean compact) {
        drawPricePanel(graphics, x, y, w, h, title, value, compact, 0xFFD7C7A4);
    }

    private void drawPricePanel(GuiGraphics graphics, int x, int y, int w, int h, String title, String value, boolean compact, int accent) {
        graphics.fill(x, y, x + w, y + h, 0xFFE0D6C4);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFF0E8D8);
        graphics.fill(x + 2, y + 2, x + w - 2, y + Math.min(10, h - 2), 0x18FFFFFF);
        graphics.drawCenteredString(this.font, title, x + w / 2, y + 6, compact ? TEXT_LIGHT : TEXT_DARK);
        if (!value.isEmpty()) {
            int valueY = h <= 18 ? y + 10 : (h <= 30 ? y + 18 : y + (compact ? 17 : 20));
            graphics.drawCenteredString(this.font, trimToWidth(value, w - 8), x + w / 2, valueY, compact ? accent : 0xFF664C27);
        }
    }

    private void drawDarkStatusPanel(GuiGraphics graphics, int x, int y, int w, int h, String title, int accent) {
        int border = darken(accent, 12);
        int fill = darken(accent, 58);
        graphics.fill(x, y, x + w, y + h, 0xFF0C0E12);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, border);
        graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
        graphics.fill(x + 2, y + 2, x + w - 2, y + 3, 0x18FFFFFF);
        graphics.drawCenteredString(this.font, title, x + w / 2, y + 6, 0xFFF0ECE2);
    }

    private void renderStaticCardFace(GuiGraphics graphics, int index, int state, int previewLevel, int revealedLevel,
                                      net.minecraft.nbt.CompoundTag itemTag, int count, int price,
                                      int cx, int cy, int cw, int ch) {
        if (state == 0) {
            renderGrayCardIdle(graphics, cx, cy, cw, ch, previewLevel > 0 ? previewLevel : -1, false);
        } else if (state == 1) {
            renderWhiteCardSummary(graphics, index, cx, cy, cw, ch, revealedLevel, itemTag, count, price, false);
        } else {
            renderBlackCard(graphics, index, state, revealedLevel, itemTag, count, cx, cy, cw, ch, false);
        }
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int w, int h, int color, String label, boolean hovered, boolean mutedText) {
        graphics.fill(x, y, x + w, y + h, 0xFF0F1318);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, hovered ? brighten(color, 18) : color);
        graphics.fill(x + 2, y + 2, x + w - 2, y + 3, 0x24FFFFFF);
        graphics.drawCenteredString(this.font, label, x + w / 2, y + (h - 8) / 2, mutedText ? 0xFFF3E6DD : 0xFFFFFFFF);
    }

    private int[] getCardBounds(int index) {
        int row = index / CARD_COLUMNS;
        int col = index % CARD_COLUMNS;
        int cx = gridStartX + col * (cardWidth + CARD_GAP_X);
        int cy = gridStartY + row * (cardHeight + CARD_GAP_Y);
        return new int[]{cx, cy, cardWidth, cardHeight};
    }

    private int[] getChipRect(int cardX, int cardY, int cardW, int cardH, int level) {
        int gap = Math.max(2, Math.min(4, cardW / 30));
        int markerW = Math.max(10, Math.min(16, (cardW - 26 - gap * 4) / 5));
        int markerH = cardH < 126 ? 9 : 11;
        int total = markerW * 5 + gap * 4;
        int startX = cardX + (cardW - total) / 2;
        int top = cardY + 12;
        int x = startX + (level - 1) * (markerW + gap);
        return new int[]{x, top, markerW, markerH};
    }

    private int[] getPreviewButtonRect(int cx, int cy, int cw, int ch, boolean confirm) {
        int bh = ch < 126 ? 16 : 18;
        int by = cy + ch - bh - 10;
        int bw = (cw - 24 - 6) / 2;
        int bx = confirm ? cx + 10 : cx + 10 + bw + 6;
        return new int[]{bx, by, bw, bh};
    }

    private int[] getExpandedButtonRect(int cx, int cy, int cw, int ch, int slot) {
        int x = cx + 10;
        int mainH = ch < 126 ? 14 : 16;
        int smallH = ch < 126 ? 11 : 12;
        int y = cy + ch - (mainH + smallH + 14);
        int width = cw - 20;
        int half = (width - 4) / 2;
        if (slot == 0) {
            return new int[]{x, y, width, mainH};
        }
        if (slot == 1) {
            return new int[]{x, y + mainH + 4, half, smallH};
        }
        return new int[]{x + half + 4, y + mainH + 4, half, smallH};
    }

    private String trimToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int width = this.font.width(ellipsis);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            String c = String.valueOf(text.charAt(i));
            int cw = this.font.width(c);
            if (width + cw > maxWidth) {
                break;
            }
            sb.append(c);
            width += cw;
        }
        return sb + ellipsis;
    }

    private int[] getItemRect(int index, int cx, int cy, int cw, boolean expanded) {
        int itemX = cx + (cw - 16) / 2;
        int itemY;
        if (expanded && openMenuIndex == index) {
            int priceY = getExpandedPriceY(cy, getCardBounds(index)[3]);
            int itemAreaTop = cy + 20;
            int itemAreaBottom = priceY - 8 - 16;
            int centeredY = itemAreaTop + Math.max(0, (itemAreaBottom - itemAreaTop) / 2);
            itemY = Math.max(itemAreaTop, Math.min(centeredY, itemAreaBottom));
        } else {
            itemY = cy + 54;
        }
        return new int[]{itemX, itemY};
    }

    private int getExpandedPriceY(int cy, int ch) {
        int[] buyRect = getExpandedButtonRect(0, cy, 88, ch, 0);
        return buyRect[1] - getExpandedPriceHeight() - 8;
    }

    private int getExpandedPriceHeight() {
        return 30;
    }

    private String getCurrencyDisplay(int level) {
        try {
            var cfg = TidalLevelsConfig.getLevel(level);
            var item = BuiltInRegistries.ITEM.get(cfg.observeCurrency);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return cfg.observeCost + " " + cfg.observeCurrency;
            }
            return cfg.observeCost + " " + new ItemStack(item).getHoverName().getString();
        } catch (Exception ex) {
            return "?";
        }
    }

    private String getBuyCurrencyDisplay(int level, int price) {
        try {
            var cfg = TidalLevelsConfig.getLevel(level);
            var item = BuiltInRegistries.ITEM.get(cfg.redeemCurrency);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return price + " " + cfg.redeemCurrency;
            }
            return price + " " + new ItemStack(item).getHoverName().getString();
        } catch (Exception ex) {
            return String.valueOf(price);
        }
    }

    private Component getPreviewHeaderHint(int level) {
        return Component.translatable("screen.trs.hint_preview_cost", getCurrencyDisplay(level));
    }

    private Component getBuyHeaderHint(OpenScreenPayload.CardPayload card) {
        ItemStack stack = parseClientItem(card.itemTag());
        stack.setCount(card.revealedCount());
        return Component.translatable("screen.trs.hint_buy_cost_detail",
                stack.getHoverName().getString(), getBuyCurrencyDisplay(card.revealedLevel(), card.buyPrice()));
    }

    private Component getExpandedActionHeaderHint(int cardIndex) {
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(cardIndex);
        if (card == null || card.state() != 1) {
            return null;
        }
        int[] bounds = getCardBounds(cardIndex);
        int[] buyRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 0);
        int[] backRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 1);
        int[] abandonRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 2);
        if (isMouseOver(lastMouseX, lastMouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3])) {
            return getBuyHeaderHint(card);
        }
        if (isMouseOver(lastMouseX, lastMouseY, backRect[0], backRect[1], backRect[2], backRect[3])) {
            return Component.translatable("screen.trs.hint_button_back");
        }
        if (isMouseOver(lastMouseX, lastMouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3])) {
            return Component.translatable("screen.trs.hint_button_abandon_random");
        }
        return null;
    }

    private Component getPreviewActionHeaderHint(int cardIndex, int previewLevel) {
        int[] bounds = getCardBounds(cardIndex);
        int[] yesRect = getPreviewButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], true);
        int[] noRect = getPreviewButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], false);
        if (isMouseOver(lastMouseX, lastMouseY, yesRect[0], yesRect[1], yesRect[2], yesRect[3])) {
            return Component.translatable("screen.trs.hint_button_confirm_preview", getCurrencyDisplay(previewLevel));
        }
        if (isMouseOver(lastMouseX, lastMouseY, noRect[0], noRect[1], noRect[2], noRect[3])) {
            return Component.translatable("screen.trs.hint_button_cancel_preview");
        }
        return null;
    }

    private int getItemHoverCardIndex(double mouseX, double mouseY) {
        for (int cardIndex = 0; cardIndex < CARD_COUNT; cardIndex++) {
            OpenScreenPayload.CardPayload card = TidalClientData.getCard(cardIndex);
            if (card == null || card.itemTag().isEmpty()) {
                continue;
            }
            int state = card.state();
            if (state != 1 && state != 2 && state != 3) {
                continue;
            }
            int[] bounds = getCardBounds(cardIndex);
            int[] itemRect = getItemRect(cardIndex, bounds[0], bounds[1], bounds[2], state == 1 && openMenuIndex == cardIndex);
            if (isMouseOver(mouseX, mouseY, itemRect[0] + 1, itemRect[1] + 1, 14, 14)) {
                return cardIndex;
            }
        }
        return -1;
    }

    private void renderItemTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (hoveredItemCardIndex < 0) {
            return;
        }
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(hoveredItemCardIndex);
        if (card == null || card.itemTag().isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(card.itemTag());
        stack.setCount(card.revealedCount());
        graphics.renderTooltip(this.font, stack, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        mouseX = toLogicalX(mouseX);
        mouseY = toLogicalY(mouseY);
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (isAnyAnimating()) {
            return false;
        }

        if (openMenuIndex >= 0) {
            int originalMenuIndex = openMenuIndex;
            int[] bounds = getCardBounds(openMenuIndex);
            if (isMouseOver(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) {
                int[] buyRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 0);
                int[] backRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 1);
                int[] abandonRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 2);
                if (isMouseOver(mouseX, mouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3])) {
                    OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
                    if (card != null && !canAffordPurchase(card.revealedLevel(), card.buyPrice())) {
                        setTransientHeaderTip(Component.translatable("screen.trs.hint_not_enough_buy"));
                        return true;
                    }
                    PacketDistributor.sendToServer(new InteractCardPayload(openMenuIndex, 3, 0));
                    openMenuIndex = -1;
                    return true;
                }
                if (isMouseOver(mouseX, mouseY, backRect[0], backRect[1], backRect[2], backRect[3])) {
                    playClientSound("minecraft:block.amethyst_block.place", 0.75F, 1.0F);
                    openMenuIndex = -1;
                    return true;
                }
                if (isMouseOver(mouseX, mouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3])) {
                    OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
                    Component abandonTip = Component.translatable("screen.trs.hint_abandoned_result");
                    if (card != null) {
                        ItemStack compensation = getAbandonCompensationPreview(card.revealedLevel());
                        if (!compensation.isEmpty()) {
                            abandonTip = Component.translatable("screen.trs.hint_abandoned_with_reward",
                                    compensation.getHoverName().getString(), compensation.getCount());
                        }
                    }
                    PacketDistributor.sendToServer(new InteractCardPayload(openMenuIndex, 4, 0));
                    setTransientHeaderTip(abandonTip);
                    openMenuIndex = -1;
                    return true;
                }
            }

            int cardIndex = getCardIndex(mouseX, mouseY);
            if (cardIndex >= 0) {
                OpenScreenPayload.CardPayload card = TidalClientData.getCard(cardIndex);
                if (cardIndex == originalMenuIndex) {
                    return true;
                }
                openMenuIndex = -1;
                if (card != null && card.state() == 1) {
                    openMenuIndex = cardIndex;
                    return true;
                }
            }
            openMenuIndex = -1;
        }

        int index = getCardIndex(mouseX, mouseY);
        if (index < 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(index);
        if (card == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        int[] bounds = getCardBounds(index);
        int cx = bounds[0];
        int cy = bounds[1];
        int cw = bounds[2];
        int ch = bounds[3];

        if (card.state() == 0) {
            int previewLevel = card.previewLevel();
            if (previewLevel > 0) {
                int[] yesRect = getPreviewButtonRect(cx, cy, cw, ch, true);
                int[] noRect = getPreviewButtonRect(cx, cy, cw, ch, false);
                if (isMouseOver(mouseX, mouseY, yesRect[0], yesRect[1], yesRect[2], yesRect[3])) {
                    if (!canAffordObserve(previewLevel)) {
                        setTransientHeaderTip(Component.translatable("screen.trs.hint_not_enough_observe"));
                        return true;
                    }
                    PacketDistributor.sendToServer(new InteractCardPayload(index, 2, 0));
                    return true;
                }
                if (isMouseOver(mouseX, mouseY, noRect[0], noRect[1], noRect[2], noRect[3])) {
                    playClientSound("minecraft:block.amethyst_block.place", 0.75F, 1.0F);
                    PacketDistributor.sendToServer(new InteractCardPayload(index, 1, 0));
                    return true;
                }
            }

            for (int level = 1; level <= 5; level++) {
                int[] chip = getChipRect(cx, cy, cw, ch, level);
                if (isMouseOver(mouseX, mouseY, chip[0], chip[1], chip[2], chip[3])) {
                    playLevelSelectSound(level);
                    PacketDistributor.sendToServer(new InteractCardPayload(index, 1, level));
                    return true;
                }
            }
            return true;
        }

        if (card.state() == 1) {
            openMenuIndex = index;
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        mouseX = toLogicalX(mouseX);
        mouseY = toLogicalY(mouseY);
        if (isAnyAnimating()) {
            return false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        mouseX = toLogicalX(mouseX);
        mouseY = toLogicalY(mouseY);
        if (isAnyAnimating()) {
            return false;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        mouseX = toLogicalX(mouseX);
        mouseY = toLogicalY(mouseY);
        if (isAnyAnimating()) {
            return false;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_E) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        hoveredItemCardIndex = -1;
        Minecraft.getInstance().setScreen(null);
    }

    private int getCardIndex(double mouseX, double mouseY) {
        for (int i = 0; i < CARD_COUNT; i++) {
            int[] bounds = getCardBounds(i);
            if (isMouseOver(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) {
                return i;
            }
        }
        return -1;
    }

    private boolean isMouseOver(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private int toLogicalX(double mouseX) {
        return Math.round((float) ((mouseX - panelRenderX) / Math.max(layoutScale, 0.0001F)));
    }

    private int toLogicalY(double mouseY) {
        return Math.round((float) ((mouseY - panelRenderY) / Math.max(layoutScale, 0.0001F)));
    }

    private boolean isAnyAnimating() {
        long now = System.currentTimeMillis();
        long flipDuration = getFlipDurationMs();
        for (long start : flipStartTime) {
            if (start > 0 && flipDuration > 0L && now - start < flipDuration) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack parseClientItem(net.minecraft.nbt.CompoundTag itemTag) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.core.HolderLookup.Provider registries = mc.getConnection() != null
                ? mc.getConnection().registryAccess()
                : RegistryAccess.EMPTY;
        return ItemStack.parseOptional(registries, itemTag);
    }

    private void playClientSound(String soundId, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(soundId));
        if (sound != null) {
            mc.player.playSound(sound, volume, pitch);
        }
    }

    private void playLevelSelectSound(int level) {
        String soundId = switch (level) {
            case 1 -> "minecraft:block.note_block.harp";
            case 2 -> "minecraft:block.note_block.bell";
            case 3 -> "minecraft:block.note_block.chime";
            case 4 -> "minecraft:block.note_block.pling";
            case 5 -> "minecraft:block.note_block.bit";
            default -> "minecraft:block.note_block.harp";
        };
        float pitch = switch (level) {
            case 1 -> 0.84F;
            case 2 -> 0.94F;
            case 3 -> 1.04F;
            case 4 -> 1.12F;
            case 5 -> 1.20F;
            default -> 1.0F;
        };
        playClientSound(soundId, 0.62F, pitch);
    }

    private int clamp(int value, int min, int max) {
        if (max < min) {
            return max;
        }
        return Math.max(min, Math.min(max, value));
    }

    private int brighten(int color, int amount) {
        int a = (color >>> 24) & 0xFF;
        int r = Math.min(255, ((color >>> 16) & 0xFF) + amount);
        int g = Math.min(255, ((color >>> 8) & 0xFF) + amount);
        int b = Math.min(255, (color & 0xFF) + amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private int darken(int color, int amount) {
        int a = (color >>> 24) & 0xFF;
        int r = Math.max(0, ((color >>> 16) & 0xFF) - amount);
        int g = Math.max(0, ((color >>> 8) & 0xFF) - amount);
        int b = Math.max(0, (color & 0xFF) - amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private String tr(String key) {
        return Component.translatable(key).getString();
    }

    private long getFlipDurationMs() {
        return TrsSetConfig.enableFlipAnimation() ? TrsSetConfig.getFlipAnimationDurationMs() : 0L;
    }

    private int getHeaderColor(int level, String target, int fallback) {
        if (!TrsSetConfig.applyLevelColorsTo(target)) {
            return fallback;
        }
        int color = TrsSetConfig.getLevelColor(level);
        return TrsSetConfig.applyLevelColorsTo("text") ? color : brighten(color, 16);
    }

    private int getLevelColor(int level, String target, int fallback) {
        if (!TrsSetConfig.applyLevelColorsTo(target)) {
            return fallback;
        }
        return TrsSetConfig.getLevelColor(level);
    }

    private boolean canAffordObserve(int level) {
        try {
            var cfg = TidalLevelsConfig.getLevel(level);
            return hasCurrency(cfg.observeCurrency, cfg.observeCost);
        } catch (Exception ex) {
            return true;
        }
    }

    private boolean canAffordPurchase(int level, int price) {
        try {
            var cfg = TidalLevelsConfig.getLevel(level);
            return hasCurrency(cfg.redeemCurrency, price);
        } catch (Exception ex) {
            return true;
        }
    }

    private boolean hasCurrency(ResourceLocation currency, int required) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || player.getAbilities().instabuild) {
            return true;
        }
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && currency.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                count += stack.getCount();
                if (count >= required) {
                    return true;
                }
            }
        }
        return count >= required;
    }

    private ItemStack getAbandonCompensationPreview(int level) {
        try {
            return com.trs.config.TidalPoolsConfig.rollAbandon(level, new java.util.Random(level * 31L));
        } catch (Exception ex) {
            return ItemStack.EMPTY;
        }
    }
}

package com.trs.client;

import com.mojang.math.Axis;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.currency.CurrencyRef;
import com.trs.reward.RewardTypes;
import com.trs.data.PlayerInventoryAccess;
import com.trs.network.InteractCardPayload;
import com.trs.network.HistoryActionPayload;
import com.trs.network.OpenScreenPayload;
import com.trs.network.TidalActionResultPayload;
import com.trs.network.TidalSpinActionPayload;
import com.trs.network.TidalSpinPayload;
import com.trs.registry.ModItems;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class TidalScreen extends Screen {
    private static final int CARD_COLUMNS = 6;
    private static final int CARD_ROWS = 2;
    private static final int CARD_COUNT = 12;
    private static final int MAX_CARD_COUNT = 108;

    private static final int PANEL_MARGIN_X = 14;
    private static final int PANEL_MARGIN_Y = 18;
    private static final int PANEL_INNER_PADDING = 12;
    private static final int HEADER_HEIGHT = 34;
    private static final int DESIGN_PANEL_WIDTH = 640;
    private static final int DESIGN_PANEL_TEXTURE_HEIGHT = 300;
    private static final int DESIGN_PANEL_HEIGHT = 370;
    private static final int BOTTOM_ACTION_BAR_HEIGHT = 44;
    private static final int CARD_GAP_X = 8;
    private static final int CARD_GAP_Y = 10;
    private static final int CARD_DESIGN_WIDTH = 96;
    private static final int CARD_DESIGN_HEIGHT = 112;
    private static final int SCRIM = 0xAA090C12;
    private static final int PANEL_OUTER = 0xFF1B1814;
    private static final int PANEL_INNER = 0xFF2A2D35;
    private static final int PANEL_CORE = 0xFF363942;
    private static final int HEADER_BG = 0xA0181C24;
    private static final int TEXT_DARK = 0xFF433729;
    private static final int TEXT_LIGHT = 0xFFE8E3D9;
    private static final int TEXT_GLOW = 0xFFF3E3BC;
    private static final int TEXT_PAPER_ITEM = 0xFF6B5738;
    private static final int TEXT_GLOW_SHADOW = 0x6A251A11;
    private static final int GOLD_ACCENT = 0xFFB99A63;
    private static final int GRAY_BUTTON = 0xFF6C737A;
    private static final int DANGER_BUTTON = 0xFF8B4C48;
    private static final int SUCCESS_BUTTON = 0xFF557F4D;
    private static final int PRESERVE_BUTTON = 0xFF397C82;
    private static final int PRESERVE_ACCENT = 0xFF58B9C2;
    private static final int DRAW_STRIP_COUNT = 78;
    private static final int DRAW_TARGET_INDEX = 62;
    private static final int DRAW_OVERLAY_WIDTH = 620;
    private static final int DRAW_OVERLAY_HEIGHT = 380;
    private static final int OVERLAY_MARGIN = 18;
    private static final int DRAW_TOGGLE_WIDTH = 124;
    private static final int DRAW_TOGGLE_HEIGHT = 17;
    private static final int DRAW_TOGGLE_GAP = 12;
    private static final int HISTORY_BUTTON_WIDTH = 22;
    private static final int HISTORY_BUTTON_GAP = 6;
    private static final int BATCH_LEVEL_BUTTON_W = 20;
    private static final int BATCH_LEVEL_BUTTON_H = 17;
    private static final int BATCH_OBSERVE_BUTTON_W = 82;
    private static final int BATCH_OBSERVE_BUTTON_H = 18;
    private static final int SPIN_MODE_BUTTON_W = 42;
    private static final int SPIN_MODE_BUTTON_H = 16;
    private static final int SPIN_MODE_BUTTON_GAP = 4;
    private static final int SPIN_SLOT_Y_OFFSET = 72;
    private static final int SPIN_RING_BOTTOM_OFFSET = 140;
    private static final int SPIN_ORB_INNER_RADIUS = 34;
    private static final int SPIN_ORB_OUTER_RADIUS = 84;
    private static final float MODAL_Z = 3000.0F;
    private static final float DRAW_ITEM_SCALE = 1.5F;
    private static boolean localObserveDrawEnabled = true;
    private static final String[] ROMAN_LEVELS = new String[]{"I", "II", "III", "IV", "V"};
    private static final int SPIN_HAND_COUNT = 7;
    private static final int SPIN_ORB_COUNT = 5;
    private static final int SPIN_OVERLAY_WIDTH = 560;
    private static final int SPIN_OVERLAY_HEIGHT = 420;
    private static final int MOON_PHASE_COUNT = 8;
    private static final ResourceLocation[] SPIN_SYMBOL_ITEMS = new ResourceLocation[]{
            ResourceLocation.fromNamespaceAndPath("minecraft", "clock"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "nether_star"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "nautilus_shell"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "trial_key"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "sea_lantern"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "tropical_fish"),
            ResourceLocation.fromNamespaceAndPath("minecraft", "heart_of_the_sea")
    };
    private static final ResourceLocation TRIAL_KEY_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "trial_key");
    private static final ResourceLocation NAUTILUS_SHELL_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "nautilus_shell");
    private static final ResourceLocation MOON_PHASES_TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/environment/moon_phases.png");
    private static final ResourceLocation PANEL_TEXTURE = texture("gui/tidal_panel");
    private static final ResourceLocation CARD_IDLE_TEXTURE = texture("gui/card_idle");
    private static final ResourceLocation CARD_PREVIEW_TEXTURE = texture("gui/card_preview");
    private static final ResourceLocation CARD_REVEALED_TEXTURE = texture("gui/card_revealed");
    private static final ResourceLocation CARD_REDEEMED_TEXTURE = texture("gui/card_redeemed");
    private static final ResourceLocation CARD_ABANDONED_TEXTURE = texture("gui/card_abandoned");
    private static final ResourceLocation BUTTON_GOLD_TEXTURE = texture("gui/button_gold");
    private static final ResourceLocation BUTTON_GRAY_TEXTURE = texture("gui/button_gray");
    private static final ResourceLocation BUTTON_GREEN_TEXTURE = texture("gui/button_green");
    private static final ResourceLocation BUTTON_RED_TEXTURE = texture("gui/button_red");
    private static final ResourceLocation[] CHIP_TEXTURES = new ResourceLocation[]{
            texture("gui/level_chip_1"),
            texture("gui/level_chip_2"),
            texture("gui/level_chip_3"),
            texture("gui/level_chip_4"),
            texture("gui/level_chip_5")
    };
    private static final ResourceLocation SPIN_BACKGROUND_CLEAN_TEXTURE = texture("gui/spin_background_clean");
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
    private int lastScreenMouseX;
    private int lastScreenMouseY;
    private int hoveredCardIndex = -1;
    private int hoveredItemCardIndex = -1;
    private int openMenuIndex = -1;
    private final float[] cardHover = new float[MAX_CARD_COUNT];
    private final float[] itemHover = new float[MAX_CARD_COUNT];
    private final float[] orbHover = new float[4];
    private final float[] orbPress = new float[4];
    private final float[] spinSlotHover = new float[5];
    private final float[] spinLockBlend = new float[5];
    private final Map<ButtonMotionKey, Float> spinButtonPress = new HashMap<>();
    private final Map<ButtonMotionKey, Float> buttonHover = new HashMap<>();
    private MousePress mousePress;
    private MousePress activatingPress;
    private record MousePress(double x, double y, int page, int menu, int card,
                              OpenScreenPayload.CardPayload cardState, TidalSpinPayload spin,
                              boolean batchDialog, boolean spinDialog) {}
    private long motionFrame;
    private float motionStep;
    private float spinMotionBlend;
    private boolean microAnimations;
    private boolean renderingSpin;
    private record ButtonMotionKey(boolean spin, int x, int y, int width, int height) {}
    private Component transientHeaderTip;
    private long transientHeaderTipUntilMs;

    private final long[] flipStartTime = new long[MAX_CARD_COUNT];
    private final int[] lastState = new int[MAX_CARD_COUNT];
    private final int[] flipFromState = new int[MAX_CARD_COUNT];
    private final int[] flipToState = new int[MAX_CARD_COUNT];
    private int drawCardIndex = -1;
    private long actionPendingUntilMs;
    private int actionPendingIndex;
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
    private int batchLevelDisplayIndex;
    private int currentPage;
    private boolean batchConfirmOpen;
    private int spinMirrorSlot = -1;
    private boolean spinSettleConfirmOpen;
    private boolean preserveStateOnNextInit;
    private TidalSpinPayload spinAnimFrom;
    private long spinAnimStartMs;
    private int spinAnimationDurationMs;
    private int lastRollingSlot;
    private long spinLastSoundMs;
    private final boolean[] spinAnimSlots = new boolean[5];

    private record PendingObservationDraw(int index, OpenScreenPayload.CardPayload card) {}

    public TidalScreen() {
        super(Component.translatable("screen.trs.title"));
    }

    @Override
    protected void init() {
        super.init();
        mousePress = null;
        if (preserveStateOnNextInit) {
            preserveStateOnNextInit = false;
            hoveredCardIndex = -1;
            hoveredItemCardIndex = -1;
            return;
        }
        syncAnimationBaseline();
        hoveredCardIndex = -1;
        hoveredItemCardIndex = -1;
        openMenuIndex = -1;
    }

    private void syncAnimationBaseline() {
        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        for (int i = 0; i < Math.min(MAX_CARD_COUNT, cards.size()); i++) {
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
    public void removed() {
        TidalSpinPayload spin = TidalClientData.getSpin();
        if (spin != null) {
            PacketDistributor.sendToServer(new TidalSpinActionPayload(spin.cardIndex(), TidalSpinActionPayload.ACTION_SETTLE, 0));
            TidalClientData.clearSpin();
        }
        super.removed();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        normalizeCurrentPage();
        this.lastScreenMouseX = mouseX;
        this.lastScreenMouseY = mouseY;
        this.lastMouseX = toLogicalX(mouseX);
        this.lastMouseY = toLogicalY(mouseY);
        this.hoveredCardIndex = getCardIndex(this.lastMouseX, this.lastMouseY);
        this.hoveredItemCardIndex = getItemHoverCardIndex(this.lastMouseX, this.lastMouseY);
        long now = Util.getMillis();
        long elapsed = Math.clamp(now - motionFrame, 0L, 50L);
        motionStep = Math.clamp((now - motionFrame) / 95.0F, 0.0F, 0.5F);
        spinMotionBlend = (float) -Math.expm1(-elapsed / 48.0);
        motionFrame = now;
        microAnimations = TrsSetConfig.getFeedback().microAnimations();
        if (!microAnimations) {
            buttonHover.clear();
            spinButtonPress.clear();
        }

        graphics.fill(0, 0, this.width, this.height, SCRIM);
        graphics.pose().pushPose();
        graphics.pose().translate(panelRenderX, panelRenderY, 0.0F);
        graphics.pose().scale(layoutScale, layoutScale, 1.0F);

        renderFrame(graphics);
        renderHeaderBar(graphics);

        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        for (int i = 0; i < CARD_COUNT; i++) {
            int globalIndex = getPageStartIndex() + i;
            int[] bounds = getCardBounds(globalIndex);
            OpenScreenPayload.CardPayload card = globalIndex < cards.size() ? cards.get(globalIndex) : null;
            renderCard(graphics, globalIndex, card, bounds[0], bounds[1], bounds[2], bounds[3]);
        }
        renderBatchObserveBar(graphics);
        renderPageControls(graphics);
        graphics.pose().popPose();

        super.render(graphics, mouseX, mouseY, partialTick);
        if (!isModalDialogOpen() && TidalClientData.getSpin() == null) {
            if (hoveredItemCardIndex >= 0) {
                renderItemTooltip(graphics, mouseX, mouseY);
            } else {
                if (!renderPreserveTooltip(graphics, mouseX, mouseY)
                        && !renderMainControlTooltip(graphics, mouseX, mouseY)) {
                    renderIndependentSpinTooltip(graphics, mouseX, mouseY);
                }
            }
        }
        renderingSpin = true;
        renderSpinOverlay(graphics);
        renderingSpin = false;
        renderObservationDraw(graphics);
        graphics.pose().pushPose();
        graphics.pose().translate(panelRenderX, panelRenderY, 0.0F);
        graphics.pose().scale(layoutScale, layoutScale, 1.0F);
        renderBatchConfirmDialog(graphics);
        graphics.pose().popPose();
    }

    private void computeLayout() {
        // Keep a single "good" card layout and only scale it to fit the window.
        // This makes GUI scale 1-2 match the visual proportions already seen on 3-6.
        this.compactGuiLayout = false;
        this.panelWidth = DESIGN_PANEL_WIDTH;
        this.panelHeight = DESIGN_PANEL_HEIGHT;

        float availableWidth = Math.max(1, this.width - PANEL_MARGIN_X * 2);
        float availableHeight = Math.max(1, this.height - PANEL_MARGIN_Y * 2);
        this.layoutScale = Math.max(0.1F, Math.min(availableWidth / this.panelWidth, availableHeight / this.panelHeight));

        int scaledPanelWidth = Math.round(this.panelWidth * this.layoutScale);
        int scaledPanelHeight = Math.round(this.panelHeight * this.layoutScale);
        this.panelRenderX = Math.max(PANEL_MARGIN_X, (this.width - scaledPanelWidth) / 2);
        this.panelRenderY = Math.max(PANEL_MARGIN_Y, (this.height - scaledPanelHeight) / 2);
        this.panelX = 0;
        this.panelY = 0;

        int effectivePadding = PANEL_INNER_PADDING;
        int effectiveHeaderHeight = HEADER_HEIGHT;
        int effectiveGapX = CARD_GAP_X;
        int effectiveGapY = CARD_GAP_Y;
        int gridWidth = panelWidth - effectivePadding * 2;
        int gridHeight = panelHeight - effectiveHeaderHeight - effectivePadding * 2 - BOTTOM_ACTION_BAR_HEIGHT - 8;
        this.cardWidth = CARD_DESIGN_WIDTH;
        this.cardHeight = CARD_DESIGN_HEIGHT;
        int usedGridWidth = this.cardWidth * CARD_COLUMNS + effectiveGapX * (CARD_COLUMNS - 1);
        int usedGridHeight = this.cardHeight * CARD_ROWS + effectiveGapY * (CARD_ROWS - 1);
        this.gridStartX = panelX + effectivePadding + Math.max(0, (gridWidth - usedGridWidth) / 2);
        this.gridStartY = panelY + effectiveHeaderHeight + effectivePadding + Math.max(0, (gridHeight - usedGridHeight) / 2);
    }

    private void renderFrame(GuiGraphics graphics) {
        blitVerticalThreeSlice(graphics, PANEL_TEXTURE, panelX, panelY, panelWidth, panelHeight,
                DESIGN_PANEL_WIDTH, DESIGN_PANEL_TEXTURE_HEIGHT, 60, 16);
    }

    private void renderHeaderBar(GuiGraphics graphics) {
        int headerX = panelX + 24;
        int headerY = panelY + 23;
        int headerW = panelWidth - 48;
        String count = Component.translatable("screen.trs.opened_count", getOpenedCount(), getTotalCardCount()).getString();
        int countX = headerX + headerW - this.font.width(count);
        int drawX = countX - DRAW_TOGGLE_WIDTH - DRAW_TOGGLE_GAP;
        int historyX = drawX - HISTORY_BUTTON_WIDTH - HISTORY_BUTTON_GAP;
        int tipMaxWidth = Math.max(80, historyX - headerX - 8);
        Component headerTip = getHeaderTip();
        String tip = trimToWidth(Component.translatable("screen.trs.header_prefix", headerTip.getString()).getString(), tipMaxWidth);

        graphics.drawString(this.font, tip, headerX, headerY, 0xFFE7D9B5, false);
        renderHistoryButton(graphics, historyX, headerY - 4);
        renderDrawToggle(graphics, drawX, headerY - 4);
        graphics.drawString(this.font, count, countX, headerY, 0xFFB89F63, false);
    }

    private void renderHistoryButton(GuiGraphics graphics, int x, int y) {
        boolean hovered = isMouseOver(lastMouseX, lastMouseY, x, y, HISTORY_BUTTON_WIDTH, DRAW_TOGGLE_HEIGHT);
        drawButton(graphics, x, y, HISTORY_BUTTON_WIDTH, DRAW_TOGGLE_HEIGHT,
                GOLD_ACCENT, "", hovered, false);
        graphics.renderItem(new ItemStack(Items.WRITABLE_BOOK), x + 3, y);
    }

    private void renderDrawToggle(GuiGraphics graphics, int x, int y) {
        int color = localObserveDrawEnabled ? 0xFF557F4D : 0xFF6C737A;
        boolean hovered = isMouseOver(lastMouseX, lastMouseY, x, y, DRAW_TOGGLE_WIDTH, DRAW_TOGGLE_HEIGHT);
        drawButton(graphics, x, y, DRAW_TOGGLE_WIDTH, DRAW_TOGGLE_HEIGHT, color,
                localObserveDrawEnabled ? tr("screen.trs.draw_toggle_on") : tr("screen.trs.draw_toggle_off"),
                hovered, false);
    }

    private void renderBatchObserveBar(GuiGraphics graphics) {
        normalizeBatchLevelSelection();
        int[] left = getBatchPrevRect();
        int[] level = getBatchLevelRect();
        int[] right = getBatchNextRect();
        int[] action = getBatchObserveRect();
        int barY = getBatchBarY();
        int centerY = barY + BOTTOM_ACTION_BAR_HEIGHT / 2;
        int remaining = getRemainingGrayCardCount();
        boolean disabled = remaining <= 0;
        boolean hideLevelSelector = TrsSetConfig.isRandomSingleObserveMode() || TrsSetConfig.isBlindLevelObserveMode();

        graphics.fill(panelX + 26, barY - 2, panelX + panelWidth - 26, barY - 1, 0x33E8D39A);
        renderIndependentSpinBar(graphics, barY);
        if (!hideLevelSelector) {
            drawButton(graphics, left[0], left[1], left[2], left[3], GRAY_BUTTON, "<",
                    isMouseOver(lastMouseX, lastMouseY, left[0], left[1], left[2], left[3]), false);
            drawButton(graphics, level[0], level[1], level[2], level[3], GOLD_ACCENT, getBatchDisplayLevel(),
                    false, false);
            drawButton(graphics, right[0], right[1], right[2], right[3], GRAY_BUTTON, ">",
                    isMouseOver(lastMouseX, lastMouseY, right[0], right[1], right[2], right[3]), false);
        }
        drawButton(graphics, action[0], action[1], action[2], action[3], disabled ? GRAY_BUTTON : SUCCESS_BUTTON,
                tr("screen.trs.batch_observe_all"), isMouseOver(lastMouseX, lastMouseY, action[0], action[1], action[2], action[3]), disabled);
        String remainText = Component.translatable("screen.trs.batch_remaining", remaining).getString();
        graphics.drawString(this.font, remainText, action[0] + action[2] + 10, centerY - 4, 0xFFB89F63, false);
    }

    private void renderIndependentSpinBar(GuiGraphics graphics, int barY) {
        if (!TidalSpinConfig.enabled()) {
            return;
        }
        int value = TidalClientData.getTideValue();
        int max = Math.max(1, TidalSpinConfig.maxTideValue());
        int x = panelX + 34;
        int y = getIndependentSpinBarY();
        int w = SPIN_MODE_BUTTON_W * 3 + SPIN_MODE_BUTTON_GAP * 2;
        int filled = Math.max(0, Math.min(w, (int) Math.round(w * (value / (double) max))));
        graphics.fill(x - 5, y - 3, x + w + 5, y - 2, 0x44E8D39A);
        graphics.drawString(this.font, Component.translatable("screen.trs.spin.progress", value, max).getString(), x, y + 2, 0xFFE7D9B5, false);
        graphics.fill(x, y + 14, x + w, y + 17, 0xFF252830);
        graphics.fill(x, y + 14, x + filled, y + 17, GOLD_ACCENT);
        for (int mode = 1; mode <= 3; mode++) {
            int[] rect = getSpinModeRect(mode);
            boolean disabled = !TidalSpinConfig.canStartMode(mode, value);
            int color = disabled ? GRAY_BUTTON : (mode == 3 ? DANGER_BUTTON : (mode == 2 ? GOLD_ACCENT : SUCCESS_BUTTON));
            drawButton(graphics, rect[0], rect[1], rect[2], rect[3], color, spinModeShortName(mode),
                    isMouseOver(lastMouseX, lastMouseY, rect[0], rect[1], rect[2], rect[3]), disabled);
        }
    }

    private void renderIndependentSpinTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!TidalSpinConfig.enabled()) {
            return;
        }
        for (int mode = 1; mode <= 3; mode++) {
            int[] rect = getSpinModeRect(mode);
            if (isMouseOver(lastMouseX, lastMouseY, rect[0], rect[1], rect[2], rect[3])) {
                graphics.renderComponentTooltip(this.font, getSpinModeTooltip(mode), mouseX, mouseY);
                return;
            }
        }
    }

    private List<Component> getSpinModeTooltip(int mode) {
        int current = TidalClientData.getTideValue();
        int required = TidalSpinConfig.modeRequiredTideValue(mode);
        int maxReward = 0;
        for (int hand = 1; hand <= 6; hand++) {
            int reward = TidalSpinConfig.rewardLevel(mode, hand);
            if (reward > 0) {
                maxReward = Math.max(maxReward, reward);
            }
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(spinModeShortName(mode)));
        lines.add(Component.translatable("screen.trs.spin.mode_tooltip.summary." + Math.max(1, Math.min(3, mode))));
        lines.add(Component.translatable("screen.trs.spin.mode_tooltip.cost", TidalSpinConfig.modeCost(mode)));
        lines.add(Component.translatable("screen.trs.spin.mode_tooltip.reward_max", ROMAN_LEVELS[Math.max(0, maxReward - 1)]));
        if (current < required) {
            lines.add(Component.translatable("screen.trs.spin.mode_tooltip.missing", required - current));
        }
        return lines;
    }

    private void renderBatchConfirmDialog(GuiGraphics graphics) {
        if (!batchConfirmOpen) {
            return;
        }
        int w = 190;
        int h = 72;
        int x = panelX + (panelWidth - w) / 2;
        int y = panelY + (panelHeight - h) / 2;
        int[] yes = getBatchConfirmYesRect();
        int[] no = getBatchConfirmNoRect();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, MODAL_Z);
        graphics.fill(0, 0, panelWidth, panelHeight, 0xB8000000);
        graphics.fill(x, y, x + w, y + h, 0xFF0B0B10);
        drawOutline(graphics, x, y, w, h, GOLD_ACCENT);
        drawCenteredText(graphics, tr("screen.trs.batch_confirm"), x + w / 2, y + 12, TEXT_GLOW, false);
        if (TidalClientData.getFreeObserveUses() > 0 || TidalClientData.getObserveDiscountUses() > 0) {
            drawCenteredText(graphics, tr("screen.trs.batch_single_bonuses"), x + w / 2, y + 28, TEXT_LIGHT, false);
        }
        drawButton(graphics, yes[0], yes[1], yes[2], yes[3], SUCCESS_BUTTON, tr("screen.trs.button_yes"),
                isMouseOver(lastMouseX, lastMouseY, yes[0], yes[1], yes[2], yes[3]), false);
        drawButton(graphics, no[0], no[1], no[2], no[3], DANGER_BUTTON, tr("screen.trs.button_no"),
                isMouseOver(lastMouseX, lastMouseY, no[0], no[1], no[2], no[3]), false);
        graphics.pose().popPose();
    }

    private void renderPageControls(GuiGraphics graphics) {
        int pageCount = getPageCount();
        if (pageCount <= 1) {
            return;
        }
        int[] prev = getPagePrevRect();
        int[] next = getPageNextRect();
        int[] label = getPageLabelRect();
        boolean prevDisabled = currentPage <= 0;
        boolean nextDisabled = currentPage >= pageCount - 1;
        drawButton(graphics, prev[0], prev[1], prev[2], prev[3], prevDisabled ? GRAY_BUTTON : GOLD_ACCENT, "<",
                isMouseOver(lastMouseX, lastMouseY, prev[0], prev[1], prev[2], prev[3]), prevDisabled);
        graphics.drawCenteredString(this.font, (currentPage + 1) + "/" + pageCount, label[0] + label[2] / 2, label[1] + 5, 0xFFE7D9B5);
        drawButton(graphics, next[0], next[1], next[2], next[3], nextDisabled ? GRAY_BUTTON : GOLD_ACCENT, ">",
                isMouseOver(lastMouseX, lastMouseY, next[0], next[1], next[2], next[3]), nextDisabled);
    }

    private Component getHeaderTip() {
        if (transientHeaderTip != null && System.currentTimeMillis() < transientHeaderTipUntilMs) {
            return transientHeaderTip;
        }
        transientHeaderTip = null;

        if (isObservationDrawActive() || isSpinAnimationActive()) {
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
        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        int start = getPageStartIndex();
        for (int i = start; i < Math.min(cards.size(), start + CARD_COUNT); i++) {
            OpenScreenPayload.CardPayload card = cards.get(i);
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
        if (TrsSetConfig.isBlindLevelObserveMode() || TrsSetConfig.isRandomSingleObserveMode()) {
            OpenScreenPayload.CardPayload hovered = TidalClientData.getCard(hoveredCardIndex);
            if (hovered != null && hovered.state() == 0) {
                int costLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.getBlindLevelCostLevel() : hovered.randomLevel();
                if (costLevel > 0) return getPreviewHeaderHint(costLevel);
            }
            return Component.translatable("screen.trs.observe_cost");
        }
        return Component.translatable("screen.trs.hint_default");
    }

    private int getOpenedCount() { return TidalClientData.getOpenedCount(); }

    private int getTotalCardCount() { return Math.max(CARD_COUNT, TidalClientData.getCardCount()); }

    private int getPageCount() {
        return Math.max(1, (getTotalCardCount() + CARD_COUNT - 1) / CARD_COUNT);
    }

    private void normalizeCurrentPage() {
        this.currentPage = clamp(this.currentPage, 0, getPageCount() - 1);
    }

    private int getPageStartIndex() {
        normalizeCurrentPage();
        return currentPage * CARD_COUNT;
    }

    private boolean isOnCurrentPage(int cardIndex) {
        int start = getPageStartIndex();
        return cardIndex >= start && cardIndex < start + CARD_COUNT;
    }

    private void setTransientHeaderTip(Component tip) {
        this.transientHeaderTip = tip;
        this.transientHeaderTipUntilMs = System.currentTimeMillis() + 2200L;
    }

    public void receiveActionResult(TidalActionResultPayload payload) {
        if (payload.result() == TidalActionResultPayload.ACTION_COMPLETE) {
            if (actionPendingIndex == payload.cardIndex()) {
                actionPendingUntilMs = 0L;
            }
            return;
        }
        if (payload.result() != TidalActionResultPayload.REDEEM_NOT_ENOUGH) {
            return;
        }
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(payload.cardIndex());
        if (card != null && card.state() == 1) {
            this.openMenuIndex = payload.cardIndex();
        }
        setTransientHeaderTip(Component.translatable("screen.trs.hint_not_enough_buy"));
        TidalUiSounds.play("minecraft:block.decorated_pot.insert_fail", 0.32F, 1.0F);
    }

    private boolean isActionPending() {
        return System.currentTimeMillis() < actionPendingUntilMs;
    }

    private void sendPendingAction(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (isActionPending()) {
            return;
        }
        actionPendingUntilMs = System.currentTimeMillis() + 10000L;
        actionPendingIndex = payload instanceof TidalSpinActionPayload spin ? spin.cardIndex() : -1;
        if (payload instanceof InteractCardPayload card) {
            actionPendingIndex = card.cardIndex();
            payload = new InteractCardPayload(card.cardIndex(), card.action(), card.level(), TidalClientData.getViewToken(),
                    TidalClientData.nextRequestId());
        }
        PacketDistributor.sendToServer(payload);
    }

    public void startObservationDraw(int index, OpenScreenPayload.CardPayload revealCard) {
        if (index < 0 || index >= Math.min(MAX_CARD_COUNT, getTotalCardCount()) || revealCard == null) {
            return;
        }
        if (!TrsSetConfig.observeDrawEnabled() || !localObserveDrawEnabled) {
            TidalClientData.updateCard(index, revealCard);
            TidalUiSounds.reveal(revealCard.revealedLevel());
            return;
        }
        this.pendingDrawQueue.addLast(new PendingObservationDraw(index, revealCard));
        if (!isObservationDrawActive()) {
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
        this.openMenuIndex = -1;
        buildObservationDrawStrip(this.pendingDrawReveal);
        setTransientHeaderTip(Component.translatable("screen.trs.draw_spinning"));
        TidalUiSounds.play("minecraft:block.enchantment_table.use", 0.21F, 0.98F);
    }

    private void finishObservationDraw() {
        if (!isObservationDrawActive()) {
            return;
        }
        int index = this.drawCardIndex;
        OpenScreenPayload.CardPayload reveal = this.pendingDrawReveal;
        this.drawCardIndex = -1;
        this.drawStartTime = 0L;
        this.pendingDrawReveal = null;
        this.drawLastSoundSlot = -1;
        this.drawStrip.clear();
        if (reveal != null && index >= 0 && index < Math.min(MAX_CARD_COUNT, getTotalCardCount())) {
            TidalClientData.updateCard(index, reveal);
            setTransientHeaderTip(Component.translatable("screen.trs.draw_finished"));
            if (this.drawFinishedAtMs == 0L) TidalUiSounds.reveal(reveal.revealedLevel());
        }
        startNextObservationDraw();
    }

    private boolean isObservationDrawActive() {
        return this.drawCardIndex >= 0 && this.pendingDrawReveal != null;
    }

    private void flushObservationDraws() {
        if (this.pendingDrawReveal != null && this.drawCardIndex >= 0 && this.drawCardIndex < Math.min(MAX_CARD_COUNT, getTotalCardCount())) {
            TidalClientData.updateCard(this.drawCardIndex, this.pendingDrawReveal);
        }
        this.drawCardIndex = -1;
        this.drawStartTime = 0L;
        this.pendingDrawReveal = null;
        while (!this.pendingDrawQueue.isEmpty()) {
            PendingObservationDraw pending = this.pendingDrawQueue.pollFirst();
            if (pending.index() >= 0 && pending.index() < Math.min(MAX_CARD_COUNT, getTotalCardCount())) {
                TidalClientData.updateCard(pending.index(), pending.card());
            }
        }
        this.drawStrip.clear();
    }

    private void buildObservationDrawStrip(OpenScreenPayload.CardPayload revealCard) {
        this.drawStrip.clear();
        Random random = new Random(System.nanoTime() ^ revealCard.itemTag().hashCode());
        this.drawStrip.addAll(TidalPoolsConfig.sampleRewardPreviewStacks(revealCard.revealedLevel(), DRAW_STRIP_COUNT, random));
        ItemStack finalStack = parseClientItem(revealCard.itemTag());
        finalStack.setCount(Math.max(1, revealCard.revealedCount()));
        while (this.drawStrip.size() < DRAW_STRIP_COUNT) {
            this.drawStrip.add(finalStack.copy());
        }
        while (this.drawStrip.size() <= DRAW_TARGET_INDEX) {
            this.drawStrip.add(finalStack.copy());
        }
        this.drawStrip.set(DRAW_TARGET_INDEX, finalStack);
    }

    private void renderCard(GuiGraphics graphics, int index, OpenScreenPayload.CardPayload card, int cx, int cy, int cw, int ch) {
        int state = 0;
        int previewLevel = 0;
        int revealedLevel = 0;
        net.minecraft.nbt.CompoundTag itemTag = new net.minecraft.nbt.CompoundTag();
        int revealedCount = 0;
        int buyPrice = 0;
        int randomLevel = -1;
        if (card != null) {
            state = card.state();
            previewLevel = card.previewLevel();
            revealedLevel = card.revealedLevel();
            itemTag = card.itemTag();
            revealedCount = card.revealedCount();
            buyPrice = card.buyPrice();
            randomLevel = card.randomLevel();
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
        boolean active = TidalClientData.getSpin() == null && !isModalDialogOpen() && !isObservationDrawActive();
        boolean hovered = active && hoveredCardIndex == index && hoveredItemCardIndex != index;
        cardHover[index] = moveHighlight(cardHover[index], hovered);
        itemHover[index] = microAnimations ? moveHighlight(itemHover[index], active && hoveredItemCardIndex == index) : 0.0F;

        if (animating) {
            float progress = (now - start) / (float) flipDuration;
            boolean firstHalf = progress < 0.5f;
            float scaleX = Math.max(0.06f, firstHalf ? 1.0f - progress * 1.95f : (progress - 0.5f) * 1.95f);
            graphics.pose().pushPose();
            graphics.pose().translate(cx + cw / 2.0f, cy + ch / 2.0f, 0.0f);
            graphics.pose().scale(scaleX, 1.0f, 1.0f);
            graphics.pose().translate(-(cx + cw / 2.0f), -(cy + ch / 2.0f), 0.0f);
            if (firstHalf) {
                renderStaticCardFace(graphics, index, flipFromState[index], previewLevel, revealedLevel, itemTag, revealedCount, buyPrice, randomLevel, cx, cy, cw, ch);
            } else {
                renderStaticCardFace(graphics, index, flipToState[index], previewLevel, revealedLevel, itemTag, revealedCount, buyPrice, randomLevel, cx, cy, cw, ch);
            }
            graphics.pose().popPose();
            return;
        }

        if (state == 0) {
            if (previewLevel > 0) {
                renderGrayCardPreview(graphics, cx, cy, cw, ch, previewLevel, hovered);
            } else {
                renderGrayCardIdle(graphics, cx, cy, cw, ch, randomLevel, hovered);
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
        int highlight = Math.round(40.0F * cardHover[index]);
        if (highlight > 0) drawOutline(graphics, cx, cy, cw, ch, (highlight << 24) | 0xE5C47C);
        if (card != null && card.preserved() && state == 1) {
            drawOutline(graphics, cx + 2, cy + 2, cw - 4, ch - 4, PRESERVE_ACCENT);
        }
    }

    private void renderGrayCardIdle(GuiGraphics graphics, int cx, int cy, int cw, int ch, int selectedLevel, boolean hovered) {
        renderCardShell(graphics, CARD_IDLE_TEXTURE, cx, cy);
        boolean blind = TrsSetConfig.isBlindLevelObserveMode();
        boolean random = TrsSetConfig.isRandomSingleObserveMode();
        int titleY = cy + Math.min(42, ch / 3);
        graphics.drawCenteredString(this.font, tr("screen.trs.unobserved"), cx + cw / 2, titleY, TEXT_DARK);
        graphics.fill(cx + 12, cy + ch - 15, cx + cw - 12, cy + ch - 14, 0x2D7A6B57);
        if (!hovered) return;

        if (!blind && !random) {
            renderLevelMarkers(graphics, cx, cy, cw, ch, -1);
            graphics.drawCenteredString(this.font, tr("screen.trs.select_level"), cx + cw / 2, titleY + 16, 0xFF71614E);
            return;
        }
        if (random && selectedLevel > 0) renderSingleLevelMarker(graphics, cx, cy, cw, ch, selectedLevel);
        int costLevel = blind ? TrsSetConfig.getBlindLevelCostLevel() : selectedLevel;
        if (costLevel > 0) {
            drawCenteredText(graphics, trimToWidth(getCurrencyDisplay(costLevel), cw - 22),
                    cx + cw / 2, titleY + 16, TEXT_DARK, false);
        }
        int[] observe = getHoverObserveButtonRect(cx, cy, cw, ch);
        String label = tr("screen.trs.button_observe");
        drawButton(graphics, observe[0], observe[1], observe[2], observe[3],
                costLevel > 0 ? GOLD_ACCENT : GRAY_BUTTON, trimToWidth(label, observe[2] - 6),
                costLevel > 0 && isMouseOver(lastMouseX, lastMouseY, observe[0], observe[1], observe[2], observe[3]),
                costLevel <= 0);
    }

    private void renderGrayCardPreview(GuiGraphics graphics, int cx, int cy, int cw, int ch, int previewLevel, boolean hovered) {
        renderCardShell(graphics, CARD_PREVIEW_TEXTURE, cx, cy);
        if (TrsSetConfig.isBlindLevelObserveMode()) {
            // Keep the hidden level concealed; previewLevel is only the cost level here.
        } else if (TrsSetConfig.isRandomSingleObserveMode()) {
            renderSingleLevelMarker(graphics, cx, cy, cw, ch, previewLevel);
        } else {
            renderLevelMarkers(graphics, cx, cy, cw, ch, previewLevel);
        }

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
        renderCardShell(graphics, CARD_REVEALED_TEXTURE, cx, cy);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        graphics.fill(cx + 10, cy + 10, cx + cw - 10, cy + 24, 0x1EFFFFFF);
        drawCenteredText(graphics, tr("screen.trs.observed"), cx + cw / 2, cy + 14,
                getHeaderColor(revealedLevel, "menu_panel_header", TEXT_GLOW), false);
        renderItemBlock(graphics, index, cx, cy, cw, itemTag, count, 38, TEXT_PAPER_ITEM, false, false);
        drawPricePanel(graphics, cx + 10, cy + ch - 44, cw - 20, 32, tr("screen.trs.buy_cost"),
                getBuyCurrencyDisplay(revealedLevel, price, TidalClientData.getCard(index)), false, getLevelAccent(revealedLevel), true);
    }

    private void renderWhiteCardExpanded(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                         int revealedLevel, net.minecraft.nbt.CompoundTag itemTag, int count, int price, boolean hovered) {
        renderCardShell(graphics, CARD_REVEALED_TEXTURE, cx, cy);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        graphics.fill(cx + 10, cy + 10, cx + cw - 10, cy + 11, 0x22FFFFFF);
        renderExpandedItemIconOnly(graphics, index, cx, cy, cw, ch, itemTag, count);
        drawPricePanel(graphics, cx + 10, getExpandedPriceY(cy, ch), cw - 20, getExpandedPriceHeight(), tr("screen.trs.buy_cost"),
                getBuyCurrencyDisplay(revealedLevel, price, TidalClientData.getCard(index)), false, getLevelAccent(revealedLevel), true);

        int[] buyRect = getExpandedButtonRect(cx, cy, cw, ch, 0);
        int[] preserveRect = getExpandedButtonRect(cx, cy, cw, ch, 2);
        int[] abandonRect = getExpandedButtonRect(cx, cy, cw, ch, 3);
        int[] closeRect = getExpandedCloseRect(cx, cy, cw);
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(index);
        boolean preserved = card != null && card.preserved();
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
        boolean preserveDisabled = preserved || TidalClientData.getPreserveRemaining() <= 0
                || (!creative && TidalClientData.getTideValue() < TrsSetConfig.getPreserveCost(revealedLevel));
        drawButton(graphics, buyRect[0], buyRect[1], buyRect[2], buyRect[3], SUCCESS_BUTTON, tr("screen.trs.button_buy"),
                isMouseOver(lastMouseX, lastMouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3]), false);
        drawButton(graphics, preserveRect[0], preserveRect[1], preserveRect[2], preserveRect[3],
                preserveDisabled ? GRAY_BUTTON : PRESERVE_BUTTON,
                tr(preserved ? "screen.trs.button_preserved" : "screen.trs.button_preserve"),
                isMouseOver(lastMouseX, lastMouseY, preserveRect[0], preserveRect[1], preserveRect[2], preserveRect[3]), preserveDisabled);
        drawButton(graphics, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3], DANGER_BUTTON, tr("screen.trs.button_abandon"),
                isMouseOver(lastMouseX, lastMouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3]), true);
        boolean closeHovered = isMouseOver(lastMouseX, lastMouseY, closeRect[0], closeRect[1], closeRect[2], closeRect[3]);
        drawCloseButton(graphics, closeRect[0], closeRect[1], closeRect[2], closeRect[3], closeHovered);
    }

    private void renderBlackCard(GuiGraphics graphics, int index, int state, int revealedLevel, net.minecraft.nbt.CompoundTag itemTag,
                                 int count, int cx, int cy, int cw, int ch, boolean hovered) {
        int footer = state == 2 ? 0xFF90926A : (state == 4 ? GOLD_ACCENT : 0xFF8A5850);
        renderCardShell(graphics, state == 2 ? CARD_REDEEMED_TEXTURE : CARD_ABANDONED_TEXTURE, cx, cy);
        drawLevelCorner(graphics, revealedLevel, cx, cy, cw);
        if (state == 4) {
            drawCenteredText(graphics, spinResultName(TidalClientData.getCard(index)), cx + cw / 2, cy + 40, TEXT_GLOW, false);
        } else {
            renderBlackCardContent(graphics, index, cx, cy, cw, ch, itemTag, count, state == 2);
        }
        drawDarkStatusPanel(graphics, cx + 10, cy + ch - 38, cw - 20, 20,
                state == 2 ? tr("screen.trs.redeemed") : (state == 4 ? tr("screen.trs.spin.result_done") : tr("screen.trs.abandoned")), footer);
    }

    private void renderCardShell(GuiGraphics graphics, ResourceLocation texture, int cx, int cy) {
        blitTexture(graphics, texture, cx, cy, CARD_DESIGN_WIDTH, CARD_DESIGN_HEIGHT,
                CARD_DESIGN_WIDTH, CARD_DESIGN_HEIGHT);

    }

    private void renderObservationDraw(GuiGraphics graphics) {
        if (!isObservationDrawActive()) {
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
            finishObservationDraw();
            return;
        }

        float overlayScale = getOverlayScale(DRAW_OVERLAY_WIDTH, DRAW_OVERLAY_HEIGHT);
        int overlayOriginX = getOverlayOriginX(DRAW_OVERLAY_WIDTH, overlayScale);
        int overlayOriginY = getOverlayOriginY(DRAW_OVERLAY_HEIGHT, overlayScale);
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
        graphics.fill(0, 0, this.width, this.height, 0x9A000000);
        graphics.pose().translate(overlayOriginX, overlayOriginY, 450.0F);
        graphics.pose().scale(overlayScale, overlayScale, 1.0F);
        graphics.fill(overlayX - 4, overlayY - 4, overlayX + overlayW + 4, overlayY + overlayH + 4, 0xEE050507);
        graphics.fill(overlayX, overlayY, overlayX + overlayW, overlayY + overlayH, 0xF20B0B10);
        graphics.fill(overlayX + 8, overlayY + 8, overlayX + overlayW - 8, overlayY + overlayH - 8, 0xF016141B);
        drawOutline(graphics, overlayX, overlayY, overlayW, overlayH, 0xFF14110D);
        drawOutline(graphics, overlayX + 8, overlayY + 8, overlayW - 16, overlayH - 16, getLevelAccent(this.pendingDrawReveal.revealedLevel()));
        renderDrawSpinner(graphics, centerX, overlayY + 82, now, stopped);
        if (TrsSetConfig.observeDrawSkipKeyEnabled()) {
            drawCenteredText(graphics, tr("screen.trs.draw_skip"), centerX, overlayY + overlayH - 36, 0xFF9F9687, false);
        }

        int stripTop = stripY - 36;
        int stripBottom = stripY + 56;
        graphics.fill(overlayX + 22, stripTop, overlayX + overlayW - 22, stripBottom, 0xA00A0A0F);
        graphics.fill(overlayX + 22, stripTop, overlayX + overlayW - 22, stripTop + 1, 0x55E8D39A);
        graphics.fill(overlayX + 22, stripBottom - 1, overlayX + overlayW - 22, stripBottom, 0x44211A10);
        renderTrialKeyPointer(graphics, centerX, stripTop - 30);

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
            drawOutline(graphics, roundedX - 15, stripY - 17, 55, 62, distance < 24 ? GOLD_ACCENT : 0x665A5147);
            renderScaledItem(graphics, stack, itemX, stripY, DRAW_ITEM_SCALE);
        }
        graphics.disableScissor();

        if (stopped) {
            ItemStack finalStack = parseClientItem(this.pendingDrawReveal.itemTag());
            finalStack.setCount(Math.max(1, this.pendingDrawReveal.revealedCount()));
            String result = Component.translatable("screen.trs.draw_observed",
                    finalStack.getHoverName().getString(), finalStack.getCount()).getString();
            String tip = trimToWidth(Component.translatable("screen.trs.header_prefix", result).getString(), overlayW / 2);
            graphics.drawString(this.font, tip, overlayX + 18, overlayY + 20,
                    getHeaderColor(this.pendingDrawReveal.revealedLevel(), "text", TEXT_GLOW), false);
        }
        graphics.pose().popPose();
    }

    private void renderSpinOverlay(GuiGraphics graphics) {
        TidalSpinPayload spin = TidalClientData.getSpin();
        if (spin == null) {
            return;
        }
        float overlayScale = getOverlayScale(SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT);
        int overlayOriginX = getOverlayOriginX(SPIN_OVERLAY_WIDTH, overlayScale);
        int overlayOriginY = getOverlayOriginY(SPIN_OVERLAY_HEIGHT, overlayScale);
        double spinMouseX = screenToOverlayX(lastScreenMouseX, overlayOriginX, overlayScale);
        double spinMouseY = screenToOverlayY(lastScreenMouseY, overlayOriginY, overlayScale);
        int[] overlay = getSpinOverlayRect();
        int x = overlay[0];
        int y = overlay[1];
        int w = overlay[2];
        int h = overlay[3];
        List<Component> tooltip = null;
        ItemStack tooltipStack = ItemStack.EMPTY;
        graphics.pose().pushPose();
        graphics.fill(0, 0, this.width, this.height, 0xA8000000);
        graphics.pose().translate(overlayOriginX, overlayOriginY, 470.0F);
        graphics.pose().scale(overlayScale, overlayScale, 1.0F);
        graphics.fill(x - 4, y - 4, x + w + 4, y + h + 4, 0xEE050507);
        // Crop 20 px from both sides: the remaining 720x540 region is 4:3, matching 560x420.
        graphics.blit(SPIN_BACKGROUND_CLEAN_TEXTURE, x, y, w, h, 20.0F, 0.0F, 720, 540, 760, 540);
        graphics.fill(x, y, x + w, y + h, 0x44121218);
        drawOutline(graphics, x, y, w, h, GOLD_ACCENT);

        int moonX = x + 18;
        int moonY = y + 42;
        int moonSize = 36;
        renderMoonPhaseIcon(graphics, spin.moonPhase(), moonX, moonY, moonSize);
        String moon = moonPhaseName(spin.moonPhase());
        graphics.drawString(this.font, tr("screen.trs.spin.title") + " " + spinModeShortName(spin.spinMode()), x + 18, y + 16, TEXT_GLOW, false);
        graphics.drawString(this.font, tr("screen.trs.spin.moon", moon), moonX + moonSize + 8, moonY + 12, 0xFFD6C69C, false);
        graphics.drawString(this.font, tr("screen.trs.spin.points", spin.points()), x + w - 88, y + 16, 0xFFE8D39A, false);
        graphics.drawString(this.font, tr("screen.trs.spin.hand", spinHandName(spin.handType())),
                x + w - 138, y + 32, 0xFFE8D39A, false);

        int slotW = 58;
        int slotH = 58;
        int lockH = 16;
        int gap = 10;
        int slotsTotal = slotW * 5 + gap * 4;
        int startX = x + (w - slotsTotal) / 2;
        int slotY = getSpinSlotY(y);
        float spinProgress = advanceSpinAnimation();
        boolean interactWithSpin = !spinSettleConfirmOpen;
        for (int i = 0; i < 5; i++) {
            int sx = startX + i * (slotW + gap);
            int symbol = spin.symbols()[i];
            boolean locked = i < spin.locked().length && spin.locked()[i];
            int lockY = slotY + slotH + 5;
            boolean lockHovered = interactWithSpin && isMouseOver(spinMouseX, spinMouseY, sx + 5, lockY, slotW - 10, lockH);
            boolean symbolHovered = interactWithSpin && isMouseOver(spinMouseX, spinMouseY, sx, slotY, slotW, slotH);
            spinSlotHover[i] = smoothSpinFeedback(spinSlotHover[i], symbolHovered || lockHovered);
            spinLockBlend[i] = smoothSpinFeedback(spinLockBlend[i], locked);
            int fill = FastColor.ARGB32.lerp(spinLockBlend[i], 0xFF171A22, 0xFF2B2315);
            int border = FastColor.ARGB32.lerp(spinLockBlend[i], 0xFF4B4F5C, 0xFFE8D39A);
            border = FastColor.ARGB32.lerp(spinSlotHover[i] * 0.40F, border, 0xFFE8D39A);
            graphics.fill(sx, slotY, sx + slotW, slotY + slotH, fill);
            drawOutline(graphics, sx, slotY, slotW, slotH, border);
            float reelProgress = Math.min(1.0F, spinProgress / (1.0F - (lastRollingSlot - i) * 0.06F));
            if (spinAnimSlots[i] && reelProgress < 1.0F) {
                renderSpinReel(graphics, spin, i, sx, slotY, slotW, slotH,
                        overlayOriginX, overlayOriginY, overlayScale, reelProgress);
            } else {
                float lift = microAnimations ? spinSlotHover[i] : 0.0F;
                graphics.pose().pushPose();
                graphics.pose().translate(sx + slotW / 2.0F, slotY + slotH / 2.0F - lift * 1.5F, 0);
                graphics.pose().scale(1.0F + lift * 0.10F, 1.0F + lift * 0.10F, 1.0F);
                renderSpinSymbolIcon(graphics, symbol, -16, -16, 2.0F);
                graphics.pose().popPose();
            }
            drawButton(graphics, sx + 5, lockY, slotW - 10, lockH, locked ? GOLD_ACCENT : GRAY_BUTTON,
                    locked ? tr("screen.trs.spin.unlock") : tr("screen.trs.spin.lock"), lockHovered, false);
        }

        renderSpinReturnPreview(graphics, spin, x + 18, y + 112, 128, 82);

        int ringCenterX = x + w / 2;
        int ringCenterY = y + h - SPIN_RING_BOTTOM_OFFSET;
        renderSpinOrbRing(graphics, spin, ringCenterX, ringCenterY,
                !spinSettleConfirmOpen, spinMouseX, spinMouseY);

        if (spinMirrorSlot >= 0 && !spinSettleConfirmOpen) {
            String hint = trimToWidth(tr("screen.trs.spin.mirror_select"), w - 64);
            int hintY = ringCenterY - SPIN_ORB_OUTER_RADIUS - font.lineHeight - 10;
            int hintHalfWidth = (font.width(hint) + 1) / 2 + 8;
            graphics.fill(ringCenterX - hintHalfWidth, hintY - 4, ringCenterX + hintHalfWidth,
                    hintY + font.lineHeight + 4, 0xE512141B);
            drawCenteredText(graphics, hint, ringCenterX, hintY, TEXT_GLOW, false);
        }

        int settleW = 96;
        int settleH = 22;
        int settleX = x + (w - settleW) / 2;
        int settleY = y + h - 42;
        drawButton(graphics, settleX, settleY, settleW, settleH, SUCCESS_BUTTON, tr("screen.trs.spin.settle"),
                isMouseOver(spinMouseX, spinMouseY, settleX, settleY, settleW, settleH), false);
        int hoveredLockSlot = getSpinLockHoverSlot(spinMouseX, spinMouseY);
        if (!spinSettleConfirmOpen && hoveredLockSlot >= 0) {
            tooltip = getLockTooltip(spin, hoveredLockSlot);
        }
        int hoveredOrb = getSpinOrbSector(spinMouseX, spinMouseY);
        if (!spinSettleConfirmOpen && hoveredLockSlot < 0 && hoveredOrb >= 0 && hoveredOrb < spin.orbs().length && !isModalDialogOpen()) {
            tooltip = getOrbTooltip(spin, hoveredOrb);
        }
        if (!spinSettleConfirmOpen && hoveredLockSlot < 0 && hoveredOrb < 0 && isMouseOver(spinMouseX, spinMouseY, moonX, moonY, moonSize, moonSize)) {
            tooltip = getMoonBuffTooltip(spin.moonPhase());
        }
        if (spinSettleConfirmOpen) {
            tooltipStack = renderSpinSettleConfirm(graphics, spin, x, y, w, h, spinMouseX, spinMouseY);
        }
        graphics.pose().popPose();
        if (!tooltipStack.isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, MODAL_Z);
            graphics.renderTooltip(this.font, tooltipStack, lastScreenMouseX, lastScreenMouseY);
            graphics.pose().popPose();
        } else if (tooltip != null) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, MODAL_Z);
            graphics.renderComponentTooltip(this.font, tooltip, lastScreenMouseX, lastScreenMouseY);
            graphics.pose().popPose();
        }
    }

    private void renderSpinOrbRing(GuiGraphics graphics, TidalSpinPayload spin, int centerX, int centerY,
                                   boolean allowTooltip, double mouseX, double mouseY) {
        int outer = SPIN_ORB_OUTER_RADIUS;
        int inner = SPIN_ORB_INNER_RADIUS;
        int labelRadius = (inner + 2 + outer) / 2;
        int hoveredSector = allowTooltip ? getSpinOrbSector(mouseX, mouseY) : -1;
        int pressedSector = -1;
        if (mousePress != null && mousePress.spin() == spin && !mousePress.spinDialog()) {
            float scale = getOverlayScale(SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT);
            pressedSector = getSpinOrbSector(
                    screenToOverlayX(mousePress.x(), getOverlayOriginX(SPIN_OVERLAY_WIDTH, scale), scale),
                    screenToOverlayY(mousePress.y(), getOverlayOriginY(SPIN_OVERLAY_HEIGHT, scale), scale));
        }
        for (int i = 0; i < 4; i++) {
            int op = i < spin.orbs().length ? spin.orbs()[i] : 0;
            int cost = i < spin.orbCosts().length ? spin.orbCosts()[i] : 0;
            boolean mirrorSelecting = spinMirrorSlot == i;
            boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
            boolean disabled = !creative && cost > 0 && op != 4 && spin.points() < cost;
            int color = mirrorSelecting ? GOLD_ACCENT : (disabled ? 0xFF424852 : 0xFF3E6F78);
            boolean hovered = i == hoveredSector;
            orbHover[i] = smoothSpinFeedback(orbHover[i], hovered || mirrorSelecting);
            orbPress[i] = smoothSpinFeedback(orbPress[i], hovered && i == pressedSector && !disabled
                    && !isSpinAnimationActive() && !isActionPending());
            color = FastColor.ARGB32.lerp(orbHover[i] * 0.26F, color, 0xFFE5F2F1);
            color = FastColor.ARGB32.lerp(orbPress[i] * 0.22F, color, 0xFF121820);
            int edge = FastColor.ARGB32.lerp(orbHover[i], 0xFF151820, 0xFFE8D39A);
            drawOrbSector(graphics, centerX, centerY, inner, outer, i, color, edge);
            int labelX = centerX + switch (i) {
                case 1 -> labelRadius;
                case 3 -> -labelRadius;
                default -> 0;
            };
            int labelY = centerY + switch (i) {
                case 0 -> -labelRadius;
                case 2 -> labelRadius;
                default -> 0;
            };
            String label = spinOrbShortName(op);
            boolean showCost = op != 4 && cost > 0;
            int lineHeight = font.lineHeight;
            int textHeight = showCost ? lineHeight * 2 + 2 : lineHeight;
            float labelScale = microAnimations ? 1.0F + orbHover[i] * 0.06F - orbPress[i] * 0.12F : 1.0F;
            graphics.pose().pushPose();
            graphics.pose().translate(labelX, labelY, 0);
            graphics.pose().scale(labelScale, labelScale, 1.0F);
            drawCenteredText(graphics, label, 0, -textHeight / 2, 0xFFE8E3D9, false);
            if (showCost) {
                String costLabel = creative ? tr("screen.trs.spin.creative") : tr("screen.trs.spin.cost_points", cost);
                float scale = Math.min(1.0F, (outer - inner - 6.0F) / Math.max(1, font.width(costLabel) * labelScale));
                graphics.pose().pushPose();
                graphics.pose().translate(0, -textHeight / 2 + lineHeight + 2, 0);
                graphics.pose().scale(scale, scale, 1.0F);
                drawCenteredText(graphics, costLabel, 0, 0, 0xFFD6C69C, false);
                graphics.pose().popPose();
            }
            graphics.pose().popPose();
        }
        graphics.drawManaged(() -> {
            fillCircle(graphics, centerX, centerY, inner + 2, 0xF2121218);
            drawCircle(graphics, centerX, centerY, outer, GOLD_ACCENT);
            drawCircle(graphics, centerX, centerY, inner + 2, 0xFF4B3C25);
        });
    }

    private void renderSpinReturnPreview(GuiGraphics graphics, TidalSpinPayload spin, int x, int y, int w, int h) {
        graphics.drawString(this.font, tr("screen.trs.spin.return_preview"), x + 8, y + 7, TEXT_GLOW, false);
        graphics.drawString(this.font, tr("screen.trs.spin.preview_hand", spinHandName(spin.handType())), x + 8, y + 22, 0xFFD6C69C, false);
        ItemStack reward = getSpinRewardStack(spin);
        if (reward.isEmpty()) {
            graphics.drawString(this.font, tr("screen.trs.spin.no_reward"), x + 8, y + 45, 0xFF9F9687, false);
            return;
        }
        renderScaledItem(graphics, reward, x + 8, y + 48, 1.0F);
        String rewardText = trimToWidth(tr("screen.trs.spin.preview_reward", reward.getHoverName().getString(), spin.rewardAmount()), w - 34);
        graphics.drawString(this.font, rewardText, x + 30, y + 53, TEXT_LIGHT, false);
    }

    private void drawOrbSector(GuiGraphics graphics, int cx, int cy, int inner, int outer, int sector, int color, int edge) {
        // Batch the GUI quads; otherwise each scanline and edge pixel flushes the buffer.
        graphics.drawManaged(() -> {
            fillRingSector(graphics, cx, cy, inner, outer, sector, color);
            drawRingSectorEdges(graphics, cx, cy, inner, outer, sector, edge);
        });
    }

    private void fillRingSector(GuiGraphics graphics, int cx, int cy, int inner, int outer, int sector, int color) {
        for (RingSectorGeometry.Span span : RingSectorGeometry.spans(inner, outer, sector)) {
            graphics.fill(cx + span.x(), cy + span.y(), cx + span.x() + span.width(), cy + span.y() + 1, color);
        }
    }

    private void drawRingSectorEdges(GuiGraphics graphics, int cx, int cy, int inner, int outer, int sector, int color) {
        double a = Math.toRadians(sector * 90 - 135);
        double b = Math.toRadians(sector * 90 - 45);
        drawRadialLine(graphics, cx, cy, inner, outer, a, color);
        drawRadialLine(graphics, cx, cy, inner, outer, b, color);
    }

    private void drawRadialLine(GuiGraphics graphics, int cx, int cy, int inner, int outer, double angle, int color) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (int r = inner; r <= outer; r++) {
            int x = cx + (int) Math.round(cos * r);
            int y = cy + (int) Math.round(sin * r);
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }

    private void fillCircle(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int yy = -radius; yy <= radius; yy++) {
            int span = (int) Math.sqrt(radius * radius - yy * yy);
            graphics.fill(cx - span, cy + yy, cx + span + 1, cy + yy + 1, color);
        }
    }

    private void drawCircle(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int i = 0; i < 96; i++) {
            double angle = Math.PI * 2.0D * i / 96.0D;
            int x = cx + (int) Math.round(Math.cos(angle) * radius);
            int y = cy + (int) Math.round(Math.sin(angle) * radius);
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }

    private List<Component> getOrbTooltip(TidalSpinPayload spin, int slot) {
        int op = slot < spin.orbs().length ? spin.orbs()[slot] : 0;
        int cost = slot < spin.orbCosts().length ? spin.orbCosts()[slot] : 0;
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(spinOrbName(spin, slot)));
        lines.add(op == 4
                ? Component.translatable("screen.trs.spin.orb.copy")
                : (cost <= 0 ? Component.translatable("screen.trs.spin.tooltip_free")
                : (creative ? Component.translatable("screen.trs.spin.creative_bypass")
                : Component.translatable("screen.trs.spin.tooltip_cost", cost))));
        lines.add(Component.translatable("screen.trs.spin.orb.desc." + Math.floorMod(op, SPIN_ORB_COUNT)));
        Component range = spinOrbRangeDescription(spin, slot);
        if (range != null) {
            lines.add(range);
        }
        return lines;
    }

    private int getSpinOrbSector(double mouseX, double mouseY) {
        TidalSpinPayload spin = TidalClientData.getSpin();
        if (spin == null) {
            return -1;
        }
        int[] overlay = getSpinOverlayRect();
        int centerX = overlay[0] + overlay[2] / 2;
        int centerY = overlay[1] + overlay[3] - SPIN_RING_BOTTOM_OFFSET;
        double dx = mouseX - centerX;
        double dy = mouseY - centerY;
        double distSq = dx * dx + dy * dy;
        if (distSq < SPIN_ORB_INNER_RADIUS * SPIN_ORB_INNER_RADIUS
                || distSq > SPIN_ORB_OUTER_RADIUS * SPIN_ORB_OUTER_RADIUS) {
            return -1;
        }
        return RingSectorGeometry.sectorAt(dx, dy);
    }

    private int getSpinLockHoverSlot(double mouseX, double mouseY) {
        int[] overlay = getSpinOverlayRect();
        int slotW = 58;
        int slotH = 58;
        int lockH = 16;
        int gap = 10;
        int slotsTotal = slotW * 5 + gap * 4;
        int startX = overlay[0] + (overlay[2] - slotsTotal) / 2;
        int lockY = getSpinSlotY(overlay[1]) + slotH + 5;
        for (int i = 0; i < 5; i++) {
            int sx = startX + i * (slotW + gap);
            if (isMouseOver(mouseX, mouseY, sx + 5, lockY, slotW - 10, lockH)) {
                return i;
            }
        }
        return -1;
    }

    private List<Component> getLockTooltip(TidalSpinPayload spin, int slot) {
        boolean locked = slot >= 0 && slot < spin.locked().length && spin.locked()[slot];
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(locked ? "screen.trs.spin.tooltip_unlock" : "screen.trs.spin.tooltip_lock"));
        if (!locked) {
            lines.add(Component.translatable("screen.trs.spin.tooltip_cost", nextLockCost(spin)));
        }
        lines.add(Component.translatable(locked ? "screen.trs.spin.tooltip_unlock_desc" : "screen.trs.spin.tooltip_lock_desc"));
        lines.add(Component.translatable("screen.trs.spin.creative_bypass"));
        return lines;
    }

    private int nextLockCost(TidalSpinPayload spin) {
        int lockedCount = 0;
        for (boolean value : spin.locked()) {
            if (value) {
                lockedCount++;
            }
        }
        return TidalSpinConfig.lockCost(lockedCount, spin.lockActions(), spin.moonPhase());
    }

    private int getSpinSlotY(int overlayY) {
        return overlayY + SPIN_SLOT_Y_OFFSET;
    }

    private ItemStack renderSpinSettleConfirm(GuiGraphics graphics, TidalSpinPayload spin, int overlayX, int overlayY,
                                              int overlayW, int overlayH, double mouseX, double mouseY) {
        int w = 210;
        int h = 112;
        int x = overlayX + (overlayW - w) / 2;
        int y = overlayY + (overlayH - h) / 2;
        ItemStack hoveredStack = ItemStack.EMPTY;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, MODAL_Z);
        graphics.fill(overlayX, overlayY, overlayX + overlayW, overlayY + overlayH, 0xB8000000);
        graphics.fill(x - 3, y - 3, x + w + 3, y + h + 3, 0xEE050507);
        graphics.fill(x, y, x + w, y + h, 0xFF1B1A20);
        drawOutline(graphics, x, y, w, h, GOLD_ACCENT);
        drawCenteredText(graphics, tr("screen.trs.spin.confirm_settle"), x + w / 2, y + 12, TEXT_GLOW, false);
        drawCenteredText(graphics, tr("screen.trs.spin.hand", spinHandName(spin.handType())), x + w / 2, y + 29, 0xFFD6C69C, false);

        ItemStack reward = getSpinRewardStack(spin);
        if (!reward.isEmpty()) {
            renderScaledItem(graphics, reward, x + 28, y + 44, 1.25F);
            graphics.drawString(this.font, reward.getHoverName().getString() + " x" + spin.rewardAmount(), x + 56, y + 51, TEXT_LIGHT, false);
        } else {
            drawCenteredText(graphics, tr("screen.trs.spin.no_reward"), x + w / 2, y + 54, 0xFFB8A88A, false);
        }
        int[] yes = getSpinSettleYesRect();
        int[] no = getSpinSettleNoRect();
        drawButton(graphics, yes[0], yes[1], yes[2], yes[3], SUCCESS_BUTTON, tr("screen.trs.spin.confirm_settle"),
                isMouseOver(mouseX, mouseY, yes[0], yes[1], yes[2], yes[3]), false);
        drawButton(graphics, no[0], no[1], no[2], no[3], GRAY_BUTTON, tr("screen.trs.spin.back_to_spin"),
                isMouseOver(mouseX, mouseY, no[0], no[1], no[2], no[3]), false);
        if (!reward.isEmpty() && isMouseOver(mouseX, mouseY, x + 28, y + 44, 24, 24)) {
            hoveredStack = reward;
        }
        graphics.pose().popPose();
        return hoveredStack;
    }

    private boolean isModalDialogOpen() {
        return batchConfirmOpen || spinSettleConfirmOpen;
    }

    private ItemStack getSpinRewardStack(TidalSpinPayload spin) {
        if (spin.rewardAmount() <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(spin.rewardItem()), spin.rewardAmount());
        return stack.isEmpty() ? ItemStack.EMPTY : stack;
    }

    private int[] getSpinSettleYesRect() {
        int[] overlay = getSpinOverlayRect();
        int x = overlay[0] + (overlay[2] - 210) / 2;
        int y = overlay[1] + (overlay[3] - 112) / 2;
        return new int[]{x + 22, y + 82, 76, 20};
    }

    private int[] getSpinSettleNoRect() {
        int[] overlay = getSpinOverlayRect();
        int x = overlay[0] + (overlay[2] - 210) / 2;
        int y = overlay[1] + (overlay[3] - 112) / 2;
        return new int[]{x + 112, y + 82, 76, 20};
    }

    public void receiveSpinPayload(TidalSpinPayload payload) {
        TidalSpinPayload previous = TidalClientData.getSpin();
        TidalClientData.setSpin(payload);
        spinMirrorSlot = -1;
        spinSettleConfirmOpen = false;
        startSpinAnimation(previous, payload);
    }

    private void startSpinAnimation(TidalSpinPayload previous, TidalSpinPayload next) {
        finishSpinAnimation();
        spinAnimationDurationMs = TrsSetConfig.getFeedback().spinDurationMs();
        if (spinAnimationDurationMs == 0 || previous == null || previous.spinMode() != next.spinMode()) return;
        lastRollingSlot = -1;
        for (int i = 0; i < spinAnimSlots.length; i++) {
            spinAnimSlots[i] = next.rollingSlots()[i] || previous.symbols()[i] != next.symbols()[i];
            if (spinAnimSlots[i]) lastRollingSlot = i;
        }
        if (lastRollingSlot < 0) return;
        spinAnimFrom = previous;
        spinAnimStartMs = System.currentTimeMillis();
        spinLastSoundMs = spinAnimStartMs;
    }

    private boolean isSpinAnimationActive() {
        return spinAnimFrom != null && System.currentTimeMillis() - spinAnimStartMs < spinAnimationDurationMs;
    }

    private float advanceSpinAnimation() {
        if (spinAnimFrom == null) return 1.0F;
        long now = System.currentTimeMillis();
        float progress = Math.clamp((now - spinAnimStartMs) / (float) spinAnimationDurationMs, 0.0F, 1.0F);
        if (progress >= 1.0F) {
            finishSpinAnimation();
            TidalUiSounds.play("minecraft:block.copper_bulb.turn_off", 0.24F, 1.10F);
        } else if (progress < 0.90F && now - spinLastSoundMs >= 65L + (long) (100L * progress)) {
            TidalUiSounds.play("minecraft:block.cherry_wood_button.click_on", 0.15F, 1.24F - progress * 0.35F);
            spinLastSoundMs = now;
        }
        return progress;
    }

    private void finishSpinAnimation() {
        spinAnimFrom = null;
        java.util.Arrays.fill(spinAnimSlots, false);
    }

    private int spinSymbolCount(TidalSpinPayload spin) {
        int mode = spin == null ? 1 : spin.spinMode();
        return Math.max(3, Math.min(SPIN_SYMBOL_ITEMS.length, TidalSpinConfig.symbolCount(mode)));
    }

    private void renderSpinReel(GuiGraphics graphics, TidalSpinPayload spin, int slot, int x, int y, int w, int h,
                                int overlayOriginX, int overlayOriginY, float overlayScale, float progress) {
        int target = spin.symbols()[slot];
        int start = spinAnimFrom.symbols()[slot];
        int symbolCount = Math.max(spinSymbolCount(spin), Math.max(start, target) + 1);
        int steps = 2 * symbolCount + Math.floorMod(target - start, symbolCount);
        float travel = (float) (steps * (1.0D - Math.pow(1.0F - progress, 3.0D)));
        int step = (int) travel;
        int offset = Math.round((travel - step) * 32.0F);
        graphics.enableScissor(
                overlayOriginX + Math.round((x + 2) * overlayScale),
                overlayOriginY + Math.round((y + 2) * overlayScale),
                overlayOriginX + Math.round((x + w - 2) * overlayScale),
                overlayOriginY + Math.round((y + h - 2) * overlayScale));
        graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF11141B);
        for (int row = -1; row <= 2; row++) {
            int symbol = Math.floorMod(start + step + row, symbolCount);
            int itemY = y + (h - 32) / 2 + row * 32 - offset;
            renderSpinSymbolIcon(graphics, symbol, x + w / 2 - 16, itemY, 2.0F);
        }
        graphics.disableScissor();
    }

    private void renderSpinSymbolIcon(GuiGraphics graphics, int symbol, int x, int y, float scale) {
        var item = BuiltInRegistries.ITEM.get(SPIN_SYMBOL_ITEMS[Math.floorMod(symbol, SPIN_SYMBOL_ITEMS.length)]);
        ItemStack stack = new ItemStack(item);
        if (stack.isEmpty()) {
            return;
        }
        renderScaledItem(graphics, stack, x, y, scale);
    }

    private void renderMoonPhaseIcon(GuiGraphics graphics, int phase, int x, int y, int size) {
        int clamped = Math.floorMod(phase, 8);
        int u = (clamped % 4) * 16;
        int v = (clamped / 4) * 16;
        graphics.blit(MOON_PHASES_TEXTURE, x, y, size, size, (float) u, (float) v, 16, 16, 64, 32);
    }

    private List<Component> getMoonBuffTooltip(int phase) {
        List<Component> lines = new ArrayList<>();
        int clamped = Math.floorMod(phase, 8);
        lines.add(Component.translatable("screen.trs.spin.moon", moonPhaseName(clamped)));
        switch (clamped) {
            case 0 -> {
                lines.add(Component.translatable("screen.trs.spin.moon_buff.0.1"));
            }
            case 2 -> {
                lines.add(Component.translatable("screen.trs.spin.moon_buff.2.1"));
                lines.add(Component.translatable("screen.trs.spin.moon_buff.2.2"));
            }
            case 4 -> {
                lines.add(Component.translatable("screen.trs.spin.moon_buff.4.1"));
                lines.add(Component.translatable("screen.trs.spin.moon_buff.4.2"));
            }
            case 5 -> lines.add(Component.translatable("screen.trs.spin.moon_buff.5.1"));
            case 7 -> lines.add(Component.translatable("screen.trs.spin.moon_buff.7.1"));
            default -> lines.add(Component.translatable("screen.trs.spin.moon_buff.none"));
        }
        return lines;
    }

    private float drawTravelCurve(float progress) {
        float clamped = Math.max(0.0F, Math.min(1.0F, progress));
        return 1.0F - (float) Math.pow(1.0F - clamped, 4.2D);
    }

    private void renderScaledItem(GuiGraphics graphics, ItemStack stack, float x, float y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.renderItemDecorations(this.font, stack, 0, 0);
        graphics.pose().popPose();
    }

    private void renderTrialKeyPointer(GuiGraphics graphics, int centerX, int y) {
        var item = BuiltInRegistries.ITEM.get(TRIAL_KEY_ID);
        ItemStack pointer = new ItemStack(item);
        if (pointer.isEmpty()) {
            graphics.fill(centerX - 1, y, centerX + 1, y + 24, 0xFFE8D39A);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(centerX - 10.0F, y, 0.0F);
        graphics.pose().scale(1.25F, 1.25F, 1.0F);
        graphics.renderItem(pointer, 0, 0);
        graphics.pose().popPose();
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

    private void renderLevelMarkers(GuiGraphics graphics, int cx, int cy, int cw, int ch, int selectedLevel) {
        List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
        for (int displayIndex = 0; displayIndex < visibleLevels.size(); displayIndex++) {
            int level = visibleLevels.get(displayIndex);
            int[] marker = getChipRect(cx, cy, cw, ch, displayIndex, visibleLevels.size());
            boolean hovered = selectedLevel <= 0 && isMouseOver(lastMouseX, lastMouseY, marker[0], marker[1], marker[2], marker[3]);
            int chipColor = getLevelColor(level, "level_selector_chips", fallbackLevelChipColor(level));
            drawLevelChip(graphics, marker[0], marker[1], marker[2], marker[3], level, chipColor, selectedLevel == level, hovered);
            if (selectedLevel == level || hovered) {
                drawOutline(graphics, marker[0], marker[1], marker[2], marker[3],
                        selectedLevel == level ? 0xFFE8D39A : 0xCCF5E8C5);
            }
            var key = new ButtonMotionKey(false, marker[0], marker[1], marker[2], marker[3]);
            if (hovered && pressedInside(key)) graphics.fill(marker[0], marker[1], marker[0] + marker[2], marker[1] + marker[3], 0x55000000);
            String label = ROMAN_LEVELS[clamp(level - 1, 0, ROMAN_LEVELS.length - 1)];
            drawCenteredText(graphics, label, marker[0] + marker[2] / 2, marker[1] + 2, 0xFFE8E3D9, false);
        }
    }

    private void renderSingleLevelMarker(GuiGraphics graphics, int cx, int cy, int cw, int ch, int level) {
        int[] marker = getChipRect(cx, cy, cw, ch, 0, 5);
        boolean hovered = isMouseOver(lastMouseX, lastMouseY, marker[0], marker[1], marker[2], marker[3]);
        int chipColor = getLevelColor(level, "level_selector_chips", fallbackLevelChipColor(level));
        drawLevelChip(graphics, marker[0], marker[1], marker[2], marker[3], level, chipColor, false, hovered);
        if (hovered) {
            drawOutline(graphics, marker[0], marker[1], marker[2], marker[3], 0xCCF5E8C5);
        }
        int romanIndex = clamp(level - 1, 0, ROMAN_LEVELS.length - 1);
        drawCenteredText(graphics, ROMAN_LEVELS[romanIndex], marker[0] + marker[2] / 2, marker[1] + 2, 0xFFE8E3D9, false);
    }

    private void drawLevelChip(GuiGraphics graphics, int x, int y, int w, int h, int level, int color, boolean selected, boolean hovered) {
        int textureIndex = clamp(level - 1, 0, CHIP_TEXTURES.length - 1);
        blitTexture(graphics, CHIP_TEXTURES[textureIndex], x, y, w, h, 12, 12);
        int fill = darken(color, selected ? 34 : (hovered ? 44 : 62));
        graphics.fill(x + 2, y + 2, x + w - 1, y + h - 1, fill);
        if (hovered) {
            graphics.fill(x + 2, y + 2, x + w - 1, y + 3, 0x44FFFFFF);
        }
    }

    private int fallbackLevelChipColor(int level) {
        return switch (level) {
            case 1 -> 0xFF55C76A;
            case 2 -> 0xFF4A90E2;
            case 3 -> 0xFFF2C94C;
            case 4 -> 0xFFEB5757;
            case 5 -> 0xFF9B51E0;
            default -> 0xFF8A8A8A;
        };
    }

    private void drawLevelCorner(GuiGraphics graphics, int level, int cx, int cy, int cw) {
        if (level <= 0) {
            return;
        }
        int fallback = fallbackLevelChipColor(level);
        int accent = getLevelColor(level, "card_corner_marker", fallback);
        int edge = darken(accent, 50);
        int startX = cx + cw - 17;
        int startY = cy + 7;
        String[] star = new String[]{
                "....#....",
                "....#....",
                "...###...",
                "#########",
                ".#######.",
                "..#####..",
                "..##.##..",
                ".##...##."
        };
        for (int row = 0; row < star.length; row++) {
            for (int col = 0; col < star[row].length(); col++) {
                if (star[row].charAt(col) != '#') {
                    continue;
                }
                boolean boundary = row == 0 || row == star.length - 1 || col == 0 || col == star[row].length() - 1
                        || star[Math.max(0, row - 1)].charAt(col) != '#'
                        || star[Math.min(star.length - 1, row + 1)].charAt(col) != '#'
                        || star[row].charAt(Math.max(0, col - 1)) != '#'
                        || star[row].charAt(Math.min(star[row].length() - 1, col + 1)) != '#';
                graphics.fill(startX + col, startY + row, startX + col + 1, startY + row + 1,
                        boundary ? edge : accent);
            }
        }
    }

    private void renderItemBlock(GuiGraphics graphics, int index, int cx, int cy, int cw, net.minecraft.nbt.CompoundTag itemTag,
                                 int count, int offsetY, int textColor, boolean expanded, boolean shadowedText) {
        if (itemTag.isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(itemTag);
        stack.setCount(count);
        String itemName = trimToWidth(stack.getHoverName().getString(), cw - 20);
        drawCenteredText(graphics, itemName, cx + cw / 2, cy + offsetY, textColor, shadowedText);
        int[] itemRect = getItemRect(index, cx, cy, cw, expanded);
        int itemX = itemRect[0];
        int itemY = itemRect[1];
        renderResponsiveItem(graphics, stack, itemX, itemY, index);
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
        renderResponsiveItem(graphics, stack, itemX, itemY, index);
    }

    private void renderBlackCardContent(GuiGraphics graphics, int index, int cx, int cy, int cw, int ch,
                                        net.minecraft.nbt.CompoundTag itemTag, int count, boolean redeemed) {
        if (itemTag.isEmpty()) {
            return;
        }
        ItemStack stack = parseClientItem(itemTag);
        stack.setCount(count);
        int nameColor = redeemed ? 0xFFE4DFC9 : 0xFFE8D8D4;
        drawCenteredText(graphics, trimToWidth(stack.getHoverName().getString(), cw - 20), cx + cw / 2, cy + 26, nameColor, false);
        int[] itemRect = getItemRect(index, cx, cy, cw, false);
        int itemX = itemRect[0];
        int itemY = itemRect[1];
        renderResponsiveItem(graphics, stack, itemX, itemY, index);
    }

    private void renderResponsiveItem(GuiGraphics graphics, ItemStack stack, int x, int y, int index) {
        float hover = itemHover[index];
        if (hover > 0.0F) {
            var pose = graphics.pose();
            pose.pushPose();
            pose.translate(x + 8, y + 8 - 2.0F * hover, 0);
            float scale = 1.0F + 0.09F * hover;
            pose.scale(scale, scale, 1.0F);
            graphics.renderItem(stack, -8, -8);
            pose.popPose();
        } else {
            graphics.renderItem(stack, x, y);
        }
        graphics.renderItemDecorations(font, stack, x, y);
    }

    private void drawPricePanel(GuiGraphics graphics, int x, int y, int w, int h, String title, String value, boolean compact) {
        drawPricePanel(graphics, x, y, w, h, title, value, compact, 0xFFD7C7A4);
    }

    private void drawPricePanel(GuiGraphics graphics, int x, int y, int w, int h, String title, String value, boolean compact, int accent) {
        drawPricePanel(graphics, x, y, w, h, title, value, compact, accent, false);
    }

    private void drawPricePanel(GuiGraphics graphics, int x, int y, int w, int h, String title, String value,
                                boolean compact, int accent, boolean darkTheme) {
        if (darkTheme) {
            graphics.fill(x, y, x + w, y + h, 0xE50D1015);
            graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, darken(accent, 88));
            graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xE31A1613);
            drawCenteredText(graphics, title, x + w / 2, y + 6, 0xFFF2E9D5, false);
            if (!value.isEmpty()) {
                int valueY = h <= 18 ? y + 10 : (h <= 30 ? y + 18 : y + (compact ? 17 : 20));
                drawCenteredText(graphics, trimToWidth(value, w - 8), x + w / 2, valueY, accent, false);
            }
            return;
        }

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

    private String spinResultName(OpenScreenPayload.CardPayload card) {
        int result = card == null ? -1 : card.spinResult();
        if (result < 0 || result >= SPIN_HAND_COUNT) {
            return tr("screen.trs.spin.result_done");
        }
        return tr("screen.trs.spin.result", spinHandName(result));
    }

    private void renderStaticCardFace(GuiGraphics graphics, int index, int state, int previewLevel, int revealedLevel,
                                      net.minecraft.nbt.CompoundTag itemTag, int count, int price, int randomLevel,
                                      int cx, int cy, int cw, int ch) {
        if (state == 0) {
            int level = previewLevel;
            if (level <= 0 && TrsSetConfig.isRandomSingleObserveMode()) {
                level = randomLevel;
            }
            renderGrayCardIdle(graphics, cx, cy, cw, ch, level > 0 ? level : -1, false);
        } else if (state == 1) {
            renderWhiteCardSummary(graphics, index, cx, cy, cw, ch, revealedLevel, itemTag, count, price, false);
        } else {
            renderBlackCard(graphics, index, state, revealedLevel, itemTag, count, cx, cy, cw, ch, false);
        }
    }

    private float moveHighlight(float current, boolean hovered) {
        float target = hovered ? 1 : 0;
        if (!microAnimations) return target;
        return current + Math.copySign(Math.min(Math.abs(target - current), motionStep), target - current);
    }

    private float smoothSpinFeedback(float current, boolean active) {
        float target = active ? 1.0F : 0.0F;
        if (!microAnimations) return target;
        float next = current + (target - current) * spinMotionBlend;
        return Math.abs(target - next) < 0.005F ? target : next;
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int w, int h, int color, String label, boolean hovered, boolean mutedText) {
        ResourceLocation texture = getButtonTexture(color);
        var key = new ButtonMotionKey(renderingSpin, x, y, w, h);
        boolean interactive = !isObservationDrawActive() && (renderingSpin == (TidalClientData.getSpin() != null));
        boolean held = interactive && hovered && pressedInside(key);
        float highlight = hovered && interactive ? 1.0F : 0.0F;
        if (microAnimations) {
            float previous = buttonHover.getOrDefault(key, 0.0F);
            highlight = renderingSpin ? smoothSpinFeedback(previous, highlight > 0.0F)
                    : moveHighlight(previous, highlight > 0.0F);
            if (highlight > 0.0F) buttonHover.put(key, highlight);
            else buttonHover.remove(key);
        }
        float press = held ? 1.0F : 0.0F;
        if (renderingSpin && microAnimations) {
            press = smoothSpinFeedback(spinButtonPress.getOrDefault(key, 0.0F), held);
            if (press > 0.0F) spinButtonPress.put(key, press);
            else spinButtonPress.remove(key);
        }
        graphics.pose().pushPose();
        if (renderingSpin && microAnimations) {
            float scale = 1.0F - 0.035F * press;
            graphics.pose().translate(x + w / 2.0F, y + h / 2.0F + 1.0F * press, 0);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.pose().translate(-x - w / 2.0F, -y - h / 2.0F, 0);
        } else {
            graphics.pose().translate(0, held && microAnimations ? 1.5F : 0.0F, 0);
        }
        blitNineSlice(graphics, texture, x, y, w, h, 64, 18, 7, 4);
        if (color == PRESERVE_BUTTON) {
            drawOutline(graphics, x + 1, y + 1, w - 2, h - 2, 0x883F8B91);
        }
        int pressAlpha = Math.round(54.0F * press);
        if (pressAlpha > 0) graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, pressAlpha << 24);
        int highlightAlpha = Math.round(28.0F * highlight);
        if (highlightAlpha > 0) graphics.fill(x, y, x + w, y + h, (highlightAlpha << 24) | 0xFFFFFF);
        drawCenteredText(graphics, label, x + w / 2, y + (h - 8) / 2,
                mutedText ? 0xFFC9C3BA : 0xFFF2EEE5, false);
        graphics.pose().popPose();
    }

    private void drawCloseButton(GuiGraphics graphics, int x, int y, int w, int h, boolean hovered) {
        graphics.fill(x, y, x + w, y + h, hovered ? 0xCC343B43 : 0xAA242A31);
        drawOutline(graphics, x, y, w, h, hovered ? 0xFF8D9EAA : 0xFF56616B);
        int color = hovered ? 0xFFFFFFFF : 0xFFD8D2C8;
        for (int i = 0; i < 5; i++) {
            graphics.fill(x + 3 + i, y + 3 + i, x + 4 + i, y + 4 + i, color);
            graphics.fill(x + 7 - i, y + 3 + i, x + 8 - i, y + 4 + i, color);
        }
    }

    private int[] getCardBounds(int index) {
        int localIndex = Math.floorMod(index, CARD_COUNT);
        int row = localIndex / CARD_COLUMNS;
        int col = localIndex % CARD_COLUMNS;
        int cx = gridStartX + col * (cardWidth + CARD_GAP_X);
        int cy = gridStartY + row * (cardHeight + CARD_GAP_Y);
        return new int[]{cx, cy, cardWidth, cardHeight};
    }

    private int[] getChipRect(int cardX, int cardY, int cardW, int cardH, int displayIndex, int visibleCount) {
        int gap = 2;
        int markerW = 12;
        int markerH = 12;
        int total = markerW * visibleCount + gap * Math.max(0, visibleCount - 1);
        int startX = cardX + (cardW - total) / 2;
        int top = cardY + 12;
        int x = startX + displayIndex * (markerW + gap);
        return new int[]{x, top, markerW, markerH};
    }

    private int[] getPreviewButtonRect(int cx, int cy, int cw, int ch, boolean confirm) {
        int bh = ch < 126 ? 16 : 18;
        int by = cy + ch - bh - 10;
        int bw = (cw - 24 - 6) / 2;
        int bx = confirm ? cx + 10 : cx + 10 + bw + 6;
        return new int[]{bx, by, bw, bh};
    }

    private int[] getHoverObserveButtonRect(int cx, int cy, int cw, int ch) {
        int height = ch < 126 ? 16 : 18;
        return new int[]{cx + 10, cy + ch - height - 10, cw - 20, height};
    }

    private int[] getExpandedButtonRect(int cx, int cy, int cw, int ch, int slot) {
        int x = cx + 10;
        int mainH = ch < 126 ? 14 : 16;
        int smallH = ch < 126 ? 11 : 12;
        int width = cw - 20;
        int half = (width - 4) / 2;
        int buyY = cy + ch - (mainH + smallH + 15);
        int secondaryY = buyY + mainH + 5;
        if (slot == 0) {
            return new int[]{x, buyY, width, mainH};
        }
        if (slot == 2) {
            return new int[]{x, secondaryY, half, smallH};
        }
        if (slot == 3) {
            return new int[]{x + half + 4, secondaryY, half, smallH};
        }
        return new int[]{x, buyY, 0, 0};
    }

    private int[] getExpandedCloseRect(int cx, int cy, int cw) {
        return new int[]{cx + 6, cy + 6, 12, 12};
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
        return buyRect[1] - getExpandedPriceHeight() - 5;
    }

    private int getExpandedPriceHeight() {
        return 30;
    }

    private String getCurrencyDisplay(int level) {
        try {
            var cfg = TidalLevelsConfig.getLevel(level);
            int effectiveCost = effectiveObserveCost(cfg.observeCost);
            if (TidalClientData.getFreeObserveUses() > 0) {
                return Component.translatable("screen.trs.observe_free",
                        TidalClientData.getFreeObserveUses()).getString();
            }
            String currencyName;
            if (!cfg.observeCurrency.isItem()) {
                currencyName = Component.translatable("currency.trs.vss_money").getString();
            } else {
                var item = BuiltInRegistries.ITEM.get(cfg.observeCurrency.currencyId());
                currencyName = item == null || item == net.minecraft.world.item.Items.AIR
                        ? cfg.observeCurrency.currencyId().toString()
                        : new ItemStack(item).getHoverName().getString();
            }
            if (effectiveCost > 0 && hasObserveVoucher(level)) {
                return new ItemStack(ModItems.getObserveVoucher(level)).getHoverName().getString();
            }
            if (TidalClientData.getObserveDiscountUses() > 0
                    && TidalClientData.getObserveDiscountPercent() > 0) {
                return Component.translatable("screen.trs.observe_discounted", effectiveCost, currencyName,
                        TidalClientData.getObserveDiscountPercent(),
                        TidalClientData.getObserveDiscountUses()).getString();
            }
            return effectiveCost + " " + currencyName;
        } catch (Exception ex) {
            return "?";
        }
    }

    private int effectiveObserveCost(int baseCost) {
        if (TidalClientData.getFreeObserveUses() > 0) return 0;
        if (TidalClientData.getObserveDiscountUses() <= 0
                || TidalClientData.getObserveDiscountPercent() <= 0) return baseCost;
        return Math.max(0, (int) Math.ceil(baseCost
                * (100 - Math.min(100, TidalClientData.getObserveDiscountPercent())) / 100.0D));
    }

    private String getBuyCurrencyDisplay(int level, int price, OpenScreenPayload.CardPayload card) {
        try {
            var currency = redemptionCurrency(level, card);
            if (!currency.isItem()) {
                return price + " " + Component.translatable("currency.trs.vss_money").getString();
            }
            var item = BuiltInRegistries.ITEM.get(currency.currencyId());
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return price + " " + currency.currencyId();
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
        return Component.translatable("screen.trs.hint_buy_cost_detail",
                getBuyCurrencyDisplay(card.revealedLevel(), card.buyPrice(), card));
    }

    private Component getExpandedActionHeaderHint(int cardIndex) {
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(cardIndex);
        if (card == null || card.state() != 1) {
            return null;
        }
        int[] bounds = getCardBounds(cardIndex);
        int[] buyRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 0);
        int[] preserveRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 2);
        int[] abandonRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 3);
        int[] closeRect = getExpandedCloseRect(bounds[0], bounds[1], bounds[2]);
        if (isMouseOver(lastMouseX, lastMouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3])) {
            return getBuyHeaderHint(card);
        }
        if (isMouseOver(lastMouseX, lastMouseY, preserveRect[0], preserveRect[1], preserveRect[2], preserveRect[3])) {
            return Component.translatable(card.preserved() ? "screen.trs.hint_preserved" : "screen.trs.hint_preserve");
        }
        if (isMouseOver(lastMouseX, lastMouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3])) {
            return Component.translatable("screen.trs.hint_button_abandon_random");
        }
        if (isMouseOver(lastMouseX, lastMouseY, closeRect[0], closeRect[1], closeRect[2], closeRect[3])) {
            return Component.translatable("screen.trs.hint_button_close");
        }
        return null;
    }

    private boolean renderPreserveTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (openMenuIndex < 0) return false;
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
        if (card == null || card.state() != 1) return false;
        int[] bounds = getCardBounds(openMenuIndex);
        int[] preserveRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 2);
        if (!isMouseOver(lastMouseX, lastMouseY, preserveRect[0], preserveRect[1], preserveRect[2], preserveRect[3])) return false;
        List<Component> lines = new ArrayList<>();
        if (card.preserved()) {
            lines.add(Component.translatable("screen.trs.preserve_tooltip.already"));
        } else {
            lines.add(Component.translatable("screen.trs.preserve_tooltip.cost", TrsSetConfig.getPreserveCost(card.revealedLevel())));
            lines.add(Component.translatable("screen.trs.preserve_tooltip.remaining", TidalClientData.getPreserveRemaining()));
            if (TidalClientData.getPreserveRemaining() <= 0) {
                lines.add(Component.translatable("screen.trs.preserve_tooltip.no_uses"));
            } else if ((Minecraft.getInstance().player == null || !Minecraft.getInstance().player.isCreative())
                    && TidalClientData.getTideValue() < TrsSetConfig.getPreserveCost(card.revealedLevel())) {
                lines.add(Component.translatable("screen.trs.preserve_tooltip.not_enough"));
            }
        }
        graphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
        return true;
    }

    private boolean renderMainControlTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int[] history = getHistoryButtonRect();
        if (isMouseOver(lastScreenMouseX, lastScreenMouseY, history[0], history[1], history[2], history[3])) {
            graphics.renderComponentTooltip(this.font,
                    List.of(Component.translatable("screen.trs.history.tooltip.open")), mouseX, mouseY);
            return true;
        }
        int[] toggle = getDrawToggleRect();
        if (isMouseOver(lastScreenMouseX, lastScreenMouseY, toggle[0], toggle[1], toggle[2], toggle[3])) {
            graphics.renderComponentTooltip(this.font,
                    List.of(Component.translatable("screen.trs.tooltip.draw_toggle")), mouseX, mouseY);
            return true;
        }

        if (openMenuIndex >= 0) {
            OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
            if (card != null && card.state() == 1) {
                int[] bounds = getCardBounds(openMenuIndex);
                int[] buy = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 0);
                int[] abandon = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 3);
                int[] close = getExpandedCloseRect(bounds[0], bounds[1], bounds[2]);
                Component tip = null;
                if (isMouseOver(lastMouseX, lastMouseY, buy[0], buy[1], buy[2], buy[3])) {
                    tip = Component.translatable("screen.trs.tooltip.redeem", getBuyCurrencyDisplay(card.revealedLevel(), card.buyPrice(), card));
                } else if (isMouseOver(lastMouseX, lastMouseY, abandon[0], abandon[1], abandon[2], abandon[3])) {
                    tip = Component.translatable("screen.trs.tooltip.abandon");
                } else if (isMouseOver(lastMouseX, lastMouseY, close[0], close[1], close[2], close[3])) {
                    tip = Component.translatable("screen.trs.tooltip.collapse");
                }
                if (tip != null) {
                    graphics.renderComponentTooltip(this.font, List.of(tip), mouseX, mouseY);
                    return true;
                }
            }
        }

        if (hoveredCardIndex >= 0 && !TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode()) {
            List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
            OpenScreenPayload.CardPayload card = TidalClientData.getCard(hoveredCardIndex);
            if (card != null && card.state() == 0 && card.previewLevel() <= 0) {
                int[] bounds = getCardBounds(hoveredCardIndex);
                for (int displayIndex = 0; displayIndex < visibleLevels.size(); displayIndex++) {
                    int level = visibleLevels.get(displayIndex);
                    int[] chip = getChipRect(bounds[0], bounds[1], bounds[2], bounds[3], displayIndex, visibleLevels.size());
                    if (isMouseOver(lastMouseX, lastMouseY, chip[0], chip[1], chip[2], chip[3])) {
                        graphics.renderComponentTooltip(this.font, List.of(Component.translatable(
                                "screen.trs.tooltip.select_level", ROMAN_LEVELS[clamp(level - 1, 0, ROMAN_LEVELS.length - 1)])), mouseX, mouseY);
                        return true;
                    }
                }
            }
        }

        boolean hideLevelSelector = TrsSetConfig.isRandomSingleObserveMode() || TrsSetConfig.isBlindLevelObserveMode();
        if (!hideLevelSelector) {
            int[] prev = getBatchPrevRect();
            int[] level = getBatchLevelRect();
            int[] next = getBatchNextRect();
            Component tip = null;
            if (isMouseOver(lastMouseX, lastMouseY, prev[0], prev[1], prev[2], prev[3])) {
                tip = Component.translatable("screen.trs.tooltip.batch_level_down");
            } else if (isMouseOver(lastMouseX, lastMouseY, level[0], level[1], level[2], level[3])) {
                tip = Component.translatable("screen.trs.tooltip.batch_level", getBatchDisplayLevel());
            } else if (isMouseOver(lastMouseX, lastMouseY, next[0], next[1], next[2], next[3])) {
                tip = Component.translatable("screen.trs.tooltip.batch_level_up");
            }
            if (tip != null) {
                graphics.renderComponentTooltip(this.font, List.of(tip), mouseX, mouseY);
                return true;
            }
        }

        int[] observe = getBatchObserveRect();
        if (isMouseOver(lastMouseX, lastMouseY, observe[0], observe[1], observe[2], observe[3])) {
            graphics.renderComponentTooltip(this.font, List.of(Component.translatable(
                    "screen.trs.tooltip.observe_all", getRemainingGrayCardCount())), mouseX, mouseY);
            return true;
        }

        if (getPageCount() > 1) {
            int[] prev = getPagePrevRect();
            int[] next = getPageNextRect();
            Component tip = null;
            if (isMouseOver(lastMouseX, lastMouseY, prev[0], prev[1], prev[2], prev[3])) {
                tip = Component.translatable("screen.trs.tooltip.previous_page");
            } else if (isMouseOver(lastMouseX, lastMouseY, next[0], next[1], next[2], next[3])) {
                tip = Component.translatable("screen.trs.tooltip.next_page");
            }
            if (tip != null) {
                graphics.renderComponentTooltip(this.font, List.of(tip), mouseX, mouseY);
                return true;
            }
        }
        return false;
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
        int start = getPageStartIndex();
        int end = Math.min(getTotalCardCount(), start + CARD_COUNT);
        for (int cardIndex = start; cardIndex < end; cardIndex++) {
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
        if (isObservationDrawActive()) {
            return;
        }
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
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        computeLayout();
        if (isObservationDrawActive()) return true;
        TidalSpinPayload spin = TidalClientData.getSpin();
        int card = spin == null && !batchConfirmOpen ? getCardIndex(toLogicalX(mouseX), toLogicalY(mouseY)) : -1;
        mousePress = new MousePress(mouseX, mouseY, currentPage, openMenuIndex, card,
                TidalClientData.getCard(card), spin, batchConfirmOpen, spinSettleConfirmOpen);
        return true;
    }

    private boolean pressedInside(ButtonMotionKey key) {
        if (mousePress == null || (mousePress.spin() != null) != key.spin()) return false;
        double x = mousePress.x();
        double y = mousePress.y();
        if (key.spin()) {
            float scale = getOverlayScale(SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT);
            x = screenToOverlayX(x, getOverlayOriginX(SPIN_OVERLAY_WIDTH, scale), scale);
            y = screenToOverlayY(y, getOverlayOriginY(SPIN_OVERLAY_HEIGHT, scale), scale);
        } else {
            x = toLogicalX(x);
            y = toLogicalY(y);
        }
        return isMouseOver(x, y, key.x(), key.y(), key.width(), key.height());
    }

    private boolean clickInside(double x, double y, int left, int top, int w, int h) {
        boolean spin = activatingPress.spin() != null;
        double pressX = activatingPress.x();
        double pressY = activatingPress.y();
        if (spin) {
            float scale = getOverlayScale(SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT);
            pressX = screenToOverlayX(pressX, getOverlayOriginX(SPIN_OVERLAY_WIDTH, scale), scale);
            pressY = screenToOverlayY(pressY, getOverlayOriginY(SPIN_OVERLAY_HEIGHT, scale), scale);
        } else {
            pressX = toLogicalX(pressX);
            pressY = toLogicalY(pressY);
        }
        if (!isMouseOver(x, y, left, top, w, h) || !isMouseOver(pressX, pressY, left, top, w, h)) return false;
        return true;
    }

    private boolean activateClick(double screenMouseX, double screenMouseY) {
        double mouseX = toLogicalX(screenMouseX);
        double mouseY = toLogicalY(screenMouseY);
        if (TidalClientData.getSpin() != null) {
            return handleSpinOverlayClick(screenMouseX, screenMouseY);
        }

        if (batchConfirmOpen) {
            if (isActionPending()) return true;
            int[] yes = getBatchConfirmYesRect();
            int[] no = getBatchConfirmNoRect();
            if (clickInside(mouseX, mouseY, yes[0], yes[1], yes[2], yes[3])) {
                batchConfirmOpen = false;
                sendPendingAction(new InteractCardPayload(getPageStartIndex(), 5, getBatchActualLevel()));
                setTransientHeaderTip(Component.translatable("screen.trs.batch_requested"));
                TidalUiSounds.play("minecraft:ui.button.click", 0.4F, 1.0F);
                return true;
            }
            if (clickInside(mouseX, mouseY, no[0], no[1], no[2], no[3])) {
                batchConfirmOpen = false;
                TidalUiSounds.play("minecraft:ui.button.click", 0.65F, 0.85F);
                return true;
            }
            return true;
        }
        int[] toggleRect = getDrawToggleRect();
        if (isMouseOver(screenMouseX, screenMouseY, toggleRect[0], toggleRect[1], toggleRect[2], toggleRect[3])
                && isMouseOver(activatingPress.x(), activatingPress.y(), toggleRect[0], toggleRect[1], toggleRect[2], toggleRect[3])) {
            localObserveDrawEnabled = !localObserveDrawEnabled;
            setTransientHeaderTip(Component.translatable(localObserveDrawEnabled ? "screen.trs.draw_enabled" : "screen.trs.draw_disabled"));
            TidalUiSounds.play("minecraft:ui.button.click", 0.65F, localObserveDrawEnabled ? 1.15F : 0.85F);
            return true;
        }
        int[] historyRect = getHistoryButtonRect();
        if (isMouseOver(screenMouseX, screenMouseY, historyRect[0], historyRect[1], historyRect[2], historyRect[3])
                && isMouseOver(activatingPress.x(), activatingPress.y(), historyRect[0], historyRect[1], historyRect[2], historyRect[3])) {
            PacketDistributor.sendToServer(new HistoryActionPayload(HistoryActionPayload.OPEN));
            TidalUiSounds.play("minecraft:item.book.page_turn", 0.65F, 1.0F);
            return true;
        }
        if (handlePageControlClick(mouseX, mouseY)) {
            return true;
        }
        if (handleBatchBarClick(mouseX, mouseY)) {
            return true;
        }

        int releaseCard = getCardIndex(mouseX, mouseY);
        if (releaseCard != activatingPress.card()) return false;
        if (releaseCard >= 0 && isCardFlipping(releaseCard)) return true;
        if (openMenuIndex >= 0) {
            int originalMenuIndex = openMenuIndex;
            int[] bounds = getCardBounds(openMenuIndex);
            if (clickInside(mouseX, mouseY, bounds[0], bounds[1], bounds[2], bounds[3])) {
                int[] buyRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 0);
                int[] preserveRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 2);
                int[] abandonRect = getExpandedButtonRect(bounds[0], bounds[1], bounds[2], bounds[3], 3);
                int[] closeRect = getExpandedCloseRect(bounds[0], bounds[1], bounds[2]);
                if (clickInside(mouseX, mouseY, buyRect[0], buyRect[1], buyRect[2], buyRect[3])) {
                    if (isActionPending()) return true;
                    OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
                    if (card != null && !canAffordPurchase(card)) {
                        setTransientHeaderTip(Component.translatable("screen.trs.hint_not_enough_buy"));
                        return true;
                    }
                    sendPendingAction(new InteractCardPayload(openMenuIndex, 3, 0));
                    return true;
                }
                if (clickInside(mouseX, mouseY, preserveRect[0], preserveRect[1], preserveRect[2], preserveRect[3])) {
                    if (isActionPending()) return true;
                    OpenScreenPayload.CardPayload card = TidalClientData.getCard(openMenuIndex);
                    boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
                    if (card != null && !card.preserved() && TidalClientData.getPreserveRemaining() > 0
                            && (creative || TidalClientData.getTideValue() >= TrsSetConfig.getPreserveCost(card.revealedLevel()))) {
                        sendPendingAction(new InteractCardPayload(openMenuIndex, 7, 0));
                        TidalUiSounds.play("minecraft:block.amethyst_block.chime", 0.55F, 1.15F);
                    }
                    return true;
                }
                if (clickInside(mouseX, mouseY, abandonRect[0], abandonRect[1], abandonRect[2], abandonRect[3])) {
                    if (isActionPending()) return true;
                    sendPendingAction(new InteractCardPayload(openMenuIndex, 4, 0));
                    setTransientHeaderTip(Component.translatable("screen.trs.hint_abandoned_result"));
                    return true;
                }
                if (clickInside(mouseX, mouseY, closeRect[0], closeRect[1], closeRect[2], closeRect[3])) {
                    TidalUiSounds.play("minecraft:ui.button.click", 0.6F, 1.0F);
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
            return false;
        }
        OpenScreenPayload.CardPayload card = TidalClientData.getCard(index);
        if (card == null) {
            return false;
        }

        int[] bounds = getCardBounds(index);
        int cx = bounds[0];
        int cy = bounds[1];
        int cw = bounds[2];
        int ch = bounds[3];

        if (card.state() == 0) {
            if (isActionPending()) return true;
            int previewLevel = card.previewLevel();
            boolean blind = TrsSetConfig.isBlindLevelObserveMode();
            boolean random = TrsSetConfig.isRandomSingleObserveMode();
            if (previewLevel <= 0 && (blind || random)) {
                int[] observe = getHoverObserveButtonRect(cx, cy, cw, ch);
                int costLevel = blind ? TrsSetConfig.getBlindLevelCostLevel() : card.randomLevel();
                if (costLevel > 0 && clickInside(mouseX, mouseY, observe[0], observe[1], observe[2], observe[3])) {
                    playLevelSelectSound(costLevel);
                    sendPendingAction(new InteractCardPayload(index, 1, costLevel));
                }
                return true;
            }
            if (previewLevel > 0) {
                int[] yesRect = getPreviewButtonRect(cx, cy, cw, ch, true);
                int[] noRect = getPreviewButtonRect(cx, cy, cw, ch, false);
                if (clickInside(mouseX, mouseY, yesRect[0], yesRect[1], yesRect[2], yesRect[3])) {
                    if (!canAffordObserve(previewLevel)) {
                        setTransientHeaderTip(Component.translatable("screen.trs.hint_not_enough_observe"));
                        return true;
                    }
                    sendPendingAction(new InteractCardPayload(index, 2, 0));
                    return true;
                }
                if (clickInside(mouseX, mouseY, noRect[0], noRect[1], noRect[2], noRect[3])) {
                    TidalUiSounds.play("minecraft:ui.button.click", 0.6F, 1.0F);
                    sendPendingAction(new InteractCardPayload(index, 1, 0));
                    return true;
                }
            }

            if (!random && !blind) {
                List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
                for (int displayIndex = 0; displayIndex < visibleLevels.size(); displayIndex++) {
                    int level = visibleLevels.get(displayIndex);
                    int[] chip = getChipRect(cx, cy, cw, ch, displayIndex, visibleLevels.size());
                    if (clickInside(mouseX, mouseY, chip[0], chip[1], chip[2], chip[3])) {
                        playLevelSelectSound(level);
                        sendPendingAction(new InteractCardPayload(index, 1, level));
                        return true;
                    }
                }
            }
            return true;
        }

        if (card.state() == 1) {
            openMenuIndex = index;
            return true;
        }

        return false;
    }

    private boolean handleBatchBarClick(double mouseX, double mouseY) {
        if (TidalSpinConfig.enabled()) {
            for (int mode = 1; mode <= 3; mode++) {
                int[] rect = getSpinModeRect(mode);
                if (clickInside(mouseX, mouseY, rect[0], rect[1], rect[2], rect[3])) {
                    if (isActionPending()) return true;
                    if (!TidalSpinConfig.canStartMode(mode, TidalClientData.getTideValue())) {
                        setTransientHeaderTip(Component.translatable("screen.trs.spin.not_enough_progress"));
                        TidalUiSounds.play("minecraft:block.note_block.bass", 0.45F, 0.65F);
                        return true;
                    }
                    sendPendingAction(new InteractCardPayload(-1, 6, mode));
                    openMenuIndex = -1;
                    TidalUiSounds.play("minecraft:block.copper_bulb.turn_on", 0.36F, 1.0F);
                    return true;
                }
            }
        }
        int[] left = getBatchPrevRect();
        int[] right = getBatchNextRect();
        int[] observe = getBatchObserveRect();
        List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
        boolean hideLevelSelector = TrsSetConfig.isRandomSingleObserveMode() || TrsSetConfig.isBlindLevelObserveMode();
        if (!hideLevelSelector && clickInside(mouseX, mouseY, left[0], left[1], left[2], left[3])) {
            if (!visibleLevels.isEmpty()) {
                batchLevelDisplayIndex = (batchLevelDisplayIndex - 1 + visibleLevels.size()) % visibleLevels.size();
                playLevelSelectSound(getBatchActualLevel());
            }
            return true;
        }
        if (!hideLevelSelector && clickInside(mouseX, mouseY, right[0], right[1], right[2], right[3])) {
            if (!visibleLevels.isEmpty()) {
                batchLevelDisplayIndex = (batchLevelDisplayIndex + 1) % visibleLevels.size();
                playLevelSelectSound(getBatchActualLevel());
            }
            return true;
        }
        if (clickInside(mouseX, mouseY, observe[0], observe[1], observe[2], observe[3])) {
            if (getRemainingGrayCardCount() <= 0) {
                setTransientHeaderTip(Component.translatable("screen.trs.batch_no_cards"));
                return true;
            }
            batchConfirmOpen = true;
            openMenuIndex = -1;
            TidalUiSounds.play("minecraft:block.amethyst_block.chime", 0.65F, 0.95F);
            return true;
        }
        return false;
    }

    private boolean handlePageControlClick(double mouseX, double mouseY) {
        int pageCount = getPageCount();
        if (pageCount <= 1) {
            return false;
        }
        int[] prev = getPagePrevRect();
        int[] next = getPageNextRect();
        if (clickInside(mouseX, mouseY, prev[0], prev[1], prev[2], prev[3])) {
            if (currentPage > 0) {
                currentPage--;
                openMenuIndex = -1;
                TidalUiSounds.turnPage(false);
            }
            return true;
        }
        if (clickInside(mouseX, mouseY, next[0], next[1], next[2], next[3])) {
            if (currentPage < pageCount - 1) {
                currentPage++;
                openMenuIndex = -1;
                TidalUiSounds.turnPage(true);
            }
            return true;
        }
        return false;
    }

    private boolean handleSpinOverlayClick(double mouseX, double mouseY) {
        TidalSpinPayload spin = TidalClientData.getSpin();
        if (spin == null) {
            return false;
        }
        float overlayScale = getOverlayScale(SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT);
        int overlayOriginX = getOverlayOriginX(SPIN_OVERLAY_WIDTH, overlayScale);
        int overlayOriginY = getOverlayOriginY(SPIN_OVERLAY_HEIGHT, overlayScale);
        mouseX = screenToOverlayX(mouseX, overlayOriginX, overlayScale);
        mouseY = screenToOverlayY(mouseY, overlayOriginY, overlayScale);
        if (spinSettleConfirmOpen) {
            if (isActionPending()) return true;
            int[] yes = getSpinSettleYesRect();
            int[] no = getSpinSettleNoRect();
            if (clickInside(mouseX, mouseY, yes[0], yes[1], yes[2], yes[3])) {
                sendPendingAction(new TidalSpinActionPayload(spin.cardIndex(), TidalSpinActionPayload.ACTION_SETTLE, 0));
                TidalUiSounds.settle(spin.rewardAmount(), spin.handType());
                TidalClientData.clearSpin();
                spinMirrorSlot = -1;
                spinSettleConfirmOpen = false;
                return true;
            }
            if (clickInside(mouseX, mouseY, no[0], no[1], no[2], no[3])) {
                spinSettleConfirmOpen = false;
                TidalUiSounds.play("minecraft:ui.button.click", 0.65F, 0.9F);
                return true;
            }
            return true;
        }
        if (isSpinAnimationActive() || isActionPending()) {
            return true;
        }
        int[] overlay = getSpinOverlayRect();
        int x = overlay[0];
        int y = overlay[1];
        int w = overlay[2];
        int h = overlay[3];
        int slotW = 58;
        int slotH = 58;
        int lockH = 16;
        int gap = 10;
        int slotsTotal = slotW * 5 + gap * 4;
        int startX = x + (w - slotsTotal) / 2;
        int slotY = getSpinSlotY(y);
        for (int i = 0; i < 5; i++) {
            int sx = startX + i * (slotW + gap);
            int lockY = slotY + slotH + 5;
            if (clickInside(mouseX, mouseY, sx + 5, lockY, slotW - 10, lockH)) {
                sendPendingAction(new TidalSpinActionPayload(spin.cardIndex(), TidalSpinActionPayload.ACTION_LOCK, i));
                TidalUiSounds.lock(spin.locked()[i]);
                return true;
            }
        }

        int orbSector = getSpinOrbSector(mouseX, mouseY);
        if (orbSector >= 0 && orbSector < spin.orbs().length) {
            if (orbSector != getSpinOrbSector(screenToOverlayX(activatingPress.x(), overlayOriginX, overlayScale),
                    screenToOverlayY(activatingPress.y(), overlayOriginY, overlayScale))) return true;
            int op = spin.orbs()[orbSector];
            if (spinMirrorSlot >= 0) {
                if (orbSector != spinMirrorSlot && op != 4) {
                    sendPendingAction(new TidalSpinActionPayload(spin.cardIndex(), TidalSpinActionPayload.ACTION_MIRROR, spinMirrorSlot * 10 + orbSector));
                    spinMirrorSlot = -1;
                    TidalUiSounds.turnOrb(op);
                }
                return true;
            }
            if (op == 4) {
                spinMirrorSlot = orbSector;
                TidalUiSounds.turnOrb(4);
                return true;
            }
            sendPendingAction(new TidalSpinActionPayload(spin.cardIndex(), TidalSpinActionPayload.ACTION_ORB, orbSector));
            TidalUiSounds.turnOrb(op);
            return true;
        }

        int settleW = 96;
        int settleH = 22;
        int settleX = x + (w - settleW) / 2;
        int settleY = y + h - 42;
        if (clickInside(mouseX, mouseY, settleX, settleY, settleW, settleH)) {
            spinSettleConfirmOpen = true;
            TidalUiSounds.play("minecraft:ui.button.click", 0.65F, 1.1F);
            return true;
        }
        spinMirrorSlot = -1;
        return true;
    }

    private int[] getSpinOverlayRect() {
        return new int[]{0, 0, SPIN_OVERLAY_WIDTH, SPIN_OVERLAY_HEIGHT};
    }

    private float getOverlayScale(int designWidth, int designHeight) {
        float availableWidth = Math.max(1, this.width - OVERLAY_MARGIN * 2);
        float availableHeight = Math.max(1, this.height - OVERLAY_MARGIN * 2);
        return Math.min(1.0F, Math.min(availableWidth / (float) designWidth, availableHeight / (float) designHeight));
    }

    private int getOverlayOriginX(int designWidth, float scale) {
        return Math.round((this.width - designWidth * scale) / 2.0F);
    }

    private int getOverlayOriginY(int designHeight, float scale) {
        return Math.round((this.height - designHeight * scale) / 2.0F);
    }

    private double screenToOverlayX(double screenX, int originX, float scale) {
        return (screenX - originX) / Math.max(0.0001F, scale);
    }

    private double screenToOverlayY(double screenY, int originY, float scale) {
        return (screenY - originY) / Math.max(0.0001F, scale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != 0 || mousePress == null) return super.mouseReleased(mouseX, mouseY, button);
        MousePress press = mousePress;
        mousePress = null;
        if (isObservationDrawActive() || press.page() != currentPage || press.menu() != openMenuIndex
                || press.spin() != TidalClientData.getSpin() || press.batchDialog() != batchConfirmOpen
                || press.spinDialog() != spinSettleConfirmOpen
                || press.cardState() != TidalClientData.getCard(press.card())) return true;
        activatingPress = press;
        try {
            activateClick(mouseX, mouseY);
        } finally {
            activatingPress = null;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return (button == 0 && mousePress != null) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (spinSettleConfirmOpen && (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_E)) {
            spinSettleConfirmOpen = false;
            return true;
        }
        if (isSpinAnimationActive() && keyCode == GLFW.GLFW_KEY_SPACE) {
            finishSpinAnimation();
            return true;
        }
        if (isObservationDrawActive() && TrsSetConfig.observeDrawSkipKeyEnabled() && keyCode == GLFW.GLFW_KEY_SPACE) {
            finishObservationDraw();
            return true;
        }
        if (batchConfirmOpen && (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_E)) {
            batchConfirmOpen = false;
            return true;
        }

        if (ClientKeyHandler.matchesToggleKey(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_E) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (isObservationDrawActive() || !this.pendingDrawQueue.isEmpty()) {
            flushObservationDraws();
        }
        hoveredItemCardIndex = -1;
        Minecraft.getInstance().setScreen(null);
    }

    public void preserveStateForSubscreenReturn() {
        if (isObservationDrawActive() || !pendingDrawQueue.isEmpty()) flushObservationDraws();
        this.preserveStateOnNextInit = true;
    }

    private int getCardIndex(double mouseX, double mouseY) {
        int start = getPageStartIndex();
        int end = Math.min(getTotalCardCount(), start + CARD_COUNT);
        for (int i = start; i < end; i++) {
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

    private int[] getDrawToggleRect() {
        int headerX = panelX + 24;
        int headerW = panelWidth - 48;
        String count = Component.translatable("screen.trs.opened_count", getOpenedCount(), getTotalCardCount()).getString();
        int countX = headerX + headerW - this.font.width(count);
        int logicalX = countX - DRAW_TOGGLE_WIDTH - DRAW_TOGGLE_GAP;
        int logicalY = panelY + 19;
        return new int[]{
                Math.round(panelRenderX + logicalX * layoutScale),
                Math.round(panelRenderY + logicalY * layoutScale),
                Math.round(DRAW_TOGGLE_WIDTH * layoutScale),
                Math.round(DRAW_TOGGLE_HEIGHT * layoutScale)
        };
    }

    private int[] getHistoryButtonRect() {
        int[] toggle = getDrawToggleRect();
        return new int[]{
                toggle[0] - Math.round((HISTORY_BUTTON_WIDTH + HISTORY_BUTTON_GAP) * layoutScale),
                toggle[1],
                Math.round(HISTORY_BUTTON_WIDTH * layoutScale),
                toggle[3]
        };
    }

    private int getBatchBarY() {
        return panelY + panelHeight - PANEL_INNER_PADDING - BOTTOM_ACTION_BAR_HEIGHT + 8;
    }

    private int[] getBatchPrevRect() {
        int totalW = BATCH_LEVEL_BUTTON_W * 3 + 4 * 2 + BATCH_OBSERVE_BUTTON_W + 10;
        int x = panelX + (panelWidth - totalW) / 2;
        int y = getBatchBarY() + (BOTTOM_ACTION_BAR_HEIGHT - BATCH_LEVEL_BUTTON_H) / 2 - 2;
        return new int[]{x, y, BATCH_LEVEL_BUTTON_W, BATCH_LEVEL_BUTTON_H};
    }

    private int[] getBatchLevelRect() {
        int[] prev = getBatchPrevRect();
        return new int[]{prev[0] + prev[2] + 4, prev[1], BATCH_LEVEL_BUTTON_W, BATCH_LEVEL_BUTTON_H};
    }

    private int[] getBatchNextRect() {
        int[] level = getBatchLevelRect();
        return new int[]{level[0] + level[2] + 4, level[1], BATCH_LEVEL_BUTTON_W, BATCH_LEVEL_BUTTON_H};
    }

    private int[] getBatchObserveRect() {
        int[] next = getBatchNextRect();
        int y = getBatchBarY() + (BOTTOM_ACTION_BAR_HEIGHT - BATCH_OBSERVE_BUTTON_H) / 2 - 2;
        return new int[]{next[0] + next[2] + 10, y, BATCH_OBSERVE_BUTTON_W, BATCH_OBSERVE_BUTTON_H};
    }

    private int[] getSpinModeRect(int mode) {
        int x = panelX + 34 + (Math.max(1, Math.min(3, mode)) - 1) * (SPIN_MODE_BUTTON_W + SPIN_MODE_BUTTON_GAP);
        int y = getIndependentSpinBarY() + 21;
        return new int[]{x, y, SPIN_MODE_BUTTON_W, SPIN_MODE_BUTTON_H};
    }

    private int getIndependentSpinBarY() {
        return getBatchBarY() - 8;
    }

    private String spinModeShortName(int mode) {
        return switch (mode) {
            case 2 -> tr("screen.trs.spin.mode.returning");
            case 3 -> tr("screen.trs.spin.mode.deep");
            default -> tr("screen.trs.spin.mode.shallow");
        };
    }

    private int[] getPagePrevRect() {
        int w = 22;
        int h = 18;
        int x = panelX + panelWidth - 138;
        int y = getBatchBarY() + (BOTTOM_ACTION_BAR_HEIGHT - h) / 2 - 2;
        return new int[]{x, y, w, h};
    }

    private int[] getPageLabelRect() {
        int[] prev = getPagePrevRect();
        return new int[]{prev[0] + prev[2] + 4, prev[1], 34, prev[3]};
    }

    private int[] getPageNextRect() {
        int[] label = getPageLabelRect();
        return new int[]{label[0] + label[2] + 4, label[1], 22, label[3]};
    }

    private int[] getBatchConfirmYesRect() {
        int w = 58;
        int h = 18;
        int x = panelX + (panelWidth - 190) / 2 + 32;
        int y = panelY + (panelHeight - 72) / 2 + 44;
        return new int[]{x, y, w, h};
    }

    private int[] getBatchConfirmNoRect() {
        int[] yes = getBatchConfirmYesRect();
        return new int[]{yes[0] + yes[2] + 14, yes[1], yes[2], yes[3]};
    }

    private void normalizeBatchLevelSelection() {
        List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
        if (visibleLevels.isEmpty()) {
            this.batchLevelDisplayIndex = 0;
            return;
        }
        this.batchLevelDisplayIndex = clamp(this.batchLevelDisplayIndex, 0, visibleLevels.size() - 1);
    }

    private int getBatchActualLevel() {
        List<Integer> visibleLevels = TrsSetConfig.getVisibleLevelSlots();
        if (visibleLevels.isEmpty()) {
            return 1;
        }
        normalizeBatchLevelSelection();
        return visibleLevels.get(this.batchLevelDisplayIndex);
    }

    private String getBatchDisplayLevel() {
        return ROMAN_LEVELS[clamp(getBatchActualLevel() - 1, 0, ROMAN_LEVELS.length - 1)];
    }

    private int getRemainingGrayCardCount() {
        int count = 0;
        List<OpenScreenPayload.CardPayload> cards = TidalClientData.getCards();
        int start = getPageStartIndex();
        int end = Math.min(cards.size(), start + CARD_COUNT);
        for (int i = start; i < end; i++) {
            OpenScreenPayload.CardPayload card = cards.get(i);
            if (card != null && card.state() == 0) {
                count++;
            }
        }
        return count;
    }

    private int toLogicalX(double mouseX) {
        return Math.round((float) ((mouseX - panelRenderX) / Math.max(layoutScale, 0.0001F)));
    }

    private int toLogicalY(double mouseY) {
        return Math.round((float) ((mouseY - panelRenderY) / Math.max(layoutScale, 0.0001F)));
    }

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("trs", "textures/" + path + ".png");
    }

    private void blitTexture(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height, int textureWidth, int textureHeight) {
        graphics.blit(texture, x, y, width, height, 0.0F, 0.0F, textureWidth, textureHeight, textureWidth, textureHeight);
    }

    private void blitVerticalThreeSlice(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                                        int textureWidth, int textureHeight, int top, int bottom) {
        int middleSourceHeight = textureHeight - top - bottom;
        int middleTargetHeight = Math.max(0, height - top - bottom);
        graphics.blit(texture, x, y, width, top, 0.0F, 0.0F, textureWidth, top, textureWidth, textureHeight);
        if (middleTargetHeight > 0 && middleSourceHeight > 0) {
            graphics.blit(texture, x, y + top, width, middleTargetHeight, 0.0F, (float) top,
                    textureWidth, middleSourceHeight, textureWidth, textureHeight);
        }
        graphics.blit(texture, x, y + height - bottom, width, bottom, 0.0F, (float) (textureHeight - bottom),
                textureWidth, bottom, textureWidth, textureHeight);
    }

    private void blitNineSlice(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                               int textureWidth, int textureHeight, int borderX, int borderY) {
        int right = Math.min(borderX, width);
        int bottom = Math.min(borderY, height);
        int centerSourceWidth = textureWidth - borderX * 2;
        int centerSourceHeight = textureHeight - borderY * 2;
        int centerTargetWidth = Math.max(0, width - borderX - right);
        int centerTargetHeight = Math.max(0, height - borderY - bottom);

        blitSlice(graphics, texture, x, y, borderX, borderY, 0, 0, borderX, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y, centerTargetWidth, borderY, borderX, 0,
                centerSourceWidth, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y, right, borderY, textureWidth - right, 0,
                right, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x, y + borderY, borderX, centerTargetHeight, 0, borderY,
                borderX, centerSourceHeight, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y + borderY, centerTargetWidth, centerTargetHeight,
                borderX, borderY, centerSourceWidth, centerSourceHeight, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y + borderY, right, centerTargetHeight,
                textureWidth - right, borderY, right, centerSourceHeight, textureWidth, textureHeight);
        blitSlice(graphics, texture, x, y + height - bottom, borderX, bottom, 0, textureHeight - bottom,
                borderX, bottom, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y + height - bottom, centerTargetWidth, bottom,
                borderX, textureHeight - bottom, centerSourceWidth, bottom, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y + height - bottom, right, bottom,
                textureWidth - right, textureHeight - bottom, right, bottom, textureWidth, textureHeight);
    }

    private void blitSlice(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                           int sourceX, int sourceY, int sourceWidth, int sourceHeight,
                           int textureWidth, int textureHeight) {
        if (width <= 0 || height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
            return;
        }
        graphics.blit(texture, x, y, width, height, (float) sourceX, (float) sourceY,
                sourceWidth, sourceHeight, textureWidth, textureHeight);
    }

    private void drawCenteredText(GuiGraphics graphics, String text, int centerX, int y, int color, boolean shadow) {
        int textX = centerX - this.font.width(text) / 2;
        if (shadow) {
            graphics.drawString(this.font, text, textX + 1, y + 1, TEXT_GLOW_SHADOW, false);
        }
        graphics.drawString(this.font, text, textX, y, color, false);
    }

    private void drawOutline(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    private ResourceLocation getButtonTexture(int color) {
        if (color == GOLD_ACCENT) {
            return BUTTON_GOLD_TEXTURE;
        }
        if (color == SUCCESS_BUTTON) {
            return BUTTON_GREEN_TEXTURE;
        }
        if (color == DANGER_BUTTON) {
            return BUTTON_RED_TEXTURE;
        }
        return BUTTON_GRAY_TEXTURE;
    }

    private boolean isCardFlipping(int index) {
        long duration = getFlipDurationMs();
        return flipStartTime[index] > 0L && System.currentTimeMillis() - flipStartTime[index] < duration;
    }

    private static ItemStack parseClientItem(net.minecraft.nbt.CompoundTag itemTag) {
        return TidalClientData.displayItem(itemTag);
    }

    private void playLevelSelectSound(int level) {
        TidalUiSounds.selectLevel(level);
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

    private String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private String spinHandName(int hand) {
        int index = Math.max(0, Math.min(SPIN_HAND_COUNT - 1, hand));
        return tr("screen.trs.spin.hand." + index);
    }

    private String spinOrbName(int op) {
        return tr("screen.trs.spin.orb." + Math.floorMod(op, SPIN_ORB_COUNT));
    }

    private String spinOrbShortName(int op) {
        return switch (Math.floorMod(op, SPIN_ORB_COUNT)) {
            case 0 -> tr("screen.trs.spin.orb_short.0");
            case 1 -> tr("screen.trs.spin.orb_short.1");
            case 2 -> tr("screen.trs.spin.orb_short.2");
            case 3 -> tr("screen.trs.spin.orb_short.3");
            default -> tr("screen.trs.spin.orb_short.4");
        };
    }

    private String spinOrbName(TidalSpinPayload spin, int slot) {
        int op = slot < spin.orbs().length ? spin.orbs()[slot] : 0;
        int range = slot < spin.orbRanges().length ? spin.orbRanges()[slot] : 0;
        if (range < 0 && (op == 1 || op == 2 || op == 3)) {
            return switch (op) {
                case 1 -> tr("screen.trs.spin.orb_range.double_unknown");
                case 2 -> tr("screen.trs.spin.orb_range.triple_unknown");
                default -> tr("screen.trs.spin.orb_range.drift_unknown");
            };
        }
        return switch (op) {
            case 1 -> tr("screen.trs.spin.orb_range.double", range + 1, range + 2);
            case 2 -> tr("screen.trs.spin.orb_range.triple", range + 1, range + 3);
            case 3 -> range == 0
                    ? tr("screen.trs.spin.orb_range.drift_left")
                    : tr("screen.trs.spin.orb_range.drift_right");
            default -> spinOrbName(op);
        };
    }

    private Component spinOrbRangeDescription(TidalSpinPayload spin, int slot) {
        int op = slot < spin.orbs().length ? spin.orbs()[slot] : 0;
        int range = slot < spin.orbRanges().length ? spin.orbRanges()[slot] : 0;
        if (range < 0 && (op == 1 || op == 2 || op == 3)) {
            return Component.translatable("screen.trs.spin.orb.range_unknown");
        }
        return switch (op) {
            case 1 -> Component.translatable("screen.trs.spin.orb.range_desc", range + 1, range + 2);
            case 2 -> Component.translatable("screen.trs.spin.orb.range_desc", range + 1, range + 3);
            case 3 -> range == 0
                    ? Component.translatable("screen.trs.spin.orb.range_desc", 1, 2)
                    : Component.translatable("screen.trs.spin.orb.range_desc", 4, 5);
            default -> null;
        };
    }

    private String moonPhaseName(int phase) {
        return tr("screen.trs.spin.moon_phase." + Math.floorMod(phase, MOON_PHASE_COUNT));
    }

    private long getFlipDurationMs() {
        return TrsSetConfig.enableFlipAnimation() ? TrsSetConfig.getFlipAnimationDurationMs() : 0L;
    }

    private int getLevelAccent(int level) {
        return getHeaderColor(level, "menu_panel_header", GOLD_ACCENT);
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
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve()) {
                return true;
            }
            var cfg = TidalLevelsConfig.getLevel(level);
            int effectiveCost = effectiveObserveCost(cfg.observeCost);
            return effectiveCost <= 0 || hasObserveVoucher(level) || hasCurrency(cfg.observeCurrency, effectiveCost);
        } catch (Exception ex) {
            return true;
        }
    }

    private static CurrencyRef redemptionCurrency(int level, OpenScreenPayload.CardPayload card) {
        CurrencyRef saved = card == null ? null : RewardTypes.parseCurrencyTarget(card.redeemCurrency());
        return saved != null ? saved : TidalLevelsConfig.getLevel(level).redeemCurrency;
    }

    private boolean canAffordPurchase(OpenScreenPayload.CardPayload card) {
        try {
            var player = Minecraft.getInstance().player;
            if (player != null && player.getAbilities().instabuild && TrsSetConfig.creativeFreeRedeem()) return true;
            return hasRedeemVoucher(card.revealedLevel())
                    || hasCurrency(redemptionCurrency(card.revealedLevel(), card), card.buyPrice());
        } catch (Exception ex) {
            return true;
        }
    }

    private boolean hasObserveVoucher(int level) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        return player != null && PlayerInventoryAccess.hasItem(player, ModItems.getObserveVoucher(level));
    }

    private boolean hasRedeemVoucher(int level) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        return player != null && PlayerInventoryAccess.hasItem(player, ModItems.getRedeemVoucher(level));
    }

    private boolean hasCurrency(CurrencyRef currency, int required) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || player.getAbilities().instabuild) {
            return true;
        }
        if (!currency.isItem()) {
            return true;
        }
        long count = 0L;
        for (Iterable<ItemStack> stacks : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : stacks) {
                if (!stack.isEmpty() && currency.currencyId().equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    count += stack.getCount();
                    if (count >= required) return true;
                }
            }
        }
        return count >= required || com.trs.compat.WirelessItemPayment.mayPayFromTerminal(player);
    }
}

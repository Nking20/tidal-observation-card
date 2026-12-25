package com.trs.client;

import com.trs.data.PlayerTidalData;
import com.trs.network.OpenHistoryPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.RegistryAccess;

/** Player-facing recent redeem, abandon and spin results. */
public final class TidalHistoryScreen extends Screen {
    private static final int PANEL_W = 640;
    private static final int PANEL_H = 370;
    private static final int PANEL_TEXTURE_W = 640;
    private static final int PANEL_TEXTURE_H = 300;
    private static final int PANEL_TOP = 60;
    private static final int PANEL_BOTTOM = 16;
    private static final int MARGIN_X = 14;
    private static final int MARGIN_Y = 18;
    private static final int ROW_H = 40;
    private static final int PAGE_SIZE = 6;
    private static final ResourceLocation PANEL_TEXTURE = texture("gui/tidal_panel");
    private static final ResourceLocation BUTTON_GOLD_TEXTURE = texture("gui/button_gold");
    private static final ResourceLocation BUTTON_GRAY_TEXTURE = texture("gui/button_gray");
    private static final int TEXT = 0xFFF2EEE5;
    private static final int MUTED = 0xFFA9A59D;
    private static final int GOLD = 0xFFB99A63;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private final OpenHistoryPayload payload;
    private final Screen returnScreen;
    private boolean returning;
    private final Map<OpenHistoryPayload.Entry, ItemStack> primaryItems = new IdentityHashMap<>();
    private final Map<OpenHistoryPayload.Entry, ItemStack> secondaryItems = new IdentityHashMap<>();
    private int page;
    private final ReleaseClick<Integer> buttonClick = new ReleaseClick<>();
    private float layoutScale = 1.0F;
    private int originX;
    private int originY;
    private int lastMouseX;
    private int lastMouseY;

    public TidalHistoryScreen(OpenHistoryPayload payload, Screen returnScreen) {
        super(Component.translatable("screen.trs.history.title"));
        this.payload = payload;
        this.returnScreen = returnScreen;
        for (OpenHistoryPayload.Entry entry : payload.entries()) {
            primaryItems.put(entry, stack(entry.primaryItemTag(), entry.primaryCount()));
            secondaryItems.put(entry, stack(entry.secondaryItemTag(), entry.secondaryCount()));
        }
    }

    @Override
    protected void init() {
        computeLayout();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        lastMouseX = toLogicalX(mouseX);
        lastMouseY = toLogicalY(mouseY);
        graphics.fill(0, 0, width, height, 0xAA090C12);
        graphics.pose().pushPose();
        graphics.pose().translate(originX, originY, 0.0F);
        graphics.pose().scale(layoutScale, layoutScale, 1.0F);
        blitVerticalThreeSlice(graphics, PANEL_TEXTURE, 0, 0, PANEL_W, PANEL_H,
                PANEL_TEXTURE_W, PANEL_TEXTURE_H, PANEL_TOP, PANEL_BOTTOM);
        drawButton(graphics, 22, 20, 112, 22, false, tr("screen.trs.history.back"), over(22, 20, 112, 22), false);
        graphics.drawCenteredString(font, title, PANEL_W / 2, 27, GOLD);
        graphics.fill(22, 56, 618, 57, 0x554F6774);
        renderEntries(graphics);
        renderPageControls(graphics);
        graphics.pose().popPose();
        super.render(graphics, mouseX, mouseY, partialTick);
        renderItemTooltip(graphics, mouseX, mouseY);
    }

    private void renderEntries(GuiGraphics graphics) {
        List<OpenHistoryPayload.Entry> entries = payload.entries();
        if (entries.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("screen.trs.history.empty"), PANEL_W / 2, 176, MUTED);
            return;
        }
        int start = page * PAGE_SIZE;
        for (int visible = 0; visible < PAGE_SIZE && start + visible < entries.size(); visible++) {
            OpenHistoryPayload.Entry entry = entries.get(start + visible);
            int y = 66 + visible * ROW_H;
            graphics.fill(26, y, 614, y + 36, visible % 2 == 0 ? 0x5530383D : 0x4430383D);
            drawOutline(graphics, 26, y, 588, 36, 0x44596267);
            ItemStack primary = primaryItems.get(entry);
            if (!primary.isEmpty()) graphics.renderItem(primary, 34, y + 10);
            int color = entry.action() == PlayerTidalData.HISTORY_REDEEM ? 0xFF75B87B
                    : entry.action() == PlayerTidalData.HISTORY_ABANDON ? 0xFFC87A72 : GOLD;
            graphics.drawString(font, entryHeading(entry), 58, y + 6, color, false);
            String details = font.plainSubstrByWidth(entryDetails(entry).getString(), 465);
            graphics.drawString(font, details, 58, y + 20, TEXT, false);
            String time = formatTime(entry.timestamp());
            graphics.drawString(font, time, 602 - font.width(time), y + 6, MUTED, false);
        }
    }

    private void renderPageControls(GuiGraphics graphics) {
        int pages = Math.max(1, (payload.entries().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        graphics.fill(22, 314, 618, 315, 0x554F6774);
        drawButton(graphics, 232, 326, 54, 18, false, "‹", over(232, 326, 54, 18), page <= 0);
        graphics.drawCenteredString(font, Component.translatable("screen.trs.history.page", page + 1, pages), 320, 331, GOLD);
        drawButton(graphics, 354, 326, 54, 18, false, "›", over(354, 326, 54, 18), page >= pages - 1);
    }

    private Component entryHeading(OpenHistoryPayload.Entry entry) {
        String level = roman(entry.level());
        return switch (entry.action()) {
            case PlayerTidalData.HISTORY_ABANDON -> Component.translatable("screen.trs.history.heading_abandon", level);
            case PlayerTidalData.HISTORY_SPIN -> Component.translatable("screen.trs.history.heading_spin",
                    Component.translatable("screen.trs.spin.mode." + spinMode(entry.detailA())),
                    Component.translatable("screen.trs.spin.hand." + Math.max(0, Math.min(6, entry.detailB()))));
            default -> Component.translatable("screen.trs.history.heading_redeem", level);
        };
    }

    private Component entryDetails(OpenHistoryPayload.Entry entry) {
        ItemStack primary = primaryItems.get(entry);
        ItemStack secondary = secondaryItems.get(entry);
        if (entry.action() == PlayerTidalData.HISTORY_ABANDON) {
            if ("effect".equals(entry.rewardType())) {
                return secondary.isEmpty()
                        ? Component.translatable("screen.trs.history.abandon_effect_no_return", itemName(primary))
                        : Component.translatable("screen.trs.history.abandon_effect_line", itemName(primary), itemName(secondary), entry.secondaryCount());
            }
            return secondary.isEmpty()
                    ? Component.translatable("screen.trs.history.abandon_no_return", itemName(primary), entry.primaryCount())
                    : Component.translatable("screen.trs.history.abandon_line", itemName(primary), entry.primaryCount(),
                            itemName(secondary), entry.secondaryCount());
        }
        if (entry.action() == PlayerTidalData.HISTORY_SPIN) {
            return primary.isEmpty()
                    ? Component.translatable("screen.trs.history.spin_empty")
                    : Component.translatable("screen.trs.history.spin_line", itemName(primary), entry.primaryCount());
        }
        return "effect".equals(entry.rewardType())
                ? Component.translatable("screen.trs.history.redeem_effect_line", itemName(primary))
                : Component.translatable("screen.trs.history.redeem_line", itemName(primary), entry.primaryCount());
    }

    private void renderItemTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int visible = (lastMouseY - 66) / ROW_H;
        if (lastMouseX < 34 || lastMouseX >= 50 || lastMouseY < 66 || visible < 0 || visible >= PAGE_SIZE) return;
        int index = page * PAGE_SIZE + visible;
        if (index >= payload.entries().size()) return;
        ItemStack stack = primaryItems.get(payload.entries().get(index));
        if (!stack.isEmpty()) graphics.renderTooltip(font, stack, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return button == 0 && buttonClick.press(buttonAt(mouseX, mouseY))
                || super.mouseClicked(mouseX, mouseY, button);
    }

    private Integer buttonAt(double mouseX, double mouseY) {
        int x = toLogicalX(mouseX);
        int y = toLogicalY(mouseY);
        if (inside(x, y, 22, 20, 112, 22)) return 0;
        int pages = Math.max(1, (payload.entries().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (inside(x, y, 232, 326, 54, 18) && page > 0) return -1;
        if (inside(x, y, 354, 326, 54, 18) && page < pages - 1) return 1;
        return null;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && buttonClick.isArmed()) {
            Integer target = buttonAt(mouseX, mouseY);
            if (buttonClick.release(target)) {
                if (target == 0) onClose();
                else page += target;
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    Screen returnScreen() { return returnScreen; }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int pages = Math.max(1, (payload.entries().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(pages - 1, page - (int) Math.signum(scrollY)));
        return pages > 1 || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        returning = true;
        Minecraft.getInstance().setScreen(returnScreen);
    }

    @Override
    public void removed() {
        if (!returning && returnScreen instanceof TidalScreen tidalScreen) tidalScreen.closeCardView();
        super.removed();
    }

    private static ItemStack stack(CompoundTag tag, int count) {
        Minecraft mc = Minecraft.getInstance();
        var registries = mc.getConnection() != null ? mc.getConnection().registryAccess() : RegistryAccess.EMPTY;
        ItemStack stack = ItemStack.parseOptional(registries, tag);
        if (!stack.isEmpty()) stack.setCount(Math.max(1, count));
        return stack;
    }

    private static Component itemName(ItemStack stack) {
        return stack.isEmpty() ? Component.translatable("screen.trs.history.nothing") : stack.getHoverName();
    }

    private static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> "-";
        };
    }

    private static String spinMode(int mode) {
        return mode == 2 ? "returning" : mode == 3 ? "deep" : "shallow";
    }

    private static String formatTime(long timestamp) {
        try {
            return TIME_FORMAT.format(Instant.ofEpochMilli(timestamp));
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private void computeLayout() {
        float availableWidth = Math.max(1, width - MARGIN_X * 2);
        float availableHeight = Math.max(1, height - MARGIN_Y * 2);
        layoutScale = Math.max(0.1F, Math.min(availableWidth / PANEL_W, availableHeight / PANEL_H));
        originX = Math.max(MARGIN_X, (width - Math.round(PANEL_W * layoutScale)) / 2);
        originY = Math.max(MARGIN_Y, (height - Math.round(PANEL_H * layoutScale)) / 2);
    }

    private int toLogicalX(double screenX) {
        return Math.round((float) ((screenX - originX) / Math.max(layoutScale, 0.0001F)));
    }

    private int toLogicalY(double screenY) {
        return Math.round((float) ((screenY - originY) / Math.max(layoutScale, 0.0001F)));
    }

    private boolean over(int x, int y, int w, int h) {
        return inside(lastMouseX, lastMouseY, x, y, w, h);
    }

    private static boolean inside(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    private String tr(String key) {
        return Component.translatable(key).getString();
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int w, int h, boolean gold,
                            String label, boolean hovered, boolean disabled) {
        blitNineSlice(graphics, gold ? BUTTON_GOLD_TEXTURE : BUTTON_GRAY_TEXTURE, x, y, w, h, 64, 18, 7, 4);
        if (disabled) graphics.fill(x, y, x + w, y + h, 0x99121619);
        else if (hovered) graphics.fill(x, y, x + w, y + h, 0x1AFFFFFF);
        if (!disabled && hovered && buttonClick.isPressed(y < 100 ? 0 : (x < 300 ? -1 : 1))) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x40000000);
        }
        graphics.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, disabled ? 0xFF777A7C : TEXT);
    }

    private void drawOutline(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("trs", "textures/" + path + ".png");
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
        int csw = textureWidth - borderX * 2;
        int csh = textureHeight - borderY * 2;
        int ctw = Math.max(0, width - borderX - right);
        int cth = Math.max(0, height - borderY - bottom);
        blitSlice(graphics, texture, x, y, borderX, borderY, 0, 0, borderX, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y, ctw, borderY, borderX, 0, csw, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y, right, borderY, textureWidth - right, 0, right, borderY, textureWidth, textureHeight);
        blitSlice(graphics, texture, x, y + borderY, borderX, cth, 0, borderY, borderX, csh, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y + borderY, ctw, cth, borderX, borderY, csw, csh, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y + borderY, right, cth, textureWidth - right, borderY, right, csh, textureWidth, textureHeight);
        blitSlice(graphics, texture, x, y + height - bottom, borderX, bottom, 0, textureHeight - bottom, borderX, bottom, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + borderX, y + height - bottom, ctw, bottom, borderX, textureHeight - bottom, csw, bottom, textureWidth, textureHeight);
        blitSlice(graphics, texture, x + width - right, y + height - bottom, right, bottom, textureWidth - right, textureHeight - bottom, right, bottom, textureWidth, textureHeight);
    }

    private void blitSlice(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                           int sourceX, int sourceY, int sourceWidth, int sourceHeight, int textureWidth, int textureHeight) {
        if (width <= 0 || height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) return;
        graphics.blit(texture, x, y, width, height, (float) sourceX, (float) sourceY,
                sourceWidth, sourceHeight, textureWidth, textureHeight);
    }
}

package com.trs.client;

import net.minecraft.client.gui.GuiGraphics;

final class EditorScrollbar {
    private final int x;
    private final int y;
    private final int height;
    private final int rows;
    private double grabOffset = -1;

    EditorScrollbar(int x, int y, int height, int rows) {
        this.x = x;
        this.y = y;
        this.height = height;
        this.rows = rows;
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + 6 && mouseY >= y && mouseY < y + height;
    }

    boolean dragging() { return grabOffset >= 0; }
    void release() { grabOffset = -1; }

    int press(double mouseY, int offset, int max) {
        if (max <= 0) return offset;
        int thumb = thumbHeight(max);
        int top = thumbTop(offset, max);
        if (mouseY >= top && mouseY < top + thumb) {
            grabOffset = mouseY - top;
            return offset;
        }
        grabOffset = thumb / 2.0;
        return drag(mouseY, max);
    }

    int drag(double mouseY, int max) {
        if (max <= 0) return 0;
        int travel = height - 2 - thumbHeight(max);
        return net.minecraft.util.Mth.clamp((int) Math.round((mouseY - y - 1 - grabOffset) * max / travel), 0, max);
    }

    int thumbHeight(int max) { return net.minecraft.util.Mth.clamp((height - 2) * rows / (rows + max), 8, height - 3); }
    int thumbTop(int offset, int max) {
        if (max <= 0) return y + 1;
        return y + 1 + (height - 2 - thumbHeight(max)) * offset / max;
    }

    void render(GuiGraphics graphics, int offset, int max) {
        graphics.fill(x, y, x + 6, y + height, 0xFFFFFFFF);
        graphics.fill(x, y, x + 5, y + height - 1, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + 5, y + height - 1, 0xFF8B8B8B);
        if (max <= 0) return;
        int top = thumbTop(offset, max);
        graphics.fill(x + 1, top, x + 5, top + thumbHeight(max), dragging() ? 0xFFFFFFFF : 0xFFD6D6D6);
    }
}

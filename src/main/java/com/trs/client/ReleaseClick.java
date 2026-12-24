package com.trs.client;

import java.util.Objects;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;

final class ReleaseClick<T> {
    private T pressed;

    boolean press(T target) {
        pressed = target;
        return target != null;
    }

    boolean release(T target) {
        T before = pressed;
        pressed = null;
        return before != null && Objects.equals(before, target);
    }

    void cancel() { pressed = null; }

    boolean isPressed(T target) { return pressed != null && Objects.equals(pressed, target); }
    boolean isArmed() { return pressed != null; }

    static AbstractButton buttonAt(Iterable<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractButton button && button.active && button.visible && button.isMouseOver(x, y)) return button;
        }
        return null;
    }

    static void drawPressed(GuiGraphics graphics, AbstractWidget button) {
        int x = button.getX();
        int y = button.getY();
        graphics.fill(x + 1, y + 1, x + button.getWidth() - 1, y + button.getHeight() - 1, 0x40000000);
    }
}

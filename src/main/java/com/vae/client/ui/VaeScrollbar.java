package com.vae.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

/**
 * Interactive draggable vertical scrollbar supporting mouse-thumb dragging and click-on-track jumping.
 */
final class VaeScrollbar {
    static final int BAR_WIDTH = 5;

    private boolean active;
    private int x, y, h;
    private int thumbY, thumbH;
    private int maxScroll;
    private boolean dragging;
    private double dragGrabOffsetY;

    void draw(GuiGraphics gg, int x, int y, int h, int scrollOffset, int visibleCount, int totalCount, int mx, int my) {
        if (totalCount <= visibleCount || h < 16) {
            active = false;
            dragging = false;
            return;
        }
        this.active = true;
        this.x = x;
        this.y = y;
        this.h = h;
        this.maxScroll = Math.max(1, totalCount - visibleCount);
        this.thumbH = Math.max(18, Math.min(h - 2, (int) Math.round((double) visibleCount / totalCount * h)));
        int track = Math.max(1, h - thumbH);
        int clamped = Mth.clamp(scrollOffset, 0, maxScroll);
        this.thumbY = y + (int) Math.round((double) clamped / maxScroll * track);

        boolean hov = hit(mx, my);
        gg.fill(x, y, x + BAR_WIDTH, y + h, VaeTheme.SCROLL_TRACK);
        int thumbColor = dragging ? VaeTheme.ACCENT_BLUE : hov ? VaeTheme.SCROLL_THUMB_HOVER : VaeTheme.SCROLL_THUMB;
        gg.fill(x, thumbY, x + BAR_WIDTH, thumbY + thumbH, thumbColor);
        if (dragging || hov) {
            gg.fill(x + 1, thumbY + 2, x + BAR_WIDTH - 1, thumbY + thumbH - 2, 0x33FFFFFF);
        }
    }

    boolean isDragging() {
        return dragging;
    }

    boolean hit(double mx, double my) {
        return active && mx >= x - 3 && mx <= x + BAR_WIDTH + 3 && my >= y && my <= y + h;
    }

    boolean mouseClicked(double mx, double my, int button, IntConsumer setScroll) {
        if (!active || button != 0 || !hit(mx, my)) return false;
        dragging = true;
        if (my >= thumbY && my <= thumbY + thumbH) {
            dragGrabOffsetY = my - thumbY;
        } else {
            dragGrabOffsetY = thumbH / 2.0;
            updateScrollFromMouse(my, setScroll);
        }
        return true;
    }

    boolean mouseDragged(double my, IntConsumer setScroll) {
        if (!dragging) return false;
        updateScrollFromMouse(my, setScroll);
        return true;
    }

    boolean mouseReleased() {
        if (!dragging) return false;
        dragging = false;
        return true;
    }

    void reset() {
        active = false;
        dragging = false;
    }

    private void updateScrollFromMouse(double my, IntConsumer setScroll) {
        int track = Math.max(1, h - thumbH);
        double rel = (my - dragGrabOffsetY - y) / track;
        int target = (int) Math.round(Mth.clamp(rel, 0.0, 1.0) * maxScroll);
        setScroll.accept(target);
    }
}

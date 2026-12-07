package com.vae.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

/**
 * Interactive draggable vertical scrollbar styled as a recessed stone track with a 3D beveled handle.
 */
final class VaeScrollbar {
    static final int BAR_WIDTH = 6;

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
        // Recessed stone groove track
        gg.fill(x, y, x + BAR_WIDTH, y + h, VaeTheme.SCROLL_TRACK);
        gg.fill(x, y, x + 1, y + h, VaeTheme.INSET_DARK);

        // Raised 3D beveled stone/brass thumb
        int fill = dragging ? VaeTheme.SCROLL_THUMB_DRAG
                : hov ? VaeTheme.SCROLL_THUMB_HOVER : VaeTheme.SCROLL_THUMB;
        int light = dragging ? VaeTheme.BRASS_LIGHT : VaeTheme.BTN_HOVER_LIGHT;
        int dark = dragging ? VaeTheme.BRASS_DARK : VaeTheme.BTN_DARK;
        gg.fill(x, thumbY, x + BAR_WIDTH, thumbY + thumbH, VaeTheme.BORDER_OUTER);
        gg.fill(x + 1, thumbY + 1, x + BAR_WIDTH - 1, thumbY + thumbH - 1, fill);
        gg.fill(x + 1, thumbY + 1, x + BAR_WIDTH - 1, thumbY + 2, light);
        gg.fill(x + 1, thumbY + 1, x + 2, thumbY + thumbH - 1, light);
        gg.fill(x + 1, thumbY + thumbH - 2, x + BAR_WIDTH - 1, thumbY + thumbH - 1, dark);
        gg.fill(x + BAR_WIDTH - 2, thumbY + 1, x + BAR_WIDTH - 1, thumbY + thumbH - 1, dark);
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

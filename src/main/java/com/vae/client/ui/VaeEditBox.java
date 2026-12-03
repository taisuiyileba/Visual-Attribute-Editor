package com.vae.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

final class VaeEditBox extends EditBox {
    private final int outerHeight;
    private final int topPadding;
    private boolean frameVisible = true;

    VaeEditBox(int x, int y, int width, int height, Component label) {
        super(VaeWidgetFont.INSTANCE, x + 4, y + (height - 8) / 2, width - 8, height, label);
        outerHeight = height;
        topPadding = (height - 8) / 2;
        setBordered(false);
        setTextColor(VaeTheme.TEXT_PRIMARY);
    }

    void setFrameVisible(boolean visible) {
        frameVisible = visible;
    }

    @Override
    public void renderWidget(GuiGraphics gg, int mx, int my, float partialTick) {
        if (frameVisible) {
            VaeDrawHelper.drawBox(gg, getX() - 4, getY() - topPadding, getWidth() + 8, outerHeight,
                    VaeTheme.BG_INPUT, isFocused() ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_DEFAULT);
        }
        super.renderWidget(gg, mx, my, partialTick);
    }

    @Override
    public boolean isMouseOver(double mx, double my) {
        return visible && active && VaeDrawHelper.hit(mx, my, getX() - 4, getY() - topPadding, getWidth() + 8, outerHeight);
    }

    @Override
    protected boolean clicked(double mx, double my) {
        return isMouseOver(mx, my);
    }
}

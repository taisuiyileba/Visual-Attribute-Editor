package com.vae.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/** Keeps the game's EditBox input behavior while supplying VAE's measurement and drawing. */
final class VaeWidgetFont extends Font {
    static final VaeWidgetFont INSTANCE = new VaeWidgetFont();

    private VaeWidgetFont() {
        super(id -> { throw new UnsupportedOperationException("VAE widgets use their own glyph atlas"); }, false);
    }

    @Override
    public int width(String text) {
        return VaeSmoothFont.getInstance().literalWidth(text);
    }

    @Override
    public String plainSubstrByWidth(String text, int maxWidth) {
        return plainSubstrByWidth(text, maxWidth, false);
    }

    @Override
    public String plainSubstrByWidth(String text, int maxWidth, boolean reverse) {
        return VaeSmoothFont.getInstance().fitLiteral(text, maxWidth, reverse);
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return drawInBatch(FormattedCharSequence.forward(text, Style.EMPTY), x, y, color, shadow, pose, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light, boolean bidi) {
        return drawInBatch(text, x, y, color, shadow, pose, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(Component text, float x, float y, int color, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return drawInBatch(text.getVisualOrderText(), x, y, color, shadow, pose, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return VaeSmoothFont.getInstance().drawStyled(text, x, y, color, pose, buffers);
    }
}


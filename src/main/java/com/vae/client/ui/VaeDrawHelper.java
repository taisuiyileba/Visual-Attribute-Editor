package com.vae.client.ui;

import net.minecraft.client.gui.GuiGraphics;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared Dark Deepslate Workshop drawing primitives:
 * 3D pixel-beveled stone slabs, recessed wells/slots, engraved grooves, and forged-brass controls.
 */
public final class VaeDrawHelper {
    enum ButtonTone {
        STONE,
        BRASS,
        SELECTED,
        PURPLE_SELECTED,
        SUCCESS,
        WARNING,
        DANGER,
        DANGER_SOLID,
        SUBTLE
    }

    private VaeDrawHelper() {
    }

    public static void drawText(GuiGraphics gg, String text, float x, float y, int color) {
        VaeSmoothFont.getInstance().draw(gg, text, x, y, color);
    }

    public static void drawShadowText(GuiGraphics gg, String text, float x, float y, int color) {
        if (text == null || text.isEmpty()) return;
        if (color != VaeTheme.TEXT_DARK && color != VaeTheme.TEXT_DISABLED) {
            VaeSmoothFont.getInstance().draw(gg, stripFormatting(text), x + 1f, y + 1f, VaeTheme.TEXT_SHADOW);
        }
        VaeSmoothFont.getInstance().draw(gg, text, x, y, color);
    }

    private static String stripFormatting(String text) {
        if (text.indexOf('§') < 0) return text;
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§' && i + 1 < text.length()) {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public static int textWidth(String text) {
        return VaeSmoothFont.getInstance().width(text);
    }

    public static String trim(String text, int maxWidth) {
        return VaeSmoothFont.getInstance().trimToWidth(text, maxWidth);
    }

    public static void drawHeading(GuiGraphics gg, String text, int x, int y, int maxWidth, int color) {
        float scale = 1.2f;
        gg.pose().pushPose();
        gg.pose().translate(x, y, 0);
        gg.pose().scale(scale, scale, 1);
        drawShadowText(gg, trim(text, (int) (maxWidth / scale)), 0, 0, color);
        gg.pose().popPose();
    }

    /**
     * Main solid deepslate window frame with 1px notched Minecraft outer border,
     * 3D raised stone bevel, and restrained forged-brass corner clamps.
     */
    static void drawWindowFrame(GuiGraphics gg, int x, int y, int w, int h) {
        if (w <= 4 || h <= 4) return;
        // Notched outer ink border (classic Minecraft GUI silhouette)
        gg.fill(x + 1, y, x + w - 1, y + 1, VaeTheme.BORDER_OUTER);
        gg.fill(x + 1, y + h - 1, x + w - 1, y + h, VaeTheme.BORDER_OUTER);
        gg.fill(x, y + 1, x + 1, y + h - 1, VaeTheme.BORDER_OUTER);
        gg.fill(x + w - 1, y + 1, x + w, y + h - 1, VaeTheme.BORDER_OUTER);

        // Solid warm charcoal stone body
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, VaeTheme.BG_WINDOW);

        // Inner 3D raised pixel bevel
        gg.fill(x + 1, y + 1, x + w - 2, y + 2, VaeTheme.BEVEL_LIGHT);
        gg.fill(x + 1, y + 2, x + 2, y + h - 2, VaeTheme.BEVEL_LIGHT);
        gg.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, VaeTheme.BEVEL_DARK);
        gg.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, VaeTheme.BEVEL_DARK);
        gg.fill(x + w - 2, y + 1, x + w - 1, y + 2, VaeTheme.BEVEL_CORNER);
        gg.fill(x + 1, y + h - 2, x + 2, y + h - 1, VaeTheme.BEVEL_CORNER);

        // Subtle forged-brass corner clamps seated along the 1px bevel ring
        int clamp = Math.min(7, Math.min(w, h) / 6);
        if (clamp >= 3) {
            // Top-left lit brass
            gg.fill(x + 1, y + 1, x + 1 + clamp, y + 2, VaeTheme.BRASS_LIGHT);
            gg.fill(x + 1, y + 2, x + 2, y + 1 + clamp, VaeTheme.BRASS_LIGHT);
            // Top-right warm brass
            gg.fill(x + w - 1 - clamp, y + 1, x + w - 1, y + 2, VaeTheme.BRASS_FILL);
            gg.fill(x + w - 2, y + 2, x + w - 1, y + 1 + clamp, VaeTheme.BRASS_BORDER);
            // Bottom-left warm brass
            gg.fill(x + 1, y + h - 1 - clamp, x + 2, y + h - 1, VaeTheme.BRASS_FILL);
            gg.fill(x + 2, y + h - 2, x + 1 + clamp, y + h - 1, VaeTheme.BRASS_BORDER);
            // Bottom-right burnished brass
            gg.fill(x + w - 1 - clamp, y + h - 2, x + w - 1, y + h - 1, VaeTheme.BRASS_BORDER);
            gg.fill(x + w - 2, y + h - 1 - clamp, x + w - 1, y + h - 2, VaeTheme.BRASS_BORDER);
        }
    }

    /** Header band inside a modal window frame with chiseled bottom groove and brass icon. */
    static void drawWindowHeader(GuiGraphics gg, int x, int y, int w, String label, VaeIcon icon) {
        gg.fill(x + 2, y + 2, x + w - 2, y + 23, VaeTheme.BG_HEADER);
        drawGrooveH(gg, x + 2, y + 23, w - 4);
        icon.drawCentered(gg, x + 15f, y + 12.5f, 12f, VaeTheme.BRASS_TEXT);
        drawHeading(gg, label, x + 26, y + 6, w - 84, VaeTheme.TEXT_PRIMARY);
    }

    /** Elevated floating slab for dropdowns, dialogs, and popups. */
    static void drawFloatingFrame(GuiGraphics gg, int x, int y, int w, int h) {
        if (w <= 4 || h <= 4) return;
        // Drop shadow
        gg.fill(x + 2, y + h, x + w + 2, y + h + 2, 0x66080706);
        gg.fill(x + w, y + 2, x + w + 2, y + h, 0x66080706);

        // Outer frame + solid stone fill
        gg.fill(x, y, x + w, y + h, VaeTheme.BORDER_OUTER);
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, VaeTheme.BG_FLOATING);

        // Raised bevel with warm forged-brass top lip
        gg.fill(x + 1, y + 1, x + w - 1, y + 2, VaeTheme.BRASS_BORDER);
        gg.fill(x + 1, y + 2, x + 2, y + h - 2, VaeTheme.BEVEL_LIGHT);
        gg.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, VaeTheme.BEVEL_DARK);
        gg.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, VaeTheme.BEVEL_DARK);
        gg.fill(x + 1, y + h - 2, x + 2, y + h - 1, VaeTheme.BEVEL_CORNER);
    }

    /** Recessed stone pit/well (inverted 3D bevel: top-left shadow, bottom-right highlight). */
    static void drawRecessedWell(GuiGraphics gg, int x, int y, int w, int h) {
        drawRecessedWell(gg, x, y, w, h, VaeTheme.BG_WELL, false);
    }

    static void drawRecessedWell(GuiGraphics gg, int x, int y, int w, int h, int fill, boolean focused) {
        if (w <= 2 || h <= 2) return;
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        if (focused) {
            // Crisp forged-brass focus rim
            gg.fill(x, y, x + w, y + 1, VaeTheme.BRASS_BORDER);
            gg.fill(x, y + h - 1, x + w, y + h, VaeTheme.BRASS_BORDER);
            gg.fill(x, y + 1, x + 1, y + h - 1, VaeTheme.BRASS_BORDER);
            gg.fill(x + w - 1, y + 1, x + w, y + h - 1, VaeTheme.BRASS_BORDER);
            if (w > 4 && h > 4) {
                gg.fill(x + 1, y + 1, x + w - 1, y + 2, VaeTheme.INSET_DARK);
            }
        } else {
            gg.fill(x, y, x + w - 1, y + 1, VaeTheme.INSET_DARK);
            gg.fill(x, y + 1, x + 1, y + h - 1, VaeTheme.INSET_DARK);
            gg.fill(x + 1, y + h - 1, x + w, y + h, VaeTheme.INSET_LIGHT);
            gg.fill(x + w - 1, y + 1, x + w, y + h - 1, VaeTheme.INSET_LIGHT);
            gg.fill(x + w - 1, y, x + w, y + 1, VaeTheme.INSET_CORNER);
            gg.fill(x, y + h - 1, x + 1, y + h, VaeTheme.INSET_CORNER);
        }
    }

    /** Classic Minecraft recessed item icon slot. */
    static void drawItemSlot(GuiGraphics gg, int x, int y, int size) {
        drawRecessedWell(gg, x, y, size, size, VaeTheme.BG_SLOT, false);
    }

    /** Engraved 2px horizontal chisel groove separating workshop zones cleanly without nested boxes. */
    static void drawGrooveH(GuiGraphics gg, int x, int y, int w) {
        if (w <= 0) return;
        gg.fill(x, y, x + w, y + 1, VaeTheme.DIVIDER_DARK);
        gg.fill(x, y + 1, x + w, y + 2, VaeTheme.DIVIDER_LIGHT);
    }

    /** Engraved 2px vertical chisel groove separating columns cleanly without nested boxes. */
    static void drawGrooveV(GuiGraphics gg, int x, int y, int h) {
        if (h <= 0) return;
        gg.fill(x, y, x + 1, y + h, VaeTheme.DIVIDER_DARK);
        gg.fill(x + 1, y, x + 2, y + h, VaeTheme.DIVIDER_LIGHT);
    }

    /** Subtle 1px row hairline inside recessed wells. */
    static void drawRowSeparator(GuiGraphics gg, int x, int y, int w) {
        if (w <= 0) return;
        gg.fill(x, y, x + w, y + 1, VaeTheme.ROW_SEPARATOR);
    }

    /** Tactile 3D pixel-beveled button surface. */
    static void drawButtonSurface(GuiGraphics gg, int x, int y, int w, int h, ButtonTone tone, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        if (!enabled) {
            gg.fill(x, y, x + w, y + h, VaeTheme.DIVIDER_DARK);
            gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, VaeTheme.BG_CONTROL_DISABLED);
            return;
        }
        if (tone == ButtonTone.SUBTLE) {
            if (!hovered) return;
            drawBeveledRect(gg, x, y, w, h, VaeTheme.BORDER_OUTER, VaeTheme.BG_CONTROL_HOVER,
                    VaeTheme.BTN_LIGHT, VaeTheme.BTN_DARK, VaeTheme.BEVEL_CORNER);
            return;
        }

        int outer = VaeTheme.BORDER_OUTER;
        int fill;
        int light;
        int dark;
        int corner = VaeTheme.BEVEL_CORNER;

        switch (tone) {
            case BRASS -> {
                fill = hovered ? VaeTheme.BRASS_HOVER : VaeTheme.BRASS_FILL;
                light = VaeTheme.BRASS_LIGHT;
                dark = VaeTheme.BRASS_DARK;
                corner = VaeTheme.BRASS_BORDER;
            }
            case SELECTED -> {
                outer = VaeTheme.BRASS_BORDER;
                fill = hovered ? VaeTheme.BRASS_SEL_HOVER : VaeTheme.BRASS_SELECTED;
                light = VaeTheme.BRASS_SEL_LIGHT;
                dark = VaeTheme.BRASS_SEL_DARK;
                corner = VaeTheme.BRASS_SELECTED;
            }
            case PURPLE_SELECTED -> {
                outer = VaeTheme.BORDER_PURPLE;
                fill = hovered ? VaeTheme.BG_PURPLE_HOVER : VaeTheme.BG_PURPLE;
                light = VaeTheme.BG_PURPLE_LIGHT;
                dark = VaeTheme.BG_PURPLE_DARK;
                corner = VaeTheme.BG_PURPLE;
            }
            case SUCCESS -> {
                fill = hovered ? VaeTheme.BG_SUCCESS_HOVER : VaeTheme.BG_SUCCESS;
                light = VaeTheme.BG_SUCCESS_LIGHT;
                dark = VaeTheme.BG_SUCCESS_DARK;
                corner = VaeTheme.BG_SUCCESS;
            }
            case WARNING -> {
                fill = hovered ? VaeTheme.BG_WARNING_HOVER : VaeTheme.BG_WARNING;
                light = VaeTheme.BG_WARNING_LIGHT;
                dark = VaeTheme.BG_WARNING_DARK;
                corner = VaeTheme.BG_WARNING;
            }
            case DANGER -> {
                fill = hovered ? VaeTheme.BG_DANGER_HOVER : VaeTheme.BG_DANGER;
                light = VaeTheme.BG_DANGER_LIGHT;
                dark = VaeTheme.BG_DANGER_DARK;
                corner = VaeTheme.BG_DANGER;
            }
            case DANGER_SOLID -> {
                fill = hovered ? brighten(VaeTheme.ACCENT_RED, 16) : VaeTheme.ACCENT_RED;
                light = VaeTheme.DANGER_SOLID_LIGHT;
                dark = VaeTheme.DANGER_SOLID_DARK;
                corner = VaeTheme.ACCENT_RED;
            }
            default -> {
                fill = hovered ? VaeTheme.BG_CONTROL_HOVER : VaeTheme.BG_CONTROL;
                light = hovered ? VaeTheme.BTN_HOVER_LIGHT : VaeTheme.BTN_LIGHT;
                dark = VaeTheme.BTN_DARK;
            }
        }
        drawBeveledRect(gg, x, y, w, h, outer, fill, light, dark, corner);
    }

    private static void drawBeveledRect(GuiGraphics gg, int x, int y, int w, int h,
                                        int outer, int fill, int light, int dark, int corner) {
        gg.fill(x, y, x + w, y + 1, outer);
        gg.fill(x, y + h - 1, x + w, y + h, outer);
        gg.fill(x, y + 1, x + 1, y + h - 1, outer);
        gg.fill(x + w - 1, y + 1, x + w, y + h - 1, outer);
        if (w <= 4 || h <= 4) {
            if (w > 2 && h > 2) gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
            return;
        }
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        gg.fill(x + 1, y + 1, x + w - 2, y + 2, light);
        gg.fill(x + 1, y + 2, x + 2, y + h - 2, light);
        gg.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, dark);
        gg.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, dark);
        gg.fill(x + w - 2, y + 1, x + w - 1, y + 2, corner);
        gg.fill(x + 1, y + h - 2, x + 2, y + h - 1, corner);
    }

    static int resolveButtonFg(ButtonTone tone, int requested, boolean enabled) {
        if (!enabled) return VaeTheme.TEXT_DISABLED;
        if (tone == ButtonTone.BRASS || tone == ButtonTone.DANGER_SOLID) return VaeTheme.TEXT_DARK;
        return requested == VaeTheme.TEXT_DARK ? VaeTheme.TEXT_PRIMARY : requested;
    }

    /** Optical vertical Y for text centered inside a control spanning [y, y + h]. */
    static float centeredTextY(int y, int h) {
        return y + (h - 10.0f) * 0.5f;
    }

    static void drawButton(GuiGraphics gg, int x, int y, int w, int h, String label,
                           ButtonTone tone, int textColor, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        drawButtonSurface(gg, x, y, w, h, tone, hovered && enabled, enabled);
        String trimmed = trim(label, Math.max(4, w - 6));
        int tw = textWidth(trimmed);
        int fg = resolveButtonFg(tone, textColor, enabled);
        drawShadowText(gg, trimmed, x + (w - tw) * 0.5f, centeredTextY(y, h), fg);
    }

    static void drawIconButton(GuiGraphics gg, int x, int y, int w, int h, VaeIcon icon, int iconSize,
                               ButtonTone tone, int iconColor, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        drawButtonSurface(gg, x, y, w, h, tone, hovered && enabled, enabled);
        int fg = resolveButtonFg(tone, iconColor, enabled);
        float sz = Math.min(iconSize, Math.min(w - 4, h - 4));
        if (sz > 0) {
            icon.drawCentered(gg, x + w * 0.5f, y + h * 0.5f, sz, fg);
        }
    }

    static void drawIconLabelButton(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon icon, String label,
                                    ButtonTone tone, int fgColor, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        if (icon == null) {
            drawButton(gg, x, y, w, h, label, tone, fgColor, hovered, enabled);
            return;
        }
        drawButtonSurface(gg, x, y, w, h, tone, hovered && enabled, enabled);
        int fg = resolveButtonFg(tone, fgColor, enabled);
        float iconSize = Math.min(11f, Math.max(8f, h - 7f));
        float visIconW = icon.visualWidth(iconSize);
        float gap = 3.5f;
        String trimmed = label.isEmpty() ? "" : trim(label, Math.max(4, (int) Math.floor(w - visIconW - gap - 8)));
        int tw = trimmed.isEmpty() ? 0 : textWidth(trimmed);
        float totalW = visIconW + (tw > 0 ? gap + tw : 0);
        float startX = x + Math.max(3f, (w - totalW) * 0.5f);
        icon.drawCentered(gg, startX + visIconW * 0.5f, y + h * 0.5f, iconSize, fg);
        if (tw > 0) {
            drawShadowText(gg, trimmed, startX + visIconW + gap, centeredTextY(y, h), fg);
        }
    }

    static void drawDropdownButton(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon leftIcon, String label,
                                   ButtonTone tone, int fgColor, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        drawButtonSurface(gg, x, y, w, h, tone, hovered && enabled, enabled);
        int fg = resolveButtonFg(tone, fgColor, enabled);
        float iconSize = Math.min(10f, Math.max(8f, h - 7f));
        float textX = x + 6f;
        if (leftIcon != null) {
            float visW = leftIcon.visualWidth(iconSize);
            leftIcon.drawCentered(gg, x + 5f + visW * 0.5f, y + h * 0.5f, iconSize, fg);
            textX = x + 5f + visW + 4f;
        }
        float chevronSize = 8f;
        float chevronCx = x + w - 8f;
        int maxLabelW = Math.max(4, (int) Math.floor(chevronCx - 5f - textX));
        drawShadowText(gg, trim(label, maxLabelW), textX, centeredTextY(y, h), fg);
        if (chevronCx - 4f > textX) {
            VaeIcon.CHEVRON_DOWN.drawCentered(gg, chevronCx, y + h * 0.5f, chevronSize,
                    !enabled ? VaeTheme.TEXT_DISABLED : (hovered ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED));
        }
    }

    static void drawInputCell(GuiGraphics gg, int x, int y, int w, int h, String label, int textColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        drawRecessedWell(gg, x, y, w, h, VaeTheme.BG_INPUT, hovered);
        String trimmed = trim(label, Math.max(4, w - 6));
        int tw = textWidth(trimmed);
        drawText(gg, trimmed, x + (w - tw) * 0.5f, centeredTextY(y, h), textColor);
    }

    static void drawMcTooltipBox(GuiGraphics gg, int x, int y, int w, int h) {
        if (w <= 4 || h <= 4) return;
        gg.fill(x + 1, y, x + w - 1, y + h, VaeTheme.BG_TOOLTIP_MC);
        gg.fill(x, y + 1, x + 1, y + h - 1, VaeTheme.BG_TOOLTIP_MC);
        gg.fill(x + w - 1, y + 1, x + w, y + h - 1, VaeTheme.BG_TOOLTIP_MC);
        gg.fill(x + 1, y + 1, x + w - 1, y + 2, VaeTheme.BORDER_TOOLTIP_MC_TOP);
        gg.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VaeTheme.BORDER_TOOLTIP_MC_BOT);
        gg.fillGradient(x + 1, y + 2, x + 2, y + h - 2, VaeTheme.BORDER_TOOLTIP_MC_TOP, VaeTheme.BORDER_TOOLTIP_MC_BOT);
        gg.fillGradient(x + w - 2, y + 2, x + w - 1, y + h - 2, VaeTheme.BORDER_TOOLTIP_MC_TOP, VaeTheme.BORDER_TOOLTIP_MC_BOT);
    }

    private static int brighten(int argb, int delta) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >>> 16) & 0xFF) + delta);
        int g = Math.min(255, ((argb >>> 8) & 0xFF) + delta);
        int b = Math.min(255, (argb & 0xFF) + delta);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Compact iconic status chip (e.g. + for newly added, × for removed, layers for batch) replacing text words. */
    static int drawIconChip(GuiGraphics gg, int x, int y, VaeIcon icon, int color) {
        int w = 13;
        int h = 11;
        drawRecessedWell(gg, x, y, w, h, VaeTheme.BG_WELL, false);
        icon.drawCentered(gg, x + w * 0.5f, y + h * 0.5f, 7.2f, color);
        return w;
    }

    /** Crisp flat muted inline tag (no neon outline box). */
    static int drawInlineTag(GuiGraphics gg, int x, int y, String text, int color) {
        int w = textWidth(text) + 6;
        gg.fill(x, y, x + w, y + 11, VaeTheme.BG_WELL);
        drawText(gg, text, x + 3, y + 0.5f, color);
        return w;
    }

    /** Crisp pixel dot indicator (no artificial neon halo). */
    static void drawStatusDot(GuiGraphics gg, int x, int y, int size, int color, boolean filled) {
        if (size < 3) return;
        if (filled) {
            gg.fill(x, y, x + size, y + size, VaeTheme.BORDER_OUTER);
            gg.fill(x + 1, y + 1, x + size - 1, y + size - 1, color);
            if (size <= 4) {
                gg.fill(x, y, x + size, y + size, color);
            }
        } else {
            gg.fill(x, y, x + size, y + size, VaeTheme.INSET_DARK);
            gg.fill(x + 1, y + 1, x + size - 1, y + size - 1, VaeTheme.BG_WELL);
        }
    }

    /** Recessed stone toggle trough with a tactile 3D beveled sliding latch. */
    static void drawToggleSwitch(GuiGraphics gg, int x, int y, int w, int h, boolean on, int accentColor, boolean hovered) {
        if (w < 16 || h < 10) return;
        drawRecessedWell(gg, x, y, w, h, on ? VaeTheme.BG_SUCCESS : VaeTheme.BG_INPUT, hovered);
        int thumbH = Math.max(6, h - 4);
        int thumbW = Math.max(7, thumbH + 1);
        int thumbY = y + (h - thumbH) / 2;
        int thumbX = on ? (x + w - thumbW - 2) : (x + 2);
        if (on) {
            drawBeveledRect(gg, thumbX, thumbY, thumbW, thumbH,
                    VaeTheme.BORDER_OUTER, accentColor, VaeTheme.BRASS_LIGHT, VaeTheme.BRASS_DARK, accentColor);
        } else {
            drawBeveledRect(gg, thumbX, thumbY, thumbW, thumbH,
                    VaeTheme.BORDER_OUTER, hovered ? VaeTheme.BG_CONTROL_HOVER : VaeTheme.BG_CONTROL,
                    VaeTheme.BTN_LIGHT, VaeTheme.BTN_DARK, VaeTheme.BEVEL_CORNER);
        }
    }

    /** Recessed stone checkbox slot with crisp centered check mark. */
    static void drawCheckBox(GuiGraphics gg, int x, int y, int size, boolean checked, int accentColor, boolean hovered) {
        drawRecessedWell(gg, x, y, size, size, checked ? VaeTheme.BG_SUCCESS : VaeTheme.BG_INPUT, hovered);
        if (checked) {
            VaeIcon.CHECK.drawCentered(gg, x + size * 0.5f, y + size * 0.5f, Math.max(4f, size - 3f), accentColor);
        }
    }

    /** Recessed square sockets representing Iron's Spells slots. */
    static int drawSpellSlotPips(GuiGraphics gg, int x, int y, int filled, int total, int maxPips) {
        int clampedTotal = Math.max(0, total);
        int clampedFilled = Math.max(0, Math.min(filled, Math.max(clampedTotal, filled)));
        if (clampedTotal <= 0 && clampedFilled <= 0) {
            drawRecessedWell(gg, x, y + 1, 6, 6, VaeTheme.BG_INPUT, false);
            return 8;
        }
        if (clampedTotal <= maxPips) {
            int cx = x;
            for (int i = 0; i < clampedTotal; i++) {
                boolean has = i < clampedFilled;
                drawRecessedWell(gg, cx, y + 1, 6, 6, has ? VaeTheme.BG_PURPLE : VaeTheme.BG_INPUT, false);
                if (has) {
                    gg.fill(cx + 2, y + 3, cx + 4, y + 5, VaeTheme.ACCENT_PURPLE);
                }
                cx += 8;
            }
            return cx - x;
        }
        String label = clampedFilled + "/" + clampedTotal;
        drawText(gg, label, x, y, clampedFilled > 0 ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED);
        return textWidth(label);
    }

    /** Pixel diamond socket pips representing Apotheosis gem sockets (filled vs empty). */
    static int drawGemSocketPips(GuiGraphics gg, int x, int y, int filled, int total, int maxPips, int accentColor) {
        int clampedTotal = Math.max(0, total);
        int clampedFilled = Math.max(0, Math.min(filled, Math.max(clampedTotal, filled)));
        if (clampedTotal <= 0) {
            // Subtle empty diamond outline
            drawDiamondSocket(gg, x, y + 1, false, VaeTheme.TEXT_DISABLED);
            return 9;
        }
        if (clampedTotal <= maxPips) {
            int cx = x;
            for (int i = 0; i < clampedTotal; i++) {
                boolean has = i < clampedFilled;
                drawDiamondSocket(gg, cx, y + 1, has, has ? accentColor : VaeTheme.BEVEL_LIGHT);
                cx += 9;
            }
            return cx - x;
        }
        String label = clampedFilled + "/" + clampedTotal + "孔";
        drawText(gg, label, x, y, clampedFilled > 0 ? accentColor : VaeTheme.TEXT_SECONDARY);
        return textWidth(label);
    }

    private static void drawDiamondSocket(GuiGraphics gg, int x, int y, boolean filled, int coreColor) {
        // 7x7 pixel diamond silhouette with recessed socket border
        gg.fill(x + 3, y, x + 4, y + 1, VaeTheme.INSET_DARK);
        gg.fill(x + 2, y + 1, x + 5, y + 2, VaeTheme.INSET_DARK);
        gg.fill(x + 1, y + 2, x + 6, y + 5, VaeTheme.INSET_DARK);
        gg.fill(x + 2, y + 5, x + 5, y + 6, VaeTheme.INSET_LIGHT);
        gg.fill(x + 3, y + 6, x + 4, y + 7, VaeTheme.INSET_LIGHT);
        if (filled) {
            gg.fill(x + 3, y + 1, x + 4, y + 6, coreColor);
            gg.fill(x + 2, y + 2, x + 5, y + 5, coreColor);
            gg.fill(x + 3, y + 2, x + 4, y + 3, VaeTheme.TEXT_PRIMARY);
        } else {
            gg.fill(x + 3, y + 1, x + 4, y + 6, VaeTheme.BG_INPUT);
            gg.fill(x + 2, y + 2, x + 5, y + 5, VaeTheme.BG_INPUT);
            gg.fill(x + 3, y + 3, x + 4, y + 4, coreColor);
        }
    }

    static void drawStrikethrough(GuiGraphics gg, int x, int y, int width, int color) {
        if (width <= 0) return;
        gg.fill(x, y + 4, x + width, y + 5, color);
    }

    /**
     * Top-level workspace tab anchored directly into the window body:
     * active tab sits flush on BG_WINDOW with a forged-brass top crest;
     * inactive tabs recede quietly into BG_HEADER.
     */
    static void drawWorkspaceTab(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon icon,
                                 String label, @Nullable String badge, boolean active, boolean hovered) {
        if (w <= 4 || h <= 4) return;
        if (active) {
            gg.fill(x, y, x + w, y + h, VaeTheme.BG_WINDOW);
            // Outer dark side seams + bright forged-brass top crest
            gg.fill(x, y, x + w, y + 2, VaeTheme.BRASS_FILL);
            gg.fill(x, y, x + w, y + 1, VaeTheme.BRASS_LIGHT);
            gg.fill(x, y, x + 1, y + h, VaeTheme.DIVIDER_DARK);
            gg.fill(x + w - 1, y, x + w, y + h, VaeTheme.DIVIDER_DARK);
            gg.fill(x + 1, y + 2, x + 2, y + h, VaeTheme.BEVEL_LIGHT);
        } else if (hovered) {
            gg.fill(x, y + 2, x + w, y + h - 2, VaeTheme.BG_ROW_HOVER);
            gg.fill(x, y + 2, x + w, y + 3, VaeTheme.BEVEL_LIGHT);
        }

        int fg = active ? VaeTheme.TEXT_PRIMARY : (hovered ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
        int iconCol = active ? VaeTheme.BRASS_TEXT : (hovered ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_MUTED);
        float iconSz = 10f;
        float iconW = icon != null ? icon.visualWidth(iconSz) + 4f : 0f;
        int badgeW = (badge != null && !badge.isEmpty()) ? textWidth(badge) + 9 : 0;
        String trimmed = trim(label, Math.max(8, (int) Math.floor(w - iconW - badgeW - 10)));
        int tw = textWidth(trimmed);
        float totalW = iconW + tw + (badgeW > 0 ? 4 + badgeW - 3 : 0);
        float startX = x + Math.max(5f, (w - totalW) * 0.5f);
        float cy = y + h * 0.5f + (active ? 0.5f : 1f);
        if (icon != null) {
            float vw = icon.visualWidth(iconSz);
            icon.drawCentered(gg, startX + vw * 0.5f, cy, iconSz, iconCol);
            startX += vw + 4f;
        }
        drawShadowText(gg, trimmed, startX, centeredTextY(y + (active ? 1 : 2), h - 2), fg);
        if (badge != null && !badge.isEmpty()) {
            int bx = (int) Math.ceil(startX + tw + 4);
            int bw = textWidth(badge) + 6;
            int by = y + (h - 11) / 2 + (active ? 0 : 1);
            if (bx + bw <= x + w - 3) {
                gg.fill(bx, by, bx + bw, by + 11, active ? VaeTheme.BRASS_SELECTED : VaeTheme.BG_WELL);
                drawText(gg, badge, bx + 3, by + 0.5f, active ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            }
        }
    }

    /** Recessed segmented switch frame; pair with drawSegmentItem for crisp mutual-exclusion toggles. */
    static void drawSegmentedWell(GuiGraphics gg, int x, int y, int w, int h) {
        drawRecessedWell(gg, x, y, w, h, VaeTheme.BG_INPUT, false);
    }

    static void drawSegmentItem(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon icon, String label,
                                boolean selected, ButtonTone activeTone, boolean hovered, boolean enabled) {
        if (w <= 2 || h <= 2) return;
        if (selected) {
            drawButtonSurface(gg, x, y, w, h, activeTone, hovered && enabled, enabled);
        } else if (hovered && enabled) {
            gg.fill(x, y, x + w, y + h, VaeTheme.BG_ROW_HOVER);
        }
        int fg = !enabled ? VaeTheme.TEXT_DISABLED
                : selected ? (activeTone == ButtonTone.BRASS ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_PRIMARY)
                : (hovered ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
        if (icon == null) {
            String trimmed = trim(label, Math.max(4, w - 4));
            int tw = textWidth(trimmed);
            drawShadowText(gg, trimmed, x + (w - tw) * 0.5f, centeredTextY(y, h), fg);
        } else {
            float iconSize = Math.min(10f, Math.max(7.5f, h - 6f));
            float visW = icon.visualWidth(iconSize);
            float gap = 3f;
            String trimmed = label.isEmpty() ? "" : trim(label, Math.max(4, (int) Math.floor(w - visW - gap - 6)));
            int tw = trimmed.isEmpty() ? 0 : textWidth(trimmed);
            float totalW = visW + (tw > 0 ? gap + tw : 0);
            float startX = x + Math.max(2f, (w - totalW) * 0.5f);
            icon.drawCentered(gg, startX + visW * 0.5f, y + h * 0.5f, iconSize, fg);
            if (tw > 0) {
                drawShadowText(gg, trimmed, startX + visW + gap, centeredTextY(y, h), fg);
            }
        }
    }

    /**
     * Anvil calibration slider: recessed stone groove, optional vanilla baseline anchor notch,
     * directional delta highlight relative to baseline, and tactile 3D beveled thumb.
     */
    public static void drawCalibrationSlider(GuiGraphics gg, int x, int y, int w, int h,
                                             double ratio, double anchorRatio, boolean showAnchor,
                                             int fillColor, boolean warn) {
        if (w < 14) return;
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int midY = y + h / 2;
        drawRecessedWell(gg, x, midY - 2, w, 5, VaeTheme.BG_INPUT, false);
        int fillW = (int) Math.round(clamped * (w - 2));
        int col = warn ? VaeTheme.ACCENT_GOLD : fillColor;

        if (showAnchor && anchorRatio >= 0.0 && anchorRatio <= 1.0) {
            int anchorPx = x + 1 + (int) Math.round(anchorRatio * (w - 2));
            int curPx = x + 1 + fillW;
            // Subtle neutral fill up to baseline
            if (anchorPx > x + 1) {
                gg.fill(x + 1, midY - 1, anchorPx, midY + 2, VaeTheme.BEVEL_LIGHT);
            }
            // Highlight delta segment from baseline to current
            int lo = Math.min(anchorPx, curPx);
            int hi = Math.max(anchorPx, curPx);
            if (hi > lo) {
                gg.fill(lo, midY - 1, hi, midY + 2, col);
                gg.fill(lo, midY - 1, hi, midY, brighten(col, 28));
            }
            // Crisp vanilla baseline anchor tick extending 2px above & below the groove
            int tickX = Math.max(x + 2, Math.min(x + w - 3, anchorPx));
            gg.fill(tickX, midY - 4, tickX + 1, midY + 5, VaeTheme.TEXT_SECONDARY);
            gg.fill(tickX - 1, midY - 4, tickX, midY - 3, VaeTheme.BORDER_OUTER);
            gg.fill(tickX + 1, midY - 4, tickX + 2, midY - 3, VaeTheme.BORDER_OUTER);
        } else if (fillW > 0) {
            gg.fill(x + 1, midY - 1, x + 1 + fillW, midY + 2, col);
            gg.fill(x + 1, midY - 1, x + 1 + fillW, midY, brighten(col, 28));
        }

        int knobW = 7;
        int knobH = 11;
        int knobX = x + (int) Math.round(clamped * (w - knobW));
        int knobY = midY - knobH / 2;
        drawBeveledRect(gg, knobX, knobY, knobW, knobH,
                VaeTheme.BORDER_OUTER,
                warn ? VaeTheme.BRASS_FILL : VaeTheme.BG_CONTROL_HOVER,
                warn ? VaeTheme.BRASS_LIGHT : VaeTheme.BTN_HOVER_LIGHT,
                warn ? VaeTheme.BRASS_DARK : VaeTheme.BTN_DARK,
                VaeTheme.BEVEL_CORNER);
        // Tiny center grip pixel on the slider knob
        gg.fill(knobX + 3, knobY + 3, knobX + 4, knobY + knobH - 3,
                warn ? VaeTheme.TEXT_DARK : VaeTheme.BRASS_BORDER);
    }

    public static void drawToast(GuiGraphics gg, int screenW, int screenH, String toast) {
        if (toast == null || toast.isBlank()) return;
        String txt = trim(toast, screenW - 60);
        int w = textWidth(txt) + 22;
        int x = (screenW - w) / 2;
        int y = screenH - 34;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 350);
        drawFloatingFrame(gg, x, y, w, 20);
        drawShadowText(gg, txt, x + 11, y + 6, VaeTheme.TEXT_PRIMARY);
        gg.pose().popPose();
    }

    /** Renders a crisp dark-deepslate tooltip card clamped inside virtual screen bounds. */
    public static void drawSmoothTooltip(GuiGraphics gg, List<String> lines, int mouseX, int mouseY, int screenW, int screenH) {
        if (lines == null || lines.isEmpty()) return;
        int pad = 6;
        int lineH = 12;
        int maxTextWidth = Math.min(220, screenW - 28);
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) {
            wrapped.addAll(wrap(line, maxTextWidth));
        }
        int visibleLines = Math.min(wrapped.size(), Math.min(9, (screenH - 24) / lineH));
        if (visibleLines <= 0) return;
        int boxW = wrapped.subList(0, visibleLines).stream().mapToInt(VaeDrawHelper::textWidth).max().orElse(0) + pad * 2;
        int boxH = visibleLines * lineH + pad * 2 - 2;

        int tx = Math.max(6, Math.min(mouseX + 12, screenW - boxW - 6));
        int ty = mouseY + 14;
        if (ty + boxH > screenH - 6) ty = Math.max(6, mouseY - boxH - 8);

        gg.pose().pushPose();
        gg.pose().translate(0, 0, 400);
        drawFloatingFrame(gg, tx, ty, boxW, boxH);
        int ly = ty + pad;
        for (int i = 0; i < visibleLines; i++) {
            drawText(gg, i == visibleLines - 1 && visibleLines < wrapped.size() ? "…" : wrapped.get(i),
                    tx + pad, ly, VaeTheme.TEXT_PRIMARY);
            ly += lineH;
        }
        gg.pose().popPose();
    }

    static List<String> wrap(String text, int width) {
        if (width <= 0) return List.of();
        List<String> result = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        String formatting = "";
        int lineWidth = 0;
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c == '§' && i < text.length()) {
                formatting = "§" + text.charAt(i++);
                line.append(formatting);
            } else {
                int characterWidth = textWidth(Character.toString(c));
                if (c == '\n' || (lineWidth > 0 && lineWidth + characterWidth > width)) {
                    result.add(line.toString());
                    line.setLength(0);
                    line.append(formatting);
                    lineWidth = 0;
                }
                if (c != '\n') {
                    line.appendCodePoint(c);
                    lineWidth += characterWidth;
                }
            }
        }
        result.add(line.toString());
        return result;
    }

    public static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static double parseNumericExpression(String raw, double fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String s = raw.trim().replace("%", "").replace("×", "*").replace("÷", "/").replace(" ", "");
        if (s.isEmpty()) return fallback;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ignored) {
        }
        try {
            for (char op : new char[]{'*', '/', '+', '-'}) {
                int idx = s.indexOf(op, 1);
                if (idx > 0 && idx < s.length() - 1) {
                    double left = Double.parseDouble(s.substring(0, idx));
                    double right = Double.parseDouble(s.substring(idx + 1));
                    double res = switch (op) {
                        case '*' -> left * right;
                        case '/' -> right != 0 ? left / right : fallback;
                        case '+' -> left + right;
                        case '-' -> left - right;
                        default -> fallback;
                    };
                    return Double.isFinite(res) ? res : fallback;
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }
}

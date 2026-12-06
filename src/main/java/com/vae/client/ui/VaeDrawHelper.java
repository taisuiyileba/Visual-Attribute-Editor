package com.vae.client.ui;

import net.minecraft.client.gui.GuiGraphics;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Shared drawing primitives for the editor's square frames and text. */
public final class VaeDrawHelper {
    private VaeDrawHelper() {
    }

    public static void drawText(GuiGraphics gg, String text, float x, float y, int color) {
        VaeSmoothFont.getInstance().draw(gg, text, x, y, color);
    }

    public static int textWidth(String text) {
        return VaeSmoothFont.getInstance().width(text);
    }

    public static String trim(String text, int maxWidth) {
        return VaeSmoothFont.getInstance().trimToWidth(text, maxWidth);
    }

    public static void drawHeading(GuiGraphics gg, String text, int x, int y, int maxWidth, int color) {
        float scale = 1.25f;
        gg.pose().pushPose();
        gg.pose().translate(x, y, 0);
        gg.pose().scale(scale, scale, 1);
        drawText(gg, trim(text, (int) (maxWidth / scale)), 0, 0, color);
        gg.pose().popPose();
    }

    static void drawWindowHeader(GuiGraphics gg, int x, int y, int w, String label, VaeIcon icon) {
        gg.fill(x + 1, y + 22, x + w - 1, y + 23, VaeTheme.BORDER_SUBTLE);
        icon.draw(gg, x + 8, y + 5, 13, VaeTheme.ACCENT_BLUE);
        drawHeading(gg, label, x + 28, y + 5, w - 80, VaeTheme.TEXT_PRIMARY);
    }

    public static void drawBox(GuiGraphics gg, int x, int y, int w, int h, int background, int border) {
        if (w <= 0 || h <= 0) return;
        if (w <= 2 || h <= 2) {
            gg.fill(x, y, x + w, y + h, border);
            return;
        }
        if ((background >>> 24) != 0) gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, background);
        gg.fill(x, y, x + w, y + 1, border);
        gg.fill(x, y + h - 1, x + w, y + h, border);
        gg.fill(x, y + 1, x + 1, y + h - 1, border);
        gg.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
    }

    static void drawControl(GuiGraphics gg, int x, int y, int w, int h, int state, int border, boolean hovered) {
        boolean isSelectedBlue = state == VaeTheme.BG_CARD_SELECTED;
        boolean isSelectedPurple = state == VaeTheme.BG_SELECTED_PURPLE;
        int outline = switch (state) {
            case VaeTheme.BG_CARD_SELECTED, VaeTheme.ACCENT_BLUE -> hovered ? VaeTheme.BORDER_ACCENT_BRIGHT : VaeTheme.BORDER_ACCENT;
            case VaeTheme.BG_SELECTED_PURPLE, VaeTheme.ACCENT_PURPLE -> hovered ? 0xFFE0D2FF : VaeTheme.BORDER_MAGIC;
            case VaeTheme.BG_DANGER, VaeTheme.ACCENT_RED -> hovered ? 0xFFFFA8B0 : VaeTheme.ACCENT_RED;
            case VaeTheme.BG_SUCCESS, VaeTheme.ACCENT_GREEN -> hovered ? 0xFFA2E8CF : VaeTheme.ACCENT_GREEN;
            case VaeTheme.BG_WARNING, VaeTheme.ACCENT_GOLD -> hovered ? 0xFFFFD899 : VaeTheme.ACCENT_GOLD;
            default -> hovered ? VaeTheme.BORDER_HOVER : border;
        };
        int fill;
        if (isSelectedBlue) {
            fill = hovered ? VaeTheme.BG_CARD_SELECTED_HOVER : VaeTheme.BG_CARD_SELECTED;
        } else if (isSelectedPurple) {
            fill = hovered ? VaeTheme.BG_SELECTED_PURPLE_HOVER : VaeTheme.BG_SELECTED_PURPLE;
        } else if (hovered) {
            if (state == VaeTheme.BG_CONTROL || state == VaeTheme.BG_CARD || state == VaeTheme.BG_PANEL || state == VaeTheme.BG_HEADER) {
                fill = VaeTheme.BG_CONTROL_HOVER;
            } else if ((state >>> 24) != 0) {
                fill = brighten(state, 18);
            } else {
                fill = state;
            }
        } else {
            fill = state;
        }
        drawBox(gg, x, y, w, h, fill, outline);
        if (isSelectedBlue && w > 4 && h > 4) {
            gg.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, VaeTheme.BORDER_ACCENT);
        } else if (isSelectedPurple && w > 4 && h > 4) {
            gg.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, VaeTheme.BORDER_MAGIC);
        }
    }

    public static void drawButtonBox(GuiGraphics gg, int x, int y, int w, int h, String label,
                                     int bgColor, int borderColor, int textColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        drawControl(gg, x, y, w, h, bgColor, borderColor, hovered);
        String trimmed = trim(label, Math.max(4, w - 6));
        int tw = textWidth(trimmed);
        boolean solidBright = bgColor == VaeTheme.ACCENT_BLUE || bgColor == VaeTheme.ACCENT_GREEN
                || bgColor == VaeTheme.ACCENT_RED || bgColor == VaeTheme.ACCENT_GOLD;
        int fg = (textColor == VaeTheme.TEXT_DARK && !solidBright) ? VaeTheme.TEXT_PRIMARY : textColor;
        drawText(gg, trimmed, x + (w - tw) / 2.0f, y + (h - 9) / 2, fg);
    }

    static void drawInputCell(GuiGraphics gg, int x, int y, int w, int h, String label, int textColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        drawBox(gg, x, y, w, h, VaeTheme.BG_INPUT, hovered ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_DEFAULT);
        if (hovered && w > 6) {
            gg.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, VaeTheme.ACCENT_BLUE);
        }
        String trimmed = trim(label, Math.max(4, w - 6));
        int tw = textWidth(trimmed);
        drawText(gg, trimmed, x + (w - tw) / 2.0f, y + (h - 9) / 2, textColor);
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

    public static int drawBadge(GuiGraphics gg, int x, int y, String text, int color) {
        int w = textWidth(text) + 8;
        int bg = (color & 0x00FFFFFF) | 0x26000000;
        int bd = (color & 0x00FFFFFF) | 0x77000000;
        drawBox(gg, x, y, w, 12, bg, bd);
        drawText(gg, text, x + 4, y + 2, color);
        return w;
    }

    static int drawIconBadge(GuiGraphics gg, int x, int y, VaeIcon icon, int color) {
        int w = 14;
        int bg = (color & 0x00FFFFFF) | 0x26000000;
        int bd = (color & 0x00FFFFFF) | 0x77000000;
        drawBox(gg, x, y, w, 12, bg, bd);
        icon.draw(gg, x + 3, y + 2, 8, color);
        return w;
    }

    static int drawIconTextBadge(GuiGraphics gg, int x, int y, VaeIcon icon, String text, int color) {
        int tw = text.isEmpty() ? 0 : textWidth(text) + 3;
        int w = 14 + tw;
        int bg = (color & 0x00FFFFFF) | 0x26000000;
        int bd = (color & 0x00FFFFFF) | 0x77000000;
        drawBox(gg, x, y, w, 12, bg, bd);
        icon.draw(gg, x + 3, y + 2, 8, color);
        if (!text.isEmpty()) {
            drawText(gg, text, x + 13, y + 2, color);
        }
        return w;
    }

    static void drawIconButton(GuiGraphics gg, int x, int y, int w, int h, VaeIcon icon, int iconSize,
                               int bgColor, int borderColor, int iconColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        drawControl(gg, x, y, w, h, bgColor, borderColor, hovered);
        int sz = Math.min(iconSize, Math.min(w - 4, h - 4));
        if (sz > 0) {
            icon.draw(gg, x + (w - sz) / 2, y + (h - sz) / 2, sz, iconColor);
        }
    }

    static void drawIconLabelButton(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon icon, String label,
                                    int bgColor, int borderColor, int fgColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        if (icon == null) {
            drawButtonBox(gg, x, y, w, h, label, bgColor, borderColor, fgColor, hovered);
            return;
        }
        drawControl(gg, x, y, w, h, bgColor, borderColor, hovered);
        boolean solidBright = bgColor == VaeTheme.ACCENT_BLUE || bgColor == VaeTheme.ACCENT_GREEN
                || bgColor == VaeTheme.ACCENT_RED || bgColor == VaeTheme.ACCENT_GOLD;
        int fg = (fgColor == VaeTheme.TEXT_DARK && !solidBright) ? VaeTheme.TEXT_PRIMARY : fgColor;
        int iconSize = Math.min(11, Math.max(8, h - 6));
        String trimmed = label.isEmpty() ? "" : trim(label, Math.max(4, w - iconSize - 11));
        int tw = trimmed.isEmpty() ? 0 : textWidth(trimmed);
        int totalW = iconSize + (tw > 0 ? 4 + tw : 0);
        int startX = x + Math.max(3, (w - totalW) / 2);
        icon.draw(gg, startX, y + (h - iconSize) / 2, iconSize, fg);
        if (tw > 0) {
            drawText(gg, trimmed, startX + iconSize + 4, y + (h - 9) / 2f, fg);
        }
    }

    static void drawDropdownButton(GuiGraphics gg, int x, int y, int w, int h, @Nullable VaeIcon leftIcon, String label,
                                   int bgColor, int borderColor, int fgColor, boolean hovered) {
        if (w <= 2 || h <= 2) return;
        drawControl(gg, x, y, w, h, bgColor, borderColor, hovered);
        int iconSize = Math.min(10, Math.max(8, h - 7));
        int textX = x + 6;
        if (leftIcon != null) {
            leftIcon.draw(gg, x + 5, y + (h - iconSize) / 2, iconSize, fgColor);
            textX = x + 5 + iconSize + 4;
        }
        int chevronSize = 8;
        int chevronX = x + w - chevronSize - 4;
        int maxLabelW = Math.max(4, chevronX - textX - 3);
        drawText(gg, trim(label, maxLabelW), textX, y + (h - 9) / 2f, fgColor);
        if (chevronX > textX) {
            VaeIcon.CHEVRON_DOWN.draw(gg, chevronX, y + (h - chevronSize) / 2, chevronSize,
                    hovered ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
        }
    }

    static void drawStatusDot(GuiGraphics gg, int x, int y, int size, int color, boolean filled) {
        if (size < 3) return;
        if (filled) {
            int halo = (color & 0x00FFFFFF) | 0x44000000;
            gg.fill(x - 1, y, x + size + 1, y + size, halo);
            gg.fill(x, y - 1, x + size, y + size + 1, halo);
            gg.fill(x, y, x + size, y + size, color);
        } else {
            drawBox(gg, x, y, size, size, 0, color);
        }
    }

    static void drawToggleSwitch(GuiGraphics gg, int x, int y, int w, int h, boolean on, int accentColor, boolean hovered) {
        if (w < 16 || h < 10) return;
        int trackBg = on ? ((accentColor & 0x00FFFFFF) | 0x55000000) : VaeTheme.BG_INPUT;
        int trackBd = on ? (hovered ? brighten(accentColor, 28) : accentColor)
                : (hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_DEFAULT);
        drawBox(gg, x, y, w, h, trackBg, trackBd);
        int thumbH = Math.max(6, h - 4);
        int thumbW = Math.max(6, thumbH);
        int thumbY = y + (h - thumbH) / 2;
        int thumbX = on ? (x + w - thumbW - 2) : (x + 2);
        int thumbFill = on ? accentColor : (hovered ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_MUTED);
        gg.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, thumbFill);
    }

    static void drawCheckBox(GuiGraphics gg, int x, int y, int size, boolean checked, int accentColor, boolean hovered) {
        int bg = checked ? ((accentColor & 0x00FFFFFF) | 0x44000000) : VaeTheme.BG_INPUT;
        int bd = checked ? accentColor : (hovered ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_DEFAULT);
        drawBox(gg, x, y, size, size, bg, bd);
        if (checked) {
            VaeIcon.CHECK.draw(gg, x + 2, y + 2, Math.max(4, size - 4), accentColor);
        }
    }

    static int drawSpellSlotPips(GuiGraphics gg, int x, int y, int filled, int total, int maxPips) {
        int clampedTotal = Math.max(0, total);
        int clampedFilled = Math.max(0, Math.min(filled, Math.max(clampedTotal, filled)));
        if (clampedTotal <= 0 && clampedFilled <= 0) {
            drawBox(gg, x, y + 2, 5, 5, 0, VaeTheme.BORDER_SUBTLE);
            return 7;
        }
        if (clampedTotal <= maxPips) {
            int cx = x;
            for (int i = 0; i < clampedTotal; i++) {
                boolean has = i < clampedFilled;
                drawBox(gg, cx, y + 2, 5, 5,
                        has ? VaeTheme.ACCENT_PURPLE : 0,
                        has ? VaeTheme.BORDER_MAGIC : VaeTheme.BORDER_DEFAULT);
                cx += 7;
            }
            return cx - x;
        }
        return drawIconTextBadge(gg, x, y - 2, VaeIcon.LINK, clampedFilled + "/" + clampedTotal,
                clampedFilled > 0 ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED);
    }

    static void drawStrikethrough(GuiGraphics gg, int x, int y, int width, int color) {
        if (width <= 0) return;
        gg.fill(x, y + 4, x + width, y + 5, color);
    }

    public static void drawSlider(GuiGraphics gg, int x, int y, int w, int h, double ratio, int fillColor, boolean warn) {
        if (w < 14) return;
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int midY = y + h / 2;
        drawBox(gg, x, midY - 2, w, 4, VaeTheme.BG_INPUT, VaeTheme.BORDER_SUBTLE);
        int fillW = (int) Math.round(clamped * (w - 2));
        int col = warn ? VaeTheme.ACCENT_GOLD : fillColor;
        if (fillW > 0) {
            gg.fill(x + 1, midY - 1, x + 1 + fillW, midY + 1, col);
        }
        int knobX = x + (int) Math.round(clamped * (w - 6));
        drawBox(gg, knobX, midY - 4, 6, 8, VaeTheme.BG_FLOATING, col);
    }

    public static void drawScrollbar(GuiGraphics gg, int x, int y, int h, int scrollOffset, int visibleCount, int totalCount) {
        if (totalCount <= visibleCount || h < 12) return;
        gg.fill(x, y, x + 2, y + h, VaeTheme.BORDER_SUBTLE);
        int maxScroll = Math.max(1, totalCount - visibleCount);
        int thumbH = Math.max(16, (int) ((double) visibleCount / totalCount * h));
        int track = Math.max(1, h - thumbH);
        int thumbY = y + (int) ((double) Math.min(scrollOffset, maxScroll) / maxScroll * track);
        gg.fill(x, thumbY, x + 2, thumbY + thumbH, VaeTheme.TEXT_MUTED);
    }

    public static void drawToast(GuiGraphics gg, int screenW, int screenH, String toast) {
        if (toast == null || toast.isBlank()) return;
        String txt = trim(toast, screenW - 60);
        int w = textWidth(txt) + 22;
        int x = (screenW - w) / 2;
        int y = screenH - 34;
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 350);
        drawBox(gg, x, y, w, 20, VaeTheme.BG_FLOATING, VaeTheme.BORDER_ACCENT);
        drawText(gg, txt, x + 11, y + 6, VaeTheme.TEXT_PRIMARY);
        gg.pose().popPose();
    }

    /** Renders a smooth anti-aliased multi-line tooltip card cleanly clamped inside virtual screen bounds. */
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
        drawBox(gg, tx, ty, boxW, boxH, VaeTheme.BG_FLOATING, VaeTheme.BORDER_DEFAULT);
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

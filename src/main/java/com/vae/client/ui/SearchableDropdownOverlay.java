package com.vae.client.ui;

import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Reusable anchored dropdown overlay styled as a solid deepslate floating slab
 * with optional live pinyin search and collapsible secondary section.
 */
final class SearchableDropdownOverlay {
    private static final int ROW_H = 22;
    private static final int HEADER_H = 20;

    record Option(String id, String label, String sublabel, String badge, int accentColor, String searchTerms) {
    }

    private record DisplayRow(@Nullable Option option, boolean toggleSecondary) {
        int height() {
            return toggleSecondary ? HEADER_H : ROW_H;
        }
    }

    private boolean open;
    private int x, y, w, h;
    private int listX, listY, listW, listH;
    private boolean searchable;
    @Nullable
    private VaeEditBox searchBox;
    private List<Option> primaryOptions = List.of();
    private List<Option> secondaryOptions = List.of();
    private String secondaryLabel = "";
    private boolean secondaryExpanded;
    private String selectedId = "";
    @Nullable
    private Consumer<String> onSelect;
    private final List<DisplayRow> visibleRows = new ArrayList<>();
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scroll;

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
        searchBox = null;
        onSelect = null;
        visibleRows.clear();
        scrollbar.reset();
    }

    void open(int anchorX, int anchorY, int anchorW, int anchorH, int screenW, int screenH,
              boolean searchable, String searchHint,
              List<Option> primary, List<Option> secondary, String secondaryLabel,
              String selectedId, Consumer<String> onSelect) {
        this.open = true;
        this.searchable = searchable;
        this.primaryOptions = primary != null ? List.copyOf(primary) : List.of();
        this.secondaryOptions = secondary != null ? List.copyOf(secondary) : List.of();
        this.secondaryLabel = secondaryLabel != null ? secondaryLabel : "";
        this.selectedId = selectedId != null ? selectedId : "";
        this.secondaryExpanded = this.secondaryOptions.stream().anyMatch(o -> o.id().equals(this.selectedId));
        this.onSelect = onSelect;
        this.scroll = 0;

        int minW = searchable ? 196 : 168;
        this.w = Math.min(Math.max(anchorW, minW), Math.max(140, screenW - 12));
        this.x = Mth.clamp(anchorX, 6, Math.max(6, screenW - this.w - 6));

        int spaceBelow = screenH - (anchorY + anchorH + 8);
        int spaceAbove = anchorY - 8;
        int maxAllowedH = Math.min(230, Math.max(spaceBelow, spaceAbove));
        rebuildVisibleRows("");
        int desiredH = computeDesiredHeight(maxAllowedH);
        this.h = Math.max(64, Math.min(desiredH, maxAllowedH));
        if (spaceBelow >= this.h || spaceBelow >= spaceAbove) {
            this.y = Math.min(anchorY + anchorH + 2, screenH - this.h - 6);
        } else {
            this.y = Math.max(6, anchorY - this.h - 2);
        }

        if (searchable) {
            searchBox = new VaeEditBox(this.x + 22, this.y + 7, this.w - 30, 16, Component.literal("搜索"));
            searchBox.setFrameVisible(false);
            searchBox.setHint(Component.literal(searchHint != null ? searchHint : "输入名称或拼音筛选")
                    .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            searchBox.setMaxLength(64);
            searchBox.setFocused(true);
            searchBox.setResponder(q -> {
                scroll = 0;
                rebuildVisibleRows(q);
            });
        } else {
            searchBox = null;
        }
        updateListBounds();
    }

    private int computeDesiredHeight(int maxAllowedH) {
        int contentH = visibleRows.stream().mapToInt(DisplayRow::height).sum() + 10;
        int topPad = searchable ? 28 : 4;
        return Math.min(maxAllowedH, Math.max(54, topPad + contentH));
    }

    private void updateListBounds() {
        listX = x + 4;
        listY = y + (searchable ? 29 : 4);
        listW = w - 8;
        listH = Math.max(20, y + h - listY - 4);
    }

    private void rebuildVisibleRows(String query) {
        visibleRows.clear();
        String q = query != null ? query.trim() : "";
        boolean hasQuery = !q.isEmpty();
        for (Option opt : primaryOptions) {
            if (!hasQuery || PinyinSearchHelper.matches(q, List.of(), opt.label(), opt.sublabel(), opt.id(), opt.searchTerms())) {
                visibleRows.add(new DisplayRow(opt, false));
            }
        }
        if (!secondaryOptions.isEmpty()) {
            List<Option> matchedSecondary = new ArrayList<>();
            for (Option opt : secondaryOptions) {
                if (!hasQuery || PinyinSearchHelper.matches(q, List.of(), opt.label(), opt.sublabel(), opt.id(), opt.searchTerms())) {
                    matchedSecondary.add(opt);
                }
            }
            if (!matchedSecondary.isEmpty()) {
                visibleRows.add(new DisplayRow(null, true));
                if (secondaryExpanded || hasQuery) {
                    for (Option opt : matchedSecondary) {
                        visibleRows.add(new DisplayRow(opt, false));
                    }
                }
            }
        }
    }

    void render(ScaledVaeScreen screen, GuiGraphics gg, int mx, int my, float partialTick) {
        if (!open) return;
        updateListBounds();
        gg.pose().pushPose();
        gg.pose().translate(0, 0, 260);
        VaeDrawHelper.drawFloatingFrame(gg, x, y, w, h);

        if (searchable && searchBox != null) {
            VaeDrawHelper.drawRecessedWell(gg, x + 5, y + 5, w - 10, 20, VaeTheme.BG_INPUT, searchBox.isFocused());
            VaeIcon.SEARCH.drawCentered(gg, x + 13.5f, y + 15f, 10f, VaeTheme.TEXT_MUTED);
            searchBox.setWidth(Math.max(20, w - (searchBox.getValue().isEmpty() ? 30 : 46)));
            searchBox.render(gg, mx, my, partialTick);
            if (!searchBox.getValue().isEmpty()) {
                boolean clrHov = VaeDrawHelper.hit(mx, my, x + w - 22, y + 7, 16, 16);
                VaeIcon.CLOSE.drawCentered(gg, x + w - 14f, y + 15f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            }
        }

        int visibleCount = Math.max(1, listH / ROW_H);
        scroll = Mth.clamp(scroll, 0, Math.max(0, visibleRows.size() - visibleCount));

        gg.fill(listX, listY, listX + listW, listY + listH, VaeTheme.BG_WELL);
        screen.enableScaledScissor(gg, listX, listY, listX + listW, listY + listH);
        if (visibleRows.isEmpty()) {
            VaeDrawHelper.drawText(gg, "没有找到匹配项", listX + 6, listY + 6, VaeTheme.TEXT_MUTED);
        } else {
            int rowY = listY;
            int rowW = listW - (visibleRows.size() > visibleCount ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = scroll; i < visibleRows.size() && rowY < listY + listH; i++) {
                DisplayRow row = visibleRows.get(i);
                int rh = row.height();
                boolean inClip = my >= listY && my < Math.min(rowY + rh, listY + listH);
                boolean hov = inClip && VaeDrawHelper.hit(mx, my, listX, rowY, rowW, rh - 1);
                if (row.toggleSecondary()) {
                    gg.fill(listX, rowY, listX + rowW, rowY + rh - 1, hov ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER);
                    VaeDrawHelper.drawRowSeparator(gg, listX, rowY + rh - 1, rowW);
                    boolean expanded = secondaryExpanded || (searchBox != null && !searchBox.getValue().isBlank());
                    (expanded ? VaeIcon.CHEVRON_DOWN : VaeIcon.CHEVRON_RIGHT).drawCentered(gg, listX + 9f, rowY + rh * 0.5f, 8f,
                            hov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(secondaryLabel + " (" + secondaryOptions.size() + ")", rowW - 18),
                            listX + 16, rowY + 5, hov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
                } else if (row.option() != null) {
                    Option opt = row.option();
                    boolean sel = opt.id().equals(selectedId);
                    int bg = sel ? (hov ? VaeTheme.BRASS_SEL_HOVER : VaeTheme.BRASS_SELECTED)
                            : (hov ? VaeTheme.BG_ROW_HOVER : (i % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT));
                    gg.fill(listX, rowY, listX + rowW, rowY + rh - 1, bg);
                    if (sel) {
                        gg.fill(listX, rowY, listX + rowW, rowY + 1, VaeTheme.BRASS_BORDER);
                        gg.fill(listX, rowY + rh - 2, listX + rowW, rowY + rh - 1, VaeTheme.BRASS_BORDER);
                    } else {
                        VaeDrawHelper.drawRowSeparator(gg, listX, rowY + rh - 1, rowW);
                    }
                    int checkW = sel ? 14 : 0;
                    int badgeW = opt.badge().isEmpty() ? 0 : VaeDrawHelper.textWidth(opt.badge()) + 8;
                    int textMaxW = Math.max(30, rowW - 10 - badgeW - checkW);
                    boolean hasSub = !opt.sublabel().isEmpty();
                    if (hasSub) {
                        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(opt.label(), textMaxW),
                                listX + 6, rowY + 2, sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
                        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(opt.sublabel(), textMaxW),
                                listX + 6, rowY + 12, VaeTheme.TEXT_MUTED);
                    } else {
                        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(opt.label(), textMaxW),
                                listX + 6, rowY + 6, sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
                    }
                    if (!opt.badge().isEmpty()) {
                        VaeDrawHelper.drawText(gg, opt.badge(), listX + rowW - badgeW - checkW + 2, rowY + 6, VaeTheme.TEXT_MUTED);
                    }
                    if (sel) {
                        VaeIcon.CHECK.drawCentered(gg, listX + rowW - 8.5f, rowY + (rh - 1) * 0.5f, 9f, VaeTheme.BRASS_TEXT);
                    }
                }
                rowY += rh;
            }
        }
        screen.disableScaledScissor(gg);
        scrollbar.draw(gg, listX + listW - VaeScrollbar.BAR_WIDTH, listY + 1, listH - 2,
                scroll, visibleCount, visibleRows.size(), mx, my);
        gg.pose().popPose();
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (!open) return false;
        if (!VaeDrawHelper.hit(mx, my, x, y, w, h)) {
            close();
            return true;
        }
        if (scrollbar.mouseClicked(mx, my, button, s -> scroll = s)) {
            return true;
        }
        if (searchable && searchBox != null && VaeDrawHelper.hit(mx, my, x + 5, y + 5, w - 10, 20)) {
            if (button == 0 && !searchBox.getValue().isEmpty() && VaeDrawHelper.hit(mx, my, x + w - 22, y + 7, 16, 16)) {
                searchBox.setValue("");
                searchBox.setFocused(true);
                return true;
            }
            searchBox.setFocused(true);
            searchBox.mouseClicked(mx, my, button);
            return true;
        }
        if (button == 0 && VaeDrawHelper.hit(mx, my, listX, listY, listW, listH)) {
            int rowY = listY;
            for (int i = scroll; i < visibleRows.size() && rowY < listY + listH; i++) {
                DisplayRow row = visibleRows.get(i);
                int rh = row.height();
                if (my >= rowY && my < Math.min(rowY + rh, listY + listH)) {
                    if (row.toggleSecondary()) {
                        secondaryExpanded = !secondaryExpanded;
                        rebuildVisibleRows(searchBox != null ? searchBox.getValue() : "");
                        return true;
                    }
                    if (row.option() != null) {
                        Consumer<String> cb = onSelect;
                        String picked = row.option().id();
                        close();
                        if (cb != null) cb.accept(picked);
                        return true;
                    }
                }
                rowY += rh;
            }
        }
        return true;
    }

    boolean mouseDragged(double my) {
        if (!open) return false;
        return scrollbar.mouseDragged(my, s -> scroll = s);
    }

    boolean mouseReleased() {
        return scrollbar.mouseReleased();
    }

    boolean mouseScrolled(double mx, double my, double delta) {
        if (!open) return false;
        if (VaeDrawHelper.hit(mx, my, x, y, w, h)) {
            scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2);
        }
        return true;
    }

    boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!open) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            for (DisplayRow row : visibleRows) {
                if (row.option() != null) {
                    Consumer<String> cb = onSelect;
                    String picked = row.option().id();
                    close();
                    if (cb != null) cb.accept(picked);
                    return true;
                }
            }
            return true;
        }
        if (searchBox != null) {
            searchBox.setFocused(true);
            searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    boolean charTyped(char codePoint, int modifiers) {
        if (!open) return false;
        if (searchBox != null) {
            searchBox.setFocused(true);
            searchBox.charTyped(codePoint, modifiers);
        }
        return true;
    }
}

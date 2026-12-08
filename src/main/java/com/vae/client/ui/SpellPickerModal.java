package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.client.ClientRuleState;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellInfo;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Keyboard-first Iron's Spells Picker overlay styled in the Dark Deepslate Workshop theme:
 * - Up/Down/Enter keyboard selection flow
 * - Toggle-undo for spells added during the current session
 * - Predictable bottom-right completion footer + clean top-right close button
 */
public class SpellPickerModal extends ScaledVaeScreen {
    private static final int ROW_H = 32;
    private static final int FOOTER_H = 30;

    private final Screen parent;
    private final boolean multiSelect;
    private final Set<String> existingSpellIds;
    private final Set<String> addedInSession = new LinkedHashSet<>();
    private final BiConsumer<SpellInfo, Integer> onSelect;
    @Nullable
    private final Consumer<String> onRemove;

    private EditBox searchBox;
    private List<SpellInfo> allSpells = List.of();
    private List<SchoolTab> schoolTabs = List.of();
    private String activeSchool = "ALL";
    private List<SpellInfo> filtered = List.of();

    private int initialLevel = 1;
    private boolean useSpellMaxLevel = false;

    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;
    private int selectedIndex = 0;
    private int visibleRowsCache = 6;

    private int winX, winY, winW, winH;
    private int listX, listY, listW, listH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int closeBtnX, closeBtnY;
    private int doneBtnX, doneBtnY, doneBtnW;
    private int lvMinusX, lvPlusX, lvMaxX, lvMaxW, lvBarY;
    private final List<TabHit> tabHits = new ArrayList<>();

    public SpellPickerModal(Screen parent, @Nullable Set<String> existingSpellIds,
                            boolean multiSelect, BiConsumer<SpellInfo, Integer> onSelect) {
        this(parent, existingSpellIds, multiSelect, onSelect, null);
    }

    public SpellPickerModal(Screen parent, @Nullable Set<String> existingSpellIds,
                            boolean multiSelect, BiConsumer<SpellInfo, Integer> onSelect,
                            @Nullable Consumer<String> onRemove) {
        super(Component.literal("选择铁魔法法术"));
        this.parent = parent;
        this.multiSelect = multiSelect;
        this.existingSpellIds = existingSpellIds != null ? new LinkedHashSet<>(existingSpellIds) : Set.of();
        this.onSelect = onSelect;
        this.onRemove = onRemove;
    }

    @Override
    protected void init() {
        computeUiScale();
        winW = Math.min(580, vWidth - 18);
        winH = Math.min(386, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        allSpells = IronsSpellbooksBridge.getAllSpells();
        buildSchoolTabs();

        int lvAreaW = 114;
        searchBoxX = winX + 10;
        searchBoxY = winY + 29;
        searchBoxW = Math.max(120, winW - 26 - lvAreaW);
        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索法术"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("输入法术名、学派或拼音…")
                .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        box.setValue(prevQuery);
        box.setResponder(s -> {
            scrollOffset = 0;
            refreshFiltered();
        });
        searchBox = box;
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);
        refreshFiltered();
    }

    private void buildSchoolTabs() {
        Map<String, SchoolTab> map = new LinkedHashMap<>();
        map.put("ALL", new SchoolTab("ALL", "全部", VaeTheme.BRASS_TEXT));
        for (SpellInfo sp : allSpells) {
            map.putIfAbsent(sp.schoolId(), new SchoolTab(sp.schoolId(), sp.schoolName(), sp.schoolColor()));
        }
        schoolTabs = new ArrayList<>(map.values());
    }

    private void refreshFiltered() {
        String q = searchBox != null ? searchBox.getValue() : "";
        List<SpellInfo> out = new ArrayList<>();
        for (SpellInfo sp : allSpells) {
            if (!"ALL".equals(activeSchool) && !activeSchool.equals(sp.schoolId())) continue;
            if (PinyinSearchHelper.matches(q, List.of(), sp.displayName(), sp.schoolName(), sp.id(), sp.castTypeLabel())) {
                out.add(sp);
            }
        }
        filtered = out;
        selectedIndex = out.isEmpty() ? -1 : 0;
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        String headerTitle = multiSelect ? "绑定法术" : "选择法术";
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, headerTitle, VaeIcon.SPARKLE);
        int cntX = winX + 26 + (int) Math.ceil(VaeDrawHelper.textWidth(headerTitle) * 1.2f) + 7;
        VaeDrawHelper.drawText(gg, String.valueOf(allSpells.size()), cntX, winY + 8, VaeTheme.TEXT_MUTED);

        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        boolean closeHov = VaeDrawHelper.hit(mouseX, mouseY, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);

        VaeDrawHelper.drawRecessedWell(gg, searchBoxX, searchBoxY, searchBoxW, 18, VaeTheme.BG_INPUT, searchBox.isFocused());
        VaeIcon.SEARCH.drawCentered(gg, searchBoxX + 9.5f, searchBoxY + 9f, 10f, VaeTheme.TEXT_MUTED);
        renderWidgetsScaled(gg, mouseX, mouseY, partialTick);
        List<String> hoveredTooltip = null;
        if (closeHov) hoveredTooltip = List.of("关闭 (Esc)");
        if (!searchBox.getValue().isEmpty()) {
            int clrX = searchBoxX + searchBoxW - 18;
            boolean clrHov = VaeDrawHelper.hit(mouseX, mouseY, clrX, searchBoxY + 1, 16, 16);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 8f, searchBoxY + 9f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            if (clrHov) hoveredTooltip = List.of("清空搜索");
        }

        // Initial level selector on right of search bar
        lvBarY = winY + 29;
        int lvRight = winX + winW - 10;
        lvMaxW = 22;
        lvMaxX = lvRight - lvMaxW;
        lvPlusX = lvMaxX - 18;
        int lvValX = lvPlusX - 24;
        lvMinusX = lvValX - 18;
        VaeDrawHelper.drawText(gg, "Lv", lvMinusX - 15, VaeDrawHelper.centeredTextY(lvBarY, 18), VaeTheme.TEXT_MUTED);
        VaeDrawHelper.drawIconButton(gg, lvMinusX, lvBarY, 16, 18, VaeIcon.MINUS, 9,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY,
                !useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, 16, 18), !useSpellMaxLevel);
        VaeDrawHelper.drawInputCell(gg, lvValX, lvBarY, 22, 18,
                useSpellMaxLevel ? "MAX" : String.valueOf(initialLevel),
                useSpellMaxLevel ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY, false);
        VaeDrawHelper.drawIconButton(gg, lvPlusX, lvBarY, 16, 18, VaeIcon.ADD, 9,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY,
                !useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvPlusX, lvBarY, 16, 18), !useSpellMaxLevel);
        boolean maxHov = VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 18);
        VaeDrawHelper.drawIconButton(gg, lvMaxX, lvBarY, lvMaxW, 18, VaeIcon.CROWN, 11,
                useSpellMaxLevel ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                useSpellMaxLevel ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY, maxHov, true);
        if (maxHov) {
            hoveredTooltip = List.of("以各法术常规满级绑定：" + (useSpellMaxLevel ? "开启" : "关闭"));
        }

        // Dynamic School Tabs
        tabHits.clear();
        int curY = winY + 52;
        int tx = winX + 10;
        int maxX = winX + winW - 10;
        for (SchoolTab st : schoolTabs) {
            boolean isAll = "ALL".equals(st.id());
            int tw = VaeDrawHelper.textWidth(st.label()) + (isAll ? 14 : 20);
            if (tx + tw > maxX) {
                tx = winX + 10;
                curY += 18;
            }
            boolean act = activeSchool.equals(st.id());
            boolean hov = VaeDrawHelper.hit(mouseX, mouseY, tx, curY, tw, 16);
            VaeDrawHelper.drawButtonSurface(gg, tx, curY, tw, 16,
                    act ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, hov, true);
            int fg = act ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY;
            if (!isAll) {
                gg.fill(tx + 5, curY + 6, tx + 9, curY + 10, st.color());
                VaeDrawHelper.drawShadowText(gg, st.label(), tx + 12, VaeDrawHelper.centeredTextY(curY, 16), fg);
            } else {
                VaeDrawHelper.drawShadowText(gg, st.label(), tx + (tw - VaeDrawHelper.textWidth(st.label())) * 0.5f, VaeDrawHelper.centeredTextY(curY, 16), fg);
            }
            tabHits.add(new TabHit(st.id(), tx, curY, tw, 16));
            tx += tw + 3;
        }

        listX = winX + 10;
        listY = curY + 20;
        listW = winW - 20;
        listH = Math.max(40, winY + winH - FOOTER_H - listY - 4);
        VaeDrawHelper.drawRecessedWell(gg, listX, listY, listW, listH);

        int innerX = listX + 2;
        int innerY = listY + 2;
        int innerW = listW - 4;
        int innerH = listH - 4;
        int visibleRows = Math.max(1, innerH / ROW_H);
        visibleRowsCache = visibleRows;
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filtered.size() - visibleRows)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            VaeDrawHelper.drawText(gg,
                    allSpells.isEmpty() ? "未检测到铁魔法" : "没有找到匹配法术",
                    innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                int realIdx = i + scrollOffset;
                SpellInfo sp = filtered.get(realIdx);
                int ry = innerY + i * ROW_H;
                if (ry >= innerY + innerH) break;
                boolean inClip = mouseY >= innerY && mouseY < innerY + innerH;
                boolean hov = inClip && VaeDrawHelper.hit(mouseX, mouseY, innerX, ry, rowW, ROW_H - 1);
                boolean kbFocused = realIdx == selectedIndex;
                String lowId = sp.id().toLowerCase(Locale.ROOT);
                boolean addedNow = addedInSession.contains(lowId);
                boolean already = existingSpellIds.contains(lowId);

                int rowBg = addedNow ? (hov ? VaeTheme.BG_SUCCESS_HOVER : VaeTheme.BG_SUCCESS)
                        : (hov || kbFocused) ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + ROW_H - 1, rowBg);
                if (kbFocused) {
                    gg.fill(innerX, ry, innerX + 2, ry + ROW_H - 1, VaeTheme.ACCENT_PURPLE);
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + ROW_H - 1, rowW);

                int textX = innerX + 8;
                if (sp.iconTexture() != null) {
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    gg.blit(sp.iconTexture(), innerX + 6, ry + 8, 16, 16, 0, 0, 16, 16, 16, 16);
                    textX = innerX + 26;
                }

                int btnW = 24;
                int btnX = innerX + rowW - btnW - 6;
                int textRight = btnX - 8;

                String trimmedName = VaeDrawHelper.trim(sp.displayName(), Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4,
                        already ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY);

                int bx = textX + 6 + VaeDrawHelper.textWidth(trimmedName);
                String meta = sp.schoolName() + " · " + sp.castTypeLabel();
                if (bx + 14 < textRight) {
                    gg.fill(bx, ry + 6, bx + 4, ry + 10, sp.schoolColor());
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(meta, textRight - bx - 7), bx + 7, ry + 4, VaeTheme.TEXT_MUTED);
                }

                int targetLv = resolveBindLevel(sp);
                int mxPos = textX;
                String lvRange = "Lv." + sp.minLevel() + "~" + sp.maxLevel();
                VaeDrawHelper.drawText(gg, lvRange, mxPos, ry + 17, VaeTheme.TEXT_MUTED);
                mxPos += VaeDrawHelper.textWidth(lvRange) + 8;
                if (mxPos + 28 <= textRight) {
                    VaeIcon.BOLT.drawCentered(gg, mxPos + 4f, ry + 21.5f, 8f, VaeTheme.BRASS_TEXT);
                    String manaStr = String.valueOf(sp.baseManaCost());
                    VaeDrawHelper.drawText(gg, manaStr, mxPos + 10, ry + 17, VaeTheme.TEXT_MUTED);
                    mxPos += 10 + VaeDrawHelper.textWidth(manaStr) + 8;
                }
                if (sp.cooldownTicks() > 0 && mxPos + 30 <= textRight) {
                    VaeIcon.CLOCK.drawCentered(gg, mxPos + 4f, ry + 21.5f, 8f, VaeTheme.TEXT_MUTED);
                    String cdStr = String.format(Locale.ROOT, "%.1fs", sp.cooldownTicks() / 20.0);
                    VaeDrawHelper.drawText(gg, cdStr, mxPos + 10, ry + 17, VaeTheme.TEXT_MUTED);
                }

                if (already) {
                    VaeIcon.LINK.drawCentered(gg, btnX + btnW * 0.5f, ry + 15.5f, 10f, VaeTheme.TEXT_DISABLED);
                } else if (addedNow) {
                    boolean canUndo = onRemove != null && hov;
                    VaeDrawHelper.drawIconButton(gg, btnX, ry + 7, btnW, 17,
                            canUndo ? VaeIcon.CLOSE : VaeIcon.CHECK, 10,
                            canUndo ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.SUCCESS,
                            canUndo ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GREEN, canUndo, true);
                } else {
                    VaeDrawHelper.drawIconButton(gg, btnX, ry + 7, btnW, 17,
                            multiSelect ? VaeIcon.ADD : VaeIcon.CHECK, 10,
                            (hov || kbFocused) ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            (hov || kbFocused) ? VaeTheme.TEXT_PRIMARY : VaeTheme.ACCENT_PURPLE, hov, true);
                }

                if (hov) {
                    hoveredTooltip = List.of(
                            "§d" + sp.displayName() + " §8(" + sp.id() + ")",
                            "§7" + sp.schoolName() + " · " + sp.castTypeLabel() + " · 耗蓝 " + sp.baseManaCost(),
                            already ? "§7已绑定在当前物品上"
                                    : (addedNow ? (onRemove != null ? "§a本次已绑定 · 再次点击可取消" : "§a本次已绑定")
                                    : "§e点击或按 Enter 绑定 Lv." + targetLv)
                    );
                }
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                scrollOffset, visibleRows, filtered.size(), mouseX, mouseY);

        // Predictable bottom footer bar
        int fy = winY + winH - FOOTER_H;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, fy, winW - 4);
        gg.fill(winX + 2, fy + 2, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);

        boolean hasAdded = multiSelect && !addedInSession.isEmpty();
        String doneLbl = hasAdded ? "完成 (+" + addedInSession.size() + ")" : (multiSelect ? "完成" : "关闭");
        doneBtnW = Math.max(66, VaeDrawHelper.textWidth(doneLbl) + 26);
        doneBtnX = winX + winW - doneBtnW - 10;
        doneBtnY = fy + 6;
        boolean doneHov = VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 19);
        VaeDrawHelper.drawIconLabelButton(gg, doneBtnX, doneBtnY, doneBtnW, 19,
                hasAdded ? VaeIcon.CHECK : VaeIcon.CLOSE, doneLbl,
                hasAdded ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                hasAdded ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_SECONDARY, doneHov, true);

        int statusMaxW = Math.max(40, doneBtnX - (winX + 12) - 8);
        if (hasAdded) {
            VaeIcon.CHECK.drawCentered(gg, winX + 16f, fy + 15.5f, 9f, VaeTheme.ACCENT_GREEN);
            String status = "本次已绑定 " + addedInSession.size() + " 个法术" + (onRemove != null ? " · 再次点击可取消" : "");
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(status, statusMaxW - 14),
                    winX + 24, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.ACCENT_GREEN);
        } else {
            String hint = "↑↓ 移动选择 · Enter " + (multiSelect ? "快速绑定" : "确认选择") + " · Esc 关闭";
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(hint, statusMaxW),
                    winX + 10, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.TEXT_MUTED);
        }

        VaeDrawHelper.drawToast(gg, vWidth, fy - 4, ClientRuleState.getActiveToast());
        if (hoveredTooltip != null) {
            VaeDrawHelper.drawSmoothTooltip(gg, hoveredTooltip, mouseX, mouseY, vWidth, vHeight);
        }
    }

    private int resolveBindLevel(SpellInfo sp) {
        return useSpellMaxLevel ? Math.max(1, sp.maxLevel()) : Math.max(1, initialLevel);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (scrollbar.mouseClicked(mouseX, mouseY, button, s -> scrollOffset = s)) return true;
            if (!searchBox.getValue().isEmpty()
                    && VaeDrawHelper.hit(mouseX, mouseY, searchBoxX + searchBoxW - 18, searchBoxY + 1, 16, 16)) {
                searchBox.setValue("");
                setFocused(searchBox);
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, closeBtnX, closeBtnY, 20, 15)
                    || VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 19)) {
                onClose();
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 18)) {
                useSpellMaxLevel = !useSpellMaxLevel;
                return true;
            }
            if (!useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, 16, 18)) {
                initialLevel = Math.max(1, initialLevel - (hasShiftDown() ? 5 : 1));
                return true;
            }
            if (!useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvPlusX, lvBarY, 16, 18)) {
                initialLevel = Math.min(50, initialLevel + (hasShiftDown() ? 5 : 1));
                return true;
            }
            for (TabHit t : tabHits) {
                if (VaeDrawHelper.hit(mouseX, mouseY, t.x, t.y, t.w, t.h)) {
                    activeSchool = t.id;
                    scrollOffset = 0;
                    refreshFiltered();
                    return true;
                }
            }
            int innerX = listX + 2;
            int innerY = listY + 2;
            int innerW = listW - 4;
            int innerH = listH - 4;
            int visibleRows = Math.max(1, innerH / ROW_H);
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            if (VaeDrawHelper.hit(mouseX, mouseY, innerX, innerY, rowW, innerH)) {
                for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                    int ry = innerY + i * ROW_H;
                    if (VaeDrawHelper.hit(mouseX, mouseY, innerX, ry, rowW, ROW_H - 1)) {
                        selectedIndex = i + scrollOffset;
                        pick(filtered.get(selectedIndex));
                        return true;
                    }
                }
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    private void pick(SpellInfo sp) {
        String lowId = sp.id().toLowerCase(Locale.ROOT);
        if (multiSelect && existingSpellIds.contains(lowId)) {
            ClientRuleState.showToast("该物品已绑定「" + sp.displayName() + "」");
            return;
        }
        if (multiSelect && addedInSession.contains(lowId)) {
            if (onRemove != null) {
                addedInSession.remove(lowId);
                onRemove.accept(sp.id());
                ClientRuleState.showToast("已取消绑定 " + sp.displayName());
            } else {
                ClientRuleState.showToast("本次已绑定「" + sp.displayName() + "」");
            }
            return;
        }
        int lv = resolveBindLevel(sp);
        if (onSelect != null) onSelect.accept(sp, lv);
        if (multiSelect) {
            addedInSession.add(lowId);
            ClientRuleState.showToast("已绑定 " + sp.displayName() + " Lv." + lv);
        } else {
            minecraft.setScreen(parent);
        }
    }

    private void moveSelection(int delta) {
        if (filtered.isEmpty()) return;
        selectedIndex = Math.max(0, Math.min(filtered.size() - 1, selectedIndex + delta));
        if (selectedIndex < scrollOffset) {
            scrollOffset = selectedIndex;
        } else if (selectedIndex >= scrollOffset + visibleRowsCache) {
            scrollOffset = Math.max(0, selectedIndex - visibleRowsCache + 1);
        }
    }

    @Override
    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dx, double dy) {
        if (scrollbar.mouseDragged(mouseY, s -> scrollOffset = s)) return true;
        return super.mouseDraggedScaled(mouseX, mouseY, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mouseX, double mouseY, int button) {
        scrollbar.mouseReleased();
        return super.mouseReleasedScaled(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double delta) {
        scrollOffset = Math.max(0, scrollOffset - (int) Math.signum(delta));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            moveSelection(1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP) {
            moveSelection(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (selectedIndex >= 0 && selectedIndex < filtered.size()) {
                pick(filtered.get(selectedIndex));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record SchoolTab(String id, String label, int color) {
    }

    private record TabHit(String id, int x, int y, int w, int h) {
    }
}

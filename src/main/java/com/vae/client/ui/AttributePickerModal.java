package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.engine.AttributeRecommender;
import com.vae.semantics.AttributeCategory;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Keyboard-first Attribute Picker overlay in Dark Deepslate Workshop style:
 * - Auto-focused live Pinyin + slang synonym search
 * - Full keyboard flow: Up/Down moves selection cursor, Enter adds/toggles, Esc closes
 * - Multi-select allows toggling off items added in the current session to undo misclicks
 * - Predictable bottom-right primary completion footer + pure top-right close button
 */
public class AttributePickerModal extends ScaledVaeScreen {
    private static final int ROW_H = 30;
    private static final int FOOTER_H = 30;

    private final Screen parent;
    private final ItemStack targetStack;
    private final Consumer<AttributeSemantic> onSelect;
    @Nullable
    private final Consumer<AttributeSemantic> onRemove;
    private final boolean allowWildcard;
    private final boolean multiSelect;
    private final Set<String> existingIds;
    private final Set<String> addedInSession = new LinkedHashSet<>();

    private EditBox searchBox;
    private String activeTab = "ALL";
    private String activeModFilter = "";
    private boolean showMobOnlyAttrs = false;
    private List<AttributeSemantic> recommended = List.of();
    private List<AttributeSemantic> filtered = List.of();
    private final Map<String, Integer> attrModCounts = new LinkedHashMap<>();
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;
    private int selectedIndex = 0;
    private int visibleRowsCache = 6;

    private int winX, winY, winW, winH;
    private final List<ChipHit> recChips = new ArrayList<>();
    private final List<TabHit> tabHits = new ArrayList<>();
    private int listX, listY, listW, listH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int mobToggleX, mobToggleY, mobToggleW;
    private int modBtnX, modBtnY, modBtnW;
    private int modClearX;
    private int closeBtnX, closeBtnY;
    private int doneBtnX, doneBtnY, doneBtnW;

    public AttributePickerModal(Screen parent, ItemStack targetStack, boolean allowWildcard, Consumer<AttributeSemantic> onSelect) {
        this(parent, targetStack, allowWildcard, null, onSelect, null);
    }

    public AttributePickerModal(Screen parent, ItemStack targetStack, boolean allowWildcard,
                                @Nullable Set<String> existingIds, Consumer<AttributeSemantic> onSelect) {
        this(parent, targetStack, allowWildcard, existingIds, onSelect, null);
    }

    public AttributePickerModal(Screen parent, ItemStack targetStack, boolean allowWildcard,
                                @Nullable Set<String> existingIds, Consumer<AttributeSemantic> onSelect,
                                @Nullable Consumer<AttributeSemantic> onRemove) {
        super(Component.literal("选择要添加的属性"));
        this.parent = parent;
        this.targetStack = targetStack != null ? targetStack : ItemStack.EMPTY;
        this.allowWildcard = allowWildcard;
        this.multiSelect = existingIds != null && !allowWildcard;
        this.existingIds = existingIds != null ? new LinkedHashSet<>(existingIds) : Set.of();
        this.onSelect = onSelect;
        this.onRemove = onRemove;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        this.winW = Math.min(560, this.vWidth - 18);
        this.winH = Math.min(378, this.vHeight - 16);
        this.winX = (this.vWidth - this.winW) / 2;
        this.winY = (this.vHeight - this.winH) / 2;

        this.recommended = AttributeRecommender.recommendFor(targetStack);
        rebuildModCounts();

        this.modBtnW = Math.min(118, Math.max(82, winW / 5));
        this.modBtnX = winX + winW - 10 - modBtnW;
        this.modBtnY = winY + 29;
        this.searchBoxX = winX + 10;
        this.searchBoxY = winY + 29;
        this.searchBoxW = modBtnX - searchBoxX - 6;

        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索属性"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("输入名称、拼音或黑话（如 蓝量 / 手长 / CD）…")
                .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        box.setValue(prevQuery);
        box.setResponder(s -> {
            scrollOffset = 0;
            refreshFiltered();
        });
        this.searchBox = box;
        this.addRenderableWidget(this.searchBox);
        this.setInitialFocus(this.searchBox);
        refreshFiltered();
    }

    private void rebuildModCounts() {
        attrModCounts.clear();
        for (AttributeSemantic sem : AttributeSemanticRegistry.getInstance().getAllAvailableInGame(true)) {
            String ns = namespaceOf(sem.attributeId());
            if (!ns.isEmpty()) attrModCounts.merge(ns, 1, Integer::sum);
        }
    }

    private static String namespaceOf(String attrId) {
        if (attrId == null || !attrId.contains(":")) return "";
        return attrId.substring(0, attrId.indexOf(':'));
    }

    private void refreshFiltered() {
        String query = searchBox != null ? searchBox.getValue() : "";
        boolean includeMob = showMobOnlyAttrs || (query != null && !query.isBlank());
        List<AttributeSemantic> source = "RECENT".equals(activeTab)
                ? AttributeRecommender.getRecentlyUsed()
                : AttributeSemanticRegistry.getInstance().getAllAvailableInGame(includeMob);

        List<AttributeSemantic> out = new ArrayList<>();
        if (allowWildcard && (query == null || query.isBlank()) && "ALL".equals(activeTab) && activeModFilter.isEmpty()) {
            out.add(new AttributeSemantic("*", "全部已有数值属性 (*)", "一次性把物品原本自带的所有数值属性按倍率缩放。",
                    List.of("全部", "all", "*"), AttributeCategory.OTHER, false, 1.0, true, 0.0, 0.1, 10.0, 0.1,
                    com.vae.model.AttributeOperationMode.ADDITION, VaeTheme.BRASS_TEXT));
        }

        for (AttributeSemantic sem : source) {
            if (!activeModFilter.isEmpty() && !activeModFilter.equals(namespaceOf(sem.attributeId()))) continue;
            if (!"ALL".equals(activeTab) && !"RECENT".equals(activeTab)) {
                if (!sem.category().name().equals(activeTab)) continue;
            }
            String localized = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
            String modDisplay = VaeModMeta.getModDisplayName(namespaceOf(sem.attributeId()));
            if (PinyinSearchHelper.matches(query, sem.synonyms(), localized, sem.zhName(), sem.attributeId(), sem.shortDesc(), modDisplay)) {
                out.add(sem);
            }
        }
        this.filtered = out;
        this.selectedIndex = out.isEmpty() ? -1 : 0;
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        int bodyMx = dropdown.isOpen() ? -1 : mouseX;
        int bodyMy = dropdown.isOpen() ? -1 : mouseY;

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW,
                multiSelect ? "添加属性" : "选择属性", VaeIcon.ADD);

        // Top-right is strictly a pure close button
        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        boolean closeHov = VaeDrawHelper.hit(bodyMx, bodyMy, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);

        // Recessed search input well
        VaeDrawHelper.drawRecessedWell(gg, searchBoxX, searchBoxY, searchBoxW, 18, VaeTheme.BG_INPUT, searchBox.isFocused());
        VaeIcon.SEARCH.drawCentered(gg, searchBoxX + 9.5f, searchBoxY + 9f, 10f, VaeTheme.TEXT_MUTED);
        renderWidgetsScaled(gg, bodyMx, bodyMy, partialTick);
        List<String> hoveredTooltip = null;
        if (closeHov) hoveredTooltip = List.of("关闭 (Esc)");
        if (!searchBox.getValue().isEmpty()) {
            int clrX = searchBoxX + searchBoxW - 18;
            boolean clrHov = VaeDrawHelper.hit(bodyMx, bodyMy, clrX, searchBoxY + 1, 16, 16);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 8f, searchBoxY + 9f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            if (clrHov) hoveredTooltip = List.of("清空搜索");
        }

        boolean hasModFilter = !activeModFilter.isEmpty();
        int modActualW = hasModFilter ? modBtnW - 19 : modBtnW;
        modClearX = hasModFilter ? modBtnX + modActualW + 2 : -1;
        String modLabel = hasModFilter ? VaeModMeta.getModDisplayName(activeModFilter) : "全部模组";
        boolean modHov = VaeDrawHelper.hit(bodyMx, bodyMy, modBtnX, modBtnY, modActualW, 18);
        VaeDrawHelper.drawDropdownButton(gg, modBtnX, modBtnY, modActualW, 18, null, modLabel,
                hasModFilter ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                hasModFilter ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, modHov, true);
        if (modHov) hoveredTooltip = List.of("按来源模组筛选属性" + (hasModFilter ? "（右键清空）" : ""));
        if (hasModFilter) {
            boolean mClrHov = VaeDrawHelper.hit(bodyMx, bodyMy, modClearX, modBtnY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, modClearX, modBtnY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, mClrHov, true);
            if (mClrHov) hoveredTooltip = List.of("清空模组筛选");
        }

        recChips.clear();
        tabHits.clear();

        int curY = winY + 52;
        if (!recommended.isEmpty()) {
            VaeIcon.SPARKLE.drawCentered(gg, winX + 15.5f, curY + 8f, 11f, VaeTheme.BRASS_TEXT);
            if (VaeDrawHelper.hit(bodyMx, bodyMy, winX + 9, curY, 13, 16)) {
                hoveredTooltip = List.of("根据当前装备智能推荐");
            }
            int chipStartX = winX + 25;
            int chipX = chipStartX;
            int chipMaxX = winX + winW - 10;
            int chipRows = 1;
            for (AttributeSemantic rec : recommended) {
                String name = AttributeSemanticRegistry.getInstance().getLocalizedName(rec.attributeId());
                String lowId = rec.attributeId().toLowerCase(Locale.ROOT);
                boolean addedNow = addedInSession.contains(lowId);
                boolean already = existingIds.contains(lowId);
                int cw = Math.min(116, VaeDrawHelper.textWidth(name) + 28);
                if (chipX + cw > chipMaxX) {
                    chipRows++;
                    if (chipRows > 2) break;
                    chipX = chipStartX;
                    curY += 18;
                }
                boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, chipX, curY, cw, 16);
                VaeDrawHelper.ButtonTone tone = addedNow ? VaeDrawHelper.ButtonTone.SUCCESS
                        : VaeDrawHelper.ButtonTone.STONE;
                int fg = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.TEXT_DISABLED : VaeTheme.TEXT_PRIMARY;
                boolean clickable = !already && (!addedNow || onRemove != null);
                VaeDrawHelper.drawButtonSurface(gg, chipX, curY, cw, 16, tone, hov && clickable, !already);
                boolean drewIcon = VaeAttributeIcons.drawAttributeIcon(gg, rec.attributeId(), chipX + 4, curY + 3, 9);
                int labelX = drewIcon ? chipX + 15 : chipX + 5;
                int rightSlot = 13;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(name, Math.max(16, cw - (labelX - chipX) - rightSlot)),
                        labelX, VaeDrawHelper.centeredTextY(curY, 16), fg);
                if (addedNow) {
                    VaeIcon icon = (hov && onRemove != null) ? VaeIcon.CLOSE : VaeIcon.CHECK;
                    icon.drawCentered(gg, chipX + cw - 7.5f, curY + 8f, 8f,
                            (hov && onRemove != null) ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GREEN);
                } else if (already) {
                    VaeIcon.CHECK.drawCentered(gg, chipX + cw - 7.5f, curY + 8f, 8f, VaeTheme.TEXT_DISABLED);
                } else {
                    VaeIcon.ADD.drawCentered(gg, chipX + cw - 7.5f, curY + 8f, 8f, hov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
                }
                recChips.add(new ChipHit(rec, chipX, curY, cw, 16));
                if (hov) hoveredTooltip = buildEncyclopediaTooltip(rec, addedNow, already);
                chipX += cw + 4;
            }
            curY += 21;
        }

        String[][] tabs = {
                {"ALL", "全部"}, {"COMBAT", "战斗"}, {"DEFENSE", "防御"},
                {"MAGIC", "魔法"}, {"MOBILITY", "移动"}, {"UTILITY_NBT", "实用"}, {"RECENT", "常用"}
        };
        int tx = winX + 10;
        mobToggleW = 48;
        int tabLimitX = winX + winW - 10 - mobToggleW - 4;
        for (String[] t : tabs) {
            int tw = VaeDrawHelper.textWidth(t[1]) + 14;
            if (tx + tw > tabLimitX) {
                tx = winX + 10;
                curY += 18;
            }
            boolean active = activeTab.equals(t[0]);
            boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, tx, curY, tw, 16);
            VaeDrawHelper.drawButton(gg, tx, curY, tw, 16, t[1],
                    active ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    active ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, hov, true);
            tabHits.add(new TabHit(t[0], tx, curY, tw, 16));
            tx += tw + 3;
        }

        mobToggleX = winX + winW - 10 - mobToggleW;
        mobToggleY = curY;
        boolean mobHov = VaeDrawHelper.hit(bodyMx, bodyMy, mobToggleX, mobToggleY, mobToggleW, 16);
        VaeDrawHelper.drawIconLabelButton(gg, mobToggleX, mobToggleY, mobToggleW, 16,
                showMobOnlyAttrs ? VaeIcon.EYE : VaeIcon.EYE_OFF, "生物",
                showMobOnlyAttrs ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                showMobOnlyAttrs ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED, mobHov, true);
        if (mobHov) hoveredTooltip = List.of(showMobOnlyAttrs ? "当前包含怪物专用属性" : "已隐藏怪物专用属性");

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
            VaeDrawHelper.drawText(gg, "没有找到匹配属性", innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                int realIdx = i + scrollOffset;
                AttributeSemantic sem = filtered.get(realIdx);
                int ry = innerY + i * ROW_H;
                if (ry >= innerY + innerH) break;
                boolean inClip = bodyMy >= innerY && bodyMy < innerY + innerH;
                boolean hov = inClip && VaeDrawHelper.hit(bodyMx, bodyMy, innerX, ry, rowW, ROW_H - 1);
                boolean kbFocused = realIdx == selectedIndex;
                String lowId = sem.attributeId().toLowerCase(Locale.ROOT);
                boolean addedNow = addedInSession.contains(lowId);
                boolean already = existingIds.contains(lowId);

                int rowBg = addedNow ? (hov ? VaeTheme.BG_SUCCESS_HOVER : VaeTheme.BG_SUCCESS)
                        : (hov || kbFocused) ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + ROW_H - 1, rowBg);
                if (kbFocused) {
                    gg.fill(innerX, ry, innerX + 2, ry + ROW_H - 1, VaeTheme.BRASS_FILL);
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + ROW_H - 1, rowW);

                VaeAttributeIcons.drawAttributeIcon(gg, sem.attributeId(), innerX + 7, ry + 8, 14);
                int textX = innerX + 26;

                int addBtnW = 24;
                int addBtnX = innerX + rowW - addBtnW - 6;
                int textRight = addBtnX - 8;

                String locName = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
                String trimmedName = VaeDrawHelper.trim(locName, Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4,
                        already ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY);

                String ns = namespaceOf(sem.attributeId());
                String modName = ns.isEmpty() ? "通用" : VaeModMeta.getModDisplayName(ns);
                String meta = " · " + modName + (sem.percentDisplay() ? " · %" : "");
                int mxPos = textX + VaeDrawHelper.textWidth(trimmedName);
                if (textRight - mxPos > 24) {
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(meta, textRight - mxPos), mxPos, ry + 4, VaeTheme.TEXT_MUTED);
                }

                String desc = VaeDrawHelper.trim(sem.shortDesc(), Math.max(30, textRight - textX));
                VaeDrawHelper.drawText(gg, desc, textX, ry + 16, VaeTheme.TEXT_MUTED);

                if (already) {
                    VaeIcon.CHECK.drawCentered(gg, addBtnX + addBtnW * 0.5f, ry + 14.5f, 10f, VaeTheme.TEXT_DISABLED);
                } else if (addedNow) {
                    boolean canUndo = onRemove != null && hov;
                    VaeDrawHelper.drawIconButton(gg, addBtnX, ry + 6, addBtnW, 17,
                            canUndo ? VaeIcon.CLOSE : VaeIcon.CHECK, 10,
                            canUndo ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.SUCCESS,
                            canUndo ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GREEN, canUndo, true);
                } else {
                    VaeDrawHelper.drawIconButton(gg, addBtnX, ry + 6, addBtnW, 17, VaeIcon.ADD, 10,
                            (hov || kbFocused) ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            (hov || kbFocused) ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_GREEN, hov, true);
                }

                if (hov) hoveredTooltip = buildEncyclopediaTooltip(sem, addedNow, already);
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                scrollOffset, visibleRows, filtered.size(), bodyMx, bodyMy);

        // Predictable bottom footer bar (keyboard hints left, Done CTA bottom-right)
        int fy = winY + winH - FOOTER_H;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, fy, winW - 4);
        gg.fill(winX + 2, fy + 2, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);

        boolean hasAdded = multiSelect && !addedInSession.isEmpty();
        String doneLabel = hasAdded ? "完成 (+" + addedInSession.size() + ")" : (multiSelect ? "完成" : "关闭");
        doneBtnW = Math.max(66, VaeDrawHelper.textWidth(doneLabel) + 26);
        doneBtnX = winX + winW - doneBtnW - 10;
        doneBtnY = fy + 6;
        boolean doneHov = VaeDrawHelper.hit(bodyMx, bodyMy, doneBtnX, doneBtnY, doneBtnW, 19);
        VaeDrawHelper.drawIconLabelButton(gg, doneBtnX, doneBtnY, doneBtnW, 19,
                hasAdded ? VaeIcon.CHECK : VaeIcon.CLOSE, doneLabel,
                hasAdded ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                hasAdded ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_SECONDARY, doneHov, true);

        int statusMaxW = Math.max(40, doneBtnX - (winX + 12) - 8);
        if (hasAdded) {
            VaeIcon.CHECK.drawCentered(gg, winX + 16f, fy + 15.5f, 9f, VaeTheme.ACCENT_GREEN);
            String status = "本次已添加 " + addedInSession.size() + " 项" + (onRemove != null ? " · 再次点击可取消" : "");
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(status, statusMaxW - 14),
                    winX + 24, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.ACCENT_GREEN);
        } else {
            String hint = "↑↓ 移动选择 · Enter " + (multiSelect ? "快速添加" : "确认选择") + " · Esc 关闭";
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(hint, statusMaxW),
                    winX + 10, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.TEXT_MUTED);
        }

        if (dropdown.isOpen()) {
            dropdown.render(this, gg, mouseX, mouseY, partialTick);
        }
        VaeDrawHelper.drawToast(gg, vWidth, fy - 4, ClientRuleState.getActiveToast());
        if (hoveredTooltip != null && !dropdown.isOpen()) {
            VaeDrawHelper.drawSmoothTooltip(gg, hoveredTooltip, mouseX, mouseY, vWidth, vHeight);
        }
    }

    private List<String> buildEncyclopediaTooltip(AttributeSemantic sem, boolean addedNow, boolean already) {
        List<String> lines = new ArrayList<>();
        String loc = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
        lines.add("§6" + loc + " §8(" + sem.attributeId() + ")");
        lines.add("§f" + sem.shortDesc());
        lines.add("§7推荐方式: §e" + sem.recommendedOperation().getFriendlyLabel()
                + (sem.percentDisplay() ? " [自动按百分比显示]" : ""));
        String bounds = AttributeSemanticRegistry.getInstance().getBoundsText(sem.attributeId());
        if (!bounds.isEmpty()) lines.add("§8" + bounds);
        if (!sem.synonyms().isEmpty()) {
            lines.add("§8也可搜: " + String.join(" / ", sem.synonyms().subList(0, Math.min(5, sem.synonyms().size()))));
        }
        if (already) {
            lines.add("§7该属性已存在于当前物品");
        } else if (addedNow && onRemove != null) {
            lines.add("§a已添加 · 再次点击可撤销添加");
        }
        return lines;
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mouseX, mouseY, button);
        }
        if (button == 0 && !searchBox.getValue().isEmpty()
                && VaeDrawHelper.hit(mouseX, mouseY, searchBoxX + searchBoxW - 18, searchBoxY + 1, 16, 16)) {
            searchBox.setValue("");
            setFocused(searchBox);
            return true;
        }
        if (button == 0 && modClearX >= 0 && VaeDrawHelper.hit(mouseX, mouseY, modClearX, modBtnY, 17, 18)) {
            activeModFilter = "";
            scrollOffset = 0;
            refreshFiltered();
            return true;
        }
        int modActualW = activeModFilter.isEmpty() ? modBtnW : modBtnW - 19;
        if (VaeDrawHelper.hit(mouseX, mouseY, modBtnX, modBtnY, modActualW, 18)) {
            if (button == 1) {
                activeModFilter = "";
                scrollOffset = 0;
                refreshFiltered();
            } else if (button == 0) {
                List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(attrModCounts, "全部模组", true);
                dropdown.open(modBtnX, modBtnY, modActualW, 18, vWidth, vHeight,
                        true, "搜模组名或拼音…", opts, List.of(), "", activeModFilter, picked -> {
                            activeModFilter = picked;
                            scrollOffset = 0;
                            refreshFiltered();
                        });
            }
            return true;
        }
        if (button == 0) {
            if (scrollbar.mouseClicked(mouseX, mouseY, button, s -> scrollOffset = s)) {
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, closeBtnX, closeBtnY, 20, 15)
                    || VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 19)) {
                onClose();
                return true;
            }
            for (ChipHit c : recChips) {
                if (VaeDrawHelper.hit(mouseX, mouseY, c.x, c.y, c.w, c.h)) {
                    pick(c.sem);
                    return true;
                }
            }
            for (TabHit t : tabHits) {
                if (VaeDrawHelper.hit(mouseX, mouseY, t.x, t.y, t.w, t.h)) {
                    activeTab = t.id;
                    scrollOffset = 0;
                    refreshFiltered();
                    return true;
                }
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, mobToggleX, mobToggleY, mobToggleW, 16)) {
                showMobOnlyAttrs = !showMobOnlyAttrs;
                scrollOffset = 0;
                refreshFiltered();
                return true;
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

    @Override
    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(mouseY)) return true;
        if (scrollbar.mouseDragged(mouseY, s -> scrollOffset = s)) return true;
        return super.mouseDraggedScaled(mouseX, mouseY, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mouseX, double mouseY, int button) {
        dropdown.mouseReleased();
        scrollbar.mouseReleased();
        return super.mouseReleasedScaled(mouseX, mouseY, button);
    }

    private void pick(AttributeSemantic sem) {
        String lowId = sem.attributeId().toLowerCase(Locale.ROOT);
        if (multiSelect && existingIds.contains(lowId)) {
            ClientRuleState.showToast("这条属性已经在装备上了");
            return;
        }
        if (multiSelect && addedInSession.contains(lowId)) {
            if (onRemove != null) {
                addedInSession.remove(lowId);
                onRemove.accept(sem);
                String name = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
                ClientRuleState.showToast("已取消添加 " + name);
            } else {
                ClientRuleState.showToast("本次已添加此属性");
            }
            return;
        }
        if (!"*".equals(sem.attributeId())) {
            AttributeRecommender.recordRecent(sem.attributeId());
        }
        if (onSelect != null) onSelect.accept(sem);
        if (multiSelect) {
            addedInSession.add(lowId);
            String name = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
            ClientRuleState.showToast("已添加 " + name);
        } else {
            this.minecraft.setScreen(parent);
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
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mouseX, mouseY, delta);
        scrollOffset = Math.max(0, scrollOffset - (int) Math.signum(delta));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown.isOpen()) return dropdown.keyPressed(keyCode, scanCode, modifiers);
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
        if (dropdown.isOpen()) return dropdown.charTyped(codePoint, modifiers);
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record ChipHit(AttributeSemantic sem, int x, int y, int w, int h) {
    }

    private record TabHit(String id, int x, int y, int w, int h) {
    }
}

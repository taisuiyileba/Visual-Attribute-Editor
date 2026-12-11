package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisBridge.GemInfo;
import com.vae.compat.apotheosis.ApotheosisBridge.RarityInfo;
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
import java.util.function.BiPredicate;

/**
 * Keyboard-first Apotheosis Gem Picker overlay:
 * - Used for BOTH socketing gems into equipment (with live per-equipment bonus previews & unique hints)
 *   AND changing the type of a standalone apotheosis:gem item.
 * - Purity/Rarity selector defaults to each gem's maximum supported purity ("最高纯度") or lets the
 *   user target any registered Apotheosis rarity.
 */
public class ApotheosisGemPickerModal extends ScaledVaeScreen {
    private static final int ROW_H = 34;
    private static final int FOOTER_H = 30;

    private final Screen parent;
    private final ItemStack targetStack;
    private final boolean embedMode;
    private final boolean multiSelect;
    private final Picks picks;
    private final BiPredicate<GemInfo, String> onSelect;

    private EditBox searchBox;
    private List<RarityInfo> allRarities = List.of();
    private List<GemInfo> allGems = List.of();
    private List<GemInfo> filtered = List.of();
    private final Map<String, Integer> modCounts = new LinkedHashMap<>();
    private int compatibleCount = 0;
    private int hiddenByCompatCount = 0;


    private boolean compatibleOnly = true;
    private boolean compatInitialized = false;
    private String activeModFilter = "";
    private boolean useMaxPurity = true;
    private int selectedRarityIdx = 0;

    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;
    private int selectedIndex = 0;
    private int visibleRowsCache = 6;

    private int winX, winY, winW, winH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int modBtnX, modBtnY, modBtnW, modClearX;
    private int compatSegX, compatSegY, compatSegW, compatSeg0W, compatSeg1W;
    private int purBarY, purPrevX, purValX, purValW, purNextX, purMaxX, purMaxW;
    private int listX, listY, listW, listH;
    private int switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH;
    private int closeBtnX, closeBtnY;
    private int doneBtnX, doneBtnY, doneBtnW;

    public ApotheosisGemPickerModal(Screen parent, ItemStack targetStack, boolean embedMode, boolean multiSelect,
                                    @Nullable Set<String> installedUniqueGemIds,
                                    @Nullable String initialRarityId,
                                    BiPredicate<GemInfo, String> onSelect) {
        super(Component.literal(embedMode ? (multiSelect ? "镶嵌神化宝石" : "替换神化宝石") : "更换神化宝石种类"));
        this.parent = parent;
        this.targetStack = targetStack != null ? targetStack : ItemStack.EMPTY;
        this.embedMode = embedMode;
        this.multiSelect = multiSelect;
        this.picks = new Picks(installedUniqueGemIds);
        this.onSelect = onSelect;
        this.allRarities = ApotheosisBridge.getAllRarities();
        if (initialRarityId != null && !initialRarityId.isBlank() && !embedMode) {
            for (int i = 0; i < allRarities.size(); i++) {
                if (allRarities.get(i).id().equalsIgnoreCase(initialRarityId)) {
                    this.selectedRarityIdx = i;
                    this.useMaxPurity = false;
                    break;
                }
            }
        } else if (!allRarities.isEmpty()) {
            this.selectedRarityIdx = allRarities.size() - 1;
        }
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        winW = Math.min(604, vWidth - 18);
        winH = Math.min(396, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        allRarities = ApotheosisBridge.getAllRarities();
        if (!allRarities.isEmpty()) {
            selectedRarityIdx = Math.max(0, Math.min(allRarities.size() - 1, selectedRarityIdx));
        }

        modBtnW = Math.min(118, Math.max(82, winW / 5));
        modBtnX = winX + winW - 10 - modBtnW;
        modBtnY = winY + 29;
        searchBoxX = winX + 10;
        searchBoxY = winY + 29;
        searchBoxW = Math.max(110, modBtnX - searchBoxX - 6);

        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索宝石"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("输入宝石名、效果关键词或拼音（如 暴击 / 护甲 / 吸血 / 霸主）…")
                .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        box.setValue(prevQuery);
        box.setResponder(s -> {
            scrollOffset = 0;
            refreshFiltered();
        });
        searchBox = box;
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);

        reloadGemsForPurity();
    }

    private void reloadGemsForPurity() {
        String prefRarity = (!useMaxPurity && selectedRarityIdx >= 0 && selectedRarityIdx < allRarities.size())
                ? allRarities.get(selectedRarityIdx).id() : null;
        allGems = ApotheosisBridge.getAllGems(embedMode ? targetStack : ItemStack.EMPTY, prefRarity);
        compatibleCount = 0;
        modCounts.clear();
        for (GemInfo info : allGems) {
            if (info.compatibleWithStack()) compatibleCount++;
            if (!info.namespace().isEmpty()) {
                modCounts.merge(info.namespace(), 1, Integer::sum);
            }
        }
        if (!compatInitialized) {
            compatInitialized = true;
            compatibleOnly = embedMode && compatibleCount > 0;
        }
        refreshFiltered();
    }

    private void refreshFiltered() {
        String q = searchBox != null ? searchBox.getValue() : "";
        List<GemInfo> out = new ArrayList<>();
        int allMatches = 0;
        for (GemInfo info : allGems) {
            if (!activeModFilter.isEmpty() && !activeModFilter.equals(info.namespace())) continue;
            String modDisplay = VaeModMeta.getModDisplayName(info.namespace());
            if (!PinyinSearchHelper.matches(q, info.synonyms(), info.displayName(), info.baseName(),
                    info.bonusPreview(), info.id(), modDisplay)) {
                continue;
            }
            allMatches++;
            if (embedMode && compatibleOnly && !info.compatibleWithStack()) continue;
            out.add(info);
        }
        filtered = out;
        hiddenByCompatCount = Math.max(0, allMatches - out.size());
        selectedIndex = out.isEmpty() ? -1 : 0;
    }

    private String resolveTargetRarityFor(GemInfo info) {
        if (useMaxPurity || allRarities.isEmpty()) {
            return info.maxRarityId();
        }
        String picked = allRarities.get(selectedRarityIdx).id();
        return ApotheosisBridge.clampGemRarityId(info.id(), picked);
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        int bodyMx = dropdown.isOpen() ? -1 : mouseX;
        int bodyMy = dropdown.isOpen() ? -1 : mouseY;

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        String headerTitle = embedMode ? (multiSelect ? "镶嵌神化宝石" : "替换神化宝石") : "更换神化宝石种类";
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, headerTitle, VaeIcon.GEM);
        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        int cntX = winX + 26 + (int) Math.ceil(VaeDrawHelper.textWidth(headerTitle) * 1.2f) + 7;
        String countMeta = embedMode && compatibleOnly
                ? ("适用 " + compatibleCount + " / 共 " + allGems.size())
                : ("共 " + allGems.size() + " 种");
        if (closeBtnX - cntX > 24) {
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(countMeta, closeBtnX - cntX - 8), cntX, winY + 8, VaeTheme.TEXT_MUTED);
        }

        boolean closeHov = VaeDrawHelper.hit(bodyMx, bodyMy, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);

        // Band 1: Search bar + Mod filter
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
        if (modHov) hoveredTooltip = List.of("按来源模组筛选宝石" + (hasModFilter ? "（右键清空）" : ""));
        if (hasModFilter) {
            boolean mClrHov = VaeDrawHelper.hit(bodyMx, bodyMy, modClearX, modBtnY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, modClearX, modBtnY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, mClrHov, true);
            if (mClrHov) hoveredTooltip = List.of("清空模组筛选");
        }

        // Band 2: Compatibility switch (left, in embedMode) + Target Purity/Rarity selector (right)
        purBarY = winY + 51;
        int rightEdge = winX + winW - 10;
        purMaxW = 46;
        purMaxX = rightEdge - purMaxW;
        purNextX = purMaxX - 18;
        purValW = 64;
        purValX = purNextX - purValW - 2;
        purPrevX = purValX - 18;
        int purLabelW = VaeDrawHelper.textWidth("纯度");
        int purLabelX = purPrevX - purLabelW - 5;

        if (embedMode) {
            compatSegX = winX + 10;
            compatSegY = purBarY;
            int maxCompatW = Math.max(100, purLabelX - compatSegX - 10);
            boolean tight = maxCompatW < 154;
            compatSegW = Math.min(tight ? 136 : 186, maxCompatW);
            compatSeg0W = (compatSegW - 4) / 2;
            compatSeg1W = compatSegW - 4 - compatSeg0W;
            VaeDrawHelper.drawSegmentedWell(gg, compatSegX, compatSegY, compatSegW, 18);

            boolean compatAllowed = compatibleCount > 0;
            boolean seg0Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2, compatSegY + 2, compatSeg0W, 14);
            String seg0Lbl = tight ? ("适用(" + compatibleCount + ")") : ("适合此装备 (" + compatibleCount + ")");
            VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2, compatSegY + 2, compatSeg0W, 14, null, seg0Lbl,
                    compatibleOnly, VaeDrawHelper.ButtonTone.SELECTED, seg0Hov, compatAllowed);
            if (seg0Hov) hoveredTooltip = List.of("仅显示可镶嵌在当前装备类别上的宝石");

            boolean seg1Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14);
            String seg1Lbl = tight ? "全部宝石" : ("全部宝石 (" + allGems.size() + ")");
            VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14, null, seg1Lbl,
                    !compatibleOnly, VaeDrawHelper.ButtonTone.SELECTED, seg1Hov, true);
            if (seg1Hov) hoveredTooltip = List.of("显示全部已注册神化宝石");
        } else {
            compatSegW = 0;
            VaeDrawHelper.drawText(gg, "选择要转换成的宝石种类", winX + 12, VaeDrawHelper.centeredTextY(purBarY, 18), VaeTheme.TEXT_MUTED);
        }

        if (purLabelX > winX + 10 + compatSegW + 4) {
            VaeDrawHelper.drawText(gg, "纯度", purLabelX, VaeDrawHelper.centeredTextY(purBarY, 18), VaeTheme.TEXT_MUTED);
        }
        boolean canStep = allRarities.size() > 1;
        boolean prevHov = VaeDrawHelper.hit(bodyMx, bodyMy, purPrevX, purBarY, 16, 18);
        VaeDrawHelper.drawIconButton(gg, purPrevX, purBarY, 16, 18, VaeIcon.CHEVRON_LEFT, 9,
                VaeDrawHelper.ButtonTone.STONE, canStep ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                prevHov && canStep, canStep);
        if (prevHov) hoveredTooltip = List.of("切换至低一阶纯度");

        RarityInfo curR = (!allRarities.isEmpty() && selectedRarityIdx >= 0 && selectedRarityIdx < allRarities.size())
                ? allRarities.get(selectedRarityIdx) : null;
        String purText = useMaxPurity ? "最高纯度" : (curR != null ? curR.displayName() : "神话");
        int purCol = useMaxPurity ? VaeTheme.ACCENT_GOLD : (curR != null ? curR.argb() : VaeTheme.TEXT_PRIMARY);
        boolean valHov = VaeDrawHelper.hit(bodyMx, bodyMy, purValX, purBarY, purValW, 18);
        VaeDrawHelper.drawInputCell(gg, purValX, purBarY, purValW, 18, purText, purCol, valHov);
        if (valHov) hoveredTooltip = List.of("目标宝石纯度（滚轮切换 · 超出某宝石范围时自动限制在其合法范围）");

        boolean nextHov = VaeDrawHelper.hit(bodyMx, bodyMy, purNextX, purBarY, 16, 18);
        VaeDrawHelper.drawIconButton(gg, purNextX, purBarY, 16, 18, VaeIcon.CHEVRON_RIGHT, 9,
                VaeDrawHelper.ButtonTone.STONE, canStep ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                nextHov && canStep, canStep);
        if (nextHov) hoveredTooltip = List.of("切换至高一阶纯度");

        boolean maxHov = VaeDrawHelper.hit(bodyMx, bodyMy, purMaxX, purBarY, purMaxW, 18);
        VaeDrawHelper.drawIconLabelButton(gg, purMaxX, purBarY, purMaxW, 18, VaeIcon.CROWN, "最高",
                useMaxPurity ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                useMaxPurity ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY, maxHov, true);
        if (maxHov) hoveredTooltip = List.of("自动使用每颗宝石各自支持的最高纯度");

        // Gem List Well
        listX = winX + 10;
        listY = purBarY + 23;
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
        switchAllBtnW = 0;

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            if (embedMode && compatibleOnly && hiddenByCompatCount > 0) {
                String msg = "此装备类别不支持当前搜索的宝石（全部宝石中另有 " + hiddenByCompatCount + " 种匹配）";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(msg, innerW - 16), innerX + 8, innerY + 12, VaeTheme.TEXT_SECONDARY);
                String btnLbl = "切换到「全部宝石」查看全部 " + hiddenByCompatCount + " 种";
                switchAllBtnW = Math.min(innerW - 16, VaeDrawHelper.textWidth(btnLbl) + 24);
                switchAllBtnH = 19;
                switchAllBtnX = innerX + 8;
                switchAllBtnY = innerY + 29;
                boolean sHov = VaeDrawHelper.hit(bodyMx, bodyMy, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH);
                VaeDrawHelper.drawIconLabelButton(gg, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH,
                        VaeIcon.GEM, btnLbl, VaeDrawHelper.ButtonTone.SELECTED, VaeTheme.BRASS_TEXT, sHov, true);
            } else {
                VaeDrawHelper.drawText(gg, "没有找到匹配的神化宝石", innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
            }
        } else {
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                int realIdx = i + scrollOffset;
                GemInfo info = filtered.get(realIdx);
                int ry = innerY + i * ROW_H;
                if (ry >= innerY + innerH) break;
                boolean inClip = bodyMy >= innerY && bodyMy < innerY + innerH;
                boolean hov = inClip && VaeDrawHelper.hit(bodyMx, bodyMy, innerX, ry, rowW, ROW_H - 1);
                boolean kbFocused = realIdx == selectedIndex;
                String targetRarityId = resolveTargetRarityFor(info);
                boolean uniqueDup = embedMode && info.unique()
                        && picks.uniques.contains(info.id().toLowerCase(Locale.ROOT));

                int rowBg = (hov || kbFocused) ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + ROW_H - 1, rowBg);
                if (kbFocused) {
                    gg.fill(innerX, ry, innerX + 2, ry + ROW_H - 1, ApotheosisBridge.getRarityColor(targetRarityId));
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + ROW_H - 1, rowW);

                if (!info.previewStack().isEmpty()) {
                    gg.renderItem(info.previewStack(), innerX + 6, ry + 8);
                } else {
                    VaeIcon.GEM.drawCentered(gg, innerX + 14f, ry + 16.5f, 11f, ApotheosisBridge.getRarityColor(targetRarityId));
                }
                int textX = innerX + 27;

                int btnW = 48;
                int btnX = innerX + rowW - btnW - 6;
                int textRight = btnX - 8;

                int nameCol = uniqueDup ? VaeTheme.TEXT_MUTED : ApotheosisBridge.getRarityColor(targetRarityId);
                String trimmedName = VaeDrawHelper.trim(info.displayName(), Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4, nameCol);

                int bx = textX + VaeDrawHelper.textWidth(trimmedName) + 5;
                if (info.unique() && bx + 28 <= textRight) {
                    bx += VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, uniqueDup ? "已嵌唯一" : "唯一",
                            uniqueDup ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GOLD) + 4;
                }
                if (embedMode && !info.compatibleWithStack() && bx + 38 <= textRight) {
                    VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, "不适用", VaeTheme.TEXT_MUTED);
                }

                String subLine = !info.bonusPreview().isEmpty()
                        ? info.bonusPreview()
                        : (VaeModMeta.getModDisplayName(info.namespace()) + " · " + info.id());
                int subCol = info.compatibleWithStack() && !info.bonusPreview().isEmpty()
                        ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subLine, Math.max(30, textRight - textX)),
                        textX, ry + 18, subCol);

                boolean canClick = !uniqueDup;
                String actLbl = embedMode ? (multiSelect ? "镶嵌" : "替换") : "选用";
                VaeDrawHelper.drawIconLabelButton(gg, btnX, ry + 8, btnW, 17,
                        multiSelect ? VaeIcon.ADD : VaeIcon.CHECK, uniqueDup ? "已有" : actLbl,
                        !canClick ? VaeDrawHelper.ButtonTone.STONE
                                : (hov || kbFocused) ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        !canClick ? VaeTheme.TEXT_DISABLED
                                : (hov || kbFocused) ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_PRIMARY,
                        hov && canClick, canClick);

                if (hov) {
                    List<String> tipLines = new ArrayList<>();
                    tipLines.add(info.displayName() + " §8(" + info.id() + ")");
                    if (!info.bonusPreview().isEmpty()) {
                        tipLines.add("§a效果: " + info.bonusPreview());
                    }
                    tipLines.add("§7支持纯度: " + ApotheosisBridge.getRarityDisplayName(info.minRarityId())
                            + " ~ " + ApotheosisBridge.getRarityDisplayName(info.maxRarityId()));
                    if (info.unique()) {
                        tipLines.add(uniqueDup ? "§c该装备已镶嵌同类唯一宝石，无法重复镶嵌" : "§6唯一宝石（同一装备仅可镶嵌 1 颗）");
                    }
                    if (embedMode && !info.compatibleWithStack()) {
                        tipLines.add("§e此宝石通常不适用于当前装备类别");
                    }
                    hoveredTooltip = tipLines;
                }
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                scrollOffset, visibleRows, filtered.size(), bodyMx, bodyMy);

        // Footer Bar
        int fy = winY + winH - FOOTER_H;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, fy, winW - 4);
        gg.fill(winX + 2, fy + 2, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);

        boolean hasAdded = multiSelect && picks.count > 0;
        String doneLbl = hasAdded ? "完成 (+" + picks.count + ")" : (multiSelect ? "完成" : "关闭");
        doneBtnW = Math.max(66, VaeDrawHelper.textWidth(doneLbl) + 26);
        doneBtnX = winX + winW - doneBtnW - 10;
        doneBtnY = fy + 6;
        boolean doneHov = VaeDrawHelper.hit(bodyMx, bodyMy, doneBtnX, doneBtnY, doneBtnW, 19);
        VaeDrawHelper.drawIconLabelButton(gg, doneBtnX, doneBtnY, doneBtnW, 19,
                hasAdded ? VaeIcon.CHECK : VaeIcon.CLOSE, doneLbl,
                hasAdded ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                hasAdded ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_SECONDARY, doneHov, true);

        int statusMaxW = Math.max(40, doneBtnX - (winX + 12) - 8);
        if (hasAdded) {
            VaeIcon.CHECK.drawCentered(gg, winX + 16f, fy + 15.5f, 9f, VaeTheme.ACCENT_GREEN);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("本次已镶嵌 " + picks.count + " 颗宝石（空孔不足时自动扩孔）", statusMaxW - 14),
                    winX + 24, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.ACCENT_GREEN);
        } else {
            String hint = "↑↓ 选择 · Enter " + (embedMode ? "确认镶嵌" : "确认更换") + " · Esc 关闭";
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(hint, statusMaxW),
                    winX + 10, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.TEXT_MUTED);
        }

        if (dropdown.isOpen()) {
            dropdown.render(this, gg, mouseX, mouseY, partialTick);
        }
        VaeDrawHelper.drawToast(gg, vWidth, fy - 4, ClientRuleState.getActiveToast());
        if (!dropdown.isOpen() && hoveredTooltip != null && !hoveredTooltip.isEmpty()) {
            VaeDrawHelper.drawSmoothTooltip(gg, hoveredTooltip, mouseX, mouseY, vWidth, vHeight);
        }
    }

    private void openModDropdown() {
        List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modCounts, "全部模组", true);
        int modActualW = modClearX >= 0 ? modBtnW - 19 : modBtnW;
        dropdown.open(modBtnX, modBtnY, modActualW, 18, vWidth, vHeight,
                true, "搜模组名或拼音…", opts, List.of(), "", activeModFilter,
                picked -> {
                    activeModFilter = picked;
                    scrollOffset = 0;
                    refreshFiltered();
                });
    }

    private void pickGem(GemInfo info) {
        String lowId = info.id().toLowerCase(Locale.ROOT);
        if (embedMode && info.unique() && picks.uniques.contains(lowId)) {
            ClientRuleState.showToast("唯一宝石「" + info.baseName() + "」已镶嵌，不可重复");
            return;
        }
        String rarityId = resolveTargetRarityFor(info);
        if (!picks.apply(info, rarityId, onSelect)) return;
        if (!multiSelect) onClose();
    }

    /** The footer and uniqueness filter reflect accepted changes, never attempted picks. */
    static final class Picks {
        final Set<String> uniques;
        int count;

        Picks(@Nullable Set<String> installed) {
            uniques = installed == null ? new LinkedHashSet<>() : new LinkedHashSet<>(installed);
        }

        boolean apply(GemInfo gem, String rarity, BiPredicate<GemInfo, String> select) {
            if (!select.test(gem, rarity)) return false;
            count++;
            if (gem.unique()) uniques.add(gem.id().toLowerCase(Locale.ROOT));
            return true;
        }
    }

    private void stepPurity(int delta) {
        if (allRarities.isEmpty()) return;
        if (useMaxPurity) {
            useMaxPurity = false;
            selectedRarityIdx = delta < 0 ? Math.max(0, allRarities.size() - 2) : allRarities.size() - 1;
        } else {
            selectedRarityIdx = Math.max(0, Math.min(allRarities.size() - 1, selectedRarityIdx + delta));
        }
        reloadGemsForPurity();
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (dropdown.isOpen()) return dropdown.mouseClicked(mx, my, button);
        if (scrollbar.mouseClicked(mx, my, button, s -> scrollOffset = s)) return true;

        if (button == 1 && VaeDrawHelper.hit(mx, my, modBtnX, modBtnY, modBtnW, 18) && !activeModFilter.isEmpty()) {
            activeModFilter = "";
            scrollOffset = 0;
            refreshFiltered();
            return true;
        }
        if (button != 0) return false;

        if (VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15)
                || VaeDrawHelper.hit(mx, my, doneBtnX, doneBtnY, doneBtnW, 19)) {
            onClose();
            return true;
        }
        if (!searchBox.getValue().isEmpty() && VaeDrawHelper.hit(mx, my, searchBoxX + searchBoxW - 18, searchBoxY + 1, 16, 16)) {
            searchBox.setValue("");
            setFocused(searchBox);
            return true;
        }
        if (modClearX >= 0 && VaeDrawHelper.hit(mx, my, modClearX, modBtnY, 17, 18)) {
            activeModFilter = "";
            scrollOffset = 0;
            refreshFiltered();
            return true;
        }
        int modActualW = modClearX >= 0 ? modBtnW - 19 : modBtnW;
        if (VaeDrawHelper.hit(mx, my, modBtnX, modBtnY, modActualW, 18)) {
            openModDropdown();
            return true;
        }
        if (embedMode && compatibleCount > 0 && VaeDrawHelper.hit(mx, my, compatSegX + 2, compatSegY + 2, compatSeg0W, 14)) {
            if (!compatibleOnly) {
                compatibleOnly = true;
                scrollOffset = 0;
                refreshFiltered();
            }
            return true;
        }
        if (embedMode && VaeDrawHelper.hit(mx, my, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14)) {
            if (compatibleOnly) {
                compatibleOnly = false;
                scrollOffset = 0;
                refreshFiltered();
            }
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, purPrevX, purBarY, 16, 18)) {
            stepPurity(-1);
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, purNextX, purBarY, 16, 18)) {
            stepPurity(1);
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, purMaxX, purBarY, purMaxW, 18)) {
            useMaxPurity = !useMaxPurity;
            reloadGemsForPurity();
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, purValX, purBarY, purValW, 18)) {
            stepPurity(1);
            return true;
        }
        if (switchAllBtnW > 0 && VaeDrawHelper.hit(mx, my, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH)) {
            compatibleOnly = false;
            scrollOffset = 0;
            refreshFiltered();
            return true;
        }

        int innerX = listX + 2;
        int innerY = listY + 2;
        int innerW = listW - 4;
        int innerH = listH - 4;
        boolean hasBar = filtered.size() > visibleRowsCache;
        int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
        if (VaeDrawHelper.hit(mx, my, innerX, innerY, rowW, innerH)) {
            int row = (int) ((my - innerY) / ROW_H);
            int idx = scrollOffset + row;
            if (idx >= 0 && idx < filtered.size()) {
                selectedIndex = idx;
                pickGem(filtered.get(idx));
                return true;
            }
        }

        if (VaeDrawHelper.hit(mx, my, searchBoxX, searchBoxY, searchBoxW, 18)) {
            setFocused(searchBox);
            return super.mouseClickedScaled(mx, my, button);
        }
        if (!VaeDrawHelper.hit(mx, my, winX, winY, winW, winH)) {
            onClose();
            return true;
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen()) return dropdown.mouseDragged(my);
        if (scrollbar.mouseDragged(my, s -> scrollOffset = s)) return true;
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        if (dropdown.mouseReleased()) return true;
        if (scrollbar.mouseReleased()) return true;
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        if (VaeDrawHelper.hit(mx, my, purPrevX, purBarY, purMaxX + purMaxW - purPrevX, 18)) {
            stepPurity(delta > 0 ? 1 : -1);
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, listX, listY, listW, listH)) {
            int maxScroll = Math.max(0, filtered.size() - Math.max(1, visibleRowsCache));
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + (delta > 0 ? -1 : 1)));
            return true;
        }
        return super.mouseScrolledScaled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown.isOpen()) return dropdown.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN && !filtered.isEmpty()) {
            selectedIndex = (selectedIndex + 1) % filtered.size();
            ensureSelectedVisible();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP && !filtered.isEmpty()) {
            selectedIndex = (selectedIndex - 1 + filtered.size()) % filtered.size();
            ensureSelectedVisible();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && selectedIndex >= 0 && selectedIndex < filtered.size()) {
            pickGem(filtered.get(selectedIndex));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (dropdown.isOpen()) return dropdown.charTyped(codePoint, modifiers);
        return super.charTyped(codePoint, modifiers);
    }

    private void ensureSelectedVisible() {
        int visible = Math.max(1, visibleRowsCache);
        if (selectedIndex < scrollOffset) scrollOffset = selectedIndex;
        else if (selectedIndex >= scrollOffset + visible) scrollOffset = selectedIndex - visible + 1;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}

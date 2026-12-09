package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.compat.enchantment.EnchantmentBridge;
import com.vae.compat.enchantment.EnchantmentBridge.EnchantmentInfo;
import com.vae.compat.enchantment.EnchantmentRuleData;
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
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Keyboard-first Enchantment Picker overlay in Dark Deepslate Workshop style:
 * - Auto-focused Pinyin + synonym + English + mod search
 * - Smart compatibility segmented filter ("适合此物品" default when available, 1-click switch to "全部附魔")
 * - Defaults to per-enchantment vanilla max level ("满级") with instant ±1 / ±5 / scroll-wheel custom override
 * - Shows non-blocking vanilla conflict hints & allows forced coexistence for sandbox/OP editing
 * - Multi-select toggle-undo for misclicks + Up/Down/Enter/Esc keyboard flow
 */
public class EnchantmentPickerModal extends ScaledVaeScreen {
    private static final int ROW_H = 32;
    private static final int FOOTER_H = 30;

    private static final String[][] CATEGORY_TABS = {
            {EnchantmentBridge.GROUP_ALL, "全部"},
            {EnchantmentBridge.GROUP_WEAPON, "近战"},
            {EnchantmentBridge.GROUP_ARMOR, "护甲"},
            {EnchantmentBridge.GROUP_TOOL, "工具"},
            {EnchantmentBridge.GROUP_RANGED, "远程"},
            {EnchantmentBridge.GROUP_GENERAL, "通用"},
            {EnchantmentBridge.GROUP_CURSE, "诅咒"}
    };

    private final Screen parent;
    private final ItemStack targetStack;
    private final boolean multiSelect;
    private final Set<String> existingIds;
    private final Set<String> addedInSession = new LinkedHashSet<>();
    private final BiConsumer<EnchantmentInfo, Integer> onSelect;
    @Nullable
    private final Consumer<String> onRemove;

    private EditBox searchBox;
    private List<EnchantmentInfo> allEnchantments = List.of();
    private List<EnchantmentInfo> filtered = List.of();
    private final Map<String, Integer> modCounts = new LinkedHashMap<>();
    private int compatibleCount = 0;
    private int hiddenByCompatCount = 0;

    private boolean compatibleOnly = true;
    private boolean compatInitialized = false;
    private String activeGroup = EnchantmentBridge.GROUP_ALL;
    private String activeModFilter = "";

    private boolean useMaxLevel;
    private int customLevel;

    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;
    private int selectedIndex = 0;
    private int visibleRowsCache = 6;

    private int winX, winY, winW, winH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int modBtnX, modBtnY, modBtnW, modClearX;
    private int compatSegX, compatSegY, compatSegW, compatSeg0W, compatSeg1W;
    private int lvBarY, lvMinusX, lvValX, lvValW, lvPlusX, lvMaxX, lvMaxW;
    private int listX, listY, listW, listH;
    private int switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH;
    private int closeBtnX, closeBtnY;
    private int doneBtnX, doneBtnY, doneBtnW;
    private final List<TabHit> tabHits = new ArrayList<>();

    public EnchantmentPickerModal(Screen parent, ItemStack targetStack, @Nullable Set<String> existingIds,
                                  BiConsumer<EnchantmentInfo, Integer> onSelect,
                                  @Nullable Consumer<String> onRemove) {
        this(parent, targetStack, existingIds, true, 1, true, onSelect, onRemove);
    }

    public EnchantmentPickerModal(Screen parent, ItemStack targetStack, @Nullable Set<String> existingIds,
                                  boolean multiSelect, int defaultCustomLevel, boolean defaultUseMax,
                                  BiConsumer<EnchantmentInfo, Integer> onSelect,
                                  @Nullable Consumer<String> onRemove) {
        super(Component.literal(multiSelect ? "添加附魔" : "替换附魔"));
        this.parent = parent;
        this.targetStack = targetStack != null ? targetStack : ItemStack.EMPTY;
        this.multiSelect = multiSelect;
        this.existingIds = existingIds != null ? new LinkedHashSet<>(existingIds) : Set.of();
        this.customLevel = EnchantmentRuleData.clampLevel(defaultCustomLevel);
        this.useMaxLevel = defaultUseMax;
        this.onSelect = onSelect;
        this.onRemove = onRemove;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        winW = Math.min(588, vWidth - 18);
        winH = Math.min(392, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        allEnchantments = EnchantmentBridge.getAllEnchantments(targetStack);
        compatibleCount = 0;
        modCounts.clear();
        for (EnchantmentInfo info : allEnchantments) {
            if (info.compatibleWithStack()) compatibleCount++;
            if (!info.namespace().isEmpty()) {
                modCounts.merge(info.namespace(), 1, Integer::sum);
            }
        }
        if (!compatInitialized) {
            compatInitialized = true;
            compatibleOnly = compatibleCount > 0;
        }

        modBtnW = Math.min(118, Math.max(82, winW / 5));
        modBtnX = winX + winW - 10 - modBtnW;
        modBtnY = winY + 29;
        searchBoxX = winX + 10;
        searchBoxY = winY + 29;
        searchBoxW = Math.max(110, modBtnX - searchBoxX - 6);

        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索附魔"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("输入附魔名、拼音或模组（如 锋利 / jyxb / mending）…")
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

    private void refreshFiltered() {
        String q = searchBox != null ? searchBox.getValue() : "";
        List<EnchantmentInfo> out = new ArrayList<>();
        int allMatches = 0;
        for (EnchantmentInfo info : allEnchantments) {
            if (!activeModFilter.isEmpty() && !activeModFilter.equals(info.namespace())) continue;
            if (!EnchantmentBridge.GROUP_ALL.equals(activeGroup) && !activeGroup.equals(info.group())) continue;
            String modDisplay = VaeModMeta.getModDisplayName(info.namespace());
            if (!PinyinSearchHelper.matches(q, info.synonyms(), info.displayName(), info.id(), info.groupLabel(), modDisplay)) {
                continue;
            }
            allMatches++;
            if (compatibleOnly && !info.compatibleWithStack()) continue;
            out.add(info);
        }
        filtered = out;
        hiddenByCompatCount = Math.max(0, allMatches - out.size());
        selectedIndex = out.isEmpty() ? -1 : 0;
    }

    private Set<String> activeEnchantmentIds() {
        Set<String> all = new LinkedHashSet<>(existingIds);
        all.addAll(addedInSession);
        return all;
    }

    private int resolveTargetLevel(EnchantmentInfo info) {
        return useMaxLevel ? Math.max(1, info.maxLevel()) : EnchantmentRuleData.clampLevel(customLevel);
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        int bodyMx = dropdown.isOpen() ? -1 : mouseX;
        int bodyMy = dropdown.isOpen() ? -1 : mouseY;

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        String headerTitle = multiSelect ? "添加附魔" : "替换附魔";
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, headerTitle, VaeIcon.SPARKLE);
        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        int cntX = winX + 26 + (int) Math.ceil(VaeDrawHelper.textWidth(headerTitle) * 1.2f) + 7;
        String countMeta = compatibleOnly
                ? ("适用 " + compatibleCount + " / 共 " + allEnchantments.size())
                : ("共 " + allEnchantments.size());
        if (closeBtnX - cntX > 24) {
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(countMeta, closeBtnX - cntX - 8), cntX, winY + 8, VaeTheme.TEXT_MUTED);
        }

        boolean closeHov = VaeDrawHelper.hit(bodyMx, bodyMy, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);

        // Band 1: Search bar + Source Mod filter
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
        if (modHov) hoveredTooltip = List.of("按来源模组筛选附魔" + (hasModFilter ? "（右键清空）" : ""));
        if (hasModFilter) {
            boolean mClrHov = VaeDrawHelper.hit(bodyMx, bodyMy, modClearX, modBtnY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, modClearX, modBtnY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, mClrHov, true);
            if (mClrHov) hoveredTooltip = List.of("清空模组筛选");
        }

        // Band 2: Compatibility Scope Switch (left) + Target Level Controls (right)
        lvBarY = winY + 51;
        int lvRight = winX + winW - 10;
        lvMaxW = 44;
        lvMaxX = lvRight - lvMaxW;
        lvPlusX = lvMaxX - 18;
        lvValW = 38;
        lvValX = lvPlusX - lvValW - 2;
        lvMinusX = lvValX - 18;

        int lvLabelW = VaeDrawHelper.textWidth("添加等级");
        int lvLabelX = lvMinusX - lvLabelW - 5;

        // Compatibility segmented well on left of Band 2
        compatSegX = winX + 10;
        compatSegY = lvBarY;
        int maxCompatW = Math.max(96, lvLabelX - compatSegX - 10);
        boolean tightCompat = maxCompatW < 154;
        compatSegW = Math.min(tightCompat ? 136 : 186, maxCompatW);
        compatSeg0W = (compatSegW - 4) / 2;
        compatSeg1W = compatSegW - 4 - compatSeg0W;
        VaeDrawHelper.drawSegmentedWell(gg, compatSegX, compatSegY, compatSegW, 18);

        boolean compatAllowed = compatibleCount > 0;
        boolean seg0Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2, compatSegY + 2, compatSeg0W, 14);
        String seg0Lbl = tightCompat ? ("适用(" + compatibleCount + ")") : ("适合此物品 (" + compatibleCount + ")");
        VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2, compatSegY + 2, compatSeg0W, 14, null, seg0Lbl,
                compatibleOnly, VaeDrawHelper.ButtonTone.PURPLE_SELECTED, seg0Hov, compatAllowed);
        if (seg0Hov) {
            hoveredTooltip = List.of(compatAllowed
                    ? "仅显示原版/模组规则适合当前物品的附魔"
                    : "此物品没有原版常规适用附魔，已自动切换为显示全部附魔");
        }

        boolean seg1Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14);
        String seg1Lbl = tightCompat ? "全部附魔" : ("全部附魔 (" + allEnchantments.size() + ")");
        VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14, null, seg1Lbl,
                !compatibleOnly, VaeDrawHelper.ButtonTone.SELECTED, seg1Hov, true);
        if (seg1Hov) {
            hoveredTooltip = List.of("显示游戏内全部已注册附魔（可强制附魔到任意物品）");
        }

        if (lvLabelX > compatSegX + compatSegW + 4) {
            VaeDrawHelper.drawText(gg, "添加等级", lvLabelX, VaeDrawHelper.centeredTextY(lvBarY, 18), VaeTheme.TEXT_MUTED);
        }
        boolean minusHov = VaeDrawHelper.hit(bodyMx, bodyMy, lvMinusX, lvBarY, 16, 18);
        boolean canMinus = useMaxLevel || customLevel > EnchantmentRuleData.MIN_LEVEL;
        VaeDrawHelper.drawIconButton(gg, lvMinusX, lvBarY, 16, 18, VaeIcon.MINUS, 9,
                VaeDrawHelper.ButtonTone.STONE, canMinus ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                minusHov && canMinus, canMinus);
        if (minusHov) {
            hoveredTooltip = List.of("降低自定义添加等级（Shift ±5 · Ctrl ±10）");
        }

        boolean valHov = VaeDrawHelper.hit(bodyMx, bodyMy, lvValX, lvBarY, lvValW, 18);
        String lvText = useMaxLevel ? "满级" : ("Lv." + customLevel);
        VaeDrawHelper.drawInputCell(gg, lvValX, lvBarY, lvValW, 18, lvText,
                useMaxLevel ? VaeTheme.ACCENT_GOLD : (customLevel > 10 ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY), valHov);
        if (valHov) {
            hoveredTooltip = List.of(useMaxLevel
                    ? "当前模式：按各附魔常规满级添加 · 点击或滚轮可切自定义等级"
                    : "自定义添加等级 Lv." + customLevel + "（范围 1~255 · 滚轮可直接调级）");
        }

        boolean plusHov = VaeDrawHelper.hit(bodyMx, bodyMy, lvPlusX, lvBarY, 16, 18);
        boolean canPlus = useMaxLevel || customLevel < EnchantmentRuleData.MAX_LEVEL;
        VaeDrawHelper.drawIconButton(gg, lvPlusX, lvBarY, 16, 18, VaeIcon.ADD, 9,
                VaeDrawHelper.ButtonTone.STONE, canPlus ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                plusHov && canPlus, canPlus);
        if (plusHov) {
            hoveredTooltip = List.of("提高自定义添加等级（Shift ±5 · Ctrl ±10）");
        }

        boolean maxHov = VaeDrawHelper.hit(bodyMx, bodyMy, lvMaxX, lvBarY, lvMaxW, 18);
        VaeDrawHelper.drawIconLabelButton(gg, lvMaxX, lvBarY, lvMaxW, 18, VaeIcon.CROWN, "满级",
                useMaxLevel ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                useMaxLevel ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY, maxHov, true);
        if (maxHov) {
            hoveredTooltip = List.of("按各附魔常规满级添加（如 锋利 V、耐久 III、经验修补）：" + (useMaxLevel ? "已开启" : "已关闭"));
        }

        // Band 3: Category filter tabs
        tabHits.clear();
        int curY = winY + 73;
        int tx = winX + 10;
        int maxX = winX + winW - 10;
        for (String[] tab : CATEGORY_TABS) {
            int tw = VaeDrawHelper.textWidth(tab[1]) + 14;
            if (tx + tw > maxX) {
                tx = winX + 10;
                curY += 18;
            }
            boolean act = activeGroup.equals(tab[0]);
            boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, tx, curY, tw, 16);
            boolean isCurseTab = EnchantmentBridge.GROUP_CURSE.equals(tab[0]);
            VaeDrawHelper.drawButton(gg, tx, curY, tw, 16, tab[1],
                    act ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    act ? VaeTheme.TEXT_PRIMARY : (isCurseTab ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_SECONDARY),
                    hov, true);
            tabHits.add(new TabHit(tab[0], tx, curY, tw, 16));
            tx += tw + 3;
        }

        // Main Enchantment List Well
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
        switchAllBtnW = 0;

        Set<String> activeIds = activeEnchantmentIds();
        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            if (compatibleOnly && hiddenByCompatCount > 0) {
                String msg = "此物品原版不支持当前搜索/分类的附魔（全部附魔中另有 " + hiddenByCompatCount + " 项匹配）";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(msg, innerW - 16), innerX + 8, innerY + 12, VaeTheme.TEXT_SECONDARY);
                String btnLbl = "切换到「全部附魔」查看全部 " + hiddenByCompatCount + " 项";
                switchAllBtnW = Math.min(innerW - 16, VaeDrawHelper.textWidth(btnLbl) + 24);
                switchAllBtnH = 19;
                switchAllBtnX = innerX + 8;
                switchAllBtnY = innerY + 29;
                boolean sHov = VaeDrawHelper.hit(bodyMx, bodyMy, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH);
                VaeDrawHelper.drawIconLabelButton(gg, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH,
                        VaeIcon.SPARKLE, btnLbl, VaeDrawHelper.ButtonTone.SELECTED, VaeTheme.BRASS_TEXT, sHov, true);
            } else {
                VaeDrawHelper.drawText(gg, "没有找到匹配附魔", innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
            }
        } else {
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                int realIdx = i + scrollOffset;
                EnchantmentInfo info = filtered.get(realIdx);
                int ry = innerY + i * ROW_H;
                if (ry >= innerY + innerH) break;
                boolean inClip = bodyMy >= innerY && bodyMy < innerY + innerH;
                boolean hov = inClip && VaeDrawHelper.hit(bodyMx, bodyMy, innerX, ry, rowW, ROW_H - 1);
                boolean kbFocused = realIdx == selectedIndex;
                String lowId = info.id().toLowerCase(Locale.ROOT);
                boolean addedNow = addedInSession.contains(lowId);
                boolean already = existingIds.contains(lowId);
                List<String> conflicts = EnchantmentBridge.findConflictNames(info.enchantment(), activeIds);
                boolean hasConflict = !conflicts.isEmpty();

                int rowBg = addedNow ? (hov ? VaeTheme.BG_SUCCESS_HOVER : VaeTheme.BG_SUCCESS)
                        : (hov || kbFocused) ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + ROW_H - 1, rowBg);
                if (kbFocused) {
                    gg.fill(innerX, ry, innerX + 2, ry + ROW_H - 1, VaeTheme.ACCENT_PURPLE);
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + ROW_H - 1, rowW);

                int iconCol = already ? VaeTheme.TEXT_DISABLED
                        : info.curse() ? VaeTheme.ACCENT_RED
                        : info.treasureOnly() ? VaeTheme.ACCENT_GOLD : VaeTheme.ACCENT_PURPLE;
                VaeIcon.SPARKLE.drawCentered(gg, innerX + 12.5f, ry + 15.5f, 10f, iconCol);
                int textX = innerX + 23;

                int btnW = 42;
                int btnX = innerX + rowW - btnW - 6;
                int textRight = btnX - 8;

                int nameCol = already ? VaeTheme.TEXT_MUTED
                        : info.curse() ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_PRIMARY;
                String trimmedName = VaeDrawHelper.trim(info.displayName(), Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4, nameCol);

                int bx = textX + VaeDrawHelper.textWidth(trimmedName) + 5;
                String modName = VaeModMeta.getModDisplayName(info.namespace());
                String modMeta = "· " + modName;
                int modMetaW = VaeDrawHelper.textWidth(modMeta);
                if (bx + modMetaW + 4 <= textRight) {
                    VaeDrawHelper.drawText(gg, modMeta, bx, ry + 4, VaeTheme.TEXT_MUTED);
                    bx += modMetaW + 5;
                }
                if (info.curse() && bx + 26 <= textRight) {
                    bx += VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, "诅咒", VaeTheme.ACCENT_RED) + 4;
                } else if (info.treasureOnly() && bx + 26 <= textRight) {
                    bx += VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, "宝藏", VaeTheme.ACCENT_GOLD) + 4;
                }
                if (hasConflict && bx + 26 <= textRight) {
                    bx += VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, "互斥", VaeTheme.ACCENT_GOLD) + 4;
                }
                if (!info.compatibleWithStack() && bx + 34 <= textRight) {
                    VaeDrawHelper.drawInlineTag(gg, bx, ry + 4, "非常规", VaeTheme.TEXT_MUTED);
                }

                String subLine;
                int subColor = VaeTheme.TEXT_MUTED;
                if (hasConflict) {
                    subLine = "与「" + String.join("、", conflicts) + "」原版互斥 · 常规 " + formatLevelRange(info);
                    subColor = VaeTheme.ACCENT_GOLD;
                } else {
                    subLine = info.groupLabel() + " · " + formatLevelRange(info) + " · " + info.rarityLabel();
                }
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subLine, Math.max(30, textRight - textX)),
                        textX, ry + 17, subColor);

                int targetLv = resolveTargetLevel(info);
                if (already) {
                    VaeIcon.CHECK.drawCentered(gg, btnX + btnW * 0.5f, ry + 15.5f, 10f, VaeTheme.TEXT_DISABLED);
                } else if (addedNow) {
                    boolean canUndo = onRemove != null && hov;
                    VaeDrawHelper.drawIconButton(gg, btnX, ry + 7, btnW, 17,
                            canUndo ? VaeIcon.CLOSE : VaeIcon.CHECK, 10,
                            canUndo ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.SUCCESS,
                            canUndo ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GREEN, canUndo, true);
                } else {
                    String lvBadge = EnchantmentRuleData.formatLevel(targetLv);
                    VaeDrawHelper.drawIconLabelButton(gg, btnX, ry + 7, btnW, 17,
                            multiSelect ? VaeIcon.ADD : VaeIcon.CHECK, lvBadge,
                            (hov || kbFocused) ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            (hov || kbFocused) ? VaeTheme.TEXT_PRIMARY : VaeTheme.ACCENT_PURPLE, hov, true);
                }

                if (hov) {
                    List<String> tipLines = new ArrayList<>();
                    tipLines.add((info.curse() ? "§c" : "§d") + info.displayName() + " §8(" + info.id() + ")");
                    tipLines.add("§7" + modName + " · " + info.groupLabel() + " · " + formatLevelRange(info) + " · " + info.rarityLabel());
                    if (info.treasureOnly() && !info.curse()) {
                        tipLines.add("§6宝藏附魔（常规附魔台无法直接附出）");
                    }
                    if (!info.compatibleWithStack()) {
                        tipLines.add("§e此物品原版不支持该附魔（可强制附魔）");
                    }
                    if (hasConflict) {
                        tipLines.add("§6与「" + String.join("、", conflicts) + "」原版互斥（可强制共存）");
                    }
                    if (already) {
                        tipLines.add("§7该物品已有此附魔，关闭后可在列表中直接调整等级");
                    } else if (addedNow) {
                        tipLines.add(onRemove != null ? "§a本次已添加 · 再次点击可取消" : "§a本次已添加");
                    } else {
                        String fullPreview = info.formatNameWithLevel(targetLv);
                        tipLines.add("§e点击或按 Enter " + (multiSelect ? "添加 " : "替换为 ") + fullPreview);
                    }
                    hoveredTooltip = tipLines;
                }
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                scrollOffset, visibleRows, filtered.size(), bodyMx, bodyMy);

        // Predictable Bottom Footer Bar
        int fy = winY + winH - FOOTER_H;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, fy, winW - 4);
        gg.fill(winX + 2, fy + 2, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);

        boolean hasAdded = multiSelect && !addedInSession.isEmpty();
        String doneLbl = hasAdded ? "完成 (+" + addedInSession.size() + ")" : (multiSelect ? "完成" : "关闭");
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
            String status = "本次已添加 " + addedInSession.size() + " 项附魔" + (onRemove != null ? " · 再次点击可取消" : "");
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(status, statusMaxW - 14),
                    winX + 24, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.ACCENT_GREEN);
        } else {
            String hint = "↑↓ 移动选择 · Enter " + (multiSelect ? "快速添加" : "确认替换") + " · Esc 关闭";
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

    private static String formatLevelRange(EnchantmentInfo info) {
        if (info.maxLevel() <= 1) return "单级";
        return "Lv." + info.minLevel() + "~" + info.maxLevel();
    }

    private void adjustCustomLevel(int delta) {
        if (useMaxLevel) {
            useMaxLevel = false;
            if (delta > 1 && customLevel == 1) {
                customLevel = EnchantmentRuleData.clampLevel(delta);
            } else {
                customLevel = EnchantmentRuleData.clampLevel(customLevel + delta);
            }
            return;
        }
        if (delta > 1 && customLevel == 1) {
            customLevel = EnchantmentRuleData.clampLevel(delta);
        } else {
            customLevel = EnchantmentRuleData.clampLevel(customLevel + delta);
        }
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
                List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modCounts, "全部模组", true);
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
            if (scrollbar.mouseClicked(mouseX, mouseY, button, s -> scrollOffset = s)) return true;
            if (VaeDrawHelper.hit(mouseX, mouseY, closeBtnX, closeBtnY, 20, 15)
                    || VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 19)) {
                onClose();
                return true;
            }
            if (compatibleCount > 0 && VaeDrawHelper.hit(mouseX, mouseY, compatSegX + 2, compatSegY + 2, compatSeg0W, 14)) {
                if (!compatibleOnly) {
                    compatibleOnly = true;
                    scrollOffset = 0;
                    refreshFiltered();
                }
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14)) {
                if (compatibleOnly) {
                    compatibleOnly = false;
                    scrollOffset = 0;
                    refreshFiltered();
                }
                return true;
            }
            if (switchAllBtnW > 0 && VaeDrawHelper.hit(mouseX, mouseY, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH)) {
                compatibleOnly = false;
                scrollOffset = 0;
                refreshFiltered();
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 18)) {
                useMaxLevel = !useMaxLevel;
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, lvValX, lvBarY, lvValW, 18)) {
                useMaxLevel = !useMaxLevel;
                return true;
            }
            int step = hasControlDown() ? 10 : hasShiftDown() ? 5 : 1;
            if (VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, 16, 18)) {
                adjustCustomLevel(-step);
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, lvPlusX, lvBarY, 16, 18)) {
                adjustCustomLevel(step);
                return true;
            }
            for (TabHit t : tabHits) {
                if (VaeDrawHelper.hit(mouseX, mouseY, t.x, t.y, t.w, t.h)) {
                    activeGroup = t.id;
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

    private void pick(EnchantmentInfo info) {
        String lowId = info.id().toLowerCase(Locale.ROOT);
        if (existingIds.contains(lowId)) {
            ClientRuleState.showToast("该物品已有「" + info.displayName() + "」");
            return;
        }
        if (multiSelect && addedInSession.contains(lowId)) {
            if (onRemove != null) {
                addedInSession.remove(lowId);
                onRemove.accept(info.id());
                ClientRuleState.showToast("已取消添加 " + info.displayName());
            } else {
                ClientRuleState.showToast("本次已添加「" + info.displayName() + "」");
            }
            return;
        }
        int lv = resolveTargetLevel(info);
        if (onSelect != null) onSelect.accept(info, lv);
        if (multiSelect) {
            addedInSession.add(lowId);
            ClientRuleState.showToast("已添加 " + info.formatNameWithLevel(lv));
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

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mouseX, mouseY, delta);
        // Hovering over the level controls allows quick scroll-wheel adjustment
        if (VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, lvPlusX + 16 - lvMinusX, 18)) {
            int step = hasControlDown() ? 10 : hasShiftDown() ? 5 : 1;
            adjustCustomLevel((int) Math.signum(delta) * step);
            return true;
        }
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
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record TabHit(String id, int x, int y, int w, int h) {
    }
}

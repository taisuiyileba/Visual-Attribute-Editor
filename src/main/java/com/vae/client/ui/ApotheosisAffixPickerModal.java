package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisBridge.AffixInfo;
import com.vae.compat.apotheosis.ApotheosisRuleData;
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
 * Keyboard-first Apotheosis Affix Picker overlay in Dark Deepslate Workshop style:
 * - Pinyin + Chinese + effect-description + mod search
 * - Smart compatibility filter ("适合此装备" default) with automatic min-rarity hint
 * - Target roll quality control defaulting to 100% (满 Roll) with ±5% / Shift ±10% / wheel adjustment
 * - Multi-select toggle-undo + Up/Down/Enter/Esc keyboard workflow
 */
public class ApotheosisAffixPickerModal extends ScaledVaeScreen {
    private static final int ROW_H = 34;
    private static final int FOOTER_H = 30;

    private static final String[][] TYPE_TABS = {
            {ApotheosisBridge.TYPE_ALL, "全部"},
            {ApotheosisBridge.TYPE_STAT, "属性"},
            {ApotheosisBridge.TYPE_ABILITY, "能力"},
            {ApotheosisBridge.TYPE_POTION, "药水"},
            {ApotheosisBridge.TYPE_DURABILITY, "耐久"}
    };

    private final Screen parent;
    private final ItemStack targetStack;
    private final String currentRarityId;
    private final boolean multiSelect;
    private final Set<String> existingIds;
    private final Set<String> addedInSession = new LinkedHashSet<>();
    private final BiConsumer<AffixInfo, Float> onSelect;
    @Nullable
    private final Consumer<String> onRemove;

    private EditBox searchBox;
    private List<AffixInfo> allAffixes = List.of();
    private List<AffixInfo> filtered = List.of();
    private final Map<String, Integer> modCounts = new LinkedHashMap<>();
    private int compatibleCount = 0;
    private int hiddenByCompatCount = 0;

    private boolean compatibleOnly = true;
    private boolean compatInitialized = false;
    private String activeType = ApotheosisBridge.TYPE_ALL;
    private String activeModFilter = "";
    private int rollPercent;

    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;
    private int selectedIndex = 0;
    private int visibleRowsCache = 6;

    private int winX, winY, winW, winH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int modBtnX, modBtnY, modBtnW, modClearX;
    private int compatSegX, compatSegY, compatSegW, compatSeg0W, compatSeg1W;
    private int rollBarY, rollMinusX, rollValX, rollValW, rollPlusX, rollMaxX, rollMaxW;
    private int listX, listY, listW, listH;
    private int switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH;
    private int closeBtnX, closeBtnY;
    private int doneBtnX, doneBtnY, doneBtnW;
    private final List<TabHit> tabHits = new ArrayList<>();

    public ApotheosisAffixPickerModal(Screen parent, ItemStack targetStack, @Nullable String currentRarityId,
                                      @Nullable Set<String> existingIds, boolean multiSelect, int defaultRollPercent,
                                      BiConsumer<AffixInfo, Float> onSelect,
                                      @Nullable Consumer<String> onRemove) {
        super(Component.literal(multiSelect ? "添加神化词条" : "替换神化词条"));
        this.parent = parent;
        this.targetStack = targetStack != null ? targetStack : ItemStack.EMPTY;
        this.currentRarityId = currentRarityId != null ? currentRarityId : "";
        this.multiSelect = multiSelect;
        this.existingIds = existingIds != null ? new LinkedHashSet<>(existingIds) : Set.of();
        this.rollPercent = Math.max(0, Math.min(100, defaultRollPercent));
        this.onSelect = onSelect;
        this.onRemove = onRemove;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        winW = Math.min(604, vWidth - 18);
        winH = Math.min(400, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        allAffixes = ApotheosisBridge.getAllAffixes(targetStack, currentRarityId);
        compatibleCount = 0;
        modCounts.clear();
        for (AffixInfo info : allAffixes) {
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
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索神化词条"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("输入词条名、效果关键词或拼音（如 暴击 / 吸血 / 斩杀）…")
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
        List<AffixInfo> out = new ArrayList<>();
        int allMatches = 0;
        for (AffixInfo info : allAffixes) {
            if (!activeModFilter.isEmpty() && !activeModFilter.equals(info.namespace())) continue;
            if (!ApotheosisBridge.TYPE_ALL.equals(activeType) && !activeType.equalsIgnoreCase(info.type())) continue;
            String modDisplay = VaeModMeta.getModDisplayName(info.namespace());
            if (!PinyinSearchHelper.matches(q, info.synonyms(), info.displayName(), info.previewDesc(),
                    info.id(), info.typeLabel(), modDisplay)) {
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

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        int bodyMx = dropdown.isOpen() ? -1 : mouseX;
        int bodyMy = dropdown.isOpen() ? -1 : mouseY;

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        String headerTitle = multiSelect ? "添加神化词条" : "替换神化词条";
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, headerTitle, VaeIcon.GEM);
        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        int cntX = winX + 26 + (int) Math.ceil(VaeDrawHelper.textWidth(headerTitle) * 1.2f) + 7;
        String catName = ApotheosisBridge.getLootCategoryDisplayName(targetStack);
        String countMeta = (catName.isEmpty() ? "" : catName + " · ")
                + (compatibleOnly ? ("适用 " + compatibleCount + " / 共 " + allAffixes.size()) : ("共 " + allAffixes.size()));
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
        if (modHov) hoveredTooltip = List.of("按来源模组筛选词条" + (hasModFilter ? "（右键清空）" : ""));
        if (hasModFilter) {
            boolean mClrHov = VaeDrawHelper.hit(bodyMx, bodyMy, modClearX, modBtnY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, modClearX, modBtnY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, mClrHov, true);
            if (mClrHov) hoveredTooltip = List.of("清空模组筛选");
        }

        // Band 2: Compatibility filter (left) + Target Roll% control (right)
        rollBarY = winY + 51;
        int rightEdge = winX + winW - 10;
        rollMaxW = 48;
        rollMaxX = rightEdge - rollMaxW;
        rollPlusX = rollMaxX - 18;
        rollValW = 40;
        rollValX = rollPlusX - rollValW - 2;
        rollMinusX = rollValX - 18;

        int rollLabelW = VaeDrawHelper.textWidth("品质");
        int rollLabelX = rollMinusX - rollLabelW - 5;

        compatSegX = winX + 10;
        compatSegY = rollBarY;
        int maxCompatW = Math.max(100, rollLabelX - compatSegX - 10);
        boolean tightCompat = maxCompatW < 154;
        compatSegW = Math.min(tightCompat ? 136 : 186, maxCompatW);
        compatSeg0W = (compatSegW - 4) / 2;
        compatSeg1W = compatSegW - 4 - compatSeg0W;
        VaeDrawHelper.drawSegmentedWell(gg, compatSegX, compatSegY, compatSegW, 18);

        boolean compatAllowed = compatibleCount > 0;
        boolean seg0Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2, compatSegY + 2, compatSeg0W, 14);
        String seg0Lbl = tightCompat ? ("适用(" + compatibleCount + ")") : ("适合此装备 (" + compatibleCount + ")");
        VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2, compatSegY + 2, compatSeg0W, 14, null, seg0Lbl,
                compatibleOnly, VaeDrawHelper.ButtonTone.SELECTED, seg0Hov, compatAllowed);
        if (seg0Hov) {
            hoveredTooltip = List.of(compatAllowed
                    ? "仅显示神化规则支持此装备类别的词条"
                    : "当前未检测到可用词条，已显示全部词条");
        }

        boolean seg1Hov = VaeDrawHelper.hit(bodyMx, bodyMy, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14);
        String seg1Lbl = tightCompat ? "全部词条" : ("全部词条 (" + allAffixes.size() + ")");
        VaeDrawHelper.drawSegmentItem(gg, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14, null, seg1Lbl,
                !compatibleOnly, VaeDrawHelper.ButtonTone.SELECTED, seg1Hov, true);
        if (seg1Hov) {
            hoveredTooltip = List.of("显示游戏内所有已注册神化词条（不符合装备类别的词条在游戏内可能不生效）");
        }

        if (rollLabelX > compatSegX + compatSegW + 4) {
            VaeDrawHelper.drawText(gg, "品质", rollLabelX, VaeDrawHelper.centeredTextY(rollBarY, 18), VaeTheme.TEXT_MUTED);
        }
        boolean canMinus = rollPercent > 0;
        boolean minusHov = VaeDrawHelper.hit(bodyMx, bodyMy, rollMinusX, rollBarY, 16, 18);
        VaeDrawHelper.drawIconButton(gg, rollMinusX, rollBarY, 16, 18, VaeIcon.MINUS, 9,
                VaeDrawHelper.ButtonTone.STONE, canMinus ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                minusHov && canMinus, canMinus);
        if (minusHov) hoveredTooltip = List.of("降低目标品质 -5%（按住 Shift -10%）");

        boolean valHov = VaeDrawHelper.hit(bodyMx, bodyMy, rollValX, rollBarY, rollValW, 18);
        VaeDrawHelper.drawInputCell(gg, rollValX, rollBarY, rollValW, 18, rollPercent + "%",
                rollPercent >= 100 ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY, valHov);
        if (valHov) hoveredTooltip = List.of("添加词条的初始品质 Roll：" + rollPercent + "%（滚轮微调 · 100% 即满 Roll）");

        boolean canPlus = rollPercent < 100;
        boolean plusHov = VaeDrawHelper.hit(bodyMx, bodyMy, rollPlusX, rollBarY, 16, 18);
        VaeDrawHelper.drawIconButton(gg, rollPlusX, rollBarY, 16, 18, VaeIcon.ADD, 9,
                VaeDrawHelper.ButtonTone.STONE, canPlus ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_DISABLED,
                plusHov && canPlus, canPlus);
        if (plusHov) hoveredTooltip = List.of("提高目标品质 +5%（按住 Shift +10%）");

        boolean isMax = rollPercent == 100;
        boolean maxHov = VaeDrawHelper.hit(bodyMx, bodyMy, rollMaxX, rollBarY, rollMaxW, 18);
        VaeDrawHelper.drawIconLabelButton(gg, rollMaxX, rollBarY, rollMaxW, 18, VaeIcon.CROWN, "满Roll",
                isMax ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE,
                isMax ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY, maxHov, true);
        if (maxHov) hoveredTooltip = List.of("一键设为 100% 满品质 Roll");

        // Band 3: Type tabs
        tabHits.clear();
        int curY = winY + 73;
        int tx = winX + 10;
        int maxX = winX + winW - 10;
        for (String[] tab : TYPE_TABS) {
            int tw = VaeDrawHelper.textWidth(tab[1]) + 16;
            if (tx + tw > maxX) {
                tx = winX + 10;
                curY += 18;
            }
            boolean act = activeType.equals(tab[0]);
            boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, tx, curY, tw, 16);
            VaeDrawHelper.drawButton(gg, tx, curY, tw, 16, tab[1],
                    act ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    act ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, hov, true);
            tabHits.add(new TabHit(tab[0], tx, curY, tw, 16));
            tx += tw + 3;
        }

        // Main Affix List Well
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

        float targetLevel = ApotheosisRuleData.percentToLevel(rollPercent);
        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            if (compatibleOnly && hiddenByCompatCount > 0) {
                String msg = "此装备类别不支持当前搜索的词条（全部词条中另有 " + hiddenByCompatCount + " 项匹配）";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(msg, innerW - 16), innerX + 8, innerY + 12, VaeTheme.TEXT_SECONDARY);
                String btnLbl = "切换到「全部词条」查看全部 " + hiddenByCompatCount + " 项";
                switchAllBtnW = Math.min(innerW - 16, VaeDrawHelper.textWidth(btnLbl) + 24);
                switchAllBtnH = 19;
                switchAllBtnX = innerX + 8;
                switchAllBtnY = innerY + 29;
                boolean sHov = VaeDrawHelper.hit(bodyMx, bodyMy, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH);
                VaeDrawHelper.drawIconLabelButton(gg, switchAllBtnX, switchAllBtnY, switchAllBtnW, switchAllBtnH,
                        VaeIcon.GEM, btnLbl, VaeDrawHelper.ButtonTone.SELECTED, VaeTheme.BRASS_TEXT, sHov, true);
            } else {
                VaeDrawHelper.drawText(gg, "没有找到匹配的神化词条", innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
            }
        } else {
            boolean hasBar = filtered.size() > visibleRows;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                int realIdx = i + scrollOffset;
                AffixInfo info = filtered.get(realIdx);
                int ry = innerY + i * ROW_H;
                if (ry >= innerY + innerH) break;
                boolean inClip = bodyMy >= innerY && bodyMy < innerY + innerH;
                boolean hov = inClip && VaeDrawHelper.hit(bodyMx, bodyMy, innerX, ry, rowW, ROW_H - 1);
                boolean kbFocused = realIdx == selectedIndex;
                String lowId = info.id().toLowerCase(Locale.ROOT);
                boolean addedNow = addedInSession.contains(lowId);
                boolean already = existingIds.contains(lowId);
                boolean needsHigherRarity = info.compatibleWithStack() && !info.compatibleWithRarity()
                        && info.minSupportedRarityId() != null;

                int rowBg = addedNow ? (hov ? VaeTheme.BG_SUCCESS_HOVER : VaeTheme.BG_SUCCESS)
                        : (hov || kbFocused) ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + ROW_H - 1, rowBg);
                if (kbFocused) {
                    gg.fill(innerX, ry, innerX + 2, ry + ROW_H - 1, VaeTheme.ACCENT_COPPER);
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + ROW_H - 1, rowW);

                int iconCol = already ? VaeTheme.TEXT_DISABLED : affixTypeColor(info.type());
                VaeIcon.GEM.drawCentered(gg, innerX + 12.5f, ry + 16.5f, 10f, iconCol);
                int textX = innerX + 23;

                int btnW = 46;
                int btnX = innerX + rowW - btnW - 6;
                int textRight = btnX - 8;

                // Primary line: live effect preview (much more readable than raw prefix word!)
                String effectLine = ApotheosisBridge.getAffixEffectDescription(
                        targetStack,
                        needsHigherRarity ? info.minSupportedRarityId() : currentRarityId,
                        info.id(), targetLevel);
                String primary = effectLine.isBlank() ? info.displayName() : effectLine;
                int primaryCol = already ? VaeTheme.TEXT_MUTED
                        : info.compatibleWithStack() ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY;
                String trimmedPrimary = VaeDrawHelper.trim(primary, Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedPrimary, textX, ry + 4, primaryCol);

                // Secondary line: Affix name + type tag + rarity requirement + mod
                int sx = textX;
                sx += VaeDrawHelper.drawInlineTag(gg, sx, ry + 18, info.typeLabel(), affixTypeColor(info.type())) + 5;
                if (needsHigherRarity) {
                    String reqName = "需" + ApotheosisBridge.getRarityDisplayName(info.minSupportedRarityId());
                    int reqCol = ApotheosisBridge.getRarityColor(info.minSupportedRarityId());
                    if (sx + VaeDrawHelper.textWidth(reqName) + 10 <= textRight) {
                        sx += VaeDrawHelper.drawInlineTag(gg, sx, ry + 18, reqName, reqCol) + 5;
                    }
                } else if (!info.compatibleWithStack()) {
                    if (sx + 44 <= textRight) {
                        sx += VaeDrawHelper.drawInlineTag(gg, sx, ry + 18, "类别不符", VaeTheme.TEXT_MUTED) + 5;
                    }
                }
                String subMeta = info.displayName() + " · " + VaeModMeta.getModDisplayName(info.namespace());
                if (sx + 16 < textRight) {
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(subMeta, textRight - sx), sx, ry + 18, VaeTheme.TEXT_MUTED);
                }

                if (already) {
                    VaeIcon.CHECK.drawCentered(gg, btnX + btnW * 0.5f, ry + 16.5f, 10f, VaeTheme.TEXT_DISABLED);
                } else if (addedNow) {
                    boolean canUndo = onRemove != null && hov;
                    VaeDrawHelper.drawIconButton(gg, btnX, ry + 8, btnW, 17,
                            canUndo ? VaeIcon.CLOSE : VaeIcon.CHECK, 10,
                            canUndo ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.SUCCESS,
                            canUndo ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_GREEN, canUndo, true);
                } else {
                    VaeDrawHelper.drawIconLabelButton(gg, btnX, ry + 8, btnW, 17,
                            multiSelect ? VaeIcon.ADD : VaeIcon.CHECK, rollPercent + "%",
                            (hov || kbFocused) ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            (hov || kbFocused) ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_COPPER, hov, true);
                }

                if (hov) {
                    List<String> tipLines = new ArrayList<>();
                    tipLines.add("§6" + primary);
                    tipLines.add("§7词条: " + info.displayName() + " · " + info.typeLabel() + " · " + VaeModMeta.getModDisplayName(info.namespace()));
                    tipLines.add("§8" + info.id());
                    if (needsHigherRarity) {
                        tipLines.add("§e需要稀有度「" + ApotheosisBridge.getRarityDisplayName(info.minSupportedRarityId())
                                + "」或更高（添加时将自动提升装备稀有度）");
                    } else if (!info.compatibleWithStack()) {
                        tipLines.add("§c此装备类别通常不支持该词条，游戏内可能不生效");
                    }
                    if (already) {
                        tipLines.add("§7该装备已有此词条，关闭后可在列表直接调整品质");
                    } else if (addedNow) {
                        tipLines.add(onRemove != null ? "§a本次已添加 · 再次点击可取消" : "§a本次已添加");
                    } else {
                        tipLines.add("§e点击或按 Enter 以 " + rollPercent + "% 品质" + (multiSelect ? "添加" : "替换"));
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
            String status = "本次已添加 " + addedInSession.size() + " 条词条" + (onRemove != null ? " · 再次点击可取消" : "");
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(status, statusMaxW - 14),
                    winX + 24, VaeDrawHelper.centeredTextY(fy + 6, 19), VaeTheme.ACCENT_GREEN);
        } else {
            String hint = "↑↓ 选择 · Enter " + (multiSelect ? "快速添加" : "确认替换") + " · Esc 关闭";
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

    private static int affixTypeColor(String type) {
        if (type == null) return VaeTheme.TEXT_SECONDARY;
        return switch (type.toUpperCase(Locale.ROOT)) {
            case ApotheosisBridge.TYPE_STAT -> VaeTheme.BRASS_TEXT;
            case ApotheosisBridge.TYPE_ABILITY -> VaeTheme.ACCENT_COPPER;
            case ApotheosisBridge.TYPE_POTION -> VaeTheme.ACCENT_PURPLE;
            case ApotheosisBridge.TYPE_DURABILITY -> VaeTheme.ACCENT_GREEN;
            default -> VaeTheme.TEXT_SECONDARY;
        };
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

    private void pickAffix(AffixInfo info) {
        String lowId = info.id().toLowerCase(Locale.ROOT);
        if (existingIds.contains(lowId)) {
            ClientRuleState.showToast("已有词条「" + info.displayName() + "」");
            return;
        }
        if (addedInSession.contains(lowId)) {
            if (multiSelect && onRemove != null) {
                addedInSession.remove(lowId);
                onRemove.accept(info.id());
                ClientRuleState.showToast("已取消添加「" + info.displayName() + "」");
            }
            return;
        }
        float lv = ApotheosisRuleData.percentToLevel(rollPercent);
        onSelect.accept(info, lv);
        if (multiSelect) {
            addedInSession.add(lowId);
            ClientRuleState.showToast("已添加词条「" + info.displayName() + "」(" + rollPercent + "%)");
        } else {
            onClose();
        }
    }

    private void adjustRoll(int delta) {
        rollPercent = Math.max(0, Math.min(100, rollPercent + delta));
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
        if (compatibleCount > 0 && VaeDrawHelper.hit(mx, my, compatSegX + 2, compatSegY + 2, compatSeg0W, 14)) {
            if (!compatibleOnly) {
                compatibleOnly = true;
                scrollOffset = 0;
                refreshFiltered();
            }
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, compatSegX + 2 + compatSeg0W, compatSegY + 2, compatSeg1W, 14)) {
            if (compatibleOnly) {
                compatibleOnly = false;
                scrollOffset = 0;
                refreshFiltered();
            }
            return true;
        }

        int step = hasShiftDown() ? 10 : 5;
        if (VaeDrawHelper.hit(mx, my, rollMinusX, rollBarY, 16, 18)) {
            adjustRoll(-step);
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, rollPlusX, rollBarY, 16, 18)) {
            adjustRoll(step);
            return true;
        }
        if (VaeDrawHelper.hit(mx, my, rollMaxX, rollBarY, rollMaxW, 18)) {
            rollPercent = 100;
            return true;
        }

        for (TabHit th : tabHits) {
            if (VaeDrawHelper.hit(mx, my, th.x, th.y, th.w, th.h)) {
                activeType = th.id;
                scrollOffset = 0;
                refreshFiltered();
                return true;
            }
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
                pickAffix(filtered.get(idx));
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
        if (VaeDrawHelper.hit(mx, my, rollMinusX, rollBarY, rollMaxX + rollMaxW - rollMinusX, 18)) {
            int step = hasShiftDown() ? 10 : 5;
            adjustRoll(delta > 0 ? step : -step);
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
            pickAffix(filtered.get(selectedIndex));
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

    private record TabHit(String id, int x, int y, int w, int h) {
    }
}

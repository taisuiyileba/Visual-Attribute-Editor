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
 * Beginner-friendly Attribute Picker Screen supporting:
 * - Continuous multi-select when adding attributes to an item (no more reopening 5 times!)
 * - Pinyin + slang synonym search + source mod dropdown filter
 * - Already-present & newly-added state badges
 */
public class AttributePickerModal extends ScaledVaeScreen {
    private final Screen parent;
    private final ItemStack targetStack;
    private final Consumer<AttributeSemantic> onSelect;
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

    private int winX, winY, winW, winH;
    private final List<ChipHit> recChips = new ArrayList<>();
    private final List<TabHit> tabHits = new ArrayList<>();
    private int listX, listY, listW, listH;
    private int searchBoxX, searchBoxY, searchBoxW;
    private int mobToggleX, mobToggleY, mobToggleW;
    private int modBtnX, modBtnY, modBtnW;
    private int modClearX;
    private int doneBtnX, doneBtnY, doneBtnW;

    public AttributePickerModal(Screen parent, ItemStack targetStack, boolean allowWildcard, Consumer<AttributeSemantic> onSelect) {
        this(parent, targetStack, allowWildcard, null, onSelect);
    }

    public AttributePickerModal(Screen parent, ItemStack targetStack, boolean allowWildcard,
                                @Nullable Set<String> existingIds, Consumer<AttributeSemantic> onSelect) {
        super(Component.literal("选择要添加的属性"));
        this.parent = parent;
        this.targetStack = targetStack != null ? targetStack : ItemStack.EMPTY;
        this.allowWildcard = allowWildcard;
        this.multiSelect = existingIds != null && !allowWildcard;
        this.existingIds = existingIds != null ? new LinkedHashSet<>(existingIds) : Set.of();
        this.onSelect = onSelect;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        this.winW = Math.min(560, this.vWidth - 18);
        this.winH = Math.min(368, this.vHeight - 16);
        this.winX = (this.vWidth - this.winW) / 2;
        this.winY = (this.vHeight - this.winH) / 2;

        this.recommended = AttributeRecommender.recommendFor(targetStack);
        rebuildModCounts();

        this.modBtnW = Math.min(118, Math.max(82, winW / 5));
        this.modBtnX = winX + winW - 10 - modBtnW;
        this.modBtnY = winY + 28;
        this.searchBoxX = winX + 10;
        this.searchBoxY = winY + 28;
        this.searchBoxW = modBtnX - searchBoxX - 6;

        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        VaeEditBox box = new VaeEditBox(searchBoxX + 16, searchBoxY + 1, Math.max(40, searchBoxW - 34), 16, Component.literal("搜索属性"));
        box.setFrameVisible(false);
        box.setHint(Component.literal("搜索属性…")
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
            out.add(new AttributeSemantic("*", "全部已有数值属性 (*)", "按倍率一次性缩放命中物品上的所有固有数值属性。",
                    List.of("全部", "all", "*"), AttributeCategory.OTHER, false, 1.0, true, 0.0, 0.1, 10.0, 0.1,
                    com.vae.model.AttributeOperationMode.ADDITION, VaeTheme.ACCENT_GOLD));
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
    }

    private boolean isAlreadyOnItem(String attrId) {
        if (attrId == null) return false;
        String low = attrId.toLowerCase(Locale.ROOT);
        return existingIds.contains(low) || addedInSession.contains(low);
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        int bodyMx = dropdown.isOpen() ? -1 : mouseX;
        int bodyMy = dropdown.isOpen() ? -1 : mouseY;

        VaeDrawHelper.drawBox(gg, winX, winY, winW, winH, VaeTheme.BG_WINDOW, VaeTheme.BORDER_DEFAULT);
        gg.fill(winX + 1, winY + 1, winX + winW - 1, winY + 22, VaeTheme.BG_HEADER);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW,
                multiSelect ? "添加属性" : "选择属性", VaeIcon.ADD);

        boolean hasAdded = multiSelect && !addedInSession.isEmpty();
        String doneLabel = hasAdded ? "完成 (+" + addedInSession.size() + ")" : "";
        doneBtnW = hasAdded ? Math.max(64, VaeDrawHelper.textWidth(doneLabel) + 26) : 20;
        doneBtnX = winX + winW - doneBtnW - 6;
        doneBtnY = winY + 4;
        boolean doneHov = VaeDrawHelper.hit(bodyMx, bodyMy, doneBtnX, doneBtnY, doneBtnW, 15);
        if (hasAdded) {
            VaeDrawHelper.drawIconLabelButton(gg, doneBtnX, doneBtnY, doneBtnW, 15, VaeIcon.CHECK, doneLabel,
                    VaeTheme.ACCENT_BLUE, VaeTheme.BORDER_ACCENT, VaeTheme.TEXT_DARK, doneHov);
        } else {
            VaeDrawHelper.drawIconButton(gg, doneBtnX, doneBtnY, doneBtnW, 15, VaeIcon.CLOSE, 10,
                    VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE, VaeTheme.TEXT_SECONDARY, doneHov);
        }

        // Search input frame with leading search icon & inline clear button
        VaeDrawHelper.drawBox(gg, searchBoxX, searchBoxY, searchBoxW, 18, VaeTheme.BG_INPUT,
                searchBox.isFocused() ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_DEFAULT);
        VaeIcon.SEARCH.draw(gg, searchBoxX + 5, searchBoxY + 4, 10, VaeTheme.TEXT_MUTED);
        renderWidgetsScaled(gg, bodyMx, bodyMy, partialTick);
        List<String> hoveredTooltip = null;
        if (doneHov && !hasAdded) hoveredTooltip = List.of("关闭 (Esc)");
        if (!searchBox.getValue().isEmpty()) {
            int clrX = searchBoxX + searchBoxW - 18;
            boolean clrHov = VaeDrawHelper.hit(bodyMx, bodyMy, clrX, searchBoxY + 1, 16, 16);
            VaeIcon.CLOSE.draw(gg, clrX + 3, searchBoxY + 4, 10, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            if (clrHov) hoveredTooltip = List.of("清空搜索");
        }

        boolean hasModFilter = !activeModFilter.isEmpty();
        int modActualW = hasModFilter ? modBtnW - 19 : modBtnW;
        modClearX = hasModFilter ? modBtnX + modActualW + 2 : -1;
        String modLabel = hasModFilter ? VaeModMeta.getModDisplayName(activeModFilter) : "全部模组";
        boolean modHov = VaeDrawHelper.hit(bodyMx, bodyMy, modBtnX, modBtnY, modActualW, 18);
        VaeDrawHelper.drawDropdownButton(gg, modBtnX, modBtnY, modActualW, 18, null, modLabel,
                hasModFilter ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                hasModFilter ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_DEFAULT,
                hasModFilter ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, modHov);
        if (modHov) hoveredTooltip = List.of("按来源模组筛选属性");
        if (hasModFilter) {
            boolean mClrHov = VaeDrawHelper.hit(bodyMx, bodyMy, modClearX, modBtnY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, modClearX, modBtnY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE, VaeTheme.TEXT_SECONDARY, mClrHov);
            if (mClrHov) hoveredTooltip = List.of("清空模组筛选");
        }

        recChips.clear();
        tabHits.clear();

        int curY = winY + 51;
        if (!recommended.isEmpty()) {
            VaeIcon.SPARKLE.draw(gg, winX + 10, curY + 2, 11, VaeTheme.ACCENT_GOLD);
            if (VaeDrawHelper.hit(bodyMx, bodyMy, winX + 9, curY, 13, 15)) {
                hoveredTooltip = List.of("推荐属性");
            }
            int chipX = winX + 25;
            int chipMaxX = winX + winW - 10;
            int chipRows = 1;
            for (AttributeSemantic rec : recommended) {
                String name = AttributeSemanticRegistry.getInstance().getLocalizedName(rec.attributeId());
                boolean addedNow = addedInSession.contains(rec.attributeId().toLowerCase(Locale.ROOT));
                boolean already = existingIds.contains(rec.attributeId().toLowerCase(Locale.ROOT));
                int cw = Math.min(118, VaeDrawHelper.textWidth(name) + 28);
                if (chipX + cw > chipMaxX) {
                    chipRows++;
                    if (chipRows > 2) break;
                    chipX = winX + 25;
                    curY += 17;
                }
                boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, chipX, curY, cw, 15);
                int bg = addedNow ? VaeTheme.BG_SUCCESS : already ? VaeTheme.BG_HEADER : VaeTheme.BG_CARD;
                int bd = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.BORDER_SUBTLE : VaeTheme.BORDER_DEFAULT;
                int fg = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY;
                VaeDrawHelper.drawControl(gg, chipX, curY, cw, 15, bg, bd, hov && !already && !addedNow);
                gg.fill(chipX + 1, curY + 2, chipX + 3, curY + 13, rec.accentColor());
                boolean drewIcon = VaeAttributeIcons.drawAttributeIcon(gg, rec.attributeId(), chipX + 5, curY + 3, 9);
                int labelX = drewIcon ? chipX + 16 : chipX + 6;
                int rightSlot = 13;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(name, Math.max(16, cw - (labelX - chipX) - rightSlot)),
                        labelX, curY + 3, fg);
                if (addedNow || already) {
                    VaeIcon.CHECK.draw(gg, chipX + cw - 11, curY + 3, 8, addedNow ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED);
                } else {
                    VaeIcon.ADD.draw(gg, chipX + cw - 11, curY + 3, 8, hov ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED);
                }
                recChips.add(new ChipHit(rec, chipX, curY, cw, 15));
                if (hov) hoveredTooltip = buildEncyclopediaTooltip(rec);
                chipX += cw + 4;
            }
            curY += 20;
        }

        String[][] tabs = {
                {"ALL", "全部"}, {"COMBAT", "战斗"}, {"DEFENSE", "防御"},
                {"MAGIC", "魔法"}, {"MOBILITY", "机动"}, {"UTILITY_NBT", "实用"}, {"RECENT", "常用"}
        };
        int tx = winX + 10;
        mobToggleW = 46;
        int tabLimitX = winX + winW - 10 - mobToggleW - 4;
        for (String[] t : tabs) {
            int tw = VaeDrawHelper.textWidth(t[1]) + 12;
            if (tx + tw > tabLimitX) {
                tx = winX + 10;
                curY += 17;
            }
            boolean active = activeTab.equals(t[0]);
            boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, tx, curY, tw, 15);
            VaeDrawHelper.drawButtonBox(gg, tx, curY, tw, 15, t[1],
                    active ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CARD,
                    active ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_SUBTLE,
                    active ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, hov);
            tabHits.add(new TabHit(t[0], tx, curY, tw, 15));
            tx += tw + 3;
        }

        mobToggleX = winX + winW - 10 - mobToggleW;
        mobToggleY = curY;
        boolean mobHov = VaeDrawHelper.hit(bodyMx, bodyMy, mobToggleX, mobToggleY, mobToggleW, 15);
        VaeDrawHelper.drawIconLabelButton(gg, mobToggleX, mobToggleY, mobToggleW, 15,
                showMobOnlyAttrs ? VaeIcon.EYE : VaeIcon.EYE_OFF, "生物",
                showMobOnlyAttrs ? VaeTheme.BG_WARNING : VaeTheme.BG_HEADER,
                showMobOnlyAttrs ? VaeTheme.ACCENT_GOLD : VaeTheme.BORDER_SUBTLE,
                showMobOnlyAttrs ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_MUTED, mobHov);
        if (mobHov) hoveredTooltip = List.of(showMobOnlyAttrs ? "当前显示生物专用属性（点击隐藏）" : "已隐藏仅对生物 AI 生效的属性（点击显示）");

        listX = winX + 10;
        listY = curY + 19;
        listW = winW - 20;
        listH = Math.max(40, winY + winH - listY - 8);
        VaeDrawHelper.drawBox(gg, listX, listY, listW, listH, VaeTheme.BG_PANEL, VaeTheme.BORDER_SUBTLE);

        int rowH = 30;
        int visibleRows = Math.max(1, (listH - 4) / rowH);
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filtered.size() - visibleRows)));

        enableScaledScissor(gg, listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            VaeDrawHelper.drawText(gg, "无匹配属性", listX + 10, listY + 12, VaeTheme.TEXT_MUTED);
        } else {
            int cardW = listW - VaeScrollbar.BAR_WIDTH - 9;
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                AttributeSemantic sem = filtered.get(i + scrollOffset);
                int ry = listY + 2 + i * rowH;
                if (ry >= listY + listH - 2) break;
                boolean inClip = bodyMy >= listY + 2 && bodyMy < listY + listH - 2;
                boolean hov = inClip && VaeDrawHelper.hit(bodyMx, bodyMy, listX + 2, ry, cardW, rowH - 2);
                boolean addedNow = addedInSession.contains(sem.attributeId().toLowerCase(Locale.ROOT));
                boolean already = existingIds.contains(sem.attributeId().toLowerCase(Locale.ROOT));

                VaeDrawHelper.drawBox(gg, listX + 2, ry, cardW, rowH - 2,
                        addedNow ? VaeTheme.BG_SUCCESS : (hov ? VaeTheme.BG_CARD_HOVER : VaeTheme.BG_CARD),
                        addedNow ? VaeTheme.ACCENT_GREEN : (hov ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE));
                gg.fill(listX + 3, ry + 2, listX + 5, ry + rowH - 4, sem.accentColor());

                boolean hasIcon = VaeAttributeIcons.drawAttributeIcon(gg, sem.attributeId(), listX + 8, ry + 8, 12);
                int textX = hasIcon ? listX + 24 : listX + 10;

                int addBtnW = 24;
                int addBtnX = listX + 2 + cardW - addBtnW - 5;
                int textRight = addBtnX - 6;

                String locName = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
                String trimmedName = VaeDrawHelper.trim(locName, Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4, VaeTheme.TEXT_PRIMARY);

                String ns = namespaceOf(sem.attributeId());
                String modName = ns.isEmpty() ? "通用" : VaeModMeta.getModDisplayName(ns);
                int bx = textX + 4 + VaeDrawHelper.textWidth(trimmedName);
                int bw = VaeDrawHelper.textWidth(modName) + 8;
                if (bx + bw <= textRight) {
                    bx += VaeDrawHelper.drawBadge(gg, bx, ry + 2, modName, sem.accentColor()) + 4;
                }
                if (sem.percentDisplay() && bx + VaeDrawHelper.textWidth("%") + 8 <= textRight) {
                    VaeDrawHelper.drawBadge(gg, bx, ry + 2, "%", VaeTheme.ACCENT_CYAN);
                }

                String desc = VaeDrawHelper.trim(sem.shortDesc(), Math.max(30, textRight - textX));
                VaeDrawHelper.drawText(gg, desc, textX, ry + 16, VaeTheme.TEXT_MUTED);

                VaeIcon btnIcon = (addedNow || already) ? VaeIcon.CHECK : VaeIcon.ADD;
                int btnBg = addedNow ? VaeTheme.BG_SUCCESS : already ? VaeTheme.BG_HEADER : VaeTheme.BG_CONTROL;
                int btnBd = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.BORDER_SUBTLE : VaeTheme.ACCENT_GREEN;
                int btnFg = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.TEXT_MUTED : VaeTheme.ACCENT_GREEN;
                VaeDrawHelper.drawIconButton(gg, addBtnX, ry + 6, addBtnW, 16, btnIcon, 10,
                        btnBg, btnBd, btnFg, hov && !already && !addedNow);

                if (hov) hoveredTooltip = buildEncyclopediaTooltip(sem);
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, listX + listW - VaeScrollbar.BAR_WIDTH - 2, listY + 3, listH - 6,
                scrollOffset, visibleRows, filtered.size(), bodyMx, bodyMy);

        if (dropdown.isOpen()) {
            dropdown.render(this, gg, mouseX, mouseY, partialTick);
        }
        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 2, ClientRuleState.getActiveToast());
        if (hoveredTooltip != null && !dropdown.isOpen()) {
            VaeDrawHelper.drawSmoothTooltip(gg, hoveredTooltip, mouseX, mouseY, vWidth, vHeight);
        }
    }

    private List<String> buildEncyclopediaTooltip(AttributeSemantic sem) {
        List<String> lines = new ArrayList<>();
        String loc = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
        lines.add("§b" + loc + " §8(" + sem.attributeId() + ")");
        lines.add("§f" + sem.shortDesc());
        lines.add("§7推荐算法: §e" + sem.recommendedOperation().getFriendlyLabel()
                + (sem.percentDisplay() ? " §b[自动以%显示]" : ""));
        String bounds = AttributeSemanticRegistry.getInstance().getBoundsText(sem.attributeId());
        if (!bounds.isEmpty()) lines.add("§8" + bounds);
        if (!sem.synonyms().isEmpty()) {
            lines.add("§8别名: " + String.join(" / ", sem.synonyms().subList(0, Math.min(5, sem.synonyms().size()))));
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
                        true, "搜索模组…", opts, List.of(), "", activeModFilter, picked -> {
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
            if (VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 15)) {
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
            if (VaeDrawHelper.hit(mouseX, mouseY, mobToggleX, mobToggleY, mobToggleW, 15)) {
                showMobOnlyAttrs = !showMobOnlyAttrs;
                scrollOffset = 0;
                refreshFiltered();
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, listX + 2, listY + 2, listW - VaeScrollbar.BAR_WIDTH - 9, listH - 4)) {
                int rowH = 30;
                int visibleRows = Math.max(1, (listH - 4) / rowH);
                for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                    int ry = listY + 2 + i * rowH;
                    if (VaeDrawHelper.hit(mouseX, mouseY, listX + 2, ry, listW - VaeScrollbar.BAR_WIDTH - 9, rowH - 2)) {
                        pick(filtered.get(i + scrollOffset));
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
        if (multiSelect && isAlreadyOnItem(sem.attributeId())) {
            ClientRuleState.showToast("该属性已在装备列表中");
            return;
        }
        if (!"*".equals(sem.attributeId())) {
            AttributeRecommender.recordRecent(sem.attributeId());
        }
        if (onSelect != null) onSelect.accept(sem);
        if (multiSelect) {
            addedInSession.add(sem.attributeId().toLowerCase(Locale.ROOT));
            String name = AttributeSemanticRegistry.getInstance().getLocalizedName(sem.attributeId());
            ClientRuleState.showToast("+ " + name);
        } else {
            this.minecraft.setScreen(parent);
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

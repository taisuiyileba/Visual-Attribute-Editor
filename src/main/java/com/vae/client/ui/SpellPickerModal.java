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

/**
 * Beginner-friendly Iron's Spells Spell Picker Modal:
 * - Dynamically lists all enabled spells (Iron's Spells + all addon mods) with authentic spell icons
 * - Pinyin / Chinese / school / ID search + dynamic school filter tabs
 * - Configurable initial bind level (plus 1-click "bind at each spell's normal max level")
 * - Continuous multi-select when adding spells to an item, or single-select when replacing/batching
 */
public class SpellPickerModal extends ScaledVaeScreen {
    private final Screen parent;
    private final boolean multiSelect;
    private final Set<String> existingSpellIds;
    private final Set<String> addedInSession = new LinkedHashSet<>();
    private final BiConsumer<SpellInfo, Integer> onSelect;

    private EditBox searchBox;
    private List<SpellInfo> allSpells = List.of();
    private List<SchoolTab> schoolTabs = List.of();
    private String activeSchool = "ALL";
    private List<SpellInfo> filtered = List.of();

    private int initialLevel = 1;
    private boolean useSpellMaxLevel = false;

    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int scrollOffset = 0;

    private int winX, winY, winW, winH;
    private int listX, listY, listW, listH;
    private int doneBtnX, doneBtnY, doneBtnW;
    private int lvMinusX, lvPlusX, lvMaxX, lvMaxW, lvBarY;
    private final List<TabHit> tabHits = new ArrayList<>();

    public SpellPickerModal(Screen parent, @Nullable Set<String> existingSpellIds,
                            boolean multiSelect, BiConsumer<SpellInfo, Integer> onSelect) {
        super(Component.literal("选择铁魔法法术"));
        this.parent = parent;
        this.multiSelect = multiSelect;
        this.existingSpellIds = existingSpellIds != null ? new LinkedHashSet<>(existingSpellIds) : Set.of();
        this.onSelect = onSelect;
    }

    @Override
    protected void init() {
        computeUiScale();
        winW = Math.min(580, vWidth - 18);
        winH = Math.min(380, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        allSpells = IronsSpellbooksBridge.getAllSpells();
        buildSchoolTabs();

        int lvAreaW = 148;
        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        searchBox = new VaeEditBox(winX + 10, winY + 35, Math.max(120, winW - 26 - lvAreaW), 17, Component.literal("搜索法术"));
        searchBox.setHint(Component.literal("输入法术名、拼音首字母或学派（如 火球 / hq / 瞬移）")
                .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
        searchBox.setValue(prevQuery);
        searchBox.setResponder(s -> {
            scrollOffset = 0;
            refreshFiltered();
        });
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);
        refreshFiltered();
    }

    private void buildSchoolTabs() {
        Map<String, SchoolTab> map = new LinkedHashMap<>();
        map.put("ALL", new SchoolTab("ALL", "全部", VaeTheme.ACCENT_BLUE));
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
    }

    private boolean isBound(String spellId) {
        if (spellId == null) return false;
        String low = spellId.toLowerCase(Locale.ROOT);
        return existingSpellIds.contains(low) || addedInSession.contains(low);
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        VaeDrawHelper.drawBox(gg, winX, winY, winW, winH, VaeTheme.BG_WINDOW, VaeTheme.BORDER_DEFAULT);
        gg.fill(winX + 1, winY + 1, winX + winW - 1, winY + 22, VaeTheme.BG_HEADER);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW,
                multiSelect ? "绑定铁魔法法术（支持连续多选）" : "选择铁魔法法术", VaeIcon.ADD);

        String doneLbl = multiSelect
                ? (addedInSession.isEmpty() ? "完成" : "完成 (+" + addedInSession.size() + ")")
                : "关闭";
        doneBtnW = Math.max(44, VaeDrawHelper.textWidth(doneLbl) + 14);
        doneBtnX = winX + winW - doneBtnW - 6;
        doneBtnY = winY + 4;
        boolean hasAdded = multiSelect && !addedInSession.isEmpty();
        VaeDrawHelper.drawButtonBox(gg, doneBtnX, doneBtnY, doneBtnW, 15, doneLbl,
                hasAdded ? VaeTheme.ACCENT_BLUE : VaeTheme.BG_CONTROL,
                hasAdded ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_SUBTLE,
                hasAdded ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_SECONDARY,
                VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 15));

        VaeDrawHelper.drawText(gg, "已自动扫描铁魔法及所有附属模组的 " + allSpells.size() + " 个可用法术",
                winX + 10, winY + 25, VaeTheme.TEXT_MUTED);

        renderWidgetsScaled(gg, mouseX, mouseY, partialTick);

        // Initial level selector on right of search bar
        lvBarY = winY + 35;
        int lvRight = winX + winW - 10;
        lvMaxW = 46;
        lvMaxX = lvRight - lvMaxW;
        lvPlusX = lvMaxX - 18;
        int lvValX = lvPlusX - 24;
        lvMinusX = lvValX - 18;
        VaeDrawHelper.drawText(gg, "等级", lvMinusX - 24, lvBarY + 4, VaeTheme.TEXT_MUTED);
        VaeDrawHelper.drawButtonBox(gg, lvMinusX, lvBarY, 16, 17, "−",
                VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE,
                useSpellMaxLevel ? VaeTheme.TEXT_DISABLED : VaeTheme.TEXT_PRIMARY,
                !useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, 16, 17));
        VaeDrawHelper.drawBox(gg, lvValX, lvBarY, 22, 17, VaeTheme.BG_INPUT, VaeTheme.BORDER_SUBTLE);
        String lvTxt = useSpellMaxLevel ? "满" : String.valueOf(initialLevel);
        VaeDrawHelper.drawText(gg, lvTxt, lvValX + (22 - VaeDrawHelper.textWidth(lvTxt)) / 2f, lvBarY + 4,
                useSpellMaxLevel ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_PRIMARY);
        VaeDrawHelper.drawButtonBox(gg, lvPlusX, lvBarY, 16, 17, "+",
                VaeTheme.BG_CONTROL, VaeTheme.BORDER_SUBTLE,
                useSpellMaxLevel ? VaeTheme.TEXT_DISABLED : VaeTheme.TEXT_PRIMARY,
                !useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvPlusX, lvBarY, 16, 17));
        VaeDrawHelper.drawButtonBox(gg, lvMaxX, lvBarY, lvMaxW, 17, "常规满级",
                useSpellMaxLevel ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CONTROL,
                useSpellMaxLevel ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_SUBTLE,
                useSpellMaxLevel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY,
                VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 17));

        // Dynamic School Tabs
        tabHits.clear();
        int curY = winY + 57;
        int tx = winX + 10;
        int maxX = winX + winW - 10;
        for (SchoolTab st : schoolTabs) {
            int tw = VaeDrawHelper.textWidth(st.label()) + 14;
            if (tx + tw > maxX) {
                tx = winX + 10;
                curY += 18;
            }
            boolean act = activeSchool.equals(st.id());
            boolean hov = VaeDrawHelper.hit(mouseX, mouseY, tx, curY, tw, 16);
            VaeDrawHelper.drawButtonBox(gg, tx, curY, tw, 16, st.label(),
                    act ? VaeTheme.BG_CARD_SELECTED : VaeTheme.BG_CARD,
                    act ? VaeTheme.BORDER_ACCENT : VaeTheme.BORDER_SUBTLE,
                    act ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, hov);
            if (!"ALL".equals(st.id())) {
                gg.fill(tx + 1, curY + 2, tx + 3, curY + 14, st.color());
            }
            tabHits.add(new TabHit(st.id(), tx, curY, tw, 16));
            tx += tw + 3;
        }

        listX = winX + 10;
        listY = curY + 21;
        listW = winW - 20;
        listH = Math.max(40, winY + winH - listY - 8);
        VaeDrawHelper.drawBox(gg, listX, listY, listW, listH, VaeTheme.BG_PANEL, VaeTheme.BORDER_SUBTLE);

        int rowH = 32;
        int visibleRows = Math.max(1, (listH - 4) / rowH);
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filtered.size() - visibleRows)));

        List<String> hoveredTooltip = null;
        if (VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 17)) {
            hoveredTooltip = List.of("开启后，点击任意法术将自动按该法术的常规满级绑定（如火球 Lv.10、瞬移 Lv.5）");
        }

        enableScaledScissor(gg, listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        if (filtered.isEmpty()) {
            scrollbar.reset();
            VaeDrawHelper.drawText(gg,
                    allSpells.isEmpty() ? "未检测到可用铁魔法法术（请确认已安装铁魔法模组）" : "未找到匹配法术，可换个关键词或切换「全部」学派",
                    listX + 10, listY + 12, VaeTheme.TEXT_MUTED);
        } else {
            int cardW = listW - VaeScrollbar.BAR_WIDTH - 9;
            for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                SpellInfo sp = filtered.get(i + scrollOffset);
                int ry = listY + 2 + i * rowH;
                if (ry >= listY + listH - 2) break;
                boolean inClip = mouseY >= listY + 2 && mouseY < listY + listH - 2;
                boolean hov = inClip && VaeDrawHelper.hit(mouseX, mouseY, listX + 2, ry, cardW, rowH - 2);
                boolean addedNow = addedInSession.contains(sp.id().toLowerCase(Locale.ROOT));
                boolean already = existingSpellIds.contains(sp.id().toLowerCase(Locale.ROOT));

                VaeDrawHelper.drawBox(gg, listX + 2, ry, cardW, rowH - 2,
                        addedNow ? VaeTheme.BG_SUCCESS : (hov ? VaeTheme.BG_CARD_HOVER : VaeTheme.BG_CARD),
                        addedNow ? VaeTheme.ACCENT_GREEN : (hov ? VaeTheme.BORDER_HOVER : VaeTheme.BORDER_SUBTLE));
                gg.fill(listX + 3, ry + 2, listX + 5, ry + rowH - 4, sp.schoolColor());

                int textX = listX + 10;
                if (sp.iconTexture() != null) {
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    gg.blit(sp.iconTexture(), listX + 8, ry + 7, 16, 16, 0, 0, 16, 16, 16, 16);
                    textX = listX + 28;
                }

                int btnW = 50;
                int btnX = listX + 2 + cardW - btnW - 4;
                int textRight = btnX - 6;

                String trimmedName = VaeDrawHelper.trim(sp.displayName(), Math.max(40, textRight - textX));
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 4, VaeTheme.TEXT_PRIMARY);

                int bx = textX + 4 + VaeDrawHelper.textWidth(trimmedName);
                int schoolW = VaeDrawHelper.textWidth(sp.schoolName()) + 8;
                if (bx + schoolW <= textRight) {
                    bx += VaeDrawHelper.drawBadge(gg, bx, ry + 2, sp.schoolName(), sp.schoolColor()) + 4;
                }
                int castW = VaeDrawHelper.textWidth(sp.castTypeLabel()) + 8;
                if (bx + castW <= textRight) {
                    VaeDrawHelper.drawBadge(gg, bx, ry + 2, sp.castTypeLabel(), VaeTheme.TEXT_MUTED);
                }

                int targetLv = resolveBindLevel(sp);
                String meta = "常规 Lv." + sp.minLevel() + "~" + sp.maxLevel()
                        + " · 耗蓝 " + sp.baseManaCost()
                        + (sp.cooldownTicks() > 0 ? " · 冷却 " + String.format(Locale.ROOT, "%.1f秒", sp.cooldownTicks() / 20.0) : "")
                        + "  (绑定 Lv." + targetLv + ")";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(meta, Math.max(30, textRight - textX)),
                        textX, ry + 17, VaeTheme.TEXT_MUTED);

                String btnTxt = addedNow ? "✓ 已绑定" : already ? "已拥有" : (multiSelect ? "+ 绑定" : "选择");
                int btnBg = addedNow ? VaeTheme.BG_SUCCESS : already ? VaeTheme.BG_HEADER : VaeTheme.BG_CONTROL;
                int btnBd = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.BORDER_SUBTLE : VaeTheme.BORDER_MAGIC;
                int btnFg = addedNow ? VaeTheme.ACCENT_GREEN : already ? VaeTheme.TEXT_MUTED : VaeTheme.ACCENT_PURPLE;
                VaeDrawHelper.drawButtonBox(gg, btnX, ry + 7, btnW, 15, btnTxt,
                        btnBg, btnBd, btnFg, hov && !already && !addedNow);

                if (hov) {
                    hoveredTooltip = List.of(
                            "§d" + sp.displayName() + " §8(" + sp.id() + ")",
                            "§7学派: §f" + sp.schoolName() + "  §7施法: §f" + sp.castTypeLabel(),
                            "§7常规等级: §eLv." + sp.minLevel() + " ~ Lv." + sp.maxLevel() + "  §7基础耗蓝: §b" + sp.baseManaCost(),
                            already ? "§8此物品已绑定该法术（铁魔法同一容器内不重复绑定相同法术）"
                                    : "§a点击即以 Lv." + targetLv + " 绑定"
                    );
                }
            }
        }
        disableScaledScissor(gg);

        scrollbar.draw(gg, listX + listW - VaeScrollbar.BAR_WIDTH - 2, listY + 3, listH - 6,
                scrollOffset, visibleRows, filtered.size(), mouseX, mouseY);

        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 2, ClientRuleState.getActiveToast());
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
            if (VaeDrawHelper.hit(mouseX, mouseY, doneBtnX, doneBtnY, doneBtnW, 15)) {
                onClose();
                return true;
            }
            if (VaeDrawHelper.hit(mouseX, mouseY, lvMaxX, lvBarY, lvMaxW, 17)) {
                useSpellMaxLevel = !useSpellMaxLevel;
                return true;
            }
            if (!useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvMinusX, lvBarY, 16, 17)) {
                initialLevel = Math.max(1, initialLevel - (hasShiftDown() ? 5 : 1));
                return true;
            }
            if (!useSpellMaxLevel && VaeDrawHelper.hit(mouseX, mouseY, lvPlusX, lvBarY, 16, 17)) {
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
            int cardW = listW - VaeScrollbar.BAR_WIDTH - 9;
            if (VaeDrawHelper.hit(mouseX, mouseY, listX + 2, listY + 2, cardW, listH - 4)) {
                int rowH = 32;
                int visibleRows = Math.max(1, (listH - 4) / rowH);
                for (int i = 0; i <= visibleRows && (i + scrollOffset) < filtered.size(); i++) {
                    int ry = listY + 2 + i * rowH;
                    if (VaeDrawHelper.hit(mouseX, mouseY, listX + 2, ry, cardW, rowH - 2)) {
                        pick(filtered.get(i + scrollOffset));
                        return true;
                    }
                }
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    private void pick(SpellInfo sp) {
        if (isBound(sp.id())) {
            ClientRuleState.showToast("该物品已绑定「" + sp.displayName() + "」");
            return;
        }
        int lv = resolveBindLevel(sp);
        if (onSelect != null) onSelect.accept(sp, lv);
        if (multiSelect) {
            addedInSession.add(sp.id().toLowerCase(Locale.ROOT));
            ClientRuleState.showToast("已绑定「" + sp.displayName() + " Lv." + lv + "」，可继续添加或点右上角完成");
        } else {
            minecraft.setScreen(parent);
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
        return super.keyPressed(keyCode, scanCode, modifiers);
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

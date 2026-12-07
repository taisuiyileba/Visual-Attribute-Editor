package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData;
import com.vae.engine.BatchPreviewEngine;
import com.vae.engine.RuleEngine;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleAction;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.RulePreset;
import com.vae.model.SlotTarget;
import com.vae.model.VaeRuleSet;
import com.vae.network.ApplyBatchRuleC2SPacket;
import com.vae.network.ResetRulesC2SPacket;
import com.vae.network.VaeNetwork;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Beginner-friendly Rule Ledger, Recovery Center, and Preset Manager:
 * - Batch rule cards show hit counts + inline quick multiplier nudge (−0.1 / +0.1)
 * - Single-item tab has live search & human-readable modification summary
 * - Mod-level reset uses searchable dropdown + two-click confirmation
 * - Clipboard JSON export/import for sharing rules across worlds or with friends
 */
public class RuleManagerScreen extends ScaledVaeScreen {
    private final Screen parent;
    private int tab = 0;
    private int scroll = 0;
    private boolean confirmFullReset = false;
    private boolean confirmModReset = false;
    private String selectedResetMod = "";
    private final Map<String, Integer> modifiedModCounts = new LinkedHashMap<>();
    private final Map<String, Integer> batchMatchCounts = new HashMap<>();
    private long cachedRevision = -1;

    private EditBox singleSearchBox;
    private int singleSearchX, singleSearchY, singleSearchW;
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar listScrollbar = new VaeScrollbar();
    private HitRect modPickBox;

    private int winX, winY, winW, winH;
    private final List<HitRect> hits = new ArrayList<>();

    public RuleManagerScreen(Screen parent) {
        super(Component.literal("规则管理与恢复中心"));
        this.parent = parent;
    }

    public RuleManagerScreen openAtTab(int targetTab) {
        this.tab = Math.max(0, Math.min(3, targetTab));
        return this;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        winW = Math.min(620, vWidth - 16);
        winH = Math.min(378, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;
        rebuildCaches();
        rebuildTabWidgets();
    }

    private void rebuildTabWidgets() {
        clearWidgets();
        singleSearchBox = null;
        if (tab == 1) {
            singleSearchX = winX + 10;
            singleSearchY = winY + 53;
            singleSearchW = winW - 20;
            VaeEditBox box = new VaeEditBox(singleSearchX + 16, singleSearchY + 1, singleSearchW - 34, 15, Component.literal("搜索已修改物品"));
            box.setFrameVisible(false);
            box.setHint(Component.literal("搜索…")
                    .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            box.setResponder(s -> scroll = 0);
            singleSearchBox = box;
            addRenderableWidget(singleSearchBox);
        }
    }

    private void rebuildCaches() {
        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        cachedRevision = rules.revision;
        modifiedModCounts.clear();
        for (String itemId : rules.itemRules.keySet()) {
            if (itemId.contains(":")) {
                modifiedModCounts.merge(itemId.substring(0, itemId.indexOf(':')), 1, Integer::sum);
            }
        }
        for (BatchRule br : rules.batchRules) {
            if (br.selector != null && br.selector.modIds != null) {
                for (String m : br.selector.modIds) {
                    modifiedModCounts.merge(m, 1, Integer::sum);
                }
            }
        }
        if (selectedResetMod.isEmpty() || !modifiedModCounts.containsKey(selectedResetMod)) {
            selectedResetMod = modifiedModCounts.isEmpty() ? "" : modifiedModCounts.keySet().iterator().next();
        }
        batchMatchCounts.clear();
        for (BatchRule br : rules.batchRules) {
            batchMatchCounts.put(br.id, BatchPreviewEngine.preview(br, 0).totalMatched());
        }
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mx, int my, float partialTick) {
        hits.clear();
        List<String> tip = new ArrayList<>();
        int bodyMx = dropdown.isOpen() ? -1 : mx;
        int bodyMy = dropdown.isOpen() ? -1 : my;

        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        if (rules.revision != cachedRevision) {
            rebuildCaches();
        }
        List<String> backups = ClientRuleState.getBackupNames();

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, "规则管理", VaeIcon.DATA);
        addIconBtn(gg, bodyMx, bodyMy, "back", winX + winW - 26, winY + 5, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, tip, "返回 (Esc)");

        String[] tabLabels = {
                "批量 " + rules.batchRules.size(),
                "单品 " + rules.itemRules.size(),
                "备份 " + backups.size(),
                "模板 " + (VaeRuleSet.getBuiltInPresets().size() + rules.customPresets.size())
        };
        VaeIcon[] tabIcons = {VaeIcon.LAYERS, VaeIcon.EDIT, VaeIcon.CLOCK, VaeIcon.BOOKMARK};
        int tw = (winW - 29) / 4;
        for (int i = 0; i < 4; i++) {
            int tx = winX + 10 + i * (tw + 3);
            boolean act = (tab == i);
            addIconLabelBtn(gg, bodyMx, bodyMy, "tab:" + i, tx, winY + 29, tw, 18, tabIcons[i], tabLabels[i],
                    act ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    act ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, tip, null);
        }

        int bodyX = winX + 10;
        int bodyY = winY + 53;
        int bodyW = winW - 20;
        int bodyH = winH - 61;

        switch (tab) {
            case 0 -> renderBatchTab(gg, rules, bodyX, bodyY, bodyW, bodyH, bodyMx, bodyMy, tip);
            case 1 -> renderSingleItemsTab(gg, rules, bodyX, bodyY, bodyW, bodyH, bodyMx, bodyMy, tip);
            case 2 -> renderResetAndBackupsTab(gg, backups, bodyX, bodyY, bodyW, bodyH, bodyMx, bodyMy, tip);
            case 3 -> renderPresetsTab(gg, rules, bodyX, bodyY, bodyW, bodyH, bodyMx, bodyMy, tip);
        }

        renderWidgetsScaled(gg, bodyMx, bodyMy, partialTick);
        if (tab == 1 && singleSearchBox != null && !singleSearchBox.getValue().isEmpty()) {
            int clrX = singleSearchX + singleSearchW - 18;
            boolean clrHov = VaeDrawHelper.hit(bodyMx, bodyMy, clrX, singleSearchY + 1, 16, 15);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 8f, singleSearchY + 8.5f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            if (clrHov) tip.add("清空搜索");
        }
        if (dropdown.isOpen()) {
            dropdown.render(this, gg, mx, my, partialTick);
        }
        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 4, ClientRuleState.getActiveToast());
        if (!dropdown.isOpen() && !tip.isEmpty()) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    private void renderBatchTab(GuiGraphics gg, VaeRuleSet rules, int x, int y, int w, int h, int mx, int my, List<String> tip) {
        addIconLabelBtn(gg, mx, my, "new_batch", x, y, 70, 18, VaeIcon.ADD, "新建",
                VaeDrawHelper.ButtonTone.BRASS, VaeTheme.TEXT_DARK, tip, "新建批量缩放或修改规则");

        List<BatchRule> list = rules.batchRules;
        int listY = y + 24;
        int listH = Math.max(40, h - 24);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        int rowH = 38;
        int visible = Math.max(1, innerH / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - visible)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (list.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg, "暂无批量规则", innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = list.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            int nudgeW = Math.max(30, VaeDrawHelper.textWidth("-0.1") + 8);
            for (int i = 0; i <= visible && (i + scroll) < list.size(); i++) {
                BatchRule br = list.get(i + scroll);
                int ry = innerY + i * rowH;
                if (ry >= innerY + innerH) break;
                boolean inClip = my >= innerY && my < innerY + innerH;
                int localMy = inClip ? my : -1;
                boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, rowH - 1);
                int rowBg = !br.enabled ? VaeTheme.BG_HEADER
                        : rowHov ? VaeTheme.BG_ROW_HOVER
                        : ((i + scroll) % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, rowBg);
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);

                int rx = innerX + rowW - 5;
                int by = ry + 10;
                rx -= 18;
                addIconBtn(gg, mx, localMy, "b_del:" + br.id, rx, by, 18, 17, VaeIcon.TRASH, 10,
                        VaeDrawHelper.ButtonTone.DANGER, VaeTheme.ACCENT_RED, tip, "删除这条规则");
                rx -= 21;
                addIconBtn(gg, mx, localMy, "b_edit:" + br.id, rx, by, 18, 17, VaeIcon.EDIT, 10,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "编辑这条规则");
                rx -= 21;
                addIconBtn(gg, mx, localMy, "b_tog:" + br.id, rx, by, 18, 17,
                        br.enabled ? VaeIcon.PAUSE : VaeIcon.PLAY, 9,
                        br.enabled ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.SUCCESS,
                        br.enabled ? VaeTheme.ACCENT_GOLD : VaeTheme.ACCENT_GREEN,
                        tip, br.enabled ? "暂停规则" : "重新启用规则");
                rx -= 20;
                addIconBtn(gg, mx, localMy, "b_down:" + br.id, rx, by, 17, 17, VaeIcon.ARROW_DOWN, 9,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, tip, "下移顺序");
                rx -= 20;
                addIconBtn(gg, mx, localMy, "b_up:" + br.id, rx, by, 17, 17, VaeIcon.ARROW_UP, 9,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, tip, "上移顺序");

                BatchAction first = br.actions.isEmpty() ? null : br.actions.get(0);
                boolean isScale = first != null && (first.type == BatchAction.ActionType.SCALE_ATTRIBUTE
                        || first.type == BatchAction.ActionType.SCALE_NBT_PROPERTY);
                if (isScale) {
                    rx -= nudgeW + 4;
                    addBtn(gg, mx, localMy, "b_plus:" + br.id, rx, by, nudgeW, 17, "+0.1",
                            VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER);
                    if (VaeDrawHelper.hit(mx, localMy, rx, by, nudgeW, 17)) tip.add("倍率 +0.1");
                    rx -= nudgeW + 3;
                    addBtn(gg, mx, localMy, "b_minus:" + br.id, rx, by, nudgeW, 17, "-0.1",
                            VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER);
                    if (VaeDrawHelper.hit(mx, localMy, rx, by, nudgeW, 17)) tip.add("倍率 −0.1");
                }

                int dotX = innerX + 8;
                int dotY = ry + 8;
                VaeDrawHelper.drawStatusDot(gg, dotX, dotY, 5, br.enabled ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_DISABLED, br.enabled);
                if (VaeDrawHelper.hit(mx, localMy, dotX - 2, dotY - 2, 10, 10)) {
                    tip.add(br.enabled ? "生效中" : "已暂停");
                }

                int titleX = innerX + 18;
                int hitCount = batchMatchCounts.getOrDefault(br.id, 0);
                String hitStr = String.valueOf(hitCount);
                int hitW = 14 + VaeDrawHelper.textWidth(hitStr);
                int textMaxW = Math.max(40, rx - titleX - 8);
                String titleTxt = VaeDrawHelper.trim(br.name, Math.max(30, textMaxW - hitW - 6));
                VaeDrawHelper.drawText(gg, titleTxt, titleX, ry + 6, br.enabled ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
                int hx = titleX + VaeDrawHelper.textWidth(titleTxt) + 7;
                if (hx + hitW <= rx - 6) {
                    int hCol = br.enabled ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED;
                    VaeIcon.LAYERS.drawCentered(gg, hx + 4.5f, ry + 10.5f, 8.5f, hCol);
                    VaeDrawHelper.drawText(gg, hitStr, hx + 11, ry + 6, hCol);
                    if (VaeDrawHelper.hit(mx, localMy, hx, ry + 4, hitW, 12)) {
                        tip.add("命中 " + hitCount + " 件物品");
                    }
                }

                String ord = "#" + (i + scroll + 1) + "  ";
                int ordW = VaeDrawHelper.textWidth(ord);
                VaeDrawHelper.drawText(gg, ord, titleX, ry + 21, VaeTheme.BRASS_TEXT);
                String summary = first == null ? "" : summarizeActionPlain(first);
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summary, Math.max(20, rx - (titleX + ordW) - 8)),
                        titleX + ordW, ry + 21, VaeTheme.TEXT_MUTED);
            }
        }
        disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, list.size(), mx, my);
    }

    private String summarizeActionPlain(BatchAction a) {
        if (a.isNbtAction()) {
            if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(a.adapterId)
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(a.nbtPropertyKey)) {
                return formatSpellRuleSummary(a.stringValue);
            }
            String nbtLabel = VaeModMeta.getNbtDisplayName(a.adapterId, a.nbtPropertyKey);
            var def = com.vae.compat.CompatManager.getInstance().findPropertyDef(a.adapterId, a.nbtPropertyKey);
            if (def != null && def.valueType() == com.vae.compat.NbtPropertyDef.ValueType.BOOLEAN) {
                return "「" + nbtLabel + "」设为 " + (a.boolValue ? "开启" : "关闭");
            }
            String val = AttributeSemantic.formatCompact(a.value);
            return a.type == BatchAction.ActionType.SCALE_NBT_PROPERTY
                    ? "「" + nbtLabel + "」×" + val + " 倍"
                    : "「" + nbtLabel + "」设为 " + val;
        }
        String attrName = "*".equals(a.attributeId) ? "全部属性"
                : AttributeSemanticRegistry.getInstance().getLocalizedName(a.attributeId);
        String slotStr = (a.slotFilter == null || SlotTarget.AUTO.equalsIgnoreCase(a.slotFilter))
                ? "自动默认槽" : SlotTarget.parse(a.slotFilter).getDisplayName();
        String val;
        if (a.type == BatchAction.ActionType.SCALE_ATTRIBUTE || "*".equals(a.attributeId)) {
            val = AttributeSemantic.formatCompact(a.value);
        } else {
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(a.attributeId);
            val = (sem.playerBaseOffset() != 0.0 && a.operation == AttributeOperationMode.ADDITION)
                    ? AttributeSemantic.formatCompact(a.value)
                    : sem.formatValue(a.value, a.operation, a.type != BatchAction.ActionType.SET_ATTRIBUTE);
        }
        return switch (a.type) {
            case SCALE_ATTRIBUTE -> "「" + attrName + "」缩放 ×" + val + " 倍 (" + slotStr + ")";
            case ADD_ATTRIBUTE -> "新增「" + attrName + "」" + val + " (" + slotStr + ")";
            case OFFSET_ATTRIBUTE -> "「" + attrName + "」增减 " + val;
            case SET_ATTRIBUTE -> "「" + attrName + "」设为 " + val;
            case REMOVE_ATTRIBUTE -> "移除固有属性「" + attrName + "」";
            default -> "";
        };
    }

    private void renderSingleItemsTab(GuiGraphics gg, VaeRuleSet rules, int x, int y, int w, int h, int mx, int my, List<String> tip) {
        if (singleSearchBox != null) {
            VaeDrawHelper.drawRecessedWell(gg, singleSearchX, singleSearchY, singleSearchW, 17,
                    VaeTheme.BG_INPUT, singleSearchBox.isFocused());
            VaeIcon.SEARCH.drawCentered(gg, singleSearchX + 9.5f, singleSearchY + 8.5f, 9f, VaeTheme.TEXT_MUTED);
        }
        String query = singleSearchBox != null ? singleSearchBox.getValue().trim() : "";
        List<ItemGlobalRule> list = new ArrayList<>();
        for (ItemGlobalRule r : rules.itemRules.values()) {
            ResourceLocation rl = ResourceLocation.tryParse(r.itemId);
            Item item = rl != null ? ForgeRegistries.ITEMS.getValue(rl) : Items.BARRIER;
            ItemStack st = new ItemStack(item != null ? item : Items.BARRIER);
            String ns = rl != null ? rl.getNamespace() : "";
            String modDisplay = VaeModMeta.getModDisplayName(ns);
            if (query.isEmpty() || PinyinSearchHelper.matches(query, List.of(), st.getHoverName().getString(), r.itemId, modDisplay)) {
                list.add(r);
            }
        }
        int listY = y + 23;
        int listH = Math.max(40, h - 23);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        int rowH = 34;
        int visible = Math.max(1, innerH / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - visible)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (list.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg,
                    rules.itemRules.isEmpty() ? "暂无单品规则" : "无匹配",
                    innerX + 8, innerY + 10, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = list.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visible && (i + scroll) < list.size(); i++) {
                ItemGlobalRule r = list.get(i + scroll);
                int ry = innerY + i * rowH;
                if (ry >= innerY + innerH) break;
                boolean inClip = my >= innerY && my < innerY + innerH;
                int localMy = inClip ? my : -1;
                boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, rowH - 1);
                ResourceLocation rl = ResourceLocation.tryParse(r.itemId);
                Item item = rl != null ? ForgeRegistries.ITEMS.getValue(rl) : Items.BARRIER;
                ItemStack st = new ItemStack(item != null ? item : Items.BARRIER);

                int rowBg = rowHov ? VaeTheme.BG_ROW_HOVER : ((i + scroll) % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, rowBg);
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);
                gg.renderItem(st, innerX + 6, ry + 8);

                int btnW = 19;
                int resetX = innerX + rowW - btnW - 5;
                int editX = resetX - btnW - 4;
                int textMax = Math.max(40, editX - (innerX + 27) - 6);
                String modName = rl != null ? VaeModMeta.getModDisplayName(rl.getNamespace()) : "";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(st.getHoverName().getString() + " · " + modName, textMax),
                        innerX + 27, ry + 5, VaeTheme.TEXT_PRIMARY);
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summarizeItemRule(r), textMax),
                        innerX + 27, ry + 18, VaeTheme.BRASS_TEXT);

                addIconBtn(gg, mx, localMy, "s_edit:" + r.itemId, editX, ry + 8, btnW, 17, VaeIcon.EDIT, 10,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "编辑");
                addIconBtn(gg, mx, localMy, "s_reset:" + r.itemId, resetX, ry + 8, btnW, 17, VaeIcon.RESET, 10,
                        VaeDrawHelper.ButtonTone.DANGER, VaeTheme.ACCENT_RED, tip, "还原默认");
            }
        }
        disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, list.size(), mx, my);
    }

    private String summarizeItemRule(ItemGlobalRule r) {
        List<String> parts = new ArrayList<>();
        if (r.slots != null) {
            for (List<AttributeRuleEntry> entries : r.slots.values()) {
                for (AttributeRuleEntry e : entries) {
                    if (e == null || e.attributeId == null) continue;
                    String name = AttributeSemanticRegistry.getInstance().getLocalizedName(e.attributeId);
                    AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(e.attributeId);
                    AttributeOperationMode op = e.operation != null ? e.operation : sem.recommendedOperation();
                    String desc = switch (e.action) {
                        case REMOVE -> "移除" + name;
                        case SCALE -> name + "×" + AttributeSemantic.formatCompact(e.value);
                        case SET_FINAL_VALUE -> name + "→" + ((sem.playerBaseOffset() != 0 && op == AttributeOperationMode.ADDITION)
                                ? AttributeSemantic.formatCompact(e.value) : sem.formatValue(e.value, op, false));
                        case ADD -> sem.formatValue(e.value, op, true) + name;
                    };
                    parts.add(desc);
                    if (parts.size() >= 3) break;
                }
                if (parts.size() >= 3) break;
            }
        }
        if (r.nbtProperties != null && parts.size() < 4) {
            for (NbtPropertyRule nr : r.nbtProperties) {
                if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(nr.adapterId)
                        && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(nr.propertyKey)) {
                    parts.add(formatSpellRuleSummary(nr.stringValue));
                } else {
                    parts.add(VaeModMeta.getNbtDisplayName(nr.adapterId, nr.propertyKey));
                }
                if (parts.size() >= 4) break;
            }
        }
        int total = (r.slots != null ? r.slots.values().stream().mapToInt(List::size).sum() : 0)
                + (r.nbtProperties != null ? r.nbtProperties.size() : 0);
        return parts.isEmpty() ? total + " 项修改" : String.join(" · ", parts) + (total > parts.size() ? " …共" + total + "项" : "");
    }

    private void renderResetAndBackupsTab(GuiGraphics gg, List<String> backups, int x, int y, int w, int h, int mx, int my, List<String> tip) {
        int colW = (w - 8) / 2;
        int leftCol = x;
        int rightCol = leftCol + colW + 8;

        int modResetBtnW = confirmModReset ? 72 : 70;
        int modBtnW = Math.max(50, colW - modResetBtnW - 4);
        String modTxt = selectedResetMod.isEmpty() ? "无可重置"
                : VaeModMeta.getModDisplayName(selectedResetMod);
        modPickBox = new HitRect("r_mod_pick", leftCol, y + 2, modBtnW, 18);
        boolean modHov = VaeDrawHelper.hit(mx, my, leftCol, y + 2, modBtnW, 18);
        VaeDrawHelper.drawDropdownButton(gg, leftCol, y + 2, modBtnW, 18, null, modTxt,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, modHov, !selectedResetMod.isEmpty());
        hits.add(modPickBox);
        addIconLabelBtn(gg, mx, my, "r_mod_go", leftCol + modBtnW + 4, y + 2, modResetBtnW, 18,
                confirmModReset ? VaeIcon.WARNING : VaeIcon.RESET,
                confirmModReset ? "确认重置" : "重置模组",
                confirmModReset ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.WARNING,
                confirmModReset ? VaeTheme.TEXT_DARK : (selectedResetMod.isEmpty() ? VaeTheme.TEXT_DISABLED : VaeTheme.ACCENT_GOLD),
                tip, "重置选中模组（自动先备份）");

        addIconLabelBtn(gg, mx, my, "r_export", rightCol, y + 2, colW, 18, VaeIcon.UPLOAD, "导出全局",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, tip, "导出为整合包全局默认配置");

        addIconLabelBtn(gg, mx, my, "r_all", leftCol, y + 25, colW, 18,
                confirmFullReset ? VaeIcon.WARNING : VaeIcon.TRASH,
                confirmFullReset ? "确认清空" : "清空全部",
                confirmFullReset ? VaeDrawHelper.ButtonTone.DANGER_SOLID : VaeDrawHelper.ButtonTone.DANGER,
                confirmFullReset ? VaeTheme.TEXT_DARK : VaeTheme.ACCENT_RED,
                tip, "清空全部规则（自动先备份）");

        addIconLabelBtn(gg, mx, my, "r_backup", rightCol, y + 25, colW, 18, VaeIcon.SAVE, "创建备份",
                VaeDrawHelper.ButtonTone.SUCCESS, VaeTheme.ACCENT_GREEN, tip, "立即保存当前规则快照");

        addIconLabelBtn(gg, mx, my, "r_copy_json", leftCol, y + 48, colW, 18, VaeIcon.COPY, "复制 JSON",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "复制全部规则 JSON 到剪贴板");
        addIconLabelBtn(gg, mx, my, "r_import_json", rightCol, y + 48, colW, 18, VaeIcon.DOWNLOAD, "导入 JSON",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER, tip, "从剪贴板导入规则 JSON（自动先备份）");

        int grooveY = y + 73;
        VaeDrawHelper.drawGrooveH(gg, x, grooveY, w);

        int listTitleY = grooveY + 6;
        VaeIcon.CLOCK.drawCentered(gg, x + 5f, listTitleY + 5f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "历史备份", x + 14, listTitleY, VaeTheme.TEXT_PRIMARY);
        int listY = listTitleY + 14;
        int listH = Math.max(36, y + h - listY);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        int rowH = 24;
        int visible = Math.max(1, innerH / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, backups.size() - visible)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (backups.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg, "暂无备份", innerX + 8, innerY + 8, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = backups.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visible && (i + scroll) < backups.size(); i++) {
                String fn = backups.get(i + scroll);
                int ry = innerY + i * rowH;
                if (ry >= innerY + innerH) break;
                boolean inClip = my >= innerY && my < innerY + innerH;
                int localMy = inClip ? my : -1;
                boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, rowH - 1);
                int rowBg = rowHov ? VaeTheme.BG_ROW_HOVER : ((i + scroll) % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, rowBg);
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);
                int btnW = 20;
                int btnX = innerX + rowW - btnW - 5;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(fn, Math.max(40, btnX - (innerX + 8) - 6)),
                        innerX + 8, ry + 7, VaeTheme.TEXT_PRIMARY);
                addIconBtn(gg, mx, localMy, "r_restore:" + fn, btnX, ry + 3, btnW, 17, VaeIcon.RESET, 9,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, tip, "从此备份还原");
            }
        }
        disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, backups.size(), mx, my);
    }

    private void renderPresetsTab(GuiGraphics gg, VaeRuleSet rules, int x, int y, int w, int h, int mx, int my, List<String> tip) {
        int builtInCount = VaeRuleSet.getBuiltInPresets().size();
        List<RulePreset> all = new ArrayList<>(VaeRuleSet.getBuiltInPresets());
        all.addAll(rules.customPresets);

        VaeDrawHelper.drawRecessedWell(gg, x, y, w, h);
        int innerX = x + 2;
        int innerY = y + 2;
        int innerW = w - 4;
        int innerH = h - 4;
        int rowH = 42;
        int visible = Math.max(1, innerH / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, all.size() - visible)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        boolean hasBar = all.size() > visible;
        int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
        for (int i = 0; i <= visible && (i + scroll) < all.size(); i++) {
            int realIdx = i + scroll;
            RulePreset p = all.get(realIdx);
            boolean builtIn = realIdx < builtInCount;
            int ry = innerY + i * rowH;
            if (ry >= innerY + innerH) break;
            boolean inClip = my >= innerY && my < innerY + innerH;
            int localMy = inClip ? my : -1;
            boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, rowH - 1);
            int rowBg = rowHov ? VaeTheme.BG_ROW_HOVER : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
            gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, rowBg);
            VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);

            int textRight = builtIn ? (innerX + rowW - 8) : (innerX + rowW - 30);
            String trimmedTitle = VaeDrawHelper.trim(p.name, textRight - (innerX + 8) - 22);
            VaeDrawHelper.drawText(gg, trimmedTitle, innerX + 8, ry + 5, VaeTheme.TEXT_PRIMARY);
            int bx = innerX + 14 + VaeDrawHelper.textWidth(trimmedTitle);
            if (bx + 14 <= textRight) {
                VaeDrawHelper.drawIconChip(gg, bx, ry + 4,
                        builtIn ? VaeIcon.LOCK : VaeIcon.SPARKLE,
                        builtIn ? VaeTheme.TEXT_MUTED : VaeTheme.BRASS_TEXT);
                if (VaeDrawHelper.hit(mx, localMy, bx, ry + 4, 13, 11)) {
                    tip.add(builtIn ? "内置模板" : "自建模板");
                }
            }
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(p.description, textRight - (innerX + 8)),
                    innerX + 8, ry + 17, VaeTheme.TEXT_MUTED);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summarizePresetEntries(p), textRight - (innerX + 8)),
                    innerX + 8, ry + 28, VaeTheme.BRASS_TEXT);

            if (!builtIn) {
                addIconBtn(gg, mx, localMy, "p_del:" + p.id, innerX + rowW - 24, ry + 12, 18, 17, VaeIcon.TRASH, 10,
                        VaeDrawHelper.ButtonTone.DANGER, VaeTheme.ACCENT_RED, tip, "删除模板");
            }
        }
        disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, all.size(), mx, my);
    }

    private String summarizePresetEntries(RulePreset p) {
        List<String> parts = new ArrayList<>();
        for (AttributeRuleEntry e : p.entries) {
            if (e == null || e.attributeId == null) continue;
            String name = AttributeSemanticRegistry.getInstance().getLocalizedName(e.attributeId);
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(e.attributeId);
            AttributeOperationMode op = e.operation != null ? e.operation : sem.recommendedOperation();
            if (e.action == AttributeRuleAction.SCALE) {
                parts.add(name + "×" + AttributeSemantic.formatCompact(e.value));
            } else {
                parts.add(sem.formatValue(e.value, op, true) + name);
            }
        }
        for (NbtPropertyRule nr : p.nbtEntries) {
            if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(nr.adapterId)
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(nr.propertyKey)) {
                parts.add(formatSpellRuleSummary(nr.stringValue));
            } else {
                parts.add(VaeModMeta.getNbtDisplayName(nr.adapterId, nr.propertyKey));
            }
        }
        return parts.isEmpty() ? "空模板" : String.join(" · ", parts);
    }

    private static String formatSpellRuleSummary(String json) {
        SpellBindingRuleData d = SpellBindingRuleData.fromJson(json);
        if (d == null || d.op == null) return "绑定法术";
        return switch (d.op) {
            case SpellBindingRuleData.MODE_ADD_SPELL ->
                    "绑定法术: " + IronsSpellbooksBridge.getSpellDisplayName(d.spellId) + " Lv." + Math.max(1, d.level);
            case SpellBindingRuleData.MODE_REMOVE_SPELL ->
                    "移除法术: " + IronsSpellbooksBridge.getSpellDisplayName(d.spellId);
            case SpellBindingRuleData.MODE_REPLACE_SPELL ->
                    "替换法术: " + IronsSpellbooksBridge.getSpellDisplayName(d.fromSpellId) + "→" + IronsSpellbooksBridge.getSpellDisplayName(d.spellId);
            case SpellBindingRuleData.MODE_SET_CONTAINER -> {
                if (d.clearContainer || d.spells == null || d.spells.isEmpty()) {
                    yield "清空绑定法术";
                }
                if (d.spells.size() == 1) {
                    var e = d.spells.get(0);
                    yield "绑定法术: " + IronsSpellbooksBridge.getSpellDisplayName(e.spellId) + " Lv." + Math.max(1, e.level);
                }
                var first = d.spells.get(0);
                yield "绑定 " + d.spells.size() + " 法术 (" + IronsSpellbooksBridge.getSpellDisplayName(first.spellId) + "等)";
            }
            default -> "绑定法术";
        };
    }

    private void addBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                        String label, VaeDrawHelper.ButtonTone tone, int fg) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawButton(gg, x, y, w, h, label, tone, fg, hov, true);
        hits.add(new HitRect(id, x, y, w, h));
    }

    private void addIconBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                            VaeIcon icon, int iconSize, VaeDrawHelper.ButtonTone tone, int fg, List<String> tip, String help) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawIconButton(gg, x, y, w, h, icon, iconSize, tone, fg, hov, true);
        hits.add(new HitRect(id, x, y, w, h));
        if (hov && help != null && !help.isBlank()) tip.add(help);
    }

    private void addIconLabelBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                                 VaeIcon icon, String label, VaeDrawHelper.ButtonTone tone, int fg, List<String> tip, String help) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        boolean enabled = fg != VaeTheme.TEXT_DISABLED;
        VaeDrawHelper.drawIconLabelButton(gg, x, y, w, h, icon, label, tone, fg, hov, enabled);
        if (enabled) hits.add(new HitRect(id, x, y, w, h));
        if (hov && help != null && !help.isBlank()) tip.add(help);
    }

    private void nudgeBatchScale(VaeRuleSet rules, String id, double delta) {
        for (BatchRule br : rules.batchRules) {
            if (!br.id.equals(id) || br.actions.isEmpty()) continue;
            BatchRule copy = br.copy();
            BatchAction a = copy.actions.get(0);
            double next = Math.max(0.1, Math.round((a.value + delta) * 100.0) / 100.0);
            a.value = next;
            VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.UPSERT, copy.id, copy));
            return;
        }
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (listScrollbar.mouseClicked(mx, my, button, s -> scroll = s)) {
            return true;
        }
        if (tab == 1 && singleSearchBox != null && button == 0 && !singleSearchBox.getValue().isEmpty()
                && VaeDrawHelper.hit(mx, my, singleSearchX + singleSearchW - 18, singleSearchY + 1, 16, 15)) {
            singleSearchBox.setValue("");
            setFocused(singleSearchBox);
            return true;
        }
        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        for (HitRect h : hits) {
            if (!VaeDrawHelper.hit(mx, my, h.x, h.y, h.w, h.h)) continue;
            if ("back".equals(h.id)) {
                onClose();
                return true;
            }
            if (h.id.startsWith("tab:")) {
                tab = Integer.parseInt(h.id.substring(4));
                scroll = 0;
                confirmFullReset = false;
                confirmModReset = false;
                rebuildCaches();
                rebuildTabWidgets();
                return true;
            }
            if ("new_batch".equals(h.id)) {
                minecraft.setScreen(new BatchWizardScreen(this, null));
                return true;
            }
            if (h.id.startsWith("b_del:")) {
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.DELETE, h.id.substring(6), null));
                return true;
            }
            if (h.id.startsWith("b_edit:")) {
                String id = h.id.substring(7);
                for (BatchRule br : rules.batchRules) {
                    if (br.id.equals(id)) {
                        minecraft.setScreen(new BatchWizardScreen(this, br));
                        break;
                    }
                }
                return true;
            }
            if (h.id.startsWith("b_tog:")) {
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.TOGGLE, h.id.substring(6), null));
                return true;
            }
            if (h.id.startsWith("b_up:")) {
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.MOVE_UP, h.id.substring(5), null));
                return true;
            }
            if (h.id.startsWith("b_down:")) {
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.MOVE_DOWN, h.id.substring(7), null));
                return true;
            }
            if (h.id.startsWith("b_plus:")) {
                nudgeBatchScale(rules, h.id.substring(7), 0.1);
                return true;
            }
            if (h.id.startsWith("b_minus:")) {
                nudgeBatchScale(rules, h.id.substring(8), -0.1);
                return true;
            }
            if (h.id.startsWith("s_edit:")) {
                ResourceLocation rl = ResourceLocation.tryParse(h.id.substring(7));
                Item item = rl != null ? ForgeRegistries.ITEMS.getValue(rl) : null;
                if (item != null) minecraft.setScreen(MainWorkbenchScreen.forGlobalItem(new ItemStack(item)));
                return true;
            }
            if (h.id.startsWith("s_reset:")) {
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_SINGLE_ITEM, h.id.substring(8)));
                return true;
            }
            if ("r_mod_pick".equals(h.id) && !modifiedModCounts.isEmpty() && modPickBox != null) {
                confirmModReset = false;
                List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modifiedModCounts, "", false);
                dropdown.open(modPickBox.x, modPickBox.y, modPickBox.w, modPickBox.h, vWidth, vHeight,
                        true, "搜索模组…", opts, List.of(), "", selectedResetMod, picked -> {
                            selectedResetMod = picked;
                            confirmModReset = false;
                        });
                return true;
            }
            if ("r_mod_go".equals(h.id) && !selectedResetMod.isEmpty()) {
                if (!confirmModReset) {
                    confirmModReset = true;
                } else {
                    confirmModReset = false;
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_BY_MOD, selectedResetMod));
                }
                return true;
            }
            if ("r_export".equals(h.id)) {
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.EXPORT_GLOBAL, ""));
                return true;
            }
            if ("r_all".equals(h.id)) {
                if (!confirmFullReset) confirmFullReset = true;
                else {
                    confirmFullReset = false;
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_ALL, ""));
                }
                return true;
            }
            if ("r_backup".equals(h.id)) {
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.CREATE_BACKUP, "manual"));
                return true;
            }
            if ("r_copy_json".equals(h.id)) {
                minecraft.keyboardHandler.setClipboard(rules.toJson());
                ClientRuleState.showToast("已复制当前全部规则 JSON 到剪贴板");
                return true;
            }
            if ("r_import_json".equals(h.id)) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip == null || clip.isBlank()) {
                    ClientRuleState.showToast("剪贴板为空，请先复制规则 JSON");
                } else if (clip.length() > 130000) {
                    ClientRuleState.showToast("剪贴板内容过大，请通过 config/vae/rules.json 文件导入");
                } else {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.IMPORT_RULES_JSON, clip));
                }
                return true;
            }
            if (h.id.startsWith("r_restore:")) {
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESTORE_BACKUP, h.id.substring(10)));
                return true;
            }
            if (h.id.startsWith("p_del:")) {
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.DELETE_PRESET, h.id.substring(6)));
                return true;
            }
        }
        confirmFullReset = false;
        confirmModReset = false;
        return super.mouseClickedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (listScrollbar.mouseDragged(my, s -> scroll = s)) return true;
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        dropdown.mouseReleased();
        listScrollbar.mouseReleased();
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        scroll = Math.max(0, scroll - (int) Math.signum(delta));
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
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record HitRect(String id, int x, int y, int w, int h) {
    }
}

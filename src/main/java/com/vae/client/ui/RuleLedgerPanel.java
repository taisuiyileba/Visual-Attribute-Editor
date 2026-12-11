package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.enchantment.EnchantmentBridge;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.enchantment.EnchantmentRuleData;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured Rules, Templates & Safety Ledger panel embedded directly inside MainWorkbenchScreen:
 * - Tab 0 (批量规则): Toggle switches, priority order, live hit counts, inline multiplier nudge,
 *   direct jump to Batch Studio, and safe 2-click delete confirmation.
 * - Tab 1 (单品修改): Click row or edit icon to jump directly back into Equipment Editor without
 *   spawning duplicate windows; safe 2-click reset confirmation.
 * - Tab 2 (配装模板): Closed loop — one-click apply to the currently open item on the workbench.
 * - Tab 3 (备份与重置): Clean separation between Safe Backup/JSON Share Zone and ember-isolated Danger Reset Zone.
 */
final class RuleLedgerPanel {
    interface Host {
        int screenWidth();
        int screenHeight();
        void openBatchForNew();
        void openBatchForEdit(BatchRule rule);
        void openItemInEditor(Item item);
        @Nullable
        String currentEditorItemName();
        void applyPresetToCurrentItem(RulePreset preset);
    }

    private final Host host;
    private int tab = 0;
    private int scroll = 0;

    // Unified 2-click destructive confirmation state (prevents accidental deletes/resets anywhere)
    private String armedConfirmKey = "";
    private String highlightedBatchId = "";

    private String selectedResetMod = "";
    private final Map<String, Integer> modifiedModCounts = new LinkedHashMap<>();
    private final Map<String, Integer> batchMatchCounts = new HashMap<>();
    private long cachedRevision = -1;

    private VaeEditBox singleSearchBox;
    private int singleSearchX, singleSearchY, singleSearchW;
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar listScrollbar = new VaeScrollbar();
    private HitRect modPickBox;
    private final List<HitRect> hits = new ArrayList<>();

    RuleLedgerPanel(Host host) {
        this.host = host;
    }

    boolean isDropdownOpen() {
        return dropdown.isOpen();
    }

    void closePopups() {
        dropdown.close();
        armedConfirmKey = "";
    }

    void selectTab(int targetTab) {
        this.tab = Mth.clamp(targetTab, 0, 3);
        this.scroll = 0;
        this.armedConfirmKey = "";
        rebuildCaches();
        ensureSearchBox();
    }

    void focusBatchRule(@Nullable String ruleId) {
        selectTab(0);
        this.highlightedBatchId = ruleId != null ? ruleId : "";
        if (!this.highlightedBatchId.isEmpty()) {
            List<BatchRule> list = RuleEngine.getInstance().getRuleSet().batchRules;
            for (int i = 0; i < list.size(); i++) {
                if (this.highlightedBatchId.equals(list.get(i).id)) {
                    this.scroll = Math.max(0, i - 1);
                    break;
                }
            }
        }
    }

    void onActivated() {
        armedConfirmKey = "";
        rebuildCaches();
        ensureSearchBox();
    }

    private void ensureSearchBox() {
        if (singleSearchBox == null) {
            singleSearchBox = new VaeEditBox(0, 0, 120, 16, Component.literal("搜索已修改物品"));
            singleSearchBox.setFrameVisible(false);
            singleSearchBox.setHint(Component.literal("搜索已修改物品（支持拼音与模组名）…")
                    .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            singleSearchBox.setResponder(s -> scroll = 0);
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

    void render(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h,
                int mx, int my, float partialTick, List<String> tip) {
        hits.clear();
        ensureSearchBox();
        int bodyMx = dropdown.isOpen() ? -1 : mx;
        int bodyMy = dropdown.isOpen() ? -1 : my;

        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        if (rules.revision != cachedRevision) {
            rebuildCaches();
        }
        List<String> backups = ClientRuleState.getBackupNames();

        int pad = 10;
        int innerX = x + pad;
        int innerW = w - pad * 2;
        int tabY = y + 6;

        // Clean recessed segmented sub-navigation bar
        String[] tabLabels = {
                "批量规则 " + rules.batchRules.size(),
                "单品修改 " + rules.itemRules.size(),
                "配装模板 " + (VaeRuleSet.getBuiltInPresets().size() + rules.customPresets.size()),
                "备份与重置 " + backups.size()
        };
        VaeIcon[] tabIcons = {VaeIcon.LAYERS, VaeIcon.EDIT, VaeIcon.BOOKMARK, VaeIcon.CLOCK};
        VaeDrawHelper.drawSegmentedWell(gg, innerX, tabY, innerW, 22);
        int segW = (innerW - 4) / 4;
        for (int i = 0; i < 4; i++) {
            int sx = innerX + 2 + i * segW;
            int sw = (i == 3) ? (innerX + innerW - 2 - sx) : segW;
            boolean act = (tab == i);
            boolean hov = VaeDrawHelper.hit(bodyMx, bodyMy, sx, tabY + 2, sw, 18);
            VaeDrawHelper.drawSegmentItem(gg, sx, tabY + 2, sw, 18, tabIcons[i], tabLabels[i],
                    act, VaeDrawHelper.ButtonTone.SELECTED, hov, true);
            hits.add(new HitRect("tab:" + i, sx, tabY + 2, sw, 18));
        }

        int bodyY = tabY + 28;
        int bodyH = Math.max(40, y + h - bodyY - 8);

        switch (tab) {
            case 0 -> renderBatchTab(screen, gg, rules, innerX, bodyY, innerW, bodyH, bodyMx, bodyMy, tip);
            case 1 -> renderSingleItemsTab(screen, gg, rules, innerX, bodyY, innerW, bodyH, bodyMx, bodyMy, partialTick, tip);
            case 2 -> renderPresetsTab(screen, gg, rules, innerX, bodyY, innerW, bodyH, bodyMx, bodyMy, tip);
            case 3 -> renderResetAndBackupsTab(screen, gg, backups, innerX, bodyY, innerW, bodyH, bodyMx, bodyMy, tip);
        }

        if (dropdown.isOpen()) {
            dropdown.render(screen, gg, mx, my, partialTick);
        }
    }

    private void renderBatchTab(ScaledVaeScreen screen, GuiGraphics gg, VaeRuleSet rules,
                                int x, int y, int w, int h, int mx, int my, List<String> tip) {
        addIconLabelBtn(gg, mx, my, "new_batch", x, y, 96, 19, VaeIcon.ADD, "新建批量规则",
                VaeDrawHelper.ButtonTone.BRASS, VaeTheme.TEXT_DARK, tip, "前往批量调校工作室创建新规则");

        long enabledCount = rules.batchRules.stream().filter(r -> r.enabled).count();
        String meta = "生效 " + enabledCount + " / 共 " + rules.batchRules.size() + " 条 · 按从上到下顺序依次叠加";
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(meta, Math.max(40, w - 110)),
                x + 104, VaeDrawHelper.centeredTextY(y, 19), VaeTheme.TEXT_MUTED);

        List<BatchRule> list = rules.batchRules;
        int listY = y + 25;
        int listH = Math.max(40, h - 25);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        int rowH = 38;
        int visible = Math.max(1, innerH / rowH);
        scroll = Mth.clamp(scroll, 0, Math.max(0, list.size() - visible));

        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (list.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg, "暂无批量规则，点击左上角「新建批量规则」即可批量平衡一整类装备。",
                    innerX + 8, innerY + 12, VaeTheme.TEXT_MUTED);
        } else {
            boolean hasBar = list.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            int nudgeW = Math.max(28, VaeDrawHelper.textWidth("-0.1") + 7);
            for (int i = 0; i <= visible && (i + scroll) < list.size(); i++) {
                int realIdx = i + scroll;
                BatchRule br = list.get(realIdx);
                int ry = innerY + i * rowH;
                if (ry >= innerY + innerH) break;
                boolean inClip = my >= innerY && my < innerY + innerH;
                int localMy = inClip ? my : -1;
                boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, rowH - 1);
                boolean highlighted = br.id.equals(highlightedBatchId);
                int rowBg = !br.enabled ? VaeTheme.BG_HEADER
                        : highlighted ? VaeTheme.BRASS_SELECTED
                        : rowHov ? VaeTheme.BG_ROW_HOVER
                        : (realIdx % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, rowBg);
                if (highlighted) {
                    gg.fill(innerX, ry, innerX + 2, ry + rowH - 1, VaeTheme.BRASS_FILL);
                }
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);

                int rx = innerX + rowW - 5;
                int by = ry + 10;

                // Safe 2-click delete (muted stone until hovered or armed)
                String delKey = "b_del:" + br.id;
                boolean delArmed = delKey.equals(armedConfirmKey);
                int delW = delArmed ? 46 : 18;
                rx -= delW;
                if (delArmed) {
                    addBtn(gg, mx, localMy, delKey, rx, by, delW, 17, "确认删",
                            VaeDrawHelper.ButtonTone.DANGER_SOLID, VaeTheme.TEXT_DARK);
                    if (VaeDrawHelper.hit(mx, localMy, rx, by, delW, 17)) tip.add("再次点击确认删除这条批量规则");
                } else {
                    boolean delHov = VaeDrawHelper.hit(mx, localMy, rx, by, delW, 17);
                    addIconBtn(gg, mx, localMy, delKey, rx, by, delW, 17, VaeIcon.TRASH, 10,
                            delHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                            delHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, tip, "删除这条规则");
                }

                rx -= 21;
                addIconBtn(gg, mx, localMy, "b_edit:" + br.id, rx, by, 18, 17, VaeIcon.EDIT, 10,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "在批量调校中编辑");

                // Reorder arrows
                rx -= 19;
                boolean canDown = realIdx < list.size() - 1;
                addIconBtnEnabled(gg, mx, localMy, "b_down:" + br.id, rx, by, 16, 17, VaeIcon.ARROW_DOWN, 9,
                        VaeDrawHelper.ButtonTone.STONE, canDown ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED,
                        canDown, tip, "下移优先级");
                rx -= 18;
                boolean canUp = realIdx > 0;
                addIconBtnEnabled(gg, mx, localMy, "b_up:" + br.id, rx, by, 16, 17, VaeIcon.ARROW_UP, 9,
                        VaeDrawHelper.ButtonTone.STONE, canUp ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_DISABLED,
                        canUp, tip, "上移优先级");

                // Clear 3D toggle switch for enable/disable
                rx -= 30;
                boolean togHov = inClip && VaeDrawHelper.hit(mx, localMy, rx, by + 2, 26, 13);
                VaeDrawHelper.drawToggleSwitch(gg, rx, by + 2, 26, 13, br.enabled, VaeTheme.ACCENT_GREEN, togHov);
                hits.add(new HitRect("b_tog:" + br.id, rx - 1, by, 28, 17));
                if (togHov) tip.add(br.enabled ? "生效中 · 点击暂停此规则" : "已暂停 · 点击重新启用");

                BatchAction first = br.actions.isEmpty() ? null : br.actions.get(0);
                boolean isScale = first != null && (first.type == BatchAction.ActionType.SCALE_ATTRIBUTE
                        || first.type == BatchAction.ActionType.SCALE_NBT_PROPERTY);
                if (isScale && rx - innerX > 180) {
                    rx -= nudgeW + 5;
                    addBtn(gg, mx, localMy, "b_plus:" + br.id, rx, by, nudgeW, 17, "+0.1",
                            VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER);
                    if (VaeDrawHelper.hit(mx, localMy, rx, by, nudgeW, 17)) tip.add("快速微调倍率 +0.1");
                    rx -= nudgeW + 3;
                    addBtn(gg, mx, localMy, "b_minus:" + br.id, rx, by, nudgeW, 17, "-0.1",
                            VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER);
                    if (VaeDrawHelper.hit(mx, localMy, rx, by, nudgeW, 17)) tip.add("快速微调倍率 −0.1");
                }

                // Rule title, order, and hit count
                int titleX = innerX + 8;
                String ord = "#" + (realIdx + 1);
                VaeDrawHelper.drawText(gg, ord, titleX, ry + 6, br.enabled ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
                int nameX = titleX + VaeDrawHelper.textWidth(ord) + 6;
                int hitCount = batchMatchCounts.getOrDefault(br.id, 0);
                String hitStr = hitCount + "件";
                int hitW = 13 + VaeDrawHelper.textWidth(hitStr);
                int textMaxW = Math.max(40, rx - nameX - 8);
                String titleTxt = VaeDrawHelper.trim(br.name, Math.max(30, textMaxW - hitW - 6));
                VaeDrawHelper.drawText(gg, titleTxt, nameX, ry + 6, br.enabled ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
                int hx = nameX + VaeDrawHelper.textWidth(titleTxt) + 7;
                if (hx + hitW <= rx - 6) {
                    int hCol = br.enabled ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED;
                    VaeIcon.LAYERS.drawCentered(gg, hx + 4.5f, ry + 10.5f, 8.5f, hCol);
                    VaeDrawHelper.drawText(gg, hitStr, hx + 11, ry + 6, hCol);
                }

                String summary = first == null ? "" : summarizeActionPlain(first);
                if (!br.enabled) summary = "[已暂停] " + summary;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summary, Math.max(20, rx - nameX - 8)),
                        nameX, ry + 21, VaeTheme.TEXT_MUTED);
            }
        }
        screen.disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, list.size(), mx, my);
    }

    private void renderSingleItemsTab(ScaledVaeScreen screen, GuiGraphics gg, VaeRuleSet rules,
                                      int x, int y, int w, int h, int mx, int my, float partialTick, List<String> tip) {
        singleSearchX = x;
        singleSearchY = y;
        singleSearchW = w;
        VaeDrawHelper.drawRecessedWell(gg, singleSearchX, singleSearchY, singleSearchW, 18,
                VaeTheme.BG_INPUT, singleSearchBox.isFocused());
        VaeIcon.SEARCH.drawCentered(gg, singleSearchX + 9.5f, singleSearchY + 9f, 9.5f, VaeTheme.TEXT_MUTED);
        singleSearchBox.setX(singleSearchX + 17);
        singleSearchBox.setY(singleSearchY + 4);
        singleSearchBox.setWidth(Math.max(40, singleSearchW - (singleSearchBox.getValue().isEmpty() ? 22 : 36)));
        singleSearchBox.visible = true;
        singleSearchBox.render(gg, mx, my, partialTick);
        if (!singleSearchBox.getValue().isEmpty()) {
            int clrX = singleSearchX + singleSearchW - 18;
            boolean clrHov = VaeDrawHelper.hit(mx, my, clrX, singleSearchY + 1, 16, 16);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 8f, singleSearchY + 9f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            hits.add(new HitRect("clear_single_search", clrX, singleSearchY + 1, 16, 16));
            if (clrHov) tip.add("清空搜索");
        }

        String query = singleSearchBox.getValue().trim();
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
        scroll = Mth.clamp(scroll, 0, Math.max(0, list.size() - visible));

        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (list.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg,
                    rules.itemRules.isEmpty() ? "暂无单品规则，在「装备编辑」修改并保存后将自动记入此账本。" : "无匹配物品",
                    innerX + 8, innerY + 12, VaeTheme.TEXT_MUTED);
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

                String resetKey = "s_reset:" + r.itemId;
                boolean resetArmed = resetKey.equals(armedConfirmKey);
                int resetW = resetArmed ? 46 : 19;
                int resetX = innerX + rowW - resetW - 5;
                int editW = 46;
                int editX = resetX - editW - 4;
                int textMax = Math.max(40, editX - (innerX + 27) - 6);
                String modName = rl != null ? VaeModMeta.getModDisplayName(rl.getNamespace()) : "";
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(st.getHoverName().getString() + " · " + modName, textMax),
                        innerX + 27, ry + 5, VaeTheme.TEXT_PRIMARY);
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summarizeItemRule(r), textMax),
                        innerX + 27, ry + 18, VaeTheme.BRASS_TEXT);

                // Register reset & edit buttons before row-click so buttons win precedence
                if (resetArmed) {
                    addBtn(gg, mx, localMy, resetKey, resetX, ry + 8, resetW, 17, "确认还原",
                            VaeDrawHelper.ButtonTone.DANGER_SOLID, VaeTheme.TEXT_DARK);
                    if (VaeDrawHelper.hit(mx, localMy, resetX, ry + 8, resetW, 17)) tip.add("再次点击确认恢复原版属性");
                } else {
                    boolean rHov = VaeDrawHelper.hit(mx, localMy, resetX, ry + 8, resetW, 17);
                    addIconBtn(gg, mx, localMy, resetKey, resetX, ry + 8, resetW, 17, VaeIcon.RESET, 10,
                            rHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                            rHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, tip, "还原为原版默认属性");
                }

                addIconLabelBtn(gg, mx, localMy, "s_edit:" + r.itemId, editX, ry + 8, editW, 17, VaeIcon.EDIT, "编辑",
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "在装备编辑工作区打开此物品");

                // Clicking the row body also jumps directly to edit
                if (inClip) {
                    hits.add(new HitRect("s_edit:" + r.itemId, innerX, ry, Math.max(20, editX - innerX), Math.min(rowH - 1, innerY + innerH - ry)));
                }
            }
        }
        screen.disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, list.size(), mx, my);
    }

    private void renderPresetsTab(ScaledVaeScreen screen, GuiGraphics gg, VaeRuleSet rules,
                                  int x, int y, int w, int h, int mx, int my, List<String> tip) {
        int builtInCount = VaeRuleSet.getBuiltInPresets().size();
        List<RulePreset> all = new ArrayList<>(VaeRuleSet.getBuiltInPresets());
        all.addAll(rules.customPresets);

        String targetItemName = host.currentEditorItemName();
        String applyLbl = targetItemName != null && !targetItemName.isBlank()
                ? "套用到「" + VaeDrawHelper.trim(targetItemName, 56) + "」"
                : null;

        VaeDrawHelper.drawRecessedWell(gg, x, y, w, h);
        int innerX = x + 2;
        int innerY = y + 2;
        int innerW = w - 4;
        int innerH = h - 4;
        int rowH = 44;
        int visible = Math.max(1, innerH / rowH);
        scroll = Mth.clamp(scroll, 0, Math.max(0, all.size() - visible));

        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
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

            int rightEdge = innerX + rowW - 6;
            if (!builtIn) {
                String delKey = "p_del:" + p.id;
                boolean delArmed = delKey.equals(armedConfirmKey);
                int delW = delArmed ? 44 : 18;
                rightEdge -= delW;
                if (delArmed) {
                    addBtn(gg, mx, localMy, delKey, rightEdge, ry + 13, delW, 18, "确认删",
                            VaeDrawHelper.ButtonTone.DANGER_SOLID, VaeTheme.TEXT_DARK);
                } else {
                    boolean dHov = VaeDrawHelper.hit(mx, localMy, rightEdge, ry + 13, delW, 18);
                    addIconBtn(gg, mx, localMy, delKey, rightEdge, ry + 13, delW, 18, VaeIcon.TRASH, 10,
                            dHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                            dHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED, tip, "删除自建模板");
                }
                rightEdge -= 5;
            }

            if (applyLbl != null) {
                int applyW = Math.min(118, VaeDrawHelper.textWidth(applyLbl) + 22);
                rightEdge -= applyW;
                addIconLabelBtn(gg, mx, localMy, "p_apply:" + realIdx, rightEdge, ry + 13, applyW, 18,
                        VaeIcon.SPARKLE, applyLbl, VaeDrawHelper.ButtonTone.SELECTED, VaeTheme.BRASS_TEXT,
                        tip, "将此模板套用到当前编辑中的装备并切回编辑页");
                rightEdge -= 6;
            }

            int textMax = Math.max(40, rightEdge - (innerX + 8));
            String trimmedTitle = VaeDrawHelper.trim(p.name, textMax - 20);
            VaeDrawHelper.drawText(gg, trimmedTitle, innerX + 8, ry + 5, VaeTheme.TEXT_PRIMARY);
            int bx = innerX + 14 + VaeDrawHelper.textWidth(trimmedTitle);
            if (bx + 14 <= rightEdge) {
                VaeDrawHelper.drawIconChip(gg, bx, ry + 4,
                        builtIn ? VaeIcon.LOCK : VaeIcon.SPARKLE,
                        builtIn ? VaeTheme.TEXT_MUTED : VaeTheme.BRASS_TEXT);
                if (VaeDrawHelper.hit(mx, localMy, bx, ry + 4, 13, 11)) {
                    tip.add(builtIn ? "内置示范模板" : "玩家自建模板");
                }
            }
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(p.description, textMax), innerX + 8, ry + 17, VaeTheme.TEXT_MUTED);
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(summarizePresetEntries(p), textMax), innerX + 8, ry + 29, VaeTheme.BRASS_TEXT);
        }
        screen.disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, all.size(), mx, my);
    }

    private void renderResetAndBackupsTab(ScaledVaeScreen screen, GuiGraphics gg, List<String> backups,
                                          int x, int y, int w, int h, int mx, int my, List<String> tip) {
        // 1. Safe Backup & Sharing Zone (top)
        VaeIcon.SAVE.drawCentered(gg, x + 5f, y + 5.5f, 9.5f, VaeTheme.ACCENT_GREEN);
        VaeDrawHelper.drawText(gg, "备份与配置分享（安全操作）", x + 14, y, VaeTheme.TEXT_PRIMARY);

        int safeY = y + 14;
        int btnGap = 5;
        int safeBtnW = (w - btnGap * 3) / 4;
        addIconLabelBtn(gg, mx, my, "r_backup", x, safeY, safeBtnW, 19, VaeIcon.SAVE, "创建快照",
                VaeDrawHelper.ButtonTone.SUCCESS, VaeTheme.ACCENT_GREEN, tip, "立即保存一份当前规则快照");
        addIconLabelBtn(gg, mx, my, "r_copy_json", x + (safeBtnW + btnGap), safeY, safeBtnW, 19, VaeIcon.COPY, "复制 JSON",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, tip, "复制全部规则 JSON 到剪贴板分享给好友");
        addIconLabelBtn(gg, mx, my, "r_import_json", x + (safeBtnW + btnGap) * 2, safeY, safeBtnW, 19, VaeIcon.DOWNLOAD, "导入 JSON",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER, tip, "从剪贴板导入规则 JSON（自动先备份）");
        int exportX = x + (safeBtnW + btnGap) * 3;
        addIconLabelBtn(gg, mx, my, "r_export", exportX, safeY, x + w - exportX, 19, VaeIcon.UPLOAD, "导出全局",
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.BRASS_TEXT, tip, "导出到 config/vae/rules.json 作为整合包默认配置");

        // 2. Danger Reset Zone pinned cleanly at the bottom (isolated from safe controls!)
        int dangerBoxH = 44;
        int dangerY = y + h - dangerBoxH;
        VaeDrawHelper.drawRecessedWell(gg, x, dangerY, w, dangerBoxH, VaeTheme.BG_DANGER, false);
        VaeIcon.WARNING.drawCentered(gg, x + 10f, dangerY + 9f, 9.5f, VaeTheme.ACCENT_RED);
        VaeDrawHelper.drawText(gg, "危险重置区（执行前自动创建快照备份）", x + 19, dangerY + 4, VaeTheme.ACCENT_RED);

        int ctrlY = dangerY + 20;
        int resetAllW = Math.min(110, w * 28 / 100);
        int modAreaW = w - resetAllW - 22;
        boolean modResetArmed = "r_mod_go".equals(armedConfirmKey);
        int modGoW = modResetArmed ? 66 : 64;
        int modPickW = Math.max(54, modAreaW - modGoW - 4);
        String modTxt = selectedResetMod.isEmpty() ? "无可重置模组" : VaeModMeta.getModDisplayName(selectedResetMod);
        modPickBox = new HitRect("r_mod_pick", x + 8, ctrlY, modPickW, 18);
        boolean modHov = VaeDrawHelper.hit(mx, my, modPickBox.x, modPickBox.y, modPickBox.w, modPickBox.h);
        VaeDrawHelper.drawDropdownButton(gg, modPickBox.x, modPickBox.y, modPickBox.w, modPickBox.h, null, modTxt,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, modHov, !selectedResetMod.isEmpty());
        hits.add(modPickBox);

        addIconLabelBtn(gg, mx, my, "r_mod_go", x + 8 + modPickW + 4, ctrlY, modGoW, 18,
                modResetArmed ? VaeIcon.WARNING : VaeIcon.RESET,
                modResetArmed ? "确认重置" : "按模组重置",
                modResetArmed ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.WARNING,
                modResetArmed ? VaeTheme.TEXT_DARK : (selectedResetMod.isEmpty() ? VaeTheme.TEXT_DISABLED : VaeTheme.ACCENT_GOLD),
                tip, "仅清空选中模组下的规则（保留其他模组）");

        boolean fullResetArmed = "r_all".equals(armedConfirmKey);
        addIconLabelBtn(gg, mx, my, "r_all", x + w - resetAllW - 8, ctrlY, resetAllW, 18,
                fullResetArmed ? VaeIcon.WARNING : VaeIcon.TRASH,
                fullResetArmed ? "确认清空全部" : "清空全部规则",
                fullResetArmed ? VaeDrawHelper.ButtonTone.DANGER_SOLID : VaeDrawHelper.ButtonTone.DANGER,
                fullResetArmed ? VaeTheme.TEXT_DARK : VaeTheme.ACCENT_RED,
                tip, "恢复全服/全存档至原版（自动先备份）");

        // 3. History Backups List (occupies middle space cleanly)
        int listHeaderY = safeY + 26;
        VaeDrawHelper.drawGrooveH(gg, x, listHeaderY - 4, w);
        VaeIcon.CLOCK.drawCentered(gg, x + 5f, listHeaderY + 6f, 9.5f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "历史备份快照 (" + backups.size() + ")", x + 14, listHeaderY + 1, VaeTheme.TEXT_PRIMARY);

        int listY = listHeaderY + 15;
        int listH = Math.max(36, dangerY - listY - 8);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;
        int rowH = 24;
        int visible = Math.max(1, innerH / rowH);
        scroll = Mth.clamp(scroll, 0, Math.max(0, backups.size() - visible));

        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (backups.isEmpty()) {
            listScrollbar.reset();
            VaeDrawHelper.drawText(gg, "暂无备份快照，点上方「创建快照」即可手动存档。", innerX + 8, innerY + 8, VaeTheme.TEXT_MUTED);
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

                String restoreKey = "r_restore:" + fn;
                boolean restoreArmed = restoreKey.equals(armedConfirmKey);
                int btnW = restoreArmed ? 54 : 46;
                int btnX = innerX + rowW - btnW - 5;
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(fn, Math.max(40, btnX - (innerX + 8) - 6)),
                        innerX + 8, ry + 7, VaeTheme.TEXT_PRIMARY);
                addIconLabelBtn(gg, mx, localMy, restoreKey, btnX, ry + 3, btnW, 17,
                        restoreArmed ? VaeIcon.CHECK : VaeIcon.RESET,
                        restoreArmed ? "确认" : "恢复",
                        restoreArmed ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                        restoreArmed ? VaeTheme.TEXT_DARK : VaeTheme.BRASS_TEXT,
                        tip, restoreArmed ? "再次点击确认从此快照恢复" : "恢复此备份快照");
            }
        }
        screen.disableScaledScissor(gg);
        listScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, scroll, visible, backups.size(), mx, my);
    }

    private String summarizeActionPlain(BatchAction a) {
        if (a.isNbtAction()) {
            if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(a.adapterId)
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(a.nbtPropertyKey)) {
                return formatSpellRuleSummary(a.stringValue);
            }
            if (ApotheosisCompatAdapter.ADAPTER_ID.equals(a.adapterId)
                    && ApotheosisCompatAdapter.PROP_SOCKETS.equals(a.nbtPropertyKey)) {
                int v = (int) Math.round(a.value);
                if ("ADD".equalsIgnoreCase(a.stringValue)) {
                    return "「神化宝石插槽」" + (v >= 0 ? "+" : "") + v + " 孔";
                }
                return "「神化宝石插槽」设为 " + ApotheosisRuleData.clampSockets(v) + " 孔";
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
                } else if (ApotheosisCompatAdapter.ADAPTER_ID.equals(nr.adapterId)
                        && ApotheosisCompatAdapter.PROP_SOCKETS.equals(nr.propertyKey)) {
                    int v = (int) Math.round(nr.numericValue);
                    parts.add("ADD".equalsIgnoreCase(nr.mode)
                            ? "神化插槽" + (v >= 0 ? "+" : "") + v + "孔"
                            : "神化" + ApotheosisRuleData.clampSockets(v) + "孔");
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
            if (EnchantmentCompatAdapter.ADAPTER_ID.equals(nr.adapterId)
                    && EnchantmentCompatAdapter.PROP_ENCHANTMENTS.equals(nr.propertyKey)) {
                parts.add(formatEnchantRuleSummary(nr.stringValue));
            } else if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(nr.adapterId)
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(nr.propertyKey)) {
                parts.add(formatSpellRuleSummary(nr.stringValue));
            } else if (ApotheosisCompatAdapter.ADAPTER_ID.equals(nr.adapterId)) {
                parts.add(formatApothRuleSummary(nr));
            } else {
                parts.add(VaeModMeta.getNbtDisplayName(nr.adapterId, nr.propertyKey));
            }
        }
        return parts.isEmpty() ? "空模板" : String.join(" · ", parts);
    }

    private static String formatApothRuleSummary(NbtPropertyRule nr) {
        if (ApotheosisCompatAdapter.PROP_SOCKETS.equals(nr.propertyKey)) {
            int v = (int) Math.round(nr.numericValue);
            return "ADD".equalsIgnoreCase(nr.mode)
                    ? "神化插槽" + (v >= 0 ? "+" : "") + v + "孔"
                    : "神化" + ApotheosisRuleData.clampSockets(v) + "孔";
        }
        ApotheosisRuleData d = ApotheosisRuleData.fromJson(nr.stringValue);
        if (d == null) return "神化配置";
        if (d.gemItemMode) {
            return "宝石: " + ApotheosisBridge.getGemDisplayName(d.gemItemId, d.rarityId);
        }
        List<String> bits = new ArrayList<>();
        if (!d.rarityId.isEmpty()) bits.add(ApotheosisBridge.getRarityDisplayName(d.rarityId));
        if (!d.affixes.isEmpty()) bits.add(d.affixes.size() + "词条");
        if (!d.gems.isEmpty()) bits.add(d.gems.size() + "宝石");
        return bits.isEmpty() ? "清空神化" : "神化: " + String.join("·", bits);
    }

    private static String formatEnchantRuleSummary(String json) {
        EnchantmentRuleData d = EnchantmentRuleData.fromJson(json);
        if (d == null) return "附魔配置";
        if (d.enchantments.isEmpty()) return "清空附魔";
        var first = d.enchantments.get(0);
        String firstName = EnchantmentBridge.getDisplayName(first.enchantmentId) + " "
                + EnchantmentRuleData.formatLevel(first.level);
        if (d.enchantments.size() == 1) return "附魔: " + firstName;
        return "附魔: " + firstName + " 等" + d.enchantments.size() + "项";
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
                if (d.clearContainer || d.spells == null || d.spells.isEmpty()) yield "清空绑定法术";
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
        addIconBtnEnabled(gg, mx, my, id, x, y, w, h, icon, iconSize, tone, fg, true, tip, help);
    }

    private void addIconBtnEnabled(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                                   VaeIcon icon, int iconSize, VaeDrawHelper.ButtonTone tone, int fg,
                                   boolean enabled, List<String> tip, String help) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawIconButton(gg, x, y, w, h, icon, iconSize, tone, fg, hov && enabled, enabled);
        if (enabled) hits.add(new HitRect(id, x, y, w, h));
        if (hov && help != null && !help.isBlank()) tip.add(help);
    }

    private void addIconLabelBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                                 VaeIcon icon, String label, VaeDrawHelper.ButtonTone tone, int fg, List<String> tip, String help) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        boolean enabled = fg != VaeTheme.TEXT_DISABLED;
        VaeDrawHelper.drawIconLabelButton(gg, x, y, w, h, icon, label, tone, fg, hov && enabled, enabled);
        if (enabled) hits.add(new HitRect(id, x, y, w, h));
        if (hov && help != null && !help.isBlank()) tip.add(help);
    }

    private void nudgeBatchScale(VaeRuleSet rules, String id, double delta) {
        for (BatchRule br : rules.batchRules) {
            if (!br.id.equals(id) || br.actions.isEmpty()) continue;
            BatchRule copy = br.copy();
            BatchAction a = copy.actions.get(0);
            a.value = Math.max(0.1, Math.round((a.value + delta) * 100.0) / 100.0);
            VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.UPSERT, copy.id, copy));
            return;
        }
    }

    private boolean armOrConfirm(String key) {
        if (key.equals(armedConfirmKey)) {
            armedConfirmKey = "";
            return true;
        }
        armedConfirmKey = key;
        return false;
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (listScrollbar.mouseClicked(mx, my, button, s -> scroll = s)) {
            return true;
        }
        if (tab == 1 && singleSearchBox != null && singleSearchBox.visible) {
            if (button == 0 && !singleSearchBox.getValue().isEmpty()
                    && VaeDrawHelper.hit(mx, my, singleSearchX + singleSearchW - 18, singleSearchY + 1, 16, 16)) {
                singleSearchBox.setValue("");
                singleSearchBox.setFocused(true);
                return true;
            }
            if (VaeDrawHelper.hit(mx, my, singleSearchX, singleSearchY, singleSearchW, 18)) {
                singleSearchBox.setFocused(true);
                singleSearchBox.mouseClicked(mx, my, button);
                return true;
            }
            singleSearchBox.setFocused(false);
        }

        if (button != 0) return false;
        VaeRuleSet rules = RuleEngine.getInstance().getRuleSet();
        Minecraft mc = Minecraft.getInstance();
        for (HitRect h : hits) {
            if (!VaeDrawHelper.hit(mx, my, h.x, h.y, h.w, h.h)) continue;
            highlightedBatchId = "";
            if (h.id.startsWith("tab:")) {
                selectTab(Integer.parseInt(h.id.substring(4)));
                return true;
            }
            if ("new_batch".equals(h.id)) {
                armedConfirmKey = "";
                host.openBatchForNew();
                return true;
            }
            if (h.id.startsWith("b_del:")) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.DELETE, h.id.substring(6), null));
                }
                return true;
            }
            if (h.id.startsWith("b_edit:")) {
                armedConfirmKey = "";
                String id = h.id.substring(7);
                for (BatchRule br : rules.batchRules) {
                    if (br.id.equals(id)) {
                        host.openBatchForEdit(br);
                        break;
                    }
                }
                return true;
            }
            if (h.id.startsWith("b_tog:")) {
                armedConfirmKey = "";
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.TOGGLE, h.id.substring(6), null));
                return true;
            }
            if (h.id.startsWith("b_up:")) {
                armedConfirmKey = "";
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.MOVE_UP, h.id.substring(5), null));
                return true;
            }
            if (h.id.startsWith("b_down:")) {
                armedConfirmKey = "";
                VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.MOVE_DOWN, h.id.substring(7), null));
                return true;
            }
            if (h.id.startsWith("b_plus:")) {
                armedConfirmKey = "";
                nudgeBatchScale(rules, h.id.substring(7), 0.1);
                return true;
            }
            if (h.id.startsWith("b_minus:")) {
                armedConfirmKey = "";
                nudgeBatchScale(rules, h.id.substring(8), -0.1);
                return true;
            }
            if (h.id.startsWith("s_edit:")) {
                armedConfirmKey = "";
                ResourceLocation rl = ResourceLocation.tryParse(h.id.substring(7));
                Item item = rl != null ? ForgeRegistries.ITEMS.getValue(rl) : null;
                if (item != null) host.openItemInEditor(item);
                return true;
            }
            if (h.id.startsWith("s_reset:")) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_SINGLE_ITEM, h.id.substring(8)));
                }
                return true;
            }
            if (h.id.startsWith("p_apply:")) {
                armedConfirmKey = "";
                int idx = Integer.parseInt(h.id.substring(8));
                List<RulePreset> all = new ArrayList<>(VaeRuleSet.getBuiltInPresets());
                all.addAll(rules.customPresets);
                if (idx >= 0 && idx < all.size()) {
                    host.applyPresetToCurrentItem(all.get(idx));
                }
                return true;
            }
            if (h.id.startsWith("p_del:")) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.DELETE_PRESET, h.id.substring(6)));
                }
                return true;
            }
            if ("r_mod_pick".equals(h.id) && !modifiedModCounts.isEmpty() && modPickBox != null) {
                armedConfirmKey = "";
                List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modifiedModCounts, "", false);
                dropdown.open(modPickBox.x, modPickBox.y, modPickBox.w, modPickBox.h, host.screenWidth(), host.screenHeight(),
                        true, "搜索模组…", opts, List.of(), "", selectedResetMod, picked -> selectedResetMod = picked);
                return true;
            }
            if ("r_mod_go".equals(h.id) && !selectedResetMod.isEmpty()) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_BY_MOD, selectedResetMod));
                }
                return true;
            }
            if ("r_all".equals(h.id)) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESET_ALL, ""));
                }
                return true;
            }
            if ("r_export".equals(h.id)) {
                armedConfirmKey = "";
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.EXPORT_GLOBAL, ""));
                return true;
            }
            if ("r_backup".equals(h.id)) {
                armedConfirmKey = "";
                VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.CREATE_BACKUP, "manual"));
                return true;
            }
            if ("r_copy_json".equals(h.id)) {
                armedConfirmKey = "";
                mc.keyboardHandler.setClipboard(rules.toJson());
                ClientRuleState.showToast("已复制当前全部规则 JSON 到剪贴板");
                return true;
            }
            if ("r_import_json".equals(h.id)) {
                armedConfirmKey = "";
                String clip = mc.keyboardHandler.getClipboard();
                if (clip == null || clip.isBlank()) {
                    ClientRuleState.showToast("剪贴板为空，请先复制规则 JSON");
                } else if (clip.length() > 130000) {
                    ClientRuleState.showToast("剪贴板内容过大，请通过 config/vae/rules.json 导入");
                } else {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.IMPORT_RULES_JSON, clip));
                }
                return true;
            }
            if (h.id.startsWith("r_restore:")) {
                if (armOrConfirm(h.id)) {
                    VaeNetwork.sendToServer(new ResetRulesC2SPacket(ResetRulesC2SPacket.Action.RESTORE_BACKUP, h.id.substring(10)));
                }
                return true;
            }
        }
        armedConfirmKey = "";
        return false;
    }

    boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (listScrollbar.mouseDragged(my, s -> scroll = s)) return true;
        return false;
    }

    void mouseReleased() {
        dropdown.mouseReleased();
        listScrollbar.mouseReleased();
    }

    boolean mouseScrolled(double mx, double my, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        scroll = Math.max(0, scroll - (int) Math.signum(delta));
        return true;
    }

    void tick() {
        if (tab == 1 && singleSearchBox != null && singleSearchBox.isFocused()) {
            singleSearchBox.tick();
        }
    }

    boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown.isOpen()) return dropdown.keyPressed(keyCode, scanCode, modifiers);
        if (tab == 1 && singleSearchBox != null && singleSearchBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                singleSearchBox.setFocused(false);
                return true;
            }
            return singleSearchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !armedConfirmKey.isEmpty()) {
            armedConfirmKey = "";
            return true;
        }
        return false;
    }

    boolean charTyped(char codePoint, int modifiers) {
        if (dropdown.isOpen()) return dropdown.charTyped(codePoint, modifiers);
        if (tab == 1 && singleSearchBox != null && singleSearchBox.isFocused()) {
            return singleSearchBox.charTyped(codePoint, modifiers);
        }
        return false;
    }

    private record HitRect(String id, int x, int y, int w, int h) {
    }
}

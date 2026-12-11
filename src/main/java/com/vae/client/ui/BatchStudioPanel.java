package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.client.ClientRuleState;
import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData;
import com.vae.compat.slashblade.SlashBladeCompatAdapter;
import com.vae.engine.BatchPreviewEngine;
import com.vae.engine.ItemClassifier;
import com.vae.model.AttributeOperationMode;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ScaleBasis;
import com.vae.model.SlotTarget;
import com.vae.network.ApplyBatchRuleC2SPacket;
import com.vae.network.VaeNetwork;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Live Split-Pane Batch Studio:
 * - Left pane: Scope selection and Action configuration (all visible in one flow)
 * - Right pane: Always-live Matched Items & Before->After Diff Preview with per-item exclude/restore
 * - Bottom bar: Auto-updating editable Rule Name + Reset/Cancel + primary Apply CTA
 *
 * Replaces the blind 4-step wizard with immediate cause-and-effect feedback.
 */
final class BatchStudioPanel {
    interface Host {
        Screen asScreen();
        int screenWidth();
        int screenHeight();
        void onBatchSubmitted(String ruleId, boolean wasEditing);
        void onCancelEdit();
    }

    private static final int FOOTER_H = 34;
    private static final int PREVIEW_ROW_H = 26;
    private static final String[][] CATEGORIES = {
            {ItemClassifier.CAT_MELEE_ALL, "全部近战"},
            {ItemClassifier.CAT_MELEE_SWORD, "剑 / 刀类"},
            {ItemClassifier.CAT_MELEE_AXE, "斧 / 重武"},
            {ItemClassifier.CAT_RANGED, "远程武器"},
            {ItemClassifier.CAT_MAGIC, "法术装备"},
            {ItemClassifier.CAT_ARMOR_ALL, "全部护甲"},
            {ItemClassifier.CAT_ARMOR_HEAD, "头盔"},
            {ItemClassifier.CAT_ARMOR_CHEST, "胸甲"},
            {ItemClassifier.CAT_ARMOR_LEGS, "护腿"},
            {ItemClassifier.CAT_ARMOR_FEET, "靴子"},
            {ItemClassifier.CAT_CURIOS_ALL, "饰品"},
            {ItemClassifier.CAT_TOOLS, "工具盾牌"},
            {ItemClassifier.CAT_FOOD, "食物料理"},
            {ItemClassifier.CAT_POTION, "药水魔药"},
            {ItemClassifier.CAT_MATERIAL, "合成材料"},
            {ItemClassifier.CAT_BLOCK, "建筑方块"}
    };

    private final Host host;
    private BatchRule draft;
    private BatchAction action;
    private boolean editingExisting;
    private boolean userEditedName;

    private boolean advancedFiltersOpen = false;
    private boolean narrowShowPreview = false;
    private String selectedMod = "";

    private final Map<String, Integer> modCounts = new LinkedHashMap<>();
    private final List<String> slotOptions = new ArrayList<>();
    private final List<NbtPropertyDef> availableNbtDefs = new ArrayList<>();
    private boolean optionsLoaded = false;

    private VaeEditBox valueInput;
    private VaeEditBox tagInput;
    private VaeEditBox attrMinInput;
    private VaeEditBox attrMaxInput;
    private VaeEditBox previewSearchBox;
    private VaeEditBox ruleNameInput;
    @Nullable
    private VaeEditBox focusedBox;
    private boolean suppressNameResponder = false;
    private boolean suppressValueResponder = false;

    private BatchPreviewEngine.PreviewSummary previewSummary = new BatchPreviewEngine.PreviewSummary(0, List.of());
    private boolean previewDirty = true;
    private long previewRefreshAtMs = 0L;

    private int leftScrollPx = 0;
    private int leftContentH = 250;
    private int previewScroll = 0;
    private final VaeScrollbar leftScrollbar = new VaeScrollbar();
    private final VaeScrollbar previewScrollbar = new VaeScrollbar();
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();

    private final List<HitBox> hits = new ArrayList<>();
    private HitBox modBtnBox;
    private HitBox slotBtnBox;
    private HitBox nbtBtnBox;
    private int lastLeftX, lastLeftY, lastLeftW, lastLeftH;
    private int lastRightX, lastRightY, lastRightW, lastRightH;
    private int previewSearchX, previewSearchY, previewSearchW;
    private int nameBoxX, nameBoxY, nameBoxW;

    BatchStudioPanel(Host host) {
        this.host = host;
        resetDraft(null);
    }

    boolean isEditingExisting() {
        return editingExisting;
    }

    boolean isDropdownOpen() {
        return dropdown.isOpen();
    }

    void closePopups() {
        dropdown.close();
    }

    void resetDraft(@Nullable BatchRule existingToEdit) {
        dropdown.close();
        if (existingToEdit != null) {
            this.draft = existingToEdit.copy();
            if (this.draft.selector.categories.remove(ItemClassifier.CAT_RANGED_MAGIC)) {
                if (!this.draft.selector.categories.contains(ItemClassifier.CAT_RANGED)) {
                    this.draft.selector.categories.add(ItemClassifier.CAT_RANGED);
                }
                if (!this.draft.selector.categories.contains(ItemClassifier.CAT_MAGIC)) {
                    this.draft.selector.categories.add(ItemClassifier.CAT_MAGIC);
                }
            }
            if (this.draft.actions.isEmpty()) this.draft.actions.add(new BatchAction());
            this.action = this.draft.actions.get(0);
            this.selectedMod = !this.draft.selector.modIds.isEmpty() ? this.draft.selector.modIds.get(0) : "";
            this.advancedFiltersOpen = !this.draft.selector.tags.isEmpty()
                    || (this.draft.selector.requiredAttributeId != null && !this.draft.selector.requiredAttributeId.isBlank());
            this.editingExisting = true;
            this.userEditedName = this.draft.name != null && !this.draft.name.isBlank();
        } else {
            this.draft = new BatchRule();
            this.draft.selector.categories.add(ItemClassifier.CAT_MELEE_SWORD);
            this.action = new BatchAction();
            this.action.type = BatchAction.ActionType.SCALE_ATTRIBUTE;
            this.action.attributeId = "minecraft:generic.attack_damage";
            this.action.value = 1.5;
            this.draft.actions.add(this.action);
            this.selectedMod = "";
            this.advancedFiltersOpen = false;
            this.editingExisting = false;
            this.userEditedName = false;
            this.draft.name = generateSmartRuleName();
        }
        this.leftScrollPx = 0;
        this.previewScroll = 0;
        ensureWidgets();
        syncAllInputBoxesFromModel();
        markPreviewDirty(true);
    }

    void onActivated() {
        ensureOptions();
        ensureWidgets();
        syncAllInputBoxesFromModel();
        markPreviewDirty(true);
    }

    private void ensureOptions() {
        if (optionsLoaded) return;
        optionsLoaded = true;

        modCounts.clear();
        for (ResourceLocation rl : ForgeRegistries.ITEMS.getKeys()) {
            if ("minecraft".equals(rl.getNamespace()) && "air".equals(rl.getPath())) continue;
            modCounts.merge(rl.getNamespace(), 1, Integer::sum);
        }

        slotOptions.clear();
        slotOptions.add(SlotTarget.AUTO);
        for (EquipmentSlot eq : EquipmentSlot.values()) slotOptions.add(SlotTarget.ofVanilla(eq).getId());
        for (String curio : CuriosBridge.getAllRegisteredSlotIds()) slotOptions.add(SlotTarget.ofCurio(curio).getId());

        availableNbtDefs.clear();
        for (INbtCompatAdapter adapter : CompatManager.getInstance().getActiveAdapters()) {
            if (adapter instanceof SlashBladeCompatAdapter slashBlade) {
                availableNbtDefs.addAll(slashBlade.getGlobalProperties());
            } else {
                adapter.getPropertiesFor(new ItemStack(Items.DIAMOND_SWORD)).stream()
                        .filter(def -> !adapter.isInstanceOnly(def.key()))
                        .forEach(availableNbtDefs::add);
            }
        }
        INbtCompatAdapter ironsAdapter = CompatManager.getInstance().getAdapter(IronsSpellbooksCompatAdapter.ADAPTER_ID);
        if (ironsAdapter != null && ironsAdapter.isAvailable()) {
            NbtPropertyDef bindDef = ironsAdapter.findPropertyDef(IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS);
            if (bindDef != null) availableNbtDefs.add(bindDef);
        }
        INbtCompatAdapter apothAdapter = CompatManager.getInstance().getAdapter(ApotheosisCompatAdapter.ADAPTER_ID);
        if (apothAdapter != null && apothAdapter.isAvailable()) {
            NbtPropertyDef sockDef = apothAdapter.findPropertyDef(ApotheosisCompatAdapter.PROP_SOCKETS);
            if (sockDef != null) availableNbtDefs.add(sockDef);
        }
        addCompatNbtShortcut("irons_spellbooks", "max_spells", "铁魔法 · 法术书最大槽位", 1, 15, 1, NbtPropertyDef.ValueType.INT);
    }

    private void addCompatNbtShortcut(String adapterId, String key, String name, double min, double max, double step, NbtPropertyDef.ValueType type) {
        INbtCompatAdapter a = CompatManager.getInstance().getAdapter(adapterId);
        if (a == null || !a.isAvailable()) return;
        for (NbtPropertyDef existing : availableNbtDefs) {
            if (existing.adapterId().equals(adapterId) && existing.key().equals(key)) return;
        }
        availableNbtDefs.add(new NbtPropertyDef(adapterId, key, name, name, type, min, max, step, adapterId, VaeTheme.ACCENT_PURPLE, true, List.of()));
    }

    private void ensureWidgets() {
        if (valueInput == null) {
            valueInput = new VaeEditBox(0, 0, 72, 18, Component.literal("数值"));
            valueInput.setMaxLength(32);
            valueInput.setResponder(s -> {
                if (suppressValueResponder) return;
                double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                if (!Double.isFinite(v)) return;
                if (isPercentInputActive()) {
                    AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(action.attributeId);
                    action.value = sem.fromDisplayValue(v, action.operation);
                } else {
                    action.value = v;
                }
                refreshAutoName();
                markPreviewDirty(false);
            });
        }
        if (attrMinInput == null) {
            attrMinInput = new VaeEditBox(0, 0, 56, 16, Component.literal("最小值"));
            attrMinInput.setHint(Component.literal("≥最小").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            attrMinInput.setResponder(s -> {
                double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                draft.selector.minAttributeValue = Double.isFinite(v) ? v : null;
                markPreviewDirty(false);
            });
        }
        if (attrMaxInput == null) {
            attrMaxInput = new VaeEditBox(0, 0, 56, 16, Component.literal("最大值"));
            attrMaxInput.setHint(Component.literal("≤最大").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            attrMaxInput.setResponder(s -> {
                double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                draft.selector.maxAttributeValue = Double.isFinite(v) ? v : null;
                markPreviewDirty(false);
            });
        }
        if (tagInput == null) {
            tagInput = new VaeEditBox(0, 0, 120, 16, Component.literal("标签"));
            tagInput.setHint(Component.literal("如 forge:tools/swords").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            tagInput.setResponder(s -> {
                draft.selector.tags.clear();
                if (s != null && !s.isBlank()) {
                    for (String part : s.split("[,\\s]+")) {
                        if (!part.isBlank()) draft.selector.tags.add(part.trim());
                    }
                }
                markPreviewDirty(false);
            });
        }
        if (previewSearchBox == null) {
            previewSearchBox = new VaeEditBox(0, 0, 100, 16, Component.literal("筛选预览"));
            previewSearchBox.setFrameVisible(false);
            previewSearchBox.setHint(Component.literal("筛选命中物品…").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            previewSearchBox.setResponder(s -> previewScroll = 0);
        }
        if (ruleNameInput == null) {
            ruleNameInput = new VaeEditBox(0, 0, 180, 19, Component.literal("规则名称"));
            ruleNameInput.setMaxLength(96);
            ruleNameInput.setHint(Component.literal("规则名称（自动生成，可改写）").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            ruleNameInput.setResponder(s -> {
                if (suppressNameResponder) return;
                draft.name = s;
                userEditedName = s != null && !s.isBlank();
            });
        }
    }

    private void syncAllInputBoxesFromModel() {
        syncValueInput();
        suppressNameResponder = true;
        if (ruleNameInput != null) {
            ruleNameInput.setValue(draft.name != null ? draft.name : "");
        }
        suppressNameResponder = false;
        if (attrMinInput != null) {
            attrMinInput.setValue(draft.selector.minAttributeValue != null
                    ? AttributeSemantic.formatCompact(draft.selector.minAttributeValue) : "");
        }
        if (attrMaxInput != null) {
            attrMaxInput.setValue(draft.selector.maxAttributeValue != null
                    ? AttributeSemantic.formatCompact(draft.selector.maxAttributeValue) : "");
        }
        if (tagInput != null) {
            tagInput.setValue(!draft.selector.tags.isEmpty() ? String.join(", ", draft.selector.tags) : "");
        }
    }

    private void syncValueInput() {
        if (valueInput == null) return;
        boolean hide = action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE
                || isBooleanNbtActive()
                || isSpellBindingNbtActive();
        valueInput.visible = !hide;
        valueInput.active = !hide;
        if (!hide) {
            suppressValueResponder = true;
            valueInput.setValue(formatActionInputValue());
            suppressValueResponder = false;
        } else if (focusedBox == valueInput) {
            setFocusedBox(null);
        }
    }

    private void refreshAutoName() {
        if (userEditedName) return;
        draft.name = generateSmartRuleName();
        if (ruleNameInput != null) {
            suppressNameResponder = true;
            ruleNameInput.setValue(draft.name);
            suppressNameResponder = false;
        }
    }

    private void markPreviewDirty(boolean immediate) {
        previewDirty = true;
        previewRefreshAtMs = immediate ? 0L : System.currentTimeMillis() + 90L;
    }

    private void flushPreviewIfNeeded() {
        if (!previewDirty) return;
        if (previewRefreshAtMs > 0L && System.currentTimeMillis() < previewRefreshAtMs) return;
        previewDirty = false;
        previewSummary = BatchPreviewEngine.preview(draft, 200);
    }

    private void setFocusedBox(@Nullable VaeEditBox box) {
        if (focusedBox != null && focusedBox != box) {
            focusedBox.setFocused(false);
        }
        focusedBox = box;
        if (focusedBox != null) {
            focusedBox.setFocused(true);
        }
    }

    @Nullable
    private NbtPropertyDef currentNbtDef() {
        for (NbtPropertyDef d : availableNbtDefs) {
            if (d.adapterId().equals(action.adapterId) && d.key().equals(action.nbtPropertyKey)) {
                return d;
            }
        }
        return availableNbtDefs.isEmpty() ? null : availableNbtDefs.get(0);
    }

    private boolean isNbtAction() {
        return action.type == BatchAction.ActionType.SET_NBT_PROPERTY
                || action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
    }

    private boolean isSpellBindingNbtActive() {
        return action.type == BatchAction.ActionType.SET_NBT_PROPERTY
                && IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(action.adapterId)
                && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(action.nbtPropertyKey);
    }

    private boolean isApothSocketsNbtActive() {
        return action.type == BatchAction.ActionType.SET_NBT_PROPERTY
                && ApotheosisCompatAdapter.ADAPTER_ID.equals(action.adapterId)
                && ApotheosisCompatAdapter.PROP_SOCKETS.equals(action.nbtPropertyKey);
    }

    private SpellBindingRuleData ensureSpellBindingData() {
        SpellBindingRuleData data = SpellBindingRuleData.fromJson(action.stringValue);
        if (data == null || data.op == null
                || (!SpellBindingRuleData.MODE_ADD_SPELL.equals(data.op)
                && !SpellBindingRuleData.MODE_REMOVE_SPELL.equals(data.op))) {
            String defaultSpell = "";
            List<IronsSpellbooksBridge.SpellInfo> spells = IronsSpellbooksBridge.getAllSpells();
            if (!spells.isEmpty()) defaultSpell = spells.get(0).id();
            data = SpellBindingRuleData.addSpell(defaultSpell, 1, true, true);
            action.stringValue = data.toJson();
        }
        return data;
    }

    private String formatSpellBindingSummary() {
        SpellBindingRuleData d = SpellBindingRuleData.fromJson(action.stringValue);
        if (d == null || d.spellId == null || d.spellId.isBlank()) return "未选择法术";
        String name = IronsSpellbooksBridge.getSpellDisplayName(d.spellId);
        if (SpellBindingRuleData.MODE_REMOVE_SPELL.equals(d.op)) {
            return "移除法术 " + name;
        }
        return "绑定法术 " + name + " Lv." + Math.max(1, d.level);
    }

    private boolean isBooleanNbtActive() {
        if (!isNbtAction() || isSpellBindingNbtActive()) return false;
        NbtPropertyDef def = currentNbtDef();
        return def != null && def.valueType() == NbtPropertyDef.ValueType.BOOLEAN;
    }

    private boolean isPercentInputActive() {
        if (isNbtAction()) return false;
        if (action.type == BatchAction.ActionType.SCALE_ATTRIBUTE || action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE) {
            return false;
        }
        if ("*".equals(action.attributeId)) return false;
        AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(action.attributeId);
        if (sem.playerBaseOffset() != 0.0 && action.operation == AttributeOperationMode.ADDITION) return false;
        return sem.showsAsPercent(action.operation);
    }

    private String formatActionInputValue() {
        if (isPercentInputActive()) {
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(action.attributeId);
            return AttributeSemantic.formatCompact(sem.toDisplayValue(action.value, action.operation));
        }
        return AttributeSemantic.formatCompact(action.value);
    }

    private int effectiveMatchedCount() {
        int excludedInPreview = 0;
        for (BatchPreviewEngine.ItemDiffRow r : previewSummary.rows()) {
            if (draft.selector.blacklistItems.contains(r.itemId())) excludedInPreview++;
        }
        return Math.max(0, previewSummary.totalMatched() - excludedInPreview);
    }

    private String generateSmartRuleName() {
        String modDisplay = selectedMod.isEmpty() ? "" : VaeModMeta.getModDisplayName(selectedMod);
        String scope = draft.selector.matchAllItems
                ? (modDisplay.isEmpty() ? "全部物品" : modDisplay + "·全部物品")
                : (!draft.selector.categories.isEmpty()
                ? ItemClassifier.getCategoryDisplayName(draft.selector.categories.get(0))
                : (!modDisplay.isEmpty() ? modDisplay + "物品" : "筛选物品"));
        if (!draft.selector.matchAllItems && !modDisplay.isEmpty() && !draft.selector.categories.isEmpty()) {
            scope = modDisplay + "·" + scope;
        }

        if (isNbtAction()) {
            if (isSpellBindingNbtActive()) {
                return scope + " · " + formatSpellBindingSummary();
            }
            if (isApothSocketsNbtActive()) {
                int v = (int) Math.round(action.value);
                if ("ADD".equalsIgnoreCase(action.stringValue)) {
                    return scope + " · 神化插槽 " + (v >= 0 ? "+" : "") + v + "孔";
                }
                return scope + " · 神化插槽 " + ApotheosisRuleData.clampSockets(v) + "孔";
            }
            String nbtLabel = VaeModMeta.getNbtDisplayName(action.adapterId, action.nbtPropertyKey);
            if (isBooleanNbtActive()) {
                return scope + " · " + nbtLabel + (action.boolValue ? "开启" : "关闭");
            }
            String op = action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY ? "×" : "=";
            return scope + " · " + nbtLabel + op + AttributeSemantic.formatCompact(action.value);
        }

        String attr = "*".equals(action.attributeId) ? "全属性"
                : AttributeSemanticRegistry.getInstance().getLocalizedName(action.attributeId);
        String valFormatted = formatSummaryAttrValue();
        return switch (action.type) {
            case SCALE_ATTRIBUTE -> scope + " · " + attr + " ×" + AttributeSemantic.formatCompact(action.value);
            case ADD_ATTRIBUTE -> scope + " · 附加" + attr + " " + valFormatted;
            case OFFSET_ATTRIBUTE -> scope + " · " + attr + " " + valFormatted;
            case SET_ATTRIBUTE -> scope + " · " + attr + " 设为 " + valFormatted;
            case REMOVE_ATTRIBUTE -> scope + " · 移除" + attr;
            default -> scope + " · 批量规则";
        };
    }

    private String formatSummaryAttrValue() {
        if ("*".equals(action.attributeId)) return AttributeSemantic.formatCompact(action.value);
        AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(action.attributeId);
        if (sem.playerBaseOffset() != 0.0 && action.operation == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(action.value);
        }
        return sem.formatValue(action.value, action.operation, action.type != BatchAction.ActionType.SET_ATTRIBUTE);
    }

    void render(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h,
                int mx, int my, float partialTick, List<String> tip) {
        ensureOptions();
        ensureWidgets();
        flushPreviewIfNeeded();
        hits.clear();

        int bodyMx = dropdown.isOpen() ? -1 : mx;
        int bodyMy = dropdown.isOpen() ? -1 : my;

        int pad = 10;
        int contentX = x + pad;
        int contentW = w - pad * 2;
        int contentY = y + 6;
        int footerY = y + h - FOOTER_H;
        int bodyH = Math.max(40, footerY - contentY - 6);

        boolean splitMode = contentW >= 470;
        if (splitMode) {
            int gap = 12;
            int leftW = Mth.clamp(contentW * 54 / 100, 260, contentW - 190 - gap);
            int rightW = contentW - leftW - gap;
            lastLeftX = contentX;
            lastLeftY = contentY;
            lastLeftW = leftW;
            lastLeftH = bodyH;
            lastRightX = contentX + leftW + gap;
            lastRightY = contentY;
            lastRightW = rightW;
            lastRightH = bodyH;

            VaeDrawHelper.drawGrooveV(gg, contentX + leftW + gap / 2 - 1, contentY + 2, bodyH - 4);
            renderLeftConfig(screen, gg, lastLeftX, lastLeftY, lastLeftW, lastLeftH, bodyMx, bodyMy, partialTick, tip);
            renderRightPreview(screen, gg, lastRightX, lastRightY, lastRightW, lastRightH, bodyMx, bodyMy, partialTick, tip);
        } else {
            // Narrow fallback: segmented toggle between Config & Live Preview
            int segY = contentY;
            int segW = Math.min(240, contentW);
            VaeDrawHelper.drawSegmentedWell(gg, contentX, segY, segW, 18);
            int half = (segW - 4) / 2;
            boolean cfgHov = VaeDrawHelper.hit(bodyMx, bodyMy, contentX + 2, segY + 2, half, 14);
            VaeDrawHelper.drawSegmentItem(gg, contentX + 2, segY + 2, half, 14, VaeIcon.SLIDERS, "规则配置",
                    !narrowShowPreview, VaeDrawHelper.ButtonTone.SELECTED, cfgHov, true);
            hits.add(new HitBox("narrow_cfg", contentX + 2, segY + 2, half, 14));

            boolean prevHov = VaeDrawHelper.hit(bodyMx, bodyMy, contentX + 2 + half, segY + 2, segW - 4 - half, 14);
            VaeDrawHelper.drawSegmentItem(gg, contentX + 2 + half, segY + 2, segW - 4 - half, 14, VaeIcon.EYE,
                    "预览 (" + effectiveMatchedCount() + ")", narrowShowPreview, VaeDrawHelper.ButtonTone.SELECTED, prevHov, true);
            hits.add(new HitBox("narrow_prev", contentX + 2 + half, segY + 2, segW - 4 - half, 14));

            int paneY = segY + 22;
            int paneH = Math.max(40, bodyH - 22);
            if (!narrowShowPreview) {
                lastLeftX = contentX;
                lastLeftY = paneY;
                lastLeftW = contentW;
                lastLeftH = paneH;
                lastRightW = 0;
                renderLeftConfig(screen, gg, lastLeftX, lastLeftY, lastLeftW, lastLeftH, bodyMx, bodyMy, partialTick, tip);
            } else {
                lastRightX = contentX;
                lastRightY = paneY;
                lastRightW = contentW;
                lastRightH = paneH;
                lastLeftW = 0;
                renderRightPreview(screen, gg, lastRightX, lastRightY, lastRightW, lastRightH, bodyMx, bodyMy, partialTick, tip);
            }
        }

        renderFooter(gg, x, footerY, w, FOOTER_H, bodyMx, bodyMy, partialTick, tip);

        if (dropdown.isOpen()) {
            dropdown.render(screen, gg, mx, my, partialTick);
        }
    }

    private void renderLeftConfig(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h,
                                  int mx, int my, float partialTick, List<String> tip) {
        int maxScroll = Math.max(0, leftContentH - h);
        leftScrollPx = Mth.clamp(leftScrollPx, 0, maxScroll);
        boolean hasBar = maxScroll > 0;
        int innerW = w - (hasBar ? VaeScrollbar.BAR_WIDTH + 4 : 0);

        boolean inClip = my >= y && my < y + h;
        int localMy = inClip ? my : -1;

        screen.enableScaledScissor(gg, x, y, x + w, y + h);
        int curY = y - leftScrollPx + 2;

        // 1. Scope Section
        VaeIcon.FILTER.drawCentered(gg, x + 5f, curY + 5f, 9.5f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "① 筛选目标范围", x + 13, curY, VaeTheme.TEXT_PRIMARY);
        if (editingExisting) {
            String editTag = "编辑中";
            int ew = VaeDrawHelper.textWidth(editTag) + 6;
            VaeDrawHelper.drawInlineTag(gg, x + innerW - ew, curY - 1, editTag, VaeTheme.ACCENT_GOLD);
        }
        curY += 13;

        int cw = (innerW - 9) / 4;
        boolean matchAll = draft.selector.matchAllItems;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int col = i % 4;
            int cx = x + col * (cw + 3);
            int cy = curY + (i / 4) * 18;
            int actualW = (col == 3) ? (x + innerW - cx) : cw;
            boolean sel = !matchAll && draft.selector.categories.contains(CATEGORIES[i][0]);
            boolean hov = inClip && VaeDrawHelper.hit(mx, localMy, cx, cy, actualW, 16);
            VaeDrawHelper.drawIconLabelButton(gg, cx, cy, actualW, 16,
                    sel ? VaeIcon.CHECK : null, CATEGORIES[i][1],
                    sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    matchAll ? VaeTheme.TEXT_DISABLED : (sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY),
                    hov && !matchAll, !matchAll);
            if (!matchAll) {
                hits.add(new HitBox("cat:" + CATEGORIES[i][0], cx, cy, actualW, 16));
            }
        }
        curY += ((CATEGORIES.length + 3) / 4) * 18 + 2;

        // Mod filter + Match-all toggle on one balanced row
        int allW = Math.min(118, innerW * 44 / 100);
        int modAvail = innerW - allW - 5;
        boolean hasMod = !selectedMod.isEmpty();
        int modActualW = hasMod ? Math.max(48, modAvail - 19) : modAvail;
        String modText = hasMod ? VaeModMeta.getModDisplayName(selectedMod) : "全部模组";
        modBtnBox = new HitBox("mod_pick", x, curY, modActualW, 18);
        boolean modHov = inClip && VaeDrawHelper.hit(mx, localMy, modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h);
        VaeDrawHelper.drawDropdownButton(gg, modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h, null, modText,
                hasMod ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                hasMod ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, modHov, true);
        hits.add(modBtnBox);
        if (modHov) tip.add("按来源模组筛选（右键清空）");
        if (hasMod) {
            int clrX = x + modActualW + 2;
            boolean clrHov = inClip && VaeDrawHelper.hit(mx, localMy, clrX, curY, 17, 18);
            VaeDrawHelper.drawIconButton(gg, clrX, curY, 17, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, clrHov, true);
            hits.add(new HitBox("mod_clear", clrX, curY, 17, 18));
            if (clrHov) tip.add("清空模组筛选");
        }

        int allX = x + innerW - allW;
        boolean allHov = inClip && VaeDrawHelper.hit(mx, localMy, allX, curY, allW, 18);
        VaeDrawHelper.drawButtonSurface(gg, allX, curY, allW, 18,
                matchAll ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE, allHov, true);
        VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim("全部物品", allW - 34), allX + 6,
                VaeDrawHelper.centeredTextY(curY, 18), matchAll ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY);
        VaeDrawHelper.drawToggleSwitch(gg, allX + allW - 26, curY + 3, 22, 12, matchAll, VaeTheme.ACCENT_GOLD, allHov);
        hits.add(new HitBox("match_all", allX, curY, allW, 18));
        if (allHov) tip.add(matchAll ? "已开启：忽略上方分类，匹配该模组全部物品" : "开启后忽略上方分类，匹配全部物品");
        curY += 22;

        // Collapsible Advanced Filters
        boolean hasAdv = !draft.selector.tags.isEmpty()
                || (draft.selector.requiredAttributeId != null && !draft.selector.requiredAttributeId.isBlank());
        boolean advHov = inClip && VaeDrawHelper.hit(mx, localMy, x, curY, innerW, 16);
        VaeDrawHelper.drawButtonSurface(gg, x, curY, innerW, 16,
                hasAdv ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, advHov, true);
        (advancedFiltersOpen ? VaeIcon.CHEVRON_DOWN : VaeIcon.CHEVRON_RIGHT).drawCentered(gg, x + 9f, curY + 8f, 8f,
                hasAdv ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
        VaeDrawHelper.drawText(gg, "进阶筛选（自带属性区间 / 物品标签）", x + 16, VaeDrawHelper.centeredTextY(curY, 16),
                hasAdv ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
        hits.add(new HitBox("toggle_adv", x, curY, innerW, 16));
        curY += 19;

        if (advancedFiltersOpen) {
            boolean hasReq = draft.selector.requiredAttributeId != null && !draft.selector.requiredAttributeId.isBlank();
            int reqAreaW = Math.min(138, innerW * 48 / 100);
            int reqBtnW = hasReq ? Math.max(44, reqAreaW - 18) : reqAreaW;
            String reqLbl = hasReq
                    ? AttributeSemanticRegistry.getInstance().getLocalizedName(draft.selector.requiredAttributeId)
                    : "自带属性: 不限";
            boolean reqHov = inClip && VaeDrawHelper.hit(mx, localMy, x, curY, reqBtnW, 16);
            VaeDrawHelper.drawDropdownButton(gg, x, curY, reqBtnW, 16, null, reqLbl,
                    hasReq ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    hasReq ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, reqHov, true);
            hits.add(new HitBox("pick_req_attr", x, curY, reqBtnW, 16));
            if (hasReq) {
                int clrX = x + reqBtnW + 2;
                boolean clrHov = inClip && VaeDrawHelper.hit(mx, localMy, clrX, curY, 16, 16);
                VaeDrawHelper.drawIconButton(gg, clrX, curY, 16, 16, VaeIcon.CLOSE, 8,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, clrHov, true);
                hits.add(new HitBox("clear_req_attr", clrX, curY, 16, 16));
            }
            int rangeX = x + reqAreaW + 5;
            int numW = Math.max(36, (x + innerW - rangeX - 12) / 2);
            placeAndRenderBox(attrMinInput, gg, rangeX, curY, numW, 16, y, y + h, mx, localMy, partialTick);
            VaeDrawHelper.drawText(gg, "~", rangeX + numW + 3, curY + 3, VaeTheme.TEXT_MUTED);
            placeAndRenderBox(attrMaxInput, gg, rangeX + numW + 12, curY, numW, 16, y, y + h, mx, localMy, partialTick);
            curY += 20;

            VaeDrawHelper.drawText(gg, "标签", x + 2, curY + 3, VaeTheme.TEXT_MUTED);
            placeAndRenderBox(tagInput, gg, x + 28, curY, innerW - 28, 16, y, y + h, mx, localMy, partialTick);
            curY += 21;
        } else {
            hideBox(attrMinInput);
            hideBox(attrMaxInput);
            hideBox(tagInput);
        }

        // Divider between Scope and Action
        VaeDrawHelper.drawGrooveH(gg, x, curY + 1, innerW);
        curY += 7;

        // 2. Action Section
        VaeIcon.SLIDERS.drawCentered(gg, x + 5f, curY + 5f, 9.5f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "② 设定修改动作", x + 13, curY, VaeTheme.TEXT_PRIMARY);
        curY += 13;

        BatchAction.ActionType[] types = BatchAction.ActionType.values();
        int cols = 4;
        int btnW = (innerW - (cols - 1) * 3) / cols;
        for (int i = 0; i < types.length; i++) {
            BatchAction.ActionType t = types[i];
            int bx = x + (i % cols) * (btnW + 3);
            int by = curY + (i / cols) * 18;
            boolean sel = action.type == t;
            addHitBtn(gg, mx, localMy, "atype:" + t.name(), bx, by, btnW, 16, t.getDisplayName(),
                    sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
        }
        curY += 38;

        // Target Attribute/NBT + Slot on ONE concise row
        boolean isNbt = isNbtAction();
        if (!isNbt) {
            int slotW = Math.min(112, innerW * 38 / 100);
            int attrW = innerW - slotW - 5;
            String attrLabel = "*".equals(action.attributeId) ? "全部已有属性 (*)"
                    : AttributeSemanticRegistry.getInstance().getLocalizedName(action.attributeId);
            boolean attrHov = inClip && VaeDrawHelper.hit(mx, localMy, x, curY, attrW, 18);
            VaeDrawHelper.drawButtonSurface(gg, x, curY, attrW, 18, VaeDrawHelper.ButtonTone.STONE, attrHov, true);
            boolean drewAttrIcon = !"*".equals(action.attributeId)
                    && VaeAttributeIcons.drawAttributeIcon(gg, action.attributeId, x + 5, curY + 3, 12);
            int lblX = drewAttrIcon ? x + 20 : x + 6;
            VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim(attrLabel, attrW - (lblX - x) - 16), lblX,
                    VaeDrawHelper.centeredTextY(curY, 18), VaeTheme.TEXT_PRIMARY);
            VaeIcon.CHEVRON_DOWN.drawCentered(gg, x + attrW - 8f, curY + 9f, 8f, attrHov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            hits.add(new HitBox("pick_attr", x, curY, attrW, 18));
            if (attrHov) tip.add("点击更换目标属性");

            int sx = x + attrW + 5;
            boolean autoSlot = SlotTarget.AUTO.equalsIgnoreCase(action.slotFilter);
            String slotLbl = autoSlot ? "自动槽位" : SlotTarget.parse(action.slotFilter).getDisplayName();
            slotBtnBox = new HitBox("slot_pick", sx, curY, slotW, 18);
            boolean slotHov = inClip && VaeDrawHelper.hit(mx, localMy, sx, curY, slotW, 18);
            VaeDrawHelper.drawDropdownButton(gg, sx, curY, slotW, 18, VaeIcon.EQUIP, slotLbl,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, slotHov, true);
            hits.add(slotBtnBox);
            if (slotHov) tip.add(autoSlot ? "按各装备默认槽位自动生效" : "限定在指定槽位生效");
        } else {
            NbtPropertyDef def = currentNbtDef();
            String nbtName = def != null ? def.zhName() : "选择耐久/特色属性";
            nbtBtnBox = new HitBox("nbt_pick", x, curY, innerW, 18);
            boolean nbtHov = inClip && VaeDrawHelper.hit(mx, localMy, x, curY, innerW, 18);
            VaeIcon nbtIcon = isApothSocketsNbtActive() ? VaeIcon.GEM : VaeIcon.SPARKLE;
            VaeDrawHelper.drawDropdownButton(gg, x, curY, innerW, 18, nbtIcon, nbtName,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, nbtHov, true);
            hits.add(nbtBtnBox);
            if (def != null && nbtHov) tip.add(def.description());
        }
        curY += 22;

        // Value / Operation / Spell Binding controls
        boolean isScale = action.type == BatchAction.ActionType.SCALE_ATTRIBUTE
                || action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
        if (action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE) {
            hideBox(valueInput);
            VaeIcon.TRASH.drawCentered(gg, x + 6f, curY + 8f, 10f, VaeTheme.ACCENT_RED);
            VaeDrawHelper.drawText(gg, "从匹配物品中移除所选属性", x + 16, curY + 3, VaeTheme.TEXT_MUTED);
            curY += 20;
        } else if (isSpellBindingNbtActive()) {
            hideBox(valueInput);
            SpellBindingRuleData data = ensureSpellBindingData();
            boolean isAdd = !SpellBindingRuleData.MODE_REMOVE_SPELL.equals(data.op);

            // Segmented Bind / Remove + Spell Picker on same row
            VaeDrawHelper.drawSegmentedWell(gg, x, curY, 90, 18);
            boolean addHov = inClip && VaeDrawHelper.hit(mx, localMy, x + 2, curY + 2, 43, 14);
            VaeDrawHelper.drawSegmentItem(gg, x + 2, curY + 2, 43, 14, null, "绑定",
                    isAdd, VaeDrawHelper.ButtonTone.PURPLE_SELECTED, addHov, true);
            hits.add(new HitBox("batch_spell_add", x + 2, curY + 2, 43, 14));
            boolean remHov = inClip && VaeDrawHelper.hit(mx, localMy, x + 45, curY + 2, 43, 14);
            VaeDrawHelper.drawSegmentItem(gg, x + 45, curY + 2, 43, 14, null, "移除",
                    !isAdd, VaeDrawHelper.ButtonTone.DANGER, remHov, true);
            hits.add(new HitBox("batch_spell_remove", x + 45, curY + 2, 43, 14));

            int spX = x + 95;
            int spW = innerW - 95;
            boolean spHov = inClip && VaeDrawHelper.hit(mx, localMy, spX, curY, spW, 18);
            VaeDrawHelper.drawButtonSurface(gg, spX, curY, spW, 18, VaeDrawHelper.ButtonTone.STONE, spHov, true);
            IronsSpellbooksBridge.SpellInfo spInfo = (data.spellId != null && !data.spellId.isBlank())
                    ? IronsSpellbooksBridge.getSpellInfo(data.spellId) : null;
            int spLblX = spX + 6;
            if (spInfo != null && spInfo.iconTexture() != null) {
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                gg.blit(spInfo.iconTexture(), spX + 4, curY + 2, 14, 14, 0, 0, 16, 16, 16, 16);
                spLblX = spX + 21;
            }
            String spellLbl = (data.spellId == null || data.spellId.isBlank())
                    ? "选择法术"
                    : IronsSpellbooksBridge.getSpellDisplayName(data.spellId);
            VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim(spellLbl, spW - (spLblX - spX) - 16),
                    spLblX, VaeDrawHelper.centeredTextY(curY, 18), VaeTheme.TEXT_PRIMARY);
            VaeIcon.CHEVRON_DOWN.drawCentered(gg, spX + spW - 8f, curY + 9f, 8f, spHov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            hits.add(new HitBox("pick_batch_spell", spX, curY, spW, 18));
            curY += 22;

            if (isAdd) {
                int ox = x;
                VaeDrawHelper.drawText(gg, "等级", ox, curY + 4, VaeTheme.TEXT_MUTED);
                ox += 28;
                boolean mHov = inClip && VaeDrawHelper.hit(mx, localMy, ox, curY, 17, 17);
                VaeDrawHelper.drawIconButton(gg, ox, curY, 17, 17, VaeIcon.MINUS, 9, VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, mHov, true);
                hits.add(new HitBox("batch_spell_lv_minus", ox, curY, 17, 17));
                ox += 19;
                VaeDrawHelper.drawInputCell(gg, ox, curY, 36, 17, "Lv." + Math.max(1, data.level), VaeTheme.TEXT_PRIMARY, false);
                ox += 38;
                boolean pHov = inClip && VaeDrawHelper.hit(mx, localMy, ox, curY, 17, 17);
                VaeDrawHelper.drawIconButton(gg, ox, curY, 17, 17, VaeIcon.ADD, 9, VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, pHov, true);
                hits.add(new HitBox("batch_spell_lv_plus", ox, curY, 17, 17));
                ox += 23;
                int expW = Math.min(84, x + innerW - ox);
                if (expW >= 54) {
                    boolean expHov = inClip && VaeDrawHelper.hit(mx, localMy, ox, curY, expW, 17);
                    VaeDrawHelper.drawButtonSurface(gg, ox, curY, expW, 17,
                            data.autoExpandSlots ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, expHov, true);
                    VaeDrawHelper.drawCheckBox(gg, ox + 5, curY + 3, 10, data.autoExpandSlots, VaeTheme.ACCENT_GREEN, expHov);
                    VaeDrawHelper.drawText(gg, "自动扩容", ox + 18, VaeDrawHelper.centeredTextY(curY, 17),
                            data.autoExpandSlots ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    hits.add(new HitBox("batch_spell_expand", ox, curY, expW, 17));
                    if (expHov) tip.add(data.autoExpandSlots ? "法术槽满时自动扩容 1 格" : "法术槽满时跳过该物品");
                }
                curY += 22;
            }
        } else if (isApothSocketsNbtActive()) {
            boolean isAddMode = "ADD".equalsIgnoreCase(action.stringValue);
            // Mode switch: [设为固定 | 原基础上增减] + Numeric box + quick socket buttons
            int segW = 104;
            VaeDrawHelper.drawSegmentedWell(gg, x, curY, segW, 18);
            boolean setHov = inClip && VaeDrawHelper.hit(mx, localMy, x + 2, curY + 2, 50, 14);
            VaeDrawHelper.drawSegmentItem(gg, x + 2, curY + 2, 50, 14, null, "设为孔数",
                    !isAddMode, VaeDrawHelper.ButtonTone.SELECTED, setHov, true);
            hits.add(new HitBox("apoth_sock_set", x + 2, curY + 2, 50, 14));
            boolean addHov = inClip && VaeDrawHelper.hit(mx, localMy, x + 52, curY + 2, 50, 14);
            VaeDrawHelper.drawSegmentItem(gg, x + 52, curY + 2, 50, 14, null, "增减孔数",
                    isAddMode, VaeDrawHelper.ButtonTone.SELECTED, addHov, true);
            hits.add(new HitBox("apoth_sock_add", x + 52, curY + 2, 50, 14));

            int valX = x + segW + 6;
            int valW = 46;
            placeAndRenderBox(valueInput, gg, valX, curY, valW, 18, y, y + h, mx, localMy, partialTick);
            int px = valX + valW + 5;
            int[] quickVals = isAddMode ? new int[]{1, 2, 3, -1} : new int[]{1, 2, 3, 4};
            for (int qv : quickVals) {
                String lbl = isAddMode ? ((qv > 0 ? "+" : "") + qv) : (qv + "孔");
                int pw = VaeDrawHelper.textWidth(lbl) + 8;
                if (px + pw > x + innerW) break;
                boolean sel = Math.round(action.value) == qv;
                addHitBtn(gg, mx, localMy, "apoth_sock_q:" + qv, px, curY, pw, 18, lbl,
                        sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                        sel ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_COPPER);
                px += pw + 3;
            }
            curY += 22;
            VaeDrawHelper.drawText(gg, "自动跳过非武器/护甲/工具物品，且保护已镶嵌宝石不被删减", x, curY + 1, VaeTheme.TEXT_MUTED);
            curY += 14;
        } else if (isBooleanNbtActive()) {
            hideBox(valueInput);
            VaeDrawHelper.drawText(gg, "目标状态", x, curY + 4, VaeTheme.TEXT_SECONDARY);
            boolean swHov = inClip && VaeDrawHelper.hit(mx, localMy, x + 52, curY, 64, 18);
            VaeDrawHelper.drawToggleSwitch(gg, x + 52, curY + 2, 30, 14, action.boolValue, VaeTheme.ACCENT_GREEN, swHov);
            VaeDrawHelper.drawText(gg, action.boolValue ? "开启" : "关闭", x + 88, curY + 4,
                    action.boolValue ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_MUTED);
            hits.add(new HitBox("bool_toggle", x + 52, curY, 64, 18));
            curY += 22;
        } else {
            VaeDrawHelper.drawText(gg, isScale ? "倍率" : "数值", x, curY + 4, VaeTheme.TEXT_SECONDARY);
            int valX = x + 28;
            int valW = 60;
            placeAndRenderBox(valueInput, gg, valX, curY, valW, 18, y, y + h, mx, localMy, partialTick);
            int nextX = valX + valW + 5;

            if (isPercentInputActive()) {
                int bw = VaeDrawHelper.drawInlineTag(gg, nextX, curY + 3, "%", VaeTheme.BRASS_TEXT);
                if (inClip && VaeDrawHelper.hit(mx, localMy, nextX, curY + 3, bw, 11)) {
                    tip.add("直接输入百分数（例如 25 表示 +25%）");
                }
                nextX += bw + 6;
            }

            if (isScale) {
                double[] mults = {0.5, 0.75, 1.25, 1.5, 2.0};
                for (double m : mults) {
                    String lbl = "×" + AttributeSemantic.formatCompact(m);
                    int pw = VaeDrawHelper.textWidth(lbl) + 8;
                    if (nextX + pw > x + innerW) break;
                    boolean selectedMult = Math.abs(action.value - m) < 0.001;
                    addHitBtn(gg, mx, localMy, "mult:" + m, nextX, curY, pw, 18, lbl,
                            selectedMult ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            selectedMult ? VaeTheme.BRASS_TEXT : VaeTheme.ACCENT_COPPER);
                    nextX += pw + 3;
                }
                curY += 22;

                // Scale basis + rounding + onlyIfPresent cleanly on one row
                int optCount = isNbt ? 2 : 3;
                int optW = (innerW - (optCount - 1) * 4) / optCount;
                String basisLbl = action.scaleBasis == ScaleBasis.FINAL_DISPLAY_VALUE ? "按面板值" : "按附加值";
                addHitBtn(gg, mx, localMy, "scale_basis", x, curY, optW, 17, basisLbl,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY);
                if (inClip && VaeDrawHelper.hit(mx, localMy, x, curY, optW, 17)) tip.add("缩放基准：" + action.scaleBasis.getDisplayName());

                addHitBtn(gg, mx, localMy, "rounding", x + optW + 4, curY, optW, 17, action.rounding.getDisplayName(),
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY);
                if (inClip && VaeDrawHelper.hit(mx, localMy, x + optW + 4, curY, optW, 17)) tip.add("点击切换取整方式");

                if (!isNbt) {
                    int opX = x + (optW + 4) * 2;
                    int opW = x + innerW - opX;
                    boolean opHov = inClip && VaeDrawHelper.hit(mx, localMy, opX, curY, opW, 17);
                    VaeDrawHelper.drawButtonSurface(gg, opX, curY, opW, 17,
                            action.onlyIfPresent ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, opHov, true);
                    VaeDrawHelper.drawCheckBox(gg, opX + 5, curY + 3, 10, action.onlyIfPresent, VaeTheme.ACCENT_GREEN, opHov);
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("仅已有", opW - 20), opX + 18,
                            VaeDrawHelper.centeredTextY(curY, 17), action.onlyIfPresent ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    hits.add(new HitBox("only_present", opX, curY, opW, 17));
                    if (opHov) tip.add("防误伤：仅缩放原本自带此属性的物品");
                }
                curY += 20;
            } else if (!isNbt) {
                curY += 22;
                AttributeOperationMode[] ops = AttributeOperationMode.values();
                boolean showOnlyPresent = action.type != BatchAction.ActionType.ADD_ATTRIBUTE;
                int opAreaW = showOnlyPresent ? (innerW - 72) : innerW;
                int ow = (opAreaW - 6) / 3;
                for (int i = 0; i < ops.length; i++) {
                    boolean sel = action.operation == ops[i];
                    int ox = x + i * (ow + 3);
                    addHitBtn(gg, mx, localMy, "op:" + ops[i].name(), ox, curY, ow, 17,
                            ops[i].getFriendlyLabel(),
                            sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
                    if (inClip && VaeDrawHelper.hit(mx, localMy, ox, curY, ow, 17)) tip.add(ops[i].getExplanation());
                }
                if (showOnlyPresent) {
                    int opX = x + opAreaW + 4;
                    int opW = x + innerW - opX;
                    boolean opHov = inClip && VaeDrawHelper.hit(mx, localMy, opX, curY, opW, 17);
                    VaeDrawHelper.drawButtonSurface(gg, opX, curY, opW, 17,
                            action.onlyIfPresent ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, opHov, true);
                    VaeDrawHelper.drawCheckBox(gg, opX + 5, curY + 3, 10, action.onlyIfPresent, VaeTheme.ACCENT_GREEN, opHov);
                    VaeDrawHelper.drawText(gg, VaeDrawHelper.trim("仅已有", opW - 19), opX + 17,
                            VaeDrawHelper.centeredTextY(curY, 17), action.onlyIfPresent ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    hits.add(new HitBox("only_present", opX, curY, opW, 17));
                    if (opHov) tip.add("仅作用于原本自带此属性的物品");
                }
                curY += 20;
            } else {
                curY += 22;
            }
        }

        leftContentH = (curY + leftScrollPx) - y + 4;
        screen.disableScaledScissor(gg);

        if (hasBar) {
            leftScrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, y, h, leftScrollPx, h, leftContentH, mx, my);
        } else {
            leftScrollbar.reset();
        }
    }

    private void renderRightPreview(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h,
                                    int mx, int my, float partialTick, List<String> tip) {
        int matched = effectiveMatchedCount();
        int excludedCount = draft.selector.blacklistItems.size();
        int matchCol = matched > 0 ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_GOLD;

        VaeIcon.EYE.drawCentered(gg, x + 5.5f, y + 8f, 10f, VaeTheme.BRASS_TEXT);
        String title = "实时预览";
        VaeDrawHelper.drawText(gg, title, x + 14, y + 3, VaeTheme.TEXT_PRIMARY);

        int badgeX = x + 14 + VaeDrawHelper.textWidth(title) + 6;
        String countTxt = matched + " 件" + (excludedCount > 0 ? " (已排除 " + excludedCount + ")" : "");
        int searchW = Math.min(130, Math.max(76, w - (badgeX - x) - VaeDrawHelper.textWidth(countTxt) - 10));
        if (badgeX + VaeDrawHelper.textWidth(countTxt) + 6 < x + w - searchW) {
            VaeDrawHelper.drawText(gg, countTxt, badgeX, y + 3, matchCol);
        } else {
            String shortCnt = String.valueOf(matched);
            VaeDrawHelper.drawText(gg, shortCnt, badgeX, y + 3, matchCol);
            searchW = Math.max(66, w - (badgeX - x) - VaeDrawHelper.textWidth(shortCnt) - 10);
        }

        previewSearchX = x + w - searchW;
        previewSearchY = y;
        previewSearchW = searchW;
        VaeDrawHelper.drawRecessedWell(gg, previewSearchX, previewSearchY, previewSearchW, 17,
                VaeTheme.BG_INPUT, previewSearchBox.isFocused());
        VaeIcon.SEARCH.drawCentered(gg, previewSearchX + 9f, previewSearchY + 8.5f, 9f, VaeTheme.TEXT_MUTED);
        previewSearchBox.setX(previewSearchX + 16);
        previewSearchBox.setY(previewSearchY + 3);
        previewSearchBox.setWidth(Math.max(20, previewSearchW - (previewSearchBox.getValue().isEmpty() ? 20 : 32)));
        previewSearchBox.visible = true;
        previewSearchBox.render(gg, mx, my, partialTick);
        if (!previewSearchBox.getValue().isEmpty()) {
            int clrX = previewSearchX + previewSearchW - 15;
            boolean clrHov = VaeDrawHelper.hit(mx, my, clrX, previewSearchY + 1, 14, 15);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 7f, previewSearchY + 8.5f, 8.5f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            hits.add(new HitBox("clear_prev_search", clrX, previewSearchY + 1, 14, 15));
            if (clrHov) tip.add("清空筛选");
        }

        int listY = y + 21;
        int listH = Math.max(40, h - 21);
        VaeDrawHelper.drawRecessedWell(gg, x, listY, w, listH);

        int innerX = x + 2;
        int innerY = listY + 2;
        int innerW = w - 4;
        int innerH = listH - 4;

        String q = previewSearchBox.getValue().trim();
        List<BatchPreviewEngine.ItemDiffRow> rows = new ArrayList<>();
        for (BatchPreviewEngine.ItemDiffRow r : previewSummary.rows()) {
            if (q.isEmpty() || PinyinSearchHelper.matches(q, List.of(), r.displayName(), r.itemId(), r.summaryDiff())) {
                rows.add(r);
            }
        }
        int visible = Math.max(1, innerH / PREVIEW_ROW_H);
        previewScroll = Mth.clamp(previewScroll, 0, Math.max(0, rows.size() - visible));

        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (rows.isEmpty()) {
            previewScrollbar.reset();
            VaeIcon.WARNING.drawCentered(gg, innerX + 12f, innerY + 15f, 10f, VaeTheme.ACCENT_GOLD);
            VaeDrawHelper.drawText(gg,
                    previewSummary.rows().isEmpty() ? "当前筛选条件未命中任何物品" : "没有匹配当前关键字的预览项",
                    innerX + 21, innerY + 10, VaeTheme.ACCENT_GOLD);
        } else {
            boolean hasBar = rows.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            for (int i = 0; i <= visible && (i + previewScroll) < rows.size(); i++) {
                BatchPreviewEngine.ItemDiffRow r = rows.get(i + previewScroll);
                int ry = innerY + i * PREVIEW_ROW_H;
                if (ry >= innerY + innerH) break;
                boolean bl = draft.selector.blacklistItems.contains(r.itemId());
                boolean inClip = my >= innerY && my < innerY + innerH;
                boolean rowHov = inClip && VaeDrawHelper.hit(mx, my, innerX, ry, rowW, PREVIEW_ROW_H - 1);
                int bg = bl ? VaeTheme.BG_DANGER
                        : rowHov ? VaeTheme.BG_ROW_HOVER
                        : ((i + previewScroll) % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + PREVIEW_ROW_H - 1, bg);
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + PREVIEW_ROW_H - 1, rowW);

                gg.renderItem(r.sampleStack(), innerX + 4, ry + 5);

                int btnW = 18;
                int btnX = innerX + rowW - btnW - 4;
                int textX = innerX + 24;
                int textW = Math.max(30, btnX - textX - 6);

                String trimmedName = VaeDrawHelper.trim(r.displayName(), textW);
                VaeDrawHelper.drawText(gg, trimmedName, textX, ry + 3, bl ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY);
                if (bl) {
                    VaeDrawHelper.drawStrikethrough(gg, textX, ry + 3, VaeDrawHelper.textWidth(trimmedName), VaeTheme.ACCENT_RED);
                }
                boolean skipped = r.summaryDiff().contains("跳过");
                int diffCol = bl ? VaeTheme.TEXT_MUTED : (skipped ? VaeTheme.TEXT_MUTED : VaeTheme.ACCENT_GREEN);
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(r.summaryDiff(), textW), textX, ry + 14, diffCol);

                boolean btnHov = inClip && VaeDrawHelper.hit(mx, my, btnX, ry + 5, btnW, 16);
                VaeDrawHelper.drawIconButton(gg, btnX, ry + 5, btnW, 16,
                        bl ? VaeIcon.RESET : VaeIcon.CLOSE, 9,
                        bl ? VaeDrawHelper.ButtonTone.STONE : (btnHov ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE),
                        bl ? VaeTheme.ACCENT_GREEN : (btnHov ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_MUTED), btnHov, true);
                hits.add(new HitBox("excl:" + r.itemId(), btnX, ry + 5, btnW, 16));
                if (btnHov) tip.add(bl ? "恢复包含此物品" : "从本次批量修改中排除此物品");
            }
        }
        screen.disableScaledScissor(gg);
        previewScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                previewScroll, visible, rows.size(), mx, my);
    }

    private void renderFooter(GuiGraphics gg, int x, int y, int w, int h, int mx, int my, float partialTick, List<String> tip) {
        VaeDrawHelper.drawGrooveH(gg, x + 2, y, w - 4);
        gg.fill(x + 2, y + 2, x + w - 2, y + h - 2, VaeTheme.BG_HEADER);

        int by = y + 8;
        String applyLbl = editingExisting ? "更新批量规则" : "应用批量规则";
        int applyW = Math.max(88, VaeDrawHelper.textWidth(applyLbl) + 26);
        int applyX = x + w - 10 - applyW;

        String resetLbl = editingExisting ? "取消编辑" : "重置";
        int resetW = Math.max(46, VaeDrawHelper.textWidth(resetLbl) + 16);
        int resetX = applyX - resetW - 5;

        VaeDrawHelper.drawText(gg, "名称", x + 10, VaeDrawHelper.centeredTextY(by, 19), VaeTheme.TEXT_MUTED);
        nameBoxX = x + 36;
        nameBoxY = by;
        nameBoxW = Math.max(60, resetX - nameBoxX - 8);
        placeAndRenderBox(ruleNameInput, gg, nameBoxX, nameBoxY, nameBoxW, 19, y, y + h, mx, my, partialTick);

        boolean resetHov = VaeDrawHelper.hit(mx, my, resetX, by, resetW, 19);
        VaeDrawHelper.drawButton(gg, resetX, by, resetW, 19, resetLbl,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, resetHov, true);
        hits.add(new HitBox("reset_or_cancel", resetX, by, resetW, 19));

        boolean canApply = effectiveMatchedCount() > 0 || isNbtAction();
        boolean applyHov = VaeDrawHelper.hit(mx, my, applyX, by, applyW, 19);
        VaeDrawHelper.drawIconLabelButton(gg, applyX, by, applyW, 19, VaeIcon.CHECK, applyLbl,
                canApply ? VaeDrawHelper.ButtonTone.BRASS : VaeDrawHelper.ButtonTone.STONE,
                canApply ? VaeTheme.TEXT_DARK : VaeTheme.TEXT_DISABLED, applyHov && canApply, canApply);
        if (canApply) {
            hits.add(new HitBox("apply_batch", applyX, by, applyW, 19));
        }
        if (applyHov) {
            tip.add(canApply ? "保存并立即生效（预计影响 " + effectiveMatchedCount() + " 件物品）" : "请先调整范围使其至少命中 1 件物品");
        }
    }

    private void placeAndRenderBox(VaeEditBox box, GuiGraphics gg, int x, int y, int w, int h,
                                   int clipTop, int clipBottom, int mx, int my, float partialTick) {
        if (box == null) return;
        boolean vis = (y + h > clipTop) && (y < clipBottom) && w >= 16;
        box.visible = vis;
        box.active = vis;
        if (!vis) return;
        box.setX(x + 4);
        box.setY(y + (h - 10) / 2);
        box.setWidth(Math.max(8, w - 8));
        box.render(gg, mx, my, partialTick);
    }

    private void hideBox(@Nullable VaeEditBox box) {
        if (box == null) return;
        box.visible = false;
        box.active = false;
        if (focusedBox == box) setFocusedBox(null);
    }

    private void addHitBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                           String label, VaeDrawHelper.ButtonTone tone, int fg) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawButton(gg, x, y, w, h, label, tone, fg, hov, true);
        hits.add(new HitBox(id, x, y, w, h));
    }

    private void openModDropdown() {
        if (modBtnBox == null) return;
        List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modCounts, "全部模组", true);
        dropdown.open(modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h, host.screenWidth(), host.screenHeight(),
                true, "搜索模组…", opts, List.of(), "", selectedMod, picked -> {
                    selectedMod = picked;
                    draft.selector.modIds.clear();
                    if (!selectedMod.isEmpty()) draft.selector.modIds.add(selectedMod);
                    refreshAutoName();
                    markPreviewDirty(true);
                });
    }

    private void openSlotDropdown() {
        if (slotBtnBox == null) return;
        List<SearchableDropdownOverlay.Option> opts = new ArrayList<>();
        for (String id : slotOptions) {
            boolean auto = SlotTarget.AUTO.equalsIgnoreCase(id);
            String label = auto ? "自动默认槽" : SlotTarget.parse(id).getDisplayName();
            opts.add(new SearchableDropdownOverlay.Option(id, label, "", auto ? "默认" : "",
                    auto ? VaeTheme.ACCENT_GREEN : VaeTheme.BRASS_TEXT, id + " " + label));
        }
        dropdown.open(slotBtnBox.x, slotBtnBox.y, slotBtnBox.w, slotBtnBox.h, host.screenWidth(), host.screenHeight(),
                false, "", opts, List.of(), "", action.slotFilter, picked -> {
                    action.slotFilter = picked;
                    markPreviewDirty(true);
                });
    }

    private void openNbtDropdown() {
        if (nbtBtnBox == null) return;
        List<SearchableDropdownOverlay.Option> opts = new ArrayList<>();
        boolean scaleOnly = action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
        for (NbtPropertyDef def : availableNbtDefs) {
            if (scaleOnly && (!def.supportsBatchScale() || def.valueType() == NbtPropertyDef.ValueType.BOOLEAN)) continue;
            String key = def.adapterId() + "|" + def.key();
            boolean isSpell = IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(def.adapterId())
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(def.key());
            String kind = isSpell ? "法术" : (def.valueType() == NbtPropertyDef.ValueType.BOOLEAN ? "开关" : "数值");
            opts.add(new SearchableDropdownOverlay.Option(key, def.zhName(), def.badgeLabel(),
                    kind, def.badgeColor(), def.zhName() + " " + String.join(" ", def.synonyms())));
        }
        String currentKey = action.adapterId + "|" + action.nbtPropertyKey;
        dropdown.open(nbtBtnBox.x, nbtBtnBox.y, nbtBtnBox.w, nbtBtnBox.h, host.screenWidth(), host.screenHeight(),
                false, "", opts, List.of(), "", currentKey, picked -> {
                    int sep = picked.indexOf('|');
                    if (sep > 0) {
                        action.adapterId = picked.substring(0, sep);
                        action.nbtPropertyKey = picked.substring(sep + 1);
                        if (isSpellBindingNbtActive()) {
                            action.type = BatchAction.ActionType.SET_NBT_PROPERTY;
                            ensureSpellBindingData();
                        } else if (isApothSocketsNbtActive()) {
                            action.type = BatchAction.ActionType.SET_NBT_PROPERTY;
                            action.stringValue = "SET";
                            action.value = 3;
                        } else {
                            NbtPropertyDef d = currentNbtDef();
                            if (d != null && d.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                                action.type = BatchAction.ActionType.SET_NBT_PROPERTY;
                                action.boolValue = true;
                            }
                        }
                        syncValueInput();
                        refreshAutoName();
                        markPreviewDirty(true);
                    }
                });
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (leftScrollbar.mouseClicked(mx, my, button, s -> leftScrollPx = s)) {
            return true;
        }
        if (previewScrollbar.mouseClicked(mx, my, button, s -> previewScroll = s)) {
            return true;
        }

        // Check EditBox clicks first (guard scrollable left-pane boxes by left viewport clip)
        for (VaeEditBox box : new VaeEditBox[]{ruleNameInput, previewSearchBox}) {
            if (box != null && box.visible && box.isMouseOver(mx, my)) {
                setFocusedBox(box);
                box.mouseClicked(mx, my, button);
                return true;
            }
        }
        if (lastLeftW > 0 && VaeDrawHelper.hit(mx, my, lastLeftX, lastLeftY, lastLeftW, lastLeftH)) {
            for (VaeEditBox box : new VaeEditBox[]{valueInput, attrMinInput, attrMaxInput, tagInput}) {
                if (box != null && box.visible && box.isMouseOver(mx, my)) {
                    setFocusedBox(box);
                    box.mouseClicked(mx, my, button);
                    return true;
                }
            }
        }
        setFocusedBox(null);

        Minecraft mc = Minecraft.getInstance();
        for (HitBox hb : hits) {
            if (!VaeDrawHelper.hit(mx, my, hb.x, hb.y, hb.w, hb.h)) continue;
            if ("mod_pick".equals(hb.id)) {
                if (button == 1) {
                    selectedMod = "";
                    draft.selector.modIds.clear();
                    refreshAutoName();
                    markPreviewDirty(true);
                } else {
                    openModDropdown();
                }
                return true;
            }
            if ("pick_req_attr".equals(hb.id)) {
                if (button == 1) {
                    draft.selector.requiredAttributeId = "";
                    markPreviewDirty(true);
                } else {
                    mc.setScreen(new AttributePickerModal(host.asScreen(), ItemStack.EMPTY, false, sem -> {
                        draft.selector.requiredAttributeId = sem.attributeId();
                        markPreviewDirty(true);
                    }));
                }
                return true;
            }
            if (button != 0) continue;

            if ("narrow_cfg".equals(hb.id)) {
                narrowShowPreview = false;
                return true;
            }
            if ("narrow_prev".equals(hb.id)) {
                narrowShowPreview = true;
                return true;
            }
            if ("clear_prev_search".equals(hb.id)) {
                previewSearchBox.setValue("");
                setFocusedBox(previewSearchBox);
                return true;
            }
            if ("reset_or_cancel".equals(hb.id)) {
                if (editingExisting) {
                    resetDraft(null);
                    host.onCancelEdit();
                } else {
                    resetDraft(null);
                    ClientRuleState.showToast("已重置批量规则表单");
                }
                return true;
            }
            if ("apply_batch".equals(hb.id)) {
                submitBatchRule();
                return true;
            }
            if (hb.id.startsWith("cat:")) {
                String cat = hb.id.substring(4);
                if (draft.selector.categories.contains(cat)) draft.selector.categories.remove(cat);
                else draft.selector.categories.add(cat);
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if (hb.id.startsWith("atype:")) {
                BatchAction.ActionType nextType = BatchAction.ActionType.valueOf(hb.id.substring(6));
                if (action.type != nextType) {
                    action.type = nextType;
                    if (isNbtAction()) {
                        NbtPropertyDef d = currentNbtDef();
                        if (d == null || (action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY
                                && (!d.supportsBatchScale() || d.valueType() == NbtPropertyDef.ValueType.BOOLEAN))) {
                            d = availableNbtDefs.stream()
                                    .filter(x -> action.type != BatchAction.ActionType.SCALE_NBT_PROPERTY
                                            || (x.supportsBatchScale() && x.valueType() != NbtPropertyDef.ValueType.BOOLEAN))
                                    .findFirst().orElse(null);
                        }
                        if (d != null) {
                            action.adapterId = d.adapterId();
                            action.nbtPropertyKey = d.key();
                        }
                        if (action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY) action.value = 1.5;
                    } else if (action.type == BatchAction.ActionType.SCALE_ATTRIBUTE) {
                        action.value = 1.5;
                    } else if (isPercentInputActive() && Math.abs(action.value) > 5.0) {
                        action.value = 0.2;
                    }
                    syncValueInput();
                    refreshAutoName();
                    markPreviewDirty(true);
                }
                return true;
            }
            if (hb.id.startsWith("op:")) {
                action.operation = AttributeOperationMode.valueOf(hb.id.substring(3));
                syncValueInput();
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if (hb.id.startsWith("mult:")) {
                action.value = Double.parseDouble(hb.id.substring(5));
                syncValueInput();
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if (hb.id.startsWith("apoth_sock_q:")) {
                action.value = Integer.parseInt(hb.id.substring("apoth_sock_q:".length()));
                syncValueInput();
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if ("apoth_sock_set".equals(hb.id)) {
                action.stringValue = "SET";
                action.value = ApotheosisRuleData.clampSockets((int) Math.round(Math.max(1, action.value)));
                syncValueInput();
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if ("apoth_sock_add".equals(hb.id)) {
                action.stringValue = "ADD";
                if (action.value == 0) action.value = 1;
                syncValueInput();
                refreshAutoName();
                markPreviewDirty(true);
                return true;
            }
            if (hb.id.startsWith("excl:")) {
                String itemId = hb.id.substring(5);
                if (draft.selector.blacklistItems.contains(itemId)) draft.selector.blacklistItems.remove(itemId);
                else draft.selector.blacklistItems.add(itemId);
                return true;
            }
            switch (hb.id) {
                case "mod_clear" -> {
                    selectedMod = "";
                    draft.selector.modIds.clear();
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "clear_req_attr" -> {
                    draft.selector.requiredAttributeId = "";
                    markPreviewDirty(true);
                    return true;
                }
                case "bool_toggle" -> {
                    action.boolValue = !action.boolValue;
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "match_all" -> {
                    draft.selector.matchAllItems = !draft.selector.matchAllItems;
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "toggle_adv" -> {
                    advancedFiltersOpen = !advancedFiltersOpen;
                    return true;
                }
                case "pick_attr" -> {
                    boolean allowWild = action.type == BatchAction.ActionType.SCALE_ATTRIBUTE;
                    mc.setScreen(new AttributePickerModal(host.asScreen(), ItemStack.EMPTY, allowWild, sem -> {
                        action.attributeId = sem.attributeId();
                        action.operation = sem.recommendedOperation();
                        if (action.type == BatchAction.ActionType.ADD_ATTRIBUTE || action.type == BatchAction.ActionType.OFFSET_ATTRIBUTE) {
                            if ("irons_spellbooks:max_mana".equals(sem.attributeId())) action.value = 100.0;
                            else if (sem.showsAsPercent(action.operation)) action.value = 0.20;
                            else action.value = Math.max(1.0, sem.defaultStep() * 2.0);
                        }
                        syncValueInput();
                        refreshAutoName();
                        markPreviewDirty(true);
                    }));
                    return true;
                }
                case "slot_pick" -> {
                    openSlotDropdown();
                    return true;
                }
                case "nbt_pick" -> {
                    openNbtDropdown();
                    return true;
                }
                case "scale_basis" -> {
                    action.scaleBasis = action.scaleBasis.next();
                    markPreviewDirty(true);
                    return true;
                }
                case "rounding" -> {
                    action.rounding = action.rounding.next();
                    markPreviewDirty(true);
                    return true;
                }
                case "only_present" -> {
                    action.onlyIfPresent = !action.onlyIfPresent;
                    markPreviewDirty(true);
                    return true;
                }
                case "batch_spell_add" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.op = SpellBindingRuleData.MODE_ADD_SPELL;
                    d.locked = true;
                    action.stringValue = d.toJson();
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "batch_spell_remove" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.op = SpellBindingRuleData.MODE_REMOVE_SPELL;
                    action.stringValue = d.toJson();
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "pick_batch_spell" -> {
                    mc.setScreen(new SpellPickerModal(host.asScreen(), java.util.Set.of(), false, (sp, lv) -> {
                        SpellBindingRuleData d = ensureSpellBindingData();
                        d.spellId = sp.id();
                        d.level = Math.max(1, lv);
                        d.locked = true;
                        action.stringValue = d.toJson();
                        refreshAutoName();
                        markPreviewDirty(true);
                    }));
                    return true;
                }
                case "batch_spell_lv_minus" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.level = Math.max(1, d.level - (Screen.hasShiftDown() ? 5 : 1));
                    d.locked = true;
                    action.stringValue = d.toJson();
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "batch_spell_lv_plus" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.level = Math.min(50, d.level + (Screen.hasShiftDown() ? 5 : 1));
                    d.locked = true;
                    action.stringValue = d.toJson();
                    refreshAutoName();
                    markPreviewDirty(true);
                    return true;
                }
                case "batch_spell_expand" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.autoExpandSlots = !d.autoExpandSlots;
                    d.locked = true;
                    action.stringValue = d.toJson();
                    markPreviewDirty(true);
                    return true;
                }
            }
        }
        return false;
    }

    private void submitBatchRule() {
        if (isSpellBindingNbtActive()) {
            SpellBindingRuleData d = ensureSpellBindingData();
            if (d.spellId == null || d.spellId.isBlank()) {
                ClientRuleState.showToast("请先选择要绑定或移除的铁魔法法术");
                return;
            }
        }
        if (draft.name == null || draft.name.isBlank()) {
            draft.name = generateSmartRuleName();
        }
        boolean wasEditing = editingExisting;
        String submittedId = draft.id;
        VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.UPSERT, draft.id, draft.copy()));
        resetDraft(null);
        host.onBatchSubmitted(submittedId, wasEditing);
    }

    void tick() {
        if (focusedBox != null && focusedBox.visible) {
            focusedBox.tick();
        }
    }

    boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (leftScrollbar.mouseDragged(my, s -> leftScrollPx = s)) return true;
        if (previewScrollbar.mouseDragged(my, s -> previewScroll = s)) return true;
        return false;
    }

    void mouseReleased() {
        dropdown.mouseReleased();
        leftScrollbar.mouseReleased();
        previewScrollbar.mouseReleased();
    }

    boolean mouseScrolled(double mx, double my, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        int dir = (int) -Math.signum(delta);
        if (lastRightW > 0 && VaeDrawHelper.hit(mx, my, lastRightX, lastRightY, lastRightW, lastRightH)) {
            previewScroll = Math.max(0, previewScroll + dir * 2);
            return true;
        }
        if (lastLeftW > 0 && VaeDrawHelper.hit(mx, my, lastLeftX, lastLeftY, lastLeftW, lastLeftH)) {
            leftScrollPx = Mth.clamp(leftScrollPx + dir * 20, 0, Math.max(0, leftContentH - lastLeftH));
            return true;
        }
        return false;
    }

    boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown.isOpen()) return dropdown.keyPressed(keyCode, scanCode, modifiers);
        if (focusedBox != null && focusedBox.visible) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                setFocusedBox(null);
                return true;
            }
            if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && focusedBox == ruleNameInput) {
                submitBatchRule();
                return true;
            }
            return focusedBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return false;
    }

    boolean charTyped(char codePoint, int modifiers) {
        if (dropdown.isOpen()) return dropdown.charTyped(codePoint, modifiers);
        if (focusedBox != null && focusedBox.visible) {
            return focusedBox.charTyped(codePoint, modifiers);
        }
        return false;
    }

    private record HitBox(String id, int x, int y, int w, int h) {
    }
}

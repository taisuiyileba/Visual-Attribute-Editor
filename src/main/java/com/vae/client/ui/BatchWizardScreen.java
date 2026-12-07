package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.client.ClientRuleState;
import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.VanillaNbtCompatAdapter;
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
import com.vae.model.RoundingMode;
import com.vae.model.ScaleBasis;
import com.vae.model.SlotTarget;
import com.vae.network.ApplyBatchRuleC2SPacket;
import com.vae.network.VaeNetwork;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
 * Beginner-friendly 4-Step Batch Editor & Multiplier Scaling Wizard:
 * - Searchable dropdowns for mods, slots, and NBT properties (no click-cycling!)
 * - Card-based action type buttons instead of 7-click cycling
 * - Automatic % display & conversion so typing "25" for Fire Spell Power means +25%, NOT +2500%!
 * - Native boolean toggle for boolean NBT properties (e.g., Unbreakable)
 * - Collapsible advanced filter exposing attribute-value range filtering & item tags
 */
public class BatchWizardScreen extends ScaledVaeScreen {
    private final Screen parent;
    private final BatchRule draft;
    private final BatchAction action;

    private int step = 1;
    private int winX, winY, winW, winH;

    // Step 1 state
    private boolean advancedFiltersOpen = false;
    private EditBox tagInput;
    private EditBox attrMinInput;
    private EditBox attrMaxInput;
    private final Map<String, Integer> modCounts = new LinkedHashMap<>();
    private String selectedMod = "";
    private HitBox modBtnBox;

    // Step 2 state
    private EditBox valueInput;
    private List<String> slotOptions = new ArrayList<>();
    private List<NbtPropertyDef> availableNbtDefs = new ArrayList<>();
    private HitBox slotBtnBox;
    private HitBox nbtBtnBox;

    // Step 3 state
    private EditBox previewSearchBox;
    private int previewSearchX, previewSearchY, previewSearchW;
    private BatchPreviewEngine.PreviewSummary previewSummary = new BatchPreviewEngine.PreviewSummary(0, List.of());
    private int previewScroll = 0;

    // Step 4 state
    private EditBox ruleNameInput;
    private final List<HitBox> stepHits = new ArrayList<>();
    private final SearchableDropdownOverlay dropdown = new SearchableDropdownOverlay();
    private final VaeScrollbar previewScrollbar = new VaeScrollbar();
    private int closeBtnX, closeBtnY;

    public BatchWizardScreen(Screen parent, @Nullable BatchRule existingToEdit) {
        super(Component.literal("批量修改与倍率向导"));
        this.parent = parent;
        if (existingToEdit != null) {
            this.draft = existingToEdit.copy();
            if (this.draft.actions.isEmpty()) this.draft.actions.add(new BatchAction());
            this.action = this.draft.actions.get(0);
            if (!this.draft.selector.modIds.isEmpty()) this.selectedMod = this.draft.selector.modIds.get(0);
            this.advancedFiltersOpen = !this.draft.selector.tags.isEmpty()
                    || (this.draft.selector.requiredAttributeId != null && !this.draft.selector.requiredAttributeId.isBlank());
        } else {
            this.draft = new BatchRule();
            this.draft.selector.categories.add(ItemClassifier.CAT_MELEE_SWORD);
            this.action = new BatchAction();
            this.action.type = BatchAction.ActionType.SCALE_ATTRIBUTE;
            this.action.attributeId = "minecraft:generic.attack_damage";
            this.action.value = 1.5;
            this.draft.actions.add(this.action);
        }
    }

    public BatchWizardScreen openAtStep(int targetStep) {
        this.step = Math.max(1, Math.min(4, targetStep));
        return this;
    }

    @Override
    protected void init() {
        computeUiScale();
        dropdown.close();
        winW = Math.min(610, vWidth - 16);
        winH = Math.min(378, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;

        buildOptions();
        rebuildStepWidgets();
        refreshPreviewCountOnly();
    }

    private void buildOptions() {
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

    private void syncValueInputVisibilityAndText() {
        if (valueInput == null) return;
        boolean hideInput = action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE
                || isBooleanNbtActive()
                || isSpellBindingNbtActive();
        valueInput.visible = !hideInput;
        valueInput.active = !hideInput;
        if (!hideInput) {
            valueInput.setValue(formatActionInputValue());
        }
    }

    private void rebuildStepWidgets() {
        clearWidgets();
        tagInput = null;
        attrMinInput = null;
        attrMaxInput = null;
        valueInput = null;
        previewSearchBox = null;
        ruleNameInput = null;

        int cy = winY + 53;
        if (step == 1) {
            if (advancedFiltersOpen) {
                int advY = cy + 166;
                int minX = winX + 276;
                int numW = Math.min(72, Math.max(46, (winX + winW - 12 - minX - 24) / 2));
                if (advY + 42 < winY + winH - 28) {
                    attrMinInput = new VaeEditBox(minX, advY, numW, 16, Component.literal("最小值"));
                    attrMinInput.setHint(Component.literal("≥最小").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
                    if (draft.selector.minAttributeValue != null) {
                        attrMinInput.setValue(AttributeSemantic.formatCompact(draft.selector.minAttributeValue));
                    }
                    attrMinInput.setResponder(s -> {
                        double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                        draft.selector.minAttributeValue = Double.isFinite(v) ? v : null;
                        refreshPreviewCountOnly();
                    });
                    addRenderableWidget(attrMinInput);

                    attrMaxInput = new VaeEditBox(minX + numW + 18, advY, numW, 16, Component.literal("最大值"));
                    attrMaxInput.setHint(Component.literal("≤最大").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
                    if (draft.selector.maxAttributeValue != null) {
                        attrMaxInput.setValue(AttributeSemantic.formatCompact(draft.selector.maxAttributeValue));
                    }
                    attrMaxInput.setResponder(s -> {
                        double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                        draft.selector.maxAttributeValue = Double.isFinite(v) ? v : null;
                        refreshPreviewCountOnly();
                    });
                    addRenderableWidget(attrMaxInput);

                    tagInput = new VaeEditBox(winX + 70, advY + 22, winW - 82, 16, Component.literal("标签过滤"));
                    tagInput.setHint(Component.literal("Tag，如 forge:tools/swords")
                            .withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
                    if (!draft.selector.tags.isEmpty()) tagInput.setValue(String.join(", ", draft.selector.tags));
                    tagInput.setResponder(s -> {
                        draft.selector.tags.clear();
                        if (s != null && !s.isBlank()) {
                            for (String part : s.split("[,\\s]+")) {
                                if (!part.isBlank()) draft.selector.tags.add(part.trim());
                            }
                        }
                        refreshPreviewCountOnly();
                    });
                    addRenderableWidget(tagInput);
                }
            }
        } else if (step == 2) {
            int valX = winX + 86;
            int valW = Math.min(92, winW - 120);
            valueInput = new VaeEditBox(valX, cy + 102, valW, 18, Component.literal("数值"));
            valueInput.setResponder(s -> {
                double v = VaeDrawHelper.parseNumericExpression(s, Double.NaN);
                if (!Double.isFinite(v)) return;
                if (isPercentInputActive()) {
                    AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(action.attributeId);
                    action.value = sem.fromDisplayValue(v, action.operation);
                } else {
                    action.value = v;
                }
            });
            syncValueInputVisibilityAndText();
            addRenderableWidget(valueInput);
        } else if (step == 3) {
            previewScroll = 0;
            previewSummary = BatchPreviewEngine.preview(draft, 200);
            previewSearchX = winX + winW - 156;
            previewSearchY = cy - 3;
            previewSearchW = 144;
            VaeEditBox box = new VaeEditBox(previewSearchX + 16, previewSearchY + 1, previewSearchW - 32, 15, Component.literal("搜索预览物品"));
            box.setFrameVisible(false);
            box.setHint(Component.literal("筛选…").withStyle(s -> s.withColor(VaeTheme.TEXT_MUTED & 0xFFFFFF)));
            box.setResponder(s -> previewScroll = 0);
            previewSearchBox = box;
            addRenderableWidget(previewSearchBox);
        } else if (step == 4) {
            if (draft.name == null || draft.name.isBlank() || "未命名批量规则".equals(draft.name)) {
                draft.name = generateSmartRuleName();
            }
            ruleNameInput = new VaeEditBox(winX + 12, cy + 20, winW - 24, 18, Component.literal("规则名称"));
            ruleNameInput.setValue(draft.name);
            ruleNameInput.setResponder(s -> draft.name = s);
            addRenderableWidget(ruleNameInput);
            setInitialFocus(ruleNameInput);
        }
    }

    private void applyQuickBatchTemplate(String templateId) {
        draft.selector.categories.clear();
        draft.selector.modIds.clear();
        draft.selector.tags.clear();
        draft.selector.blacklistItems.clear();
        draft.selector.requiredAttributeId = "";
        draft.selector.minAttributeValue = null;
        draft.selector.maxAttributeValue = null;
        draft.selector.matchAllItems = false;
        selectedMod = "";
        switch (templateId) {
            case "tpl_swords_15" -> {
                draft.selector.categories.add(ItemClassifier.CAT_MELEE_SWORD);
                action.type = BatchAction.ActionType.SCALE_ATTRIBUTE;
                action.attributeId = "minecraft:generic.attack_damage";
                action.value = 1.5;
                action.slotFilter = SlotTarget.AUTO;
                action.scaleBasis = ScaleBasis.FINAL_DISPLAY_VALUE;
                action.rounding = RoundingMode.ONE_DECIMAL;
                action.onlyIfPresent = true;
                draft.name = "所有剑类 · 攻击伤害 ×1.5";
            }
            case "tpl_armor_hp" -> {
                draft.selector.categories.add(ItemClassifier.CAT_ARMOR_ALL);
                action.type = BatchAction.ActionType.ADD_ATTRIBUTE;
                action.attributeId = "minecraft:generic.max_health";
                action.value = 4.0;
                action.operation = AttributeOperationMode.ADDITION;
                action.slotFilter = SlotTarget.AUTO;
                draft.name = "所有护甲 · 每件额外+4生命";
            }
            case "tpl_tools_dur" -> {
                draft.selector.categories.add(ItemClassifier.CAT_TOOLS);
                draft.selector.categories.add(ItemClassifier.CAT_MELEE_ALL);
                action.type = BatchAction.ActionType.SCALE_NBT_PROPERTY;
                action.adapterId = VanillaNbtCompatAdapter.ADAPTER_ID;
                action.nbtPropertyKey = VanillaNbtCompatAdapter.PROP_MAX_DAMAGE;
                action.value = 2.0;
                draft.name = "武器工具 · 最大耐久 ×2";
            }
        }
        step = 3;
        rebuildStepWidgets();
    }

    private void refreshPreviewCountOnly() {
        previewSummary = BatchPreviewEngine.preview(draft, 12);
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
        String scope = !draft.selector.categories.isEmpty()
                ? ItemClassifier.getCategoryDisplayName(draft.selector.categories.get(0))
                : (!modDisplay.isEmpty() ? modDisplay + "物品" : "筛选物品");
        if (!modDisplay.isEmpty() && !draft.selector.categories.isEmpty()) scope = modDisplay + "·" + scope;

        if (isNbtAction()) {
            if (isSpellBindingNbtActive()) {
                return scope + " · " + formatSpellBindingSummary();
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

    @Override
    protected void renderScaled(GuiGraphics gg, int mx, int my, float partialTick) {
        stepHits.clear();
        List<String> tip = new ArrayList<>();
        int bodyMx = dropdown.isOpen() ? -1 : mx;
        int bodyMy = dropdown.isOpen() ? -1 : my;

        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, "批量修改", VaeIcon.LAYERS);
        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        boolean closeHov = VaeDrawHelper.hit(bodyMx, bodyMy, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);
        if (closeHov) tip.add("关闭 (Esc)");

        String[] stepTitles = {"1. 范围", "2. 规则", "3. 预览", "4. 应用"};
        int sw = (winW - 29) / 4;
        for (int i = 0; i < 4; i++) {
            int sx = winX + 10 + i * (sw + 3);
            boolean active = (step == i + 1);
            boolean done = (step > i + 1);
            int sy = winY + 29;
            boolean stepHov = VaeDrawHelper.hit(bodyMx, bodyMy, sx, sy, sw, 18);
            VaeDrawHelper.drawButtonSurface(gg, sx, sy, sw, 18,
                    active ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, stepHov, true);
            if (done) VaeIcon.CHECK.drawCentered(gg, sx + 10f, sy + 9f, 9f, VaeTheme.ACCENT_GREEN);
            VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim(stepTitles[i], sw - (done ? 20 : 12)),
                    sx + (done ? 17 : 8), VaeDrawHelper.centeredTextY(sy, 18), active ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
        }

        int cy = winY + 53;
        switch (step) {
            case 1 -> renderStep1(gg, cy, bodyMx, bodyMy, tip);
            case 2 -> renderStep2(gg, cy, bodyMx, bodyMy, tip);
            case 3 -> renderStep3(gg, cy, bodyMx, bodyMy, tip);
            case 4 -> renderStep4(gg, cy, bodyMx, bodyMy, tip);
        }

        renderWidgetsScaled(gg, bodyMx, bodyMy, partialTick);
        if (step == 3 && previewSearchBox != null && !previewSearchBox.getValue().isEmpty()) {
            int clrX = previewSearchX + previewSearchW - 17;
            boolean clrHov = VaeDrawHelper.hit(bodyMx, bodyMy, clrX, previewSearchY + 1, 15, 15);
            VaeIcon.CLOSE.drawCentered(gg, clrX + 7.5f, previewSearchY + 8.5f, 9f, clrHov ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_MUTED);
            if (clrHov) tip.add("清空筛选");
        }

        int fy = winY + winH - 27;
        VaeDrawHelper.drawGrooveH(gg, winX + 2, fy - 6, winW - 4);
        gg.fill(winX + 2, fy - 4, winX + winW - 2, winY + winH - 2, VaeTheme.BG_HEADER);
        int matched = effectiveMatchedCount();
        int matchCol = matched > 0 ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_GOLD;
        VaeIcon.LAYERS.drawCentered(gg, winX + 17f, fy + 9.5f, 10f, matchCol);
        String matchNum = String.valueOf(matched);
        VaeDrawHelper.drawText(gg, matchNum, winX + 25, VaeDrawHelper.centeredTextY(fy, 19), matchCol);
        if (VaeDrawHelper.hit(bodyMx, bodyMy, winX + 10, fy, 20 + VaeDrawHelper.textWidth(matchNum), 19)) {
            tip.add("预计命中 " + matched + " 件物品");
        }

        if (step > 1) {
            VaeDrawHelper.drawIconLabelButton(gg, winX + winW - 158, fy, 64, 19, VaeIcon.CHEVRON_LEFT, "上一步",
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY,
                    VaeDrawHelper.hit(bodyMx, bodyMy, winX + winW - 158, fy, 64, 19), true);
        }
        String nextLbl = step < 4 ? "下一步" : "应用";
        VaeDrawHelper.drawIconLabelButton(gg, winX + winW - 88, fy, 78, 19,
                step < 4 ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHECK, nextLbl,
                VaeDrawHelper.ButtonTone.BRASS, VaeTheme.TEXT_DARK,
                VaeDrawHelper.hit(bodyMx, bodyMy, winX + winW - 88, fy, 78, 19), true);

        if (dropdown.isOpen()) {
            dropdown.render(this, gg, mx, my, partialTick);
        }
        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 4, ClientRuleState.getActiveToast());
        if (!dropdown.isOpen() && !tip.isEmpty()) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    private void renderStep1(GuiGraphics gg, int y, int mx, int my, List<String> tip) {
        VaeIcon.BOLT.drawCentered(gg, winX + 17f, y + 5f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "快捷方案", winX + 25, y, VaeTheme.BRASS_TEXT);
        String[][] quickTpls = {
                {"tpl_swords_15", "剑伤害 ×1.5"},
                {"tpl_armor_hp", "护甲 +4生命"},
                {"tpl_tools_dur", "工具耐久 ×2"}
        };
        int qx = winX + 12;
        int qy = y + 12;
        for (String[] t : quickTpls) {
            int qw = VaeDrawHelper.textWidth(t[1]) + 16;
            if (qx + qw > winX + winW - 12) break;
            addHitBtn(gg, mx, my, t[0], qx, qy, qw, 18, t[1], VaeDrawHelper.ButtonTone.SUCCESS, VaeTheme.ACCENT_GREEN);
            if (VaeDrawHelper.hit(mx, my, qx, qy, qw, 18)) tip.add("一键套用并跳转预览");
            qx += qw + 5;
        }

        int catTitleY = y + 36;
        VaeIcon.FILTER.drawCentered(gg, winX + 17f, catTitleY + 5f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "装备类型", winX + 25, catTitleY, VaeTheme.TEXT_PRIMARY);
        String[][] cats = {
                {ItemClassifier.CAT_MELEE_ALL, "全部近战"},
                {ItemClassifier.CAT_MELEE_SWORD, "剑 / 刀类"},
                {ItemClassifier.CAT_MELEE_AXE, "斧 / 重武"},
                {ItemClassifier.CAT_RANGED_MAGIC, "法杖与远程"},
                {ItemClassifier.CAT_ARMOR_ALL, "全部护甲"},
                {ItemClassifier.CAT_ARMOR_HEAD, "头盔"},
                {ItemClassifier.CAT_ARMOR_CHEST, "胸甲"},
                {ItemClassifier.CAT_ARMOR_LEGS, "护腿"},
                {ItemClassifier.CAT_ARMOR_FEET, "靴子"},
                {ItemClassifier.CAT_CURIOS_ALL, "饰品(Curios)"},
                {ItemClassifier.CAT_TOOLS, "工具盾牌"},
                {ItemClassifier.CAT_COMPAT_SPECIAL, "特色模组装备"}
        };
        int cw = (winW - 36) / 4;
        for (int i = 0; i < cats.length; i++) {
            int cx = winX + 12 + (i % 4) * (cw + 4);
            int cy = catTitleY + 12 + (i / 4) * 20;
            boolean sel = draft.selector.categories.contains(cats[i][0]);
            boolean hov = VaeDrawHelper.hit(mx, my, cx, cy, cw, 17);
            VaeDrawHelper.drawIconLabelButton(gg, cx, cy, cw, 17,
                    sel ? VaeIcon.CHECK : null, cats[i][1],
                    sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, hov, true);
            stepHits.add(new HitBox("cat:" + cats[i][0], cx, cy, cw, 17));
        }

        int modY = catTitleY + 76;
        VaeIcon.LIBRARY.drawCentered(gg, winX + 17f, modY + 5f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "来源模组", winX + 25, modY, VaeTheme.TEXT_PRIMARY);
        int halfW = (winW - 30) / 2;
        boolean hasMod = !selectedMod.isEmpty();
        int modActualW = hasMod ? halfW - 20 : halfW;
        String modText = hasMod ? VaeModMeta.getModDisplayName(selectedMod) : "全部模组";
        modBtnBox = new HitBox("mod_pick", winX + 12, modY + 12, modActualW, 18);
        boolean modHov = VaeDrawHelper.hit(mx, my, modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h);
        VaeDrawHelper.drawDropdownButton(gg, modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h, null, modText,
                hasMod ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, modHov, true);
        stepHits.add(modBtnBox);
        if (modHov) tip.add("限定来源模组（右键清空）");
        if (hasMod) {
            int clrX = winX + 12 + modActualW + 2;
            boolean clrHov = VaeDrawHelper.hit(mx, my, clrX, modY + 12, 18, 18);
            VaeDrawHelper.drawIconButton(gg, clrX, modY + 12, 18, 18, VaeIcon.CLOSE, 9,
                    VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, clrHov, true);
            stepHits.add(new HitBox("mod_clear", clrX, modY + 12, 18, 18));
            if (clrHov) tip.add("清空模组筛选");
        }

        int allX = winX + 18 + halfW;
        boolean allOn = draft.selector.matchAllItems;
        boolean allHov = VaeDrawHelper.hit(mx, my, allX, modY + 12, halfW, 18);
        VaeDrawHelper.drawButtonSurface(gg, allX, modY + 12, halfW, 18,
                allOn ? VaeDrawHelper.ButtonTone.WARNING : VaeDrawHelper.ButtonTone.STONE, allHov, true);
        VaeIcon.GLOBE.drawCentered(gg, allX + 11f, modY + 21f, 10f, allOn ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY);
        VaeDrawHelper.drawShadowText(gg, "全部物品", allX + 20, VaeDrawHelper.centeredTextY(modY + 12, 18), allOn ? VaeTheme.ACCENT_GOLD : VaeTheme.TEXT_SECONDARY);
        VaeDrawHelper.drawToggleSwitch(gg, allX + halfW - 30, modY + 15, 24, 12, allOn, VaeTheme.ACCENT_GOLD, allHov);
        stepHits.add(new HitBox("match_all", allX, modY + 12, halfW, 18));
        if (allHov) tip.add(allOn ? "忽略上方分类，匹配全部物品" : "开启后忽略分类，匹配全部物品");

        int advToggleY = modY + 35;
        boolean hasAdv = !draft.selector.tags.isEmpty()
                || (draft.selector.requiredAttributeId != null && !draft.selector.requiredAttributeId.isBlank());
        boolean advHov = VaeDrawHelper.hit(mx, my, winX + 12, advToggleY, winW - 24, 16);
        VaeDrawHelper.drawButtonSurface(gg, winX + 12, advToggleY, winW - 24, 16,
                hasAdv ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, advHov, true);
        (advancedFiltersOpen ? VaeIcon.CHEVRON_DOWN : VaeIcon.CHEVRON_RIGHT).drawCentered(gg, winX + 21f, advToggleY + 8f, 8f,
                hasAdv ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
        VaeDrawHelper.drawText(gg, "进阶筛选", winX + 28, VaeDrawHelper.centeredTextY(advToggleY, 16),
                hasAdv ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
        if (hasAdv) {
            VaeDrawHelper.drawStatusDot(gg, winX + 28 + VaeDrawHelper.textWidth("进阶筛选") + 6, advToggleY + 6, 4, VaeTheme.BRASS_TEXT, true);
        }
        stepHits.add(new HitBox("toggle_adv", winX + 12, advToggleY, winW - 24, 16));
        if (advHov) tip.add("按自带属性数值范围或物品 Tag 过滤");

        if (advancedFiltersOpen && attrMinInput != null) {
            int row1Y = advToggleY + 19;
            VaeDrawHelper.drawText(gg, "自带属性", winX + 12, row1Y + 4, VaeTheme.TEXT_SECONDARY);
            boolean hasReq = draft.selector.requiredAttributeId != null && !draft.selector.requiredAttributeId.isBlank();
            int reqW = hasReq ? 154 : 174;
            String reqAttr = hasReq
                    ? AttributeSemanticRegistry.getInstance().getLocalizedName(draft.selector.requiredAttributeId)
                    : "不限属性";
            boolean reqHov = VaeDrawHelper.hit(mx, my, winX + 70, row1Y, reqW, 16);
            VaeDrawHelper.drawDropdownButton(gg, winX + 70, row1Y, reqW, 16, null, reqAttr,
                    hasReq ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, reqHov, true);
            stepHits.add(new HitBox("pick_req_attr", winX + 70, row1Y, reqW, 16));
            if (hasReq) {
                int clrX = winX + 70 + reqW + 2;
                boolean clrHov = VaeDrawHelper.hit(mx, my, clrX, row1Y, 18, 16);
                VaeDrawHelper.drawIconButton(gg, clrX, row1Y, 18, 16, VaeIcon.CLOSE, 8,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, clrHov, true);
                stepHits.add(new HitBox("clear_req_attr", clrX, row1Y, 18, 16));
                if (clrHov) tip.add("清空属性限定");
            }
            VaeDrawHelper.drawText(gg, "范围", winX + 250, row1Y + 4, VaeTheme.TEXT_MUTED);
            VaeDrawHelper.drawText(gg, "~", attrMinInput.getX() + attrMinInput.getWidth() + 9, row1Y + 4, VaeTheme.TEXT_MUTED);
            VaeDrawHelper.drawText(gg, "物品标签", winX + 12, row1Y + 26, VaeTheme.TEXT_SECONDARY);
        }
    }

    private void renderStep2(GuiGraphics gg, int y, int mx, int my, List<String> tip) {
        int ctrlX = winX + 86;
        int ctrlW = winW - 98;

        VaeDrawHelper.drawText(gg, "操作", winX + 12, y + 4, VaeTheme.TEXT_PRIMARY);
        BatchAction.ActionType[] types = BatchAction.ActionType.values();
        int cols = 4;
        int btnW = (ctrlW - (cols - 1) * 4) / cols;
        for (int i = 0; i < types.length; i++) {
            BatchAction.ActionType t = types[i];
            int bx = ctrlX + (i % cols) * (btnW + 4);
            int by = y + (i / cols) * 20;
            boolean sel = action.type == t;
            addHitBtn(gg, mx, my, "atype:" + t.name(), bx, by, btnW, 17, t.getDisplayName(),
                    sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
        }

        boolean isNbt = isNbtAction();
        int targetY = y + 46;
        if (!isNbt) {
            VaeDrawHelper.drawText(gg, "属性", winX + 12, targetY + 4, VaeTheme.TEXT_PRIMARY);
            String attrLabel = "*".equals(action.attributeId) ? "全部已有属性 (*)"
                    : AttributeSemanticRegistry.getInstance().getLocalizedName(action.attributeId);
            int attrW = Math.min(260, ctrlW);
            boolean attrHov = VaeDrawHelper.hit(mx, my, ctrlX, targetY, attrW, 18);
            VaeDrawHelper.drawButtonSurface(gg, ctrlX, targetY, attrW, 18, VaeDrawHelper.ButtonTone.STONE, attrHov, true);
            boolean drewAttrIcon = !"*".equals(action.attributeId)
                    && VaeAttributeIcons.drawAttributeIcon(gg, action.attributeId, ctrlX + 5, targetY + 3, 12);
            int lblX = drewAttrIcon ? ctrlX + 21 : ctrlX + 7;
            VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim(attrLabel, attrW - (lblX - ctrlX) - 18), lblX, VaeDrawHelper.centeredTextY(targetY, 18), VaeTheme.TEXT_PRIMARY);
            VaeIcon.CHEVRON_DOWN.drawCentered(gg, ctrlX + attrW - 8f, targetY + 9f, 8f, attrHov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            stepHits.add(new HitBox("pick_attr", ctrlX, targetY, attrW, 18));
            if (attrHov) tip.add("更换目标属性");

            VaeDrawHelper.drawText(gg, "位置", winX + 12, targetY + 28, VaeTheme.TEXT_PRIMARY);
            boolean autoSlot = SlotTarget.AUTO.equalsIgnoreCase(action.slotFilter);
            String slotLbl = autoSlot ? "自动" : SlotTarget.parse(action.slotFilter).getDisplayName();
            int slotW = Math.min(240, ctrlW);
            slotBtnBox = new HitBox("slot_pick", ctrlX, targetY + 24, slotW, 18);
            boolean slotHov = VaeDrawHelper.hit(mx, my, slotBtnBox.x, slotBtnBox.y, slotBtnBox.w, slotBtnBox.h);
            VaeDrawHelper.drawDropdownButton(gg, slotBtnBox.x, slotBtnBox.y, slotBtnBox.w, slotBtnBox.h,
                    VaeIcon.EQUIP, slotLbl, VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, slotHov, true);
            stepHits.add(slotBtnBox);
            if (slotHov) tip.add(autoSlot ? "按各装备默认位置生效" : "限定生效位置");
        } else {
            VaeDrawHelper.drawText(gg, "属性", winX + 12, targetY + 4, VaeTheme.TEXT_PRIMARY);
            NbtPropertyDef def = currentNbtDef();
            String nbtName = def != null ? def.zhName() : "选择特色属性";
            int nbtW = Math.min(260, ctrlW);
            nbtBtnBox = new HitBox("nbt_pick", ctrlX, targetY, nbtW, 18);
            boolean nbtHov = VaeDrawHelper.hit(mx, my, nbtBtnBox.x, nbtBtnBox.y, nbtBtnBox.w, nbtBtnBox.h);
            VaeDrawHelper.drawDropdownButton(gg, nbtBtnBox.x, nbtBtnBox.y, nbtBtnBox.w, nbtBtnBox.h,
                    VaeIcon.SPARKLE, nbtName, VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, nbtHov, true);
            stepHits.add(nbtBtnBox);
            if (def != null && nbtHov) {
                tip.add(def.description());
            }
        }

        int valY = y + 102;
        boolean isScale = action.type == BatchAction.ActionType.SCALE_ATTRIBUTE
                || action.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
        if (action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE) {
            VaeIcon.TRASH.drawCentered(gg, ctrlX + 6f, valY + 9f, 11f, VaeTheme.ACCENT_RED);
            VaeDrawHelper.drawText(gg, "移除所选属性", ctrlX + 16, valY + 4, VaeTheme.TEXT_MUTED);
        } else if (isSpellBindingNbtActive()) {
            SpellBindingRuleData data = ensureSpellBindingData();
            boolean isAdd = !SpellBindingRuleData.MODE_REMOVE_SPELL.equals(data.op);
            VaeDrawHelper.drawText(gg, "法术操作", winX + 12, valY + 4, VaeTheme.TEXT_PRIMARY);
            boolean addHov = VaeDrawHelper.hit(mx, my, ctrlX, valY, 74, 18);
            VaeDrawHelper.drawIconLabelButton(gg, ctrlX, valY, 74, 18, VaeIcon.ADD, "绑定",
                    isAdd ? VaeDrawHelper.ButtonTone.PURPLE_SELECTED : VaeDrawHelper.ButtonTone.STONE,
                    isAdd ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY, addHov, true);
            stepHits.add(new HitBox("batch_spell_add", ctrlX, valY, 74, 18));
            boolean remHov = VaeDrawHelper.hit(mx, my, ctrlX + 78, valY, 74, 18);
            VaeDrawHelper.drawIconLabelButton(gg, ctrlX + 78, valY, 74, 18, VaeIcon.MINUS, "移除",
                    !isAdd ? VaeDrawHelper.ButtonTone.DANGER : VaeDrawHelper.ButtonTone.STONE,
                    !isAdd ? VaeTheme.ACCENT_RED : VaeTheme.TEXT_SECONDARY, remHov, true);
            stepHits.add(new HitBox("batch_spell_remove", ctrlX + 78, valY, 74, 18));

            int spellRowY = valY + 24;
            VaeDrawHelper.drawText(gg, "目标法术", winX + 12, spellRowY + 4, VaeTheme.TEXT_PRIMARY);
            int spW = Math.min(260, ctrlW);
            boolean spHov = VaeDrawHelper.hit(mx, my, ctrlX, spellRowY, spW, 18);
            VaeDrawHelper.drawButtonSurface(gg, ctrlX, spellRowY, spW, 18, VaeDrawHelper.ButtonTone.STONE, spHov, true);
            IronsSpellbooksBridge.SpellInfo spInfo = (data.spellId != null && !data.spellId.isBlank())
                    ? IronsSpellbooksBridge.getSpellInfo(data.spellId) : null;
            int spLblX = ctrlX + 7;
            if (spInfo != null && spInfo.iconTexture() != null) {
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                gg.blit(spInfo.iconTexture(), ctrlX + 5, spellRowY + 2, 14, 14, 0, 0, 16, 16, 16, 16);
                spLblX = ctrlX + 23;
            }
            String spellLbl = (data.spellId == null || data.spellId.isBlank())
                    ? "选择法术"
                    : IronsSpellbooksBridge.getSpellDisplayName(data.spellId);
            VaeDrawHelper.drawShadowText(gg, VaeDrawHelper.trim(spellLbl, spW - (spLblX - ctrlX) - 18),
                    spLblX, VaeDrawHelper.centeredTextY(spellRowY, 18), VaeTheme.TEXT_PRIMARY);
            VaeIcon.CHEVRON_DOWN.drawCentered(gg, ctrlX + spW - 8f, spellRowY + 9f, 8f,
                    spHov ? VaeTheme.BRASS_TEXT : VaeTheme.TEXT_MUTED);
            stepHits.add(new HitBox("pick_batch_spell", ctrlX, spellRowY, spW, 18));
            if (spHov) tip.add("从铁魔法法术库选择法术");

            if (isAdd) {
                int optRowY = spellRowY + 24;
                VaeDrawHelper.drawText(gg, "法术等级", winX + 12, optRowY + 4, VaeTheme.TEXT_PRIMARY);
                int ox = ctrlX;
                boolean mHov = VaeDrawHelper.hit(mx, my, ox, optRowY, 18, 18);
                VaeDrawHelper.drawIconButton(gg, ox, optRowY, 18, 18, VaeIcon.MINUS, 9,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, mHov, true);
                stepHits.add(new HitBox("batch_spell_lv_minus", ox, optRowY, 18, 18));
                ox += 20;
                VaeDrawHelper.drawInputCell(gg, ox, optRowY, 38, 18, "Lv." + Math.max(1, data.level), VaeTheme.TEXT_PRIMARY, false);
                ox += 40;
                boolean pHov = VaeDrawHelper.hit(mx, my, ox, optRowY, 18, 18);
                VaeDrawHelper.drawIconButton(gg, ox, optRowY, 18, 18, VaeIcon.ADD, 9,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_PRIMARY, pHov, true);
                stepHits.add(new HitBox("batch_spell_lv_plus", ox, optRowY, 18, 18));
                ox += 24;
                if (ox + 72 <= winX + winW - 10) {
                    boolean expHov = VaeDrawHelper.hit(mx, my, ox, optRowY, 72, 18);
                    VaeDrawHelper.drawButtonSurface(gg, ox, optRowY, 72, 18,
                            data.autoExpandSlots ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, expHov, true);
                    VaeDrawHelper.drawCheckBox(gg, ox + 5, optRowY + 4, 10, data.autoExpandSlots, VaeTheme.ACCENT_GREEN, expHov);
                    VaeDrawHelper.drawText(gg, "自动扩容", ox + 19, VaeDrawHelper.centeredTextY(optRowY, 18),
                            data.autoExpandSlots ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    stepHits.add(new HitBox("batch_spell_expand", ox, optRowY, 72, 18));
                    if (expHov) tip.add(data.autoExpandSlots ? "法术槽满时自动多开一个槽" : "法术槽满时跳过该物品");
                }
            }
        } else if (isBooleanNbtActive()) {
            VaeDrawHelper.drawText(gg, "状态", winX + 12, valY + 4, VaeTheme.TEXT_PRIMARY);
            boolean swHov = VaeDrawHelper.hit(mx, my, ctrlX, valY, 36, 18);
            VaeDrawHelper.drawToggleSwitch(gg, ctrlX, valY + 2, 32, 14, action.boolValue, VaeTheme.ACCENT_GREEN, swHov);
            stepHits.add(new HitBox("bool_toggle", ctrlX, valY, 36, 18));
            if (swHov) tip.add(action.boolValue ? "开启" : "关闭");
        } else {
            VaeDrawHelper.drawText(gg, isScale ? "倍率" : "数值", winX + 12, valY + 4, VaeTheme.TEXT_PRIMARY);
            if (isPercentInputActive() && valueInput != null) {
                int unitX = valueInput.getX() + valueInput.getWidth() + 10;
                int bw = VaeDrawHelper.drawInlineTag(gg, unitX, valY + 3, "%", VaeTheme.BRASS_TEXT);
                if (VaeDrawHelper.hit(mx, my, unitX, valY + 3, bw, 11)) tip.add("直接填百分数，例如 25 表示 +25%");
            }
            if (isScale) {
                double[] mults = {0.5, 0.75, 1.25, 1.5, 2.0};
                int px = ctrlX + Math.min(92, winW - 120) + 8;
                int py = valY;
                for (double m : mults) {
                    String lbl = "×" + AttributeSemantic.formatCompact(m);
                    int pw = VaeDrawHelper.textWidth(lbl) + 10;
                    if (px + pw > winX + winW - 10) {
                        px = ctrlX;
                        py += 20;
                    }
                    addHitBtn(gg, mx, my, "mult:" + m, px, py, pw, 18, lbl,
                            VaeDrawHelper.ButtonTone.STONE, VaeTheme.ACCENT_COPPER);
                    px += pw + 4;
                }

                int optY = py + 25;
                VaeDrawHelper.drawText(gg, "取整", winX + 12, optY + 4, VaeTheme.TEXT_PRIMARY);
                int half = Math.max(80, (ctrlW - 6) / 2);
                String basisLbl = action.scaleBasis == ScaleBasis.FINAL_DISPLAY_VALUE ? "按面板值" : "按附加值";
                addHitBtn(gg, mx, my, "scale_basis", ctrlX, optY, half, 17, basisLbl,
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY);
                if (VaeDrawHelper.hit(mx, my, ctrlX, optY, half, 17)) tip.add(action.scaleBasis.getDisplayName());
                addHitBtn(gg, mx, my, "rounding", ctrlX + half + 6, optY, half, 17, action.rounding.getDisplayName(),
                        VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY);
                if (VaeDrawHelper.hit(mx, my, ctrlX + half + 6, optY, half, 17)) tip.add("结果取整方式");

                if (!isNbt) {
                    boolean opHov = VaeDrawHelper.hit(mx, my, ctrlX, optY + 23, ctrlW, 17);
                    VaeDrawHelper.drawButtonSurface(gg, ctrlX, optY + 23, ctrlW, 17,
                            action.onlyIfPresent ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, opHov, true);
                    VaeDrawHelper.drawCheckBox(gg, ctrlX + 6, optY + 26, 10, action.onlyIfPresent, VaeTheme.ACCENT_GREEN, opHov);
                    VaeDrawHelper.drawText(gg, "仅已有此属性", ctrlX + 21, VaeDrawHelper.centeredTextY(optY + 23, 17),
                            action.onlyIfPresent ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    stepHits.add(new HitBox("only_present", ctrlX, optY + 23, ctrlW, 17));
                    if (opHov) tip.add("防误伤：只缩放原本自带这项属性的物品");
                }
            } else if (!isNbt) {
                int opY = valY + 27;
                VaeDrawHelper.drawText(gg, "算法", winX + 12, opY + 4, VaeTheme.TEXT_PRIMARY);
                AttributeOperationMode[] ops = AttributeOperationMode.values();
                int ow = (ctrlW - 8) / 3;
                for (int i = 0; i < ops.length; i++) {
                    boolean sel = action.operation == ops[i];
                    int ox = ctrlX + i * (ow + 4);
                    addHitBtn(gg, mx, my, "op:" + ops[i].name(), ox, opY, ow, 17,
                            ops[i].getFriendlyLabel(),
                            sel ? VaeDrawHelper.ButtonTone.SELECTED : VaeDrawHelper.ButtonTone.STONE,
                            sel ? VaeTheme.TEXT_PRIMARY : VaeTheme.TEXT_SECONDARY);
                    if (VaeDrawHelper.hit(mx, my, ox, opY, ow, 17)) tip.add(ops[i].getExplanation());
                }
                if (action.type != BatchAction.ActionType.ADD_ATTRIBUTE) {
                    boolean opHov = VaeDrawHelper.hit(mx, my, ctrlX, opY + 23, ctrlW, 17);
                    VaeDrawHelper.drawButtonSurface(gg, ctrlX, opY + 23, ctrlW, 17,
                            action.onlyIfPresent ? VaeDrawHelper.ButtonTone.SUCCESS : VaeDrawHelper.ButtonTone.STONE, opHov, true);
                    VaeDrawHelper.drawCheckBox(gg, ctrlX + 6, opY + 26, 10, action.onlyIfPresent, VaeTheme.ACCENT_GREEN, opHov);
                    VaeDrawHelper.drawText(gg, "仅已有此属性", ctrlX + 21, VaeDrawHelper.centeredTextY(opY + 23, 17),
                            action.onlyIfPresent ? VaeTheme.ACCENT_GREEN : VaeTheme.TEXT_SECONDARY);
                    stepHits.add(new HitBox("only_present", ctrlX, opY + 23, ctrlW, 17));
                }
            }
        }
    }

    private void renderStep3(GuiGraphics gg, int y, int mx, int my, List<String> tip) {
        VaeIcon.EYE.drawCentered(gg, winX + 17f, y + 7f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "变更预览", winX + 25, y + 2, VaeTheme.TEXT_PRIMARY);
        if (previewSearchBox != null) {
            VaeDrawHelper.drawRecessedWell(gg, previewSearchX, previewSearchY, previewSearchW, 17,
                    VaeTheme.BG_INPUT, previewSearchBox.isFocused());
            VaeIcon.SEARCH.drawCentered(gg, previewSearchX + 9.5f, previewSearchY + 8.5f, 9f, VaeTheme.TEXT_MUTED);
        }

        int listX = winX + 10;
        int listY = y + 19;
        int listW = winW - 20;
        int listH = Math.max(40, winY + winH - listY - 36);
        VaeDrawHelper.drawRecessedWell(gg, listX, listY, listW, listH);

        int innerX = listX + 2;
        int innerY = listY + 2;
        int innerW = listW - 4;
        int innerH = listH - 4;

        String q = previewSearchBox != null ? previewSearchBox.getValue().trim() : "";
        List<BatchPreviewEngine.ItemDiffRow> rows = new ArrayList<>();
        for (BatchPreviewEngine.ItemDiffRow r : previewSummary.rows()) {
            if (q.isEmpty() || PinyinSearchHelper.matches(q, List.of(), r.displayName(), r.itemId(), r.summaryDiff())) {
                rows.add(r);
            }
        }
        int rowH = 23;
        int visible = Math.max(1, innerH / rowH);
        previewScroll = Math.max(0, Math.min(previewScroll, Math.max(0, rows.size() - visible)));

        enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        if (rows.isEmpty()) {
            previewScrollbar.reset();
            VaeIcon.WARNING.drawCentered(gg, innerX + 13f, innerY + 15f, 10f, VaeTheme.ACCENT_GOLD);
            VaeDrawHelper.drawText(gg,
                    previewSummary.rows().isEmpty() ? "未命中物品" : "无匹配",
                    innerX + 22, innerY + 10, VaeTheme.ACCENT_GOLD);
        } else {
            boolean hasBar = rows.size() > visible;
            int rowW = innerW - (hasBar ? VaeScrollbar.BAR_WIDTH + 2 : 0);
            int nameW = Math.min(130, rowW / 3);
            for (int i = 0; i <= visible && (i + previewScroll) < rows.size(); i++) {
                BatchPreviewEngine.ItemDiffRow r = rows.get(i + previewScroll);
                int ry = innerY + i * rowH;
                if (ry >= innerY + innerH) break;
                boolean bl = draft.selector.blacklistItems.contains(r.itemId());
                int bg = bl ? VaeTheme.BG_DANGER
                        : ((i + previewScroll) % 2 == 0 ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT);
                gg.fill(innerX, ry, innerX + rowW, ry + rowH - 1, bg);
                VaeDrawHelper.drawRowSeparator(gg, innerX, ry + rowH - 1, rowW);
                gg.renderItem(r.sampleStack(), innerX + 4, ry + 3);
                String trimmedName = VaeDrawHelper.trim(r.displayName(), nameW);
                VaeDrawHelper.drawText(gg, trimmedName, innerX + 24, ry + 6, bl ? VaeTheme.TEXT_MUTED : VaeTheme.TEXT_PRIMARY);
                if (bl) {
                    VaeDrawHelper.drawStrikethrough(gg, innerX + 24, ry + 6, VaeDrawHelper.textWidth(trimmedName), VaeTheme.ACCENT_RED);
                }

                int btnW = 18;
                int btnX = innerX + rowW - btnW - 5;
                int diffX = innerX + 28 + nameW;
                int diffW = Math.max(20, btnX - diffX - 6);
                VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(r.summaryDiff(), diffW),
                        diffX, ry + 6, bl ? VaeTheme.TEXT_MUTED : VaeTheme.ACCENT_GREEN);

                boolean inClip = my >= innerY && my < innerY + innerH;
                boolean btnHov = inClip && VaeDrawHelper.hit(mx, my, btnX, ry + 3, btnW, 16);
                VaeDrawHelper.drawIconButton(gg, btnX, ry + 3, btnW, 16,
                        bl ? VaeIcon.RESET : VaeIcon.CLOSE, 9,
                        bl ? VaeDrawHelper.ButtonTone.STONE : VaeDrawHelper.ButtonTone.DANGER,
                        bl ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED, btnHov, true);
                stepHits.add(new HitBox("excl:" + r.itemId(), btnX, ry + 3, btnW, 16));
                if (btnHov) tip.add(bl ? "恢复包含" : "排除此物品");
            }
        }
        disableScaledScissor(gg);
        previewScrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH,
                previewScroll, visible, rows.size(), mx, my);
    }

    private void renderStep4(GuiGraphics gg, int y, int mx, int my, List<String> tip) {
        VaeIcon.EDIT.drawCentered(gg, winX + 17f, y + 9f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "规则名称", winX + 25, y + 4, VaeTheme.TEXT_PRIMARY);
        int sumY = y + 48;
        int sumH = Math.max(68, winY + winH - sumY - 40);
        VaeDrawHelper.drawRecessedWell(gg, winX + 12, sumY, winW - 24, sumH);

        int bx = winX + 22;
        VaeIcon.LAYERS.drawCentered(gg, bx + 5f, sumY + 17f, 10f, VaeTheme.ACCENT_GREEN);
        String hitTxt = String.valueOf(effectiveMatchedCount());
        VaeDrawHelper.drawText(gg, hitTxt, bx + 14, sumY + 12, VaeTheme.ACCENT_GREEN);
        bx += 14 + VaeDrawHelper.textWidth(hitTxt) + 14;
        if (!draft.selector.blacklistItems.isEmpty()) {
            VaeIcon.CLOSE.drawCentered(gg, bx + 5f, sumY + 17f, 9f, VaeTheme.ACCENT_RED);
            VaeDrawHelper.drawText(gg, String.valueOf(draft.selector.blacklistItems.size()), bx + 13, sumY + 12, VaeTheme.ACCENT_RED);
        }

        String actionSummary;
        if (isNbtAction()) {
            if (isSpellBindingNbtActive()) {
                actionSummary = "铁魔法 · " + formatSpellBindingSummary();
            } else {
                String nbtLabel = VaeModMeta.getNbtDisplayName(action.adapterId, action.nbtPropertyKey);
                String valStr = isBooleanNbtActive() ? (action.boolValue ? "ON" : "OFF") : AttributeSemantic.formatCompact(action.value);
                actionSummary = action.type.getDisplayName() + " · " + nbtLabel + " (" + valStr + ")";
            }
        } else {
            String attrName = "*".equals(action.attributeId) ? "全部已有属性"
                    : AttributeSemanticRegistry.getInstance().getLocalizedName(action.attributeId);
            String valStr = action.type == BatchAction.ActionType.SCALE_ATTRIBUTE
                    ? "×" + AttributeSemantic.formatCompact(action.value)
                    : action.type == BatchAction.ActionType.REMOVE_ATTRIBUTE ? "移除" : formatSummaryAttrValue();
            actionSummary = action.type.getDisplayName() + " · " + attrName + " (" + valStr + ")";
        }
        VaeIcon.BOLT.drawCentered(gg, winX + 27f, sumY + 37f, 10f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(actionSummary, winW - 60),
                winX + 36, sumY + 32, VaeTheme.TEXT_PRIMARY);
    }

    private void addHitBtn(GuiGraphics gg, int mx, int my, String id, int x, int y, int w, int h,
                           String label, VaeDrawHelper.ButtonTone tone, int fg) {
        boolean hov = VaeDrawHelper.hit(mx, my, x, y, w, h);
        VaeDrawHelper.drawButton(gg, x, y, w, h, label, tone, fg, hov, true);
        stepHits.add(new HitBox(id, x, y, w, h));
    }

    private void openModDropdown() {
        if (modBtnBox == null) return;
        List<SearchableDropdownOverlay.Option> opts = VaeModMeta.buildModOptions(modCounts, "全部模组", true);
        dropdown.open(modBtnBox.x, modBtnBox.y, modBtnBox.w, modBtnBox.h, vWidth, vHeight,
                true, "搜索模组…", opts, List.of(), "", selectedMod, picked -> {
                    selectedMod = picked;
                    draft.selector.modIds.clear();
                    if (!selectedMod.isEmpty()) draft.selector.modIds.add(selectedMod);
                    refreshPreviewCountOnly();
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
        dropdown.open(slotBtnBox.x, slotBtnBox.y, slotBtnBox.w, slotBtnBox.h, vWidth, vHeight,
                false, "", opts, List.of(), "", action.slotFilter, picked -> action.slotFilter = picked);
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
        dropdown.open(nbtBtnBox.x, nbtBtnBox.y, nbtBtnBox.w, nbtBtnBox.h, vWidth, vHeight,
                false, "", opts, List.of(), "", currentKey, picked -> {
                    int sep = picked.indexOf('|');
                    if (sep > 0) {
                        action.adapterId = picked.substring(0, sep);
                        action.nbtPropertyKey = picked.substring(sep + 1);
                        if (isSpellBindingNbtActive()) {
                            action.type = BatchAction.ActionType.SET_NBT_PROPERTY;
                            ensureSpellBindingData();
                        } else {
                            NbtPropertyDef d = currentNbtDef();
                            if (d != null && d.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                                action.type = BatchAction.ActionType.SET_NBT_PROPERTY;
                                action.boolValue = true;
                            }
                        }
                        syncValueInputVisibilityAndText();
                    }
                });
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (dropdown.isOpen()) {
            return dropdown.mouseClicked(mx, my, button);
        }
        if (step == 3 && previewScrollbar.mouseClicked(mx, my, button, s -> previewScroll = s)) {
            return true;
        }
        if (step == 3 && previewSearchBox != null && button == 0 && !previewSearchBox.getValue().isEmpty()
                && VaeDrawHelper.hit(mx, my, previewSearchX + previewSearchW - 17, previewSearchY + 1, 15, 15)) {
            previewSearchBox.setValue("");
            setFocused(previewSearchBox);
            return true;
        }
        if (button == 0 && VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15)) {
            onClose();
            return true;
        }
        int sw = (winW - 29) / 4;
        if (button == 0) {
            for (int i = 0; i < 4; i++) {
                int sx = winX + 10 + i * (sw + 3);
                if (VaeDrawHelper.hit(mx, my, sx, winY + 29, sw, 18)) {
                    step = i + 1;
                    rebuildStepWidgets();
                    return true;
                }
            }
            int fy = winY + winH - 27;
            if (step > 1 && VaeDrawHelper.hit(mx, my, winX + winW - 158, fy, 64, 19)) {
                step--;
                rebuildStepWidgets();
                return true;
            }
            if (VaeDrawHelper.hit(mx, my, winX + winW - 88, fy, 78, 19)) {
                if (step < 4) {
                    step++;
                    rebuildStepWidgets();
                } else {
                    submitBatchRule();
                }
                return true;
            }
        }

        for (HitBox hb : stepHits) {
            if (!VaeDrawHelper.hit(mx, my, hb.x, hb.y, hb.w, hb.h)) continue;
            if ("mod_pick".equals(hb.id)) {
                if (button == 1) {
                    selectedMod = "";
                    draft.selector.modIds.clear();
                    refreshPreviewCountOnly();
                } else {
                    openModDropdown();
                }
                return true;
            }
            if ("pick_req_attr".equals(hb.id)) {
                if (button == 1) {
                    draft.selector.requiredAttributeId = "";
                    refreshPreviewCountOnly();
                } else {
                    minecraft.setScreen(new AttributePickerModal(this, ItemStack.EMPTY, false, sem -> {
                        draft.selector.requiredAttributeId = sem.attributeId();
                        refreshPreviewCountOnly();
                    }));
                }
                return true;
            }
            if (button != 0) continue;
            if (hb.id.startsWith("tpl_")) {
                applyQuickBatchTemplate(hb.id);
                return true;
            }
            if (hb.id.startsWith("cat:")) {
                String cat = hb.id.substring(4);
                if (draft.selector.categories.contains(cat)) draft.selector.categories.remove(cat);
                else draft.selector.categories.add(cat);
                refreshPreviewCountOnly();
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
                    syncValueInputVisibilityAndText();
                }
                return true;
            }
            if (hb.id.startsWith("op:")) {
                action.operation = AttributeOperationMode.valueOf(hb.id.substring(3));
                syncValueInputVisibilityAndText();
                return true;
            }
            if (hb.id.startsWith("mult:")) {
                double m = Double.parseDouble(hb.id.substring(5));
                action.value = m;
                syncValueInputVisibilityAndText();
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
                    refreshPreviewCountOnly();
                    return true;
                }
                case "clear_req_attr" -> {
                    draft.selector.requiredAttributeId = "";
                    refreshPreviewCountOnly();
                    return true;
                }
                case "bool_toggle" -> {
                    action.boolValue = !action.boolValue;
                    return true;
                }
                case "match_all" -> {
                    draft.selector.matchAllItems = !draft.selector.matchAllItems;
                    refreshPreviewCountOnly();
                    return true;
                }
                case "toggle_adv" -> {
                    advancedFiltersOpen = !advancedFiltersOpen;
                    rebuildStepWidgets();
                    return true;
                }
                case "pick_attr" -> {
                    boolean allowWild = action.type == BatchAction.ActionType.SCALE_ATTRIBUTE;
                    minecraft.setScreen(new AttributePickerModal(this, ItemStack.EMPTY, allowWild, sem -> {
                        action.attributeId = sem.attributeId();
                        action.operation = sem.recommendedOperation();
                        if (action.type == BatchAction.ActionType.ADD_ATTRIBUTE || action.type == BatchAction.ActionType.OFFSET_ATTRIBUTE) {
                            if ("irons_spellbooks:max_mana".equals(sem.attributeId())) action.value = 100.0;
                            else if (sem.showsAsPercent(action.operation)) action.value = 0.20;
                            else action.value = Math.max(1.0, sem.defaultStep() * 2.0);
                        }
                        syncValueInputVisibilityAndText();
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
                    return true;
                }
                case "rounding" -> {
                    action.rounding = action.rounding.next();
                    return true;
                }
                case "only_present" -> {
                    action.onlyIfPresent = !action.onlyIfPresent;
                    return true;
                }
                case "batch_spell_add" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.op = SpellBindingRuleData.MODE_ADD_SPELL;
                    d.locked = true;
                    action.stringValue = d.toJson();
                    return true;
                }
                case "batch_spell_remove" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.op = SpellBindingRuleData.MODE_REMOVE_SPELL;
                    action.stringValue = d.toJson();
                    return true;
                }
                case "pick_batch_spell" -> {
                    minecraft.setScreen(new SpellPickerModal(this, java.util.Set.of(), false, (sp, lv) -> {
                        SpellBindingRuleData d = ensureSpellBindingData();
                        d.spellId = sp.id();
                        d.level = Math.max(1, lv);
                        d.locked = true;
                        action.stringValue = d.toJson();
                    }));
                    return true;
                }
                case "batch_spell_lv_minus" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.level = Math.max(1, d.level - (hasShiftDown() ? 5 : 1));
                    d.locked = true;
                    action.stringValue = d.toJson();
                    return true;
                }
                case "batch_spell_lv_plus" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.level = Math.min(50, d.level + (hasShiftDown() ? 5 : 1));
                    d.locked = true;
                    action.stringValue = d.toJson();
                    return true;
                }
                case "batch_spell_expand" -> {
                    SpellBindingRuleData d = ensureSpellBindingData();
                    d.autoExpandSlots = !d.autoExpandSlots;
                    d.locked = true;
                    action.stringValue = d.toJson();
                    return true;
                }
            }
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    private void submitBatchRule() {
        if (isSpellBindingNbtActive()) {
            SpellBindingRuleData d = ensureSpellBindingData();
            if (d.spellId == null || d.spellId.isBlank()) {
                ClientRuleState.showToast("请先选择要绑定或移除的铁魔法法术");
                step = 2;
                rebuildStepWidgets();
                return;
            }
        }
        if (draft.name == null || draft.name.isBlank()) draft.name = generateSmartRuleName();
        VaeNetwork.sendToServer(new ApplyBatchRuleC2SPacket(ApplyBatchRuleC2SPacket.Op.UPSERT, draft.id, draft));
        onClose();
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dropdown.isOpen() && dropdown.mouseDragged(my)) return true;
        if (step == 3 && previewScrollbar.mouseDragged(my, s -> previewScroll = s)) return true;
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        dropdown.mouseReleased();
        previewScrollbar.mouseReleased();
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        if (dropdown.isOpen()) return dropdown.mouseScrolled(mx, my, delta);
        if (step == 3) {
            previewScroll = Math.max(0, previewScroll - (int) Math.signum(delta));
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

    private record HitBox(String id, int x, int y, int w, int h) {
    }
}

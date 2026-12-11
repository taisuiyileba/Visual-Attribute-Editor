package com.vae.engine;

import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData;
import com.vae.compat.slashblade.SlashBladeCompatAdapter;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.SlotTarget;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dry-Run Diff Preview Engine for the Batch Modification Wizard.
 * Computes exactly which items will be matched and shows before -> after values before applying!
 */
public final class BatchPreviewEngine {
    public record ItemDiffRow(
            String itemId,
            ItemStack sampleStack,
            String displayName,
            String summaryDiff,
            boolean excluded
    ) {
    }

    public record PreviewSummary(
            int totalMatched,
            List<ItemDiffRow> rows
    ) {
    }

    private BatchPreviewEngine() {
    }

    public static PreviewSummary preview(BatchRule draftRule, int maxRows) {
        List<ItemDiffRow> rows = new ArrayList<>();
        int matched = 0;
        if (draftRule == null || draftRule.selector == null) {
            return new PreviewSummary(0, rows);
        }

        RuleEngine engine = RuleEngine.getInstance();
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            if (item == Items.AIR) continue;
            ItemStack stack = new ItemStack(item);
            if (!engine.matchesSelector(stack, draftRule.selector)) continue;

            matched++;
            if (rows.size() < maxRows) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                String itemId = id != null ? id.toString() : "unknown";
                String diff = computeItemSummary(stack, itemId, draftRule);
                rows.add(new ItemDiffRow(itemId, stack, stack.getHoverName().getString(), diff, false));
            }
        }
        return new PreviewSummary(matched, rows);
    }

    private static String computeItemSummary(ItemStack stack, String itemId, BatchRule draftRule) {
        if (draftRule.actions == null || draftRule.actions.isEmpty()) {
            return "未配置操作";
        }
        BatchAction first = draftRule.actions.get(0);
        if (first.isNbtAction()) {
            INbtCompatAdapter adapter = CompatManager.getInstance().getAdapter(first.adapterId);
            if (adapter == null || !adapter.isAvailable() || !adapter.supportsStack(stack)) {
                return "该物品不支持此特性（将被跳过）";
            }
            if (CompatManager.getInstance().isInstanceOnly(first.adapterId, first.nbtPropertyKey)) {
                return "此属性仅可单件编辑";
            }
            var def = adapter.findPropertyDef(first.nbtPropertyKey);
            String propLabel = def != null ? def.zhName() : first.nbtPropertyKey;
            if (IronsSpellbooksCompatAdapter.ADAPTER_ID.equals(first.adapterId)
                    && IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS.equals(first.nbtPropertyKey)) {
                SpellBindingRuleData data = SpellBindingRuleData.fromJson(first.stringValue);
                if (data == null || data.spellId == null || data.spellId.isBlank()) return "尚未选择目标法术";
                String spellName = IronsSpellbooksBridge.getSpellDisplayName(data.spellId);
                return switch (data.op) {
                    case SpellBindingRuleData.MODE_ADD_SPELL -> "绑定法术: +" + spellName + " Lv." + data.level;
                    case SpellBindingRuleData.MODE_REMOVE_SPELL -> "移除法术: " + spellName;
                    case SpellBindingRuleData.MODE_REPLACE_SPELL -> "替换法术 → " + spellName + " Lv." + data.level;
                    default -> "设定绑定法术 (" + (data.spells != null ? data.spells.size() : 0) + "条)";
                };
            }
            if (ApotheosisCompatAdapter.ADAPTER_ID.equals(first.adapterId)
                    && ApotheosisCompatAdapter.PROP_SOCKETS.equals(first.nbtPropertyKey)) {
                if (ApotheosisBridge.isGemItem(stack) || !ApotheosisBridge.supportsAffixEquipment(stack)) {
                    return "此物品不支持神化插槽（将被跳过）";
                }
                int before = ApotheosisBridge.readBaseSockets(stack);
                int installed = ApotheosisBridge.readInstalledGemCount(stack);
                boolean isAdd = "ADD".equalsIgnoreCase(first.stringValue);
                boolean isScale = first.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
                double raw = isScale ? before * first.value : (isAdd ? before + first.value : first.value);
                int after = ApotheosisRuleData.clampSockets((int) Math.round(raw));
                if (ApotheosisBridge.previewEffectiveSockets(stack, after) < installed) {
                    return "已镶嵌 " + installed + " 颗宝石，无法缩减（将被跳过）";
                }
                return "宝石插槽: " + before + " → " + after + " 孔";
            }
            if (def != null && def.valueType() == com.vae.compat.NbtPropertyDef.ValueType.BOOLEAN) {
                boolean beforeBool = adapter.readBoolean(stack, first.nbtPropertyKey);
                return propLabel + ": " + (beforeBool ? "开启" : "关闭") + " → " + (first.boolValue ? "开启" : "关闭");
            }
            double before = adapter.readNumeric(stack, first.nbtPropertyKey);
            boolean scale = first.type == BatchAction.ActionType.SCALE_NBT_PROPERTY;
            double after = scale ? before * first.value : first.value;
            if (def != null) {
                after = Math.max(def.min(), Math.min(def.max(),
                        def.valueType() == com.vae.compat.NbtPropertyDef.ValueType.INT ? Math.round(after) : after));
            }
            if (adapter instanceof SlashBladeCompatAdapter) {
                ItemStack sample = stack.copy();
                NbtPropertyRule rule = scale
                        ? NbtPropertyRule.scaleNumber(first.adapterId, first.nbtPropertyKey, first.value)
                        : NbtPropertyRule.setNumber(first.adapterId, first.nbtPropertyKey, first.value);
                if (!adapter.applyRule(sample, rule)) return "该刀无法应用此数值（将被跳过）";
                after = adapter.readNumeric(sample, first.nbtPropertyKey);
            }
            return propLabel + ": " + AttributeSemantic.formatCompact(before)
                    + " → " + AttributeSemantic.formatCompact(after);
        }

        SlotTarget slot = (first.slotFilter == null || SlotTarget.AUTO.equalsIgnoreCase(first.slotFilter))
                ? ItemClassifier.resolveDefaultSlot(stack)
                : SlotTarget.parse(first.slotFilter);

        Map<String, List<RuleEngine.ModifierState>> base = engineBaseline(stack, slot);
        List<RuleEngine.CompiledStep> testSteps = new ArrayList<>();
        String attrId = first.attributeId != null ? first.attributeId.toLowerCase(Locale.ROOT) : "";

        // Simulate single action directly on baseline
        RuleEngine.EvaluationResult beforeRes = RuleEngine.evaluatePure(itemId, slot, base, List.of());

        com.vae.model.AttributeRuleEntry entry = switch (first.type) {
            case SCALE_ATTRIBUTE -> com.vae.model.AttributeRuleEntry.scale(first.attributeId, first.value, first.scaleBasis, first.rounding);
            case ADD_ATTRIBUTE, OFFSET_ATTRIBUTE -> com.vae.model.AttributeRuleEntry.add(first.attributeId, first.value, first.operation);
            case SET_ATTRIBUTE -> {
                var e = com.vae.model.AttributeRuleEntry.setFinal(first.attributeId, first.value);
                e.operation = first.operation;
                yield e;
            }
            case REMOVE_ATTRIBUTE -> com.vae.model.AttributeRuleEntry.remove(first.attributeId);
            default -> null;
        };
        if (entry != null) {
            testSteps.add(new RuleEngine.CompiledStep("预览", true, entry,
                    first.type == BatchAction.ActionType.SCALE_ATTRIBUTE || first.type == BatchAction.ActionType.OFFSET_ATTRIBUTE
                            ? first.onlyIfPresent : false));
        }

        RuleEngine.EvaluationResult afterRes = RuleEngine.evaluatePure(itemId, slot, base, testSteps);
        if (afterRes.touchedAttributes.isEmpty()) {
            return "无对应属性（跳过）";
        }
        String sampleAttr = "*".equals(attrId) ? afterRes.touchedAttributes.iterator().next() : attrId;
        AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(sampleAttr);
        List<RuleEngine.ModifierState> bMods = beforeRes.finalModifiers.get(sampleAttr);
        List<RuleEngine.ModifierState> aMods = afterRes.finalModifiers.get(sampleAttr);

        String bStr = (bMods == null || bMods.isEmpty()) ? "无"
                : formatVal(sem, RuleEngine.computeDisplayFinalValue(sampleAttr, bMods), RuleEngine.dominantOperation(bMods));
        String aStr = (aMods == null || aMods.isEmpty()) ? "已移除"
                : formatVal(sem, RuleEngine.computeDisplayFinalValue(sampleAttr, aMods), RuleEngine.dominantOperation(aMods));

        return sem.zhName() + ": " + bStr + " → " + aStr;
    }

    private static Map<String, List<RuleEngine.ModifierState>> engineBaseline(ItemStack stack, SlotTarget slot) {
        return RuleEngine.getInstance().getBaselineModifiers(stack, slot);
    }

    private static String formatVal(AttributeSemantic sem, double v, com.vae.model.AttributeOperationMode op) {
        if (sem.playerBaseOffset() != 0.0 && op == com.vae.model.AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(v);
        }
        return sem.formatValue(v, op, true);
    }
}

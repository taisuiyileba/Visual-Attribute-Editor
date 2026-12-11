package com.vae.engine;

import com.google.common.collect.Multimap;
import com.vae.compat.CompatManager;
import com.vae.compat.VanillaNbtCompatAdapter;
import com.vae.compat.curios.CuriosBridge;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleAction;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.BatchSelector;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.RoundingMode;
import com.vae.model.ScaleBasis;
import com.vae.model.SlotTarget;
import com.vae.model.VaeRuleSet;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core Rule Engine shared by server (authoritative) and client (synced preview & tooltips).
 * Uses an O(1) pre-compiled cache per (ItemId, SlotTarget) for zero overhead on unmodified items,
 * and exposes pure mathematical evaluation + Source Breakdown Traces for beginner-friendly transparency.
 */
public final class RuleEngine {
    private static final RuleEngine INSTANCE = new RuleEngine();

    public static final int MOD_NONE = 0;
    public static final int MOD_SINGLE = 1;
    public static final int MOD_BATCH = 2;

    private volatile VaeRuleSet activeRules = new VaeRuleSet();
    private final Map<String, CompiledSlotPlan> slotCache = new ConcurrentHashMap<>();
    private final Map<String, List<NbtPropertyRule>> nbtCache = new ConcurrentHashMap<>();
    private final Set<String> singleRuleItemIds = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> itemModificationMaskCache = new ConcurrentHashMap<>();
    private volatile boolean hasAnyGlobalNbtRules = false;
    private volatile boolean hasEquipmentRules;
    private volatile long equipmentGeneration;

    private static final ThreadLocal<Boolean> SUPPRESS_EVENT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private RuleEngine() {
    }

    public static RuleEngine getInstance() {
        return INSTANCE;
    }

    public VaeRuleSet getRuleSet() {
        return activeRules;
    }

    public synchronized void setRuleSet(VaeRuleSet newRules) {
        VaeRuleSet prepared = newRules != null ? newRules.deepCopy() : new VaeRuleSet();
        removeInstanceOnlyGlobalRules(prepared);
        prepared.sortBatchRules();
        this.activeRules = prepared;
        rebuildCaches();
    }

    public synchronized void publishRuleSet(VaeRuleSet newRules) {
        newRules.revision = Math.max(activeRules.revision, newRules.revision) + 1;
        removeInstanceOnlyGlobalRules(newRules);
        setRuleSet(newRules);
    }

    private static void removeInstanceOnlyGlobalRules(VaeRuleSet rules) {
        CompatManager compat = CompatManager.getInstance();
        for (ItemGlobalRule rule : rules.itemRules.values()) {
            if (rule != null && rule.nbtProperties != null) {
                rule.nbtProperties.removeIf(property -> property != null
                        && compat.isInstanceOnly(property.adapterId, property.propertyKey));
            }
        }
        rules.pruneEmptyItemRules();
        rules.batchRules.removeIf(rule -> rule != null && rule.actions != null
                && rule.actions.removeIf(action -> action != null && action.isNbtAction()
                        && compat.isInstanceOnly(action.adapterId, action.nbtPropertyKey))
                && rule.actions.isEmpty());
    }

    public synchronized void rebuildCaches() {
        slotCache.clear();
        nbtCache.clear();
        singleRuleItemIds.clear();
        itemModificationMaskCache.clear();
        boolean anyNbt = false;
        boolean anyEquipment = false;

        if (activeRules.itemRules != null) {
            for (Map.Entry<String, ItemGlobalRule> e : activeRules.itemRules.entrySet()) {
                ItemGlobalRule r = e.getValue();
                if (r != null && r.enabled && !r.isEmpty()) {
                    singleRuleItemIds.add(e.getKey());
                    anyEquipment |= r.slots != null && r.slots.values().stream()
                            .anyMatch(entries -> entries != null && !entries.isEmpty());
                    if (r.nbtProperties != null && !r.nbtProperties.isEmpty()) {
                        anyNbt = true;
                    }
                }
            }
        }
        if (activeRules.batchRules != null) {
            for (BatchRule br : activeRules.batchRules) {
                if (br != null && br.enabled && br.actions != null) {
                    for (BatchAction a : br.actions) {
                        if (a == null || a.type == null) continue;
                        if (a.isNbtAction()) {
                            anyNbt = true;
                        } else {
                            anyEquipment = true;
                        }
                    }
                }
            }
        }
        hasAnyGlobalNbtRules = anyNbt;
        boolean refreshEquipment = hasEquipmentRules || anyEquipment;
        hasEquipmentRules = anyEquipment;
        if (refreshEquipment) equipmentGeneration++;
    }

    public long getEquipmentGeneration() {
        return equipmentGeneration;
    }

    public boolean hasEquipmentPlan(ItemStack stack, SlotTarget slot) {
        if (!hasEquipmentRules || stack.isEmpty() || InstanceNbtEditor.isInstanceLocked(stack)) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && !getCompiledPlan(stack, id.toString(), slot).steps.isEmpty();
    }

    public boolean hasGlobalNbtRules() {
        return hasAnyGlobalNbtRules;
    }

    public boolean isItemModified(Item item) {
        return getItemModificationMask(item) != MOD_NONE;
    }

    public boolean hasSingleItemRule(Item item) {
        if (item == null) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id != null && singleRuleItemIds.contains(id.toString());
    }

    public int getItemModificationMask(Item item) {
        if (item == null) return MOD_NONE;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) return MOD_NONE;
        String key = id.toString();
        Integer cached = itemModificationMaskCache.get(key);
        if (cached != null) return cached;
        int mask = singleRuleItemIds.contains(key) ? MOD_SINGLE : MOD_NONE;
        if (activeRules.batchRules != null && !activeRules.batchRules.isEmpty()) {
            ItemStack probe = new ItemStack(item);
            for (BatchRule br : activeRules.batchRules) {
                if (br != null && br.enabled && matchesSelector(probe, br.selector)) {
                    mask |= MOD_BATCH;
                    break;
                }
            }
        }
        itemModificationMaskCache.put(key, mask);
        return mask;
    }

    /** Called by ItemStackMaxDamageMixin; fast path when unmodified. */
    public int resolveMaxDamage(ItemStack stack, int originalMaxDamage) {
        if (stack.isEmpty() || originalMaxDamage <= 0) return originalMaxDamage;
        // 1. Instance NBT custom max damage takes highest priority
        if (stack.hasTag() && stack.getTag().contains(VanillaNbtCompatAdapter.TAG_CUSTOM_MAX_DAMAGE)) {
            int inst = stack.getTag().getInt(VanillaNbtCompatAdapter.TAG_CUSTOM_MAX_DAMAGE);
            if (inst > 0) return inst;
        }
        if (!hasAnyGlobalNbtRules) return originalMaxDamage;

        List<NbtPropertyRule> rules = getCompiledNbtRulesFor(stack);
        if (rules.isEmpty()) return originalMaxDamage;

        int result = originalMaxDamage;
        for (NbtPropertyRule rule : rules) {
            if (VanillaNbtCompatAdapter.ADAPTER_ID.equals(rule.adapterId)
                    && VanillaNbtCompatAdapter.PROP_MAX_DAMAGE.equals(rule.propertyKey)) {
                result = switch (rule.mode) {
                    case "SCALE" -> Math.max(1, (int) Math.round(result * rule.numericValue));
                    case "ADD" -> Math.max(1, (int) Math.round(result + rule.numericValue));
                    default -> Math.max(1, (int) Math.round(rule.numericValue));
                };
            }
        }
        return result;
    }

    public List<NbtPropertyRule> getCompiledNbtRulesFor(ItemStack stack) {
        if (stack.isEmpty() || !hasAnyGlobalNbtRules) return List.of();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return List.of();
        String itemId = id.toString();

        return nbtCache.computeIfAbsent(itemId, k -> {
            List<NbtPropertyRule> collected = new ArrayList<>();
            if (activeRules.batchRules != null) {
                for (BatchRule br : activeRules.batchRules) {
                    if (br == null || !br.enabled || br.actions == null) continue;
                    if (!matchesSelector(stack, br.selector)) continue;
                    for (BatchAction a : br.actions) {
                        if (a == null) continue;
                        if (a.type == BatchAction.ActionType.SET_NBT_PROPERTY) {
                            NbtPropertyRule nr = new NbtPropertyRule();
                            nr.adapterId = a.adapterId;
                            nr.propertyKey = a.nbtPropertyKey;
                            nr.mode = "ADD".equalsIgnoreCase(a.stringValue) ? "ADD" : "SET";
                            nr.numericValue = a.value;
                            nr.boolValue = a.boolValue;
                            nr.stringValue = a.stringValue != null ? a.stringValue : "";
                            collected.add(nr);
                        } else if (a.type == BatchAction.ActionType.SCALE_NBT_PROPERTY) {
                            collected.add(NbtPropertyRule.scaleNumber(a.adapterId, a.nbtPropertyKey, a.value));
                        }
                    }
                }
            }
            ItemGlobalRule itemRule = activeRules.itemRules != null ? activeRules.itemRules.get(itemId) : null;
            if (itemRule != null && itemRule.enabled && itemRule.nbtProperties != null) {
                collected.addAll(itemRule.nbtProperties);
            }
            return collected.isEmpty() ? List.of() : Collections.unmodifiableList(collected);
        });
    }

    /** Hook for Forge ItemAttributeModifierEvent (LOW priority). */
    public void applyToVanillaEvent(ItemStack stack, EquipmentSlot eqSlot, ItemAttributeModifierEvent event) {
        if (!hasEquipmentRules || Boolean.TRUE.equals(SUPPRESS_EVENT.get())) return;
        if (stack.isEmpty() || InstanceNbtEditor.isInstanceLocked(stack)) return;

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return;
        SlotTarget slot = SlotTarget.ofVanilla(eqSlot);
        CompiledSlotPlan plan = getCompiledPlan(stack, id.toString(), slot);
        if (plan.steps.isEmpty()) return;

        Map<String, List<ModifierState>> baseline = captureBaseline(event.getModifiers());
        EvaluationResult eval = evaluatePure(id.toString(), slot, baseline, plan.steps);

        // Apply diff cleanly onto Forge event
        for (String removedAttr : eval.touchedAttributes) {
            Attribute attr = resolveAttribute(removedAttr);
            if (attr != null) {
                event.removeAttribute(attr);
            }
        }
        for (Map.Entry<String, List<ModifierState>> entry : eval.finalModifiers.entrySet()) {
            if (!eval.touchedAttributes.contains(entry.getKey())) continue;
            Attribute attr = resolveAttribute(entry.getKey());
            if (attr == null) continue;
            for (ModifierState mod : entry.getValue()) {
                event.addModifier(attr, new AttributeModifier(mod.uuid, mod.name, mod.amount, mod.operation.toVanilla()));
            }
        }
    }

    /** Curios-agnostic evaluation hook called by isolated CuriosCompatImpl when Curios is installed. */
    @Nullable
    public EvaluationResult evaluateForExternalModifiers(
            ItemStack stack,
            SlotTarget slot,
            UUID slotUuid,
            Multimap<Attribute, AttributeModifier> currentModifiers
    ) {
        if (!hasEquipmentRules || Boolean.TRUE.equals(SUPPRESS_EVENT.get())) return null;
        if (stack.isEmpty() || InstanceNbtEditor.isInstanceLocked(stack)) return null;

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return null;
        CompiledSlotPlan plan = getCompiledPlan(stack, id.toString(), slot);
        if (plan.steps.isEmpty()) return null;

        Map<String, List<ModifierState>> baseline = captureBaseline(currentModifiers);
        // Include the physical Curios slot when generating a modifier UUID.
        return evaluatePure(id + "|" + slotUuid, slot, baseline, plan.steps);
    }

    /** Item defaults or raw vanilla NBT, before Forge posts ItemAttributeModifierEvent. */
    public Map<String, List<ModifierState>> getStaticVanillaModifiers(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty() || slot == null) return new LinkedHashMap<>();
        return captureBaseline(VanillaAttributeStorage.read(stack, slot));
    }

    /** Evaluates baseline (unmodified) modifiers for UI preview & source breakdown. */
    public Map<String, List<ModifierState>> getBaselineModifiers(ItemStack stack, SlotTarget slot) {
        if (stack.isEmpty() || slot == null) return new LinkedHashMap<>();
        Boolean prev = SUPPRESS_EVENT.get();
        SUPPRESS_EVENT.set(Boolean.TRUE);
        try {
            if (slot.isVanilla()) {
                EquipmentSlot eq = slot.toEquipmentSlot();
                if (eq == null) return new LinkedHashMap<>();
                return captureBaseline(stack.getAttributeModifiers(eq));
            } else {
                return captureBaseline(CuriosBridge.getBaselineCurioModifiers(stack, slot.getCurioSlotId()));
            }
        } finally {
            SUPPRESS_EVENT.set(prev);
        }
    }

    /** Full evaluation including human-readable source trace for UI inspection & preview! */
    public EvaluationResult inspectWithTrace(ItemStack stack, SlotTarget slot) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String itemId = id != null ? id.toString() : "minecraft:air";
        Map<String, List<ModifierState>> baseline = getBaselineModifiers(stack, slot);
        CompiledSlotPlan plan = getCompiledPlan(stack, itemId, slot);
        return evaluatePure(itemId, slot, baseline, plan.steps);
    }

    /** Pure-Java evaluation simulating what would happen if an extra candidate rule set were active. */
    public EvaluationResult previewWithCustomEntries(ItemStack stack, SlotTarget slot, List<AttributeRuleEntry> candidateEntries) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String itemId = id != null ? id.toString() : "minecraft:air";
        Map<String, List<ModifierState>> baseline = getBaselineModifiers(stack, slot);

        List<CompiledStep> steps = new ArrayList<>();
        // Include active batch rules first
        if (activeRules.batchRules != null) {
            for (BatchRule br : activeRules.batchRules) {
                if (br == null || !br.enabled) continue;
                if (matchesSelector(stack, br.selector)) {
                    collectBatchSteps(stack, slot, br, steps);
                }
            }
        }
        // Then apply the unsaved candidate single-item edits
        if (candidateEntries != null) {
            for (AttributeRuleEntry entry : candidateEntries) {
                if (entry != null && entry.attributeId != null && !entry.attributeId.isBlank()) {
                    steps.add(new CompiledStep("当前编辑", false, entry));
                }
            }
        }
        return evaluatePure(itemId, slot, baseline, steps);
    }

    public CompiledSlotPlan getCompiledPlan(ItemStack stack, String itemId, SlotTarget slot) {
        String cacheKey = itemId + "|" + slot.getId();
        return slotCache.computeIfAbsent(cacheKey, k -> compilePlan(stack, itemId, slot));
    }

    private CompiledSlotPlan compilePlan(ItemStack stack, String itemId, SlotTarget slot) {
        List<CompiledStep> steps = new ArrayList<>();
        // 1. Batch rules (priority sorted)
        if (activeRules.batchRules != null) {
            for (BatchRule br : activeRules.batchRules) {
                if (br == null || !br.enabled || br.actions == null) continue;
                if (!matchesSelector(stack, br.selector)) continue;
                collectBatchSteps(stack, slot, br, steps);
            }
        }
        // 2. Single-item global overrides (higher priority than batch)
        ItemGlobalRule itemRule = activeRules.itemRules != null ? activeRules.itemRules.get(itemId) : null;
        if (itemRule != null && itemRule.enabled && itemRule.slots != null) {
            List<AttributeRuleEntry> list = itemRule.slots.get(slot.getId());
            if (list != null) {
                for (AttributeRuleEntry e : list) {
                    if (e != null && e.attributeId != null && !e.attributeId.isBlank()) {
                        steps.add(new CompiledStep("单品规则", false, e));
                    }
                }
            }
        }
        return new CompiledSlotPlan(steps.isEmpty() ? List.of() : Collections.unmodifiableList(steps));
    }

    private void collectBatchSteps(ItemStack stack, SlotTarget slot, BatchRule br, List<CompiledStep> out) {
        SlotTarget defaultSlot = ItemClassifier.resolveDefaultSlot(stack);
        for (BatchAction a : br.actions) {
            if (a == null) continue;
            if (a.type == BatchAction.ActionType.SET_NBT_PROPERTY || a.type == BatchAction.ActionType.SCALE_NBT_PROPERTY) {
                continue;
            }
            // Check slot filter
            if (a.slotFilter == null || a.slotFilter.isBlank() || SlotTarget.AUTO.equalsIgnoreCase(a.slotFilter)) {
                if (!slot.equals(defaultSlot)) continue;
            } else {
                if (!slot.getId().equalsIgnoreCase(a.slotFilter)) continue;
            }
            String src = "批量「" + br.name + "」";
            switch (a.type) {
                case SCALE_ATTRIBUTE -> {
                    AttributeRuleEntry entry = AttributeRuleEntry.scale(a.attributeId, a.value, a.scaleBasis, a.rounding);
                    out.add(new CompiledStep(src, true, entry, a.onlyIfPresent));
                }
                case ADD_ATTRIBUTE -> {
                    AttributeRuleEntry entry = AttributeRuleEntry.add(a.attributeId, a.value, a.operation);
                    out.add(new CompiledStep(src, true, entry, false));
                }
                case OFFSET_ATTRIBUTE -> {
                    AttributeRuleEntry entry = AttributeRuleEntry.add(a.attributeId, a.value, a.operation);
                    out.add(new CompiledStep(src, true, entry, a.onlyIfPresent));
                }
                case SET_ATTRIBUTE -> {
                    AttributeRuleEntry entry = AttributeRuleEntry.setFinal(a.attributeId, a.value);
                    entry.operation = a.operation;
                    out.add(new CompiledStep(src, true, entry, a.onlyIfPresent));
                }
                case REMOVE_ATTRIBUTE -> {
                    AttributeRuleEntry entry = AttributeRuleEntry.remove(a.attributeId);
                    out.add(new CompiledStep(src, true, entry, true));
                }
                default -> {}
            }
        }
    }

    /** Evaluates whether an ItemStack matches a BatchSelector. */
    public boolean matchesSelector(ItemStack stack, @Nullable BatchSelector sel) {
        if (stack.isEmpty() || sel == null) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return false;
        String itemId = id.toString();

        if (sel.blacklistItems != null && sel.blacklistItems.contains(itemId)) {
            return false;
        }
        if (sel.whitelistItems != null && !sel.whitelistItems.isEmpty()) {
            if (sel.whitelistItems.contains(itemId)) return true;
            // If whitelist is the ONLY filter, reject non-whitelisted items
            boolean hasOtherFilters = (sel.categories != null && !sel.categories.isEmpty())
                    || (sel.modIds != null && !sel.modIds.isEmpty())
                    || (sel.tags != null && !sel.tags.isEmpty())
                    || (sel.requiredAttributeId != null && !sel.requiredAttributeId.isBlank())
                    || sel.matchAllItems;
            if (!hasOtherFilters) return false;
        }

        boolean anyFilterSpecified = sel.matchAllItems;

        if (sel.modIds != null && !sel.modIds.isEmpty()) {
            anyFilterSpecified = true;
            if (!sel.modIds.contains(id.getNamespace())) return false;
        }

        if (sel.categories != null && !sel.categories.isEmpty()) {
            anyFilterSpecified = true;
            Set<String> itemCats = ItemClassifier.classifyBase(stack);
            boolean catHit = false;
            for (String wanted : sel.categories) {
                if (itemCats.contains(wanted)) {
                    catHit = true;
                    break;
                }
            }
            if (!catHit) return false;
        }

        if (sel.tags != null && !sel.tags.isEmpty()) {
            anyFilterSpecified = true;
            boolean tagHit = false;
            for (String tagStr : sel.tags) {
                if (tagStr == null || tagStr.isBlank()) continue;
                String clean = tagStr.startsWith("#") ? tagStr.substring(1) : tagStr;
                ResourceLocation rl = ResourceLocation.tryParse(clean);
                if (rl != null && stack.is(TagKey.create(ForgeRegistries.Keys.ITEMS, rl))) {
                    tagHit = true;
                    break;
                }
            }
            if (!tagHit) return false;
        }

        if (sel.requiredAttributeId != null && !sel.requiredAttributeId.isBlank()) {
            anyFilterSpecified = true;
            SlotTarget defSlot = ItemClassifier.resolveDefaultSlot(stack);
            Map<String, List<ModifierState>> base = getBaselineModifiers(stack, defSlot);
            List<ModifierState> mods = base.get(sel.requiredAttributeId.toLowerCase(Locale.ROOT));
            if (mods == null || mods.isEmpty()) return false;

            if (sel.minAttributeValue != null || sel.maxAttributeValue != null) {
                double val = computeDisplayFinalValue(sel.requiredAttributeId, mods);
                if (sel.minAttributeValue != null && val < sel.minAttributeValue) return false;
                if (sel.maxAttributeValue != null && val > sel.maxAttributeValue) return false;
            }
        }

        return anyFilterSpecified;
    }

    /**
     * Pure deterministic mathematical evaluation engine (also directly unit-testable without MC runtime!).
     */
    public static EvaluationResult evaluatePure(
            String itemId,
            SlotTarget slot,
            Map<String, List<ModifierState>> baseline,
            List<CompiledStep> steps
    ) {
        Map<String, List<ModifierState>> working = new LinkedHashMap<>();
        for (Map.Entry<String, List<ModifierState>> e : baseline.entrySet()) {
            List<ModifierState> list = new ArrayList<>();
            for (ModifierState m : e.getValue()) {
                list.add(m.copy());
            }
            working.put(e.getKey(), list);
        }

        Set<String> touched = new LinkedHashSet<>();
        Map<String, List<String>> traces = new LinkedHashMap<>();

        // Initialize baseline trace
        for (Map.Entry<String, List<ModifierState>> e : working.entrySet()) {
            String attrId = e.getKey();
            double baseDisp = computeDisplayFinalValue(attrId, e.getValue());
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(attrId);
            List<String> t = new ArrayList<>();
            t.add("原始: " + formatTraceValue(sem, baseDisp, dominantOperation(e.getValue())));
            traces.put(attrId, t);
        }

        int addCounter = 0;
        for (CompiledStep step : steps) {
            AttributeRuleEntry rule = step.entry;
            if (rule == null || rule.attributeId == null || rule.attributeId.isBlank()) continue;

            // Wildcard "*" for scaling all existing attributes
            if ("*".equals(rule.attributeId) && rule.action == AttributeRuleAction.SCALE) {
                List<String> existingKeys = new ArrayList<>(working.keySet());
                for (String key : existingKeys) {
                    applySingleStep(itemId, slot, key, rule, step, working, touched, traces, ++addCounter);
                }
                continue;
            }

            String attrId = rule.attributeId.toLowerCase(Locale.ROOT);
            applySingleStep(itemId, slot, attrId, rule, step, working, touched, traces, ++addCounter);
        }

        return new EvaluationResult(working, touched, traces);
    }

    private static void applySingleStep(
            String itemId,
            SlotTarget slot,
            String attrId,
            AttributeRuleEntry rule,
            CompiledStep step,
            Map<String, List<ModifierState>> working,
            Set<String> touched,
            Map<String, List<String>> traces,
            int addCounter
    ) {
        AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(attrId);
        List<ModifierState> current = working.get(attrId);
        boolean existed = current != null && !current.isEmpty();

        if (step.onlyIfPresent && !existed) {
            return;
        }

        switch (rule.action) {
            case REMOVE -> {
                if (existed) {
                    working.remove(attrId);
                    touched.add(attrId);
                    traces.computeIfAbsent(attrId, k -> new ArrayList<>()).add(step.sourceLabel + ": 已移除");
                }
            }
            case SET_FINAL_VALUE -> {
                AttributeOperationMode op = rule.operation != null ? rule.operation : AttributeOperationMode.ADDITION;
                double rawAmount = rule.value;
                if (op == AttributeOperationMode.ADDITION && sem.playerBaseOffset() != 0.0) {
                    // WYSIWYG: convert target display final value back to underlying offset!
                    rawAmount = rule.value - sem.playerBaseOffset();
                }
                UUID uuid = DeterministicUuid.forReplacement(itemId, slot, attrId, op);
                List<ModifierState> replaced = new ArrayList<>();
                replaced.add(new ModifierState(uuid, "VAE " + step.sourceLabel, rawAmount, op, false));
                working.put(attrId, replaced);
                touched.add(attrId);
                traces.computeIfAbsent(attrId, k -> new ArrayList<>())
                        .add(step.sourceLabel + ": 设为 " + formatTraceValue(sem, rule.value, op));
            }
            case ADD -> {
                AttributeOperationMode op = rule.operation != null ? rule.operation : sem.recommendedOperation();
                UUID uuid = DeterministicUuid.forAddition(itemId, slot, attrId, op, addCounter, rule.customUuid);
                String name = (rule.customName != null && !rule.customName.isBlank()) ? rule.customName : ("VAE " + step.sourceLabel);
                List<ModifierState> list = working.computeIfAbsent(attrId, k -> new ArrayList<>());
                // Avoid duplicate same-UUID overwrite
                list.removeIf(m -> m.uuid.equals(uuid));
                list.add(new ModifierState(uuid, name, rule.value, op, false));
                touched.add(attrId);
                traces.computeIfAbsent(attrId, k -> new ArrayList<>())
                        .add(step.sourceLabel + ": " + sem.formatValue(rule.value, op, true));
            }
            case SCALE -> {
                if (!existed) return;
                double mult = rule.value;
                if (!Double.isFinite(mult)) return;
                RoundingMode rounding = rule.rounding != null ? rule.rounding : RoundingMode.ONE_DECIMAL;
                ScaleBasis basis = rule.scaleBasis != null ? rule.scaleBasis : ScaleBasis.FINAL_DISPLAY_VALUE;

                AttributeOperationMode domOp = dominantOperation(current);
                if (domOp == AttributeOperationMode.ADDITION && basis == ScaleBasis.FINAL_DISPLAY_VALUE && sem.playerBaseOffset() != 0.0) {
                    double curFinal = computeDisplayFinalValue(attrId, current);
                    double newFinal = rounding.apply(curFinal * mult);
                    // Safety lower bound for attack speed / attack damage so weapons never break into negative/zero speed
                    if ("minecraft:generic.attack_speed".equals(attrId)) {
                        newFinal = Math.max(0.1, newFinal);
                    }
                    double rawAmount = newFinal - sem.playerBaseOffset();
                    UUID uuid = DeterministicUuid.forReplacement(itemId, slot, attrId, AttributeOperationMode.ADDITION);
                    List<ModifierState> replaced = new ArrayList<>();
                    replaced.add(new ModifierState(uuid, "VAE Scaled", rawAmount, AttributeOperationMode.ADDITION, false));
                    working.put(attrId, replaced);
                    touched.add(attrId);
                    traces.computeIfAbsent(attrId, k -> new ArrayList<>())
                            .add(step.sourceLabel + ": ×" + AttributeSemantic.formatCompact(mult) + " → " + AttributeSemantic.formatCompact(newFinal));
                } else {
                    List<ModifierState> scaledList = new ArrayList<>();
                    for (ModifierState m : current) {
                        double scaled = m.amount * mult;
                        if (m.operation == AttributeOperationMode.ADDITION && !sem.percentDisplay()) {
                            scaled = rounding.apply(scaled);
                        } else {
                            scaled = Math.round(scaled * 1000.0) / 1000.0;
                        }
                        scaledList.add(new ModifierState(m.uuid, m.name, scaled, m.operation, m.original));
                    }
                    working.put(attrId, scaledList);
                    touched.add(attrId);
                    double afterDisp = computeDisplayFinalValue(attrId, scaledList);
                    traces.computeIfAbsent(attrId, k -> new ArrayList<>())
                            .add(step.sourceLabel + ": ×" + AttributeSemantic.formatCompact(mult) + " → " + formatTraceValue(sem, afterDisp, domOp));
                }
            }
        }
    }

    public static double computeDisplayFinalValue(String attributeId, List<ModifierState> modifiers) {
        if (modifiers == null || modifiers.isEmpty()) return 0.0;
        AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(attributeId);
        double addSum = 0.0;
        double multBaseSum = 0.0;
        double multTotalProd = 1.0;
        boolean hasAdd = false;
        for (ModifierState m : modifiers) {
            switch (m.operation) {
                case ADDITION -> {
                    addSum += m.amount;
                    hasAdd = true;
                }
                case MULTIPLY_BASE -> multBaseSum += m.amount;
                case MULTIPLY_TOTAL -> multTotalProd *= (1.0 + m.amount);
            }
        }
        if (hasAdd || sem.playerBaseOffset() != 0.0) {
            double base = sem.playerBaseOffset() + addSum;
            return base * (1.0 + multBaseSum) * multTotalProd;
        }
        if (multBaseSum != 0.0) {
            return multBaseSum;
        }
        return multTotalProd - 1.0;
    }

    public static AttributeOperationMode dominantOperation(List<ModifierState> modifiers) {
        if (modifiers == null || modifiers.isEmpty()) return AttributeOperationMode.ADDITION;
        for (ModifierState m : modifiers) {
            if (m.operation == AttributeOperationMode.ADDITION) return AttributeOperationMode.ADDITION;
        }
        return modifiers.get(0).operation;
    }

    private static String formatTraceValue(AttributeSemantic sem, double val, AttributeOperationMode op) {
        if (sem.playerBaseOffset() != 0.0 && op == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(val);
        }
        return sem.formatValue(val, op, true);
    }

    private static Map<String, List<ModifierState>> captureBaseline(Multimap<Attribute, AttributeModifier> map) {
        Map<String, List<ModifierState>> out = new LinkedHashMap<>();
        if (map == null || map.isEmpty()) return out;
        for (Map.Entry<Attribute, Collection<AttributeModifier>> entry : map.asMap().entrySet()) {
            ResourceLocation rl = ForgeRegistries.ATTRIBUTES.getKey(entry.getKey());
            if (rl == null) continue;
            String attrId = rl.toString().toLowerCase(Locale.ROOT);
            List<ModifierState> list = new ArrayList<>();
            for (AttributeModifier mod : entry.getValue()) {
                list.add(new ModifierState(mod.getId(), mod.getName(), mod.getAmount(),
                        AttributeOperationMode.fromVanilla(mod.getOperation()), true));
            }
            out.put(attrId, list);
        }
        return out;
    }

    @Nullable
    public static Attribute resolveAttribute(String attributeId) {
        ResourceLocation rl = ResourceLocation.tryParse(attributeId);
        return rl != null ? ForgeRegistries.ATTRIBUTES.getValue(rl) : null;
    }

    // ===== Helper Value Types =====

    public static class ModifierState {
        public final UUID uuid;
        public final String name;
        public final double amount;
        public final AttributeOperationMode operation;
        public final boolean original;

        public ModifierState(UUID uuid, String name, double amount, AttributeOperationMode operation, boolean original) {
            this.uuid = uuid;
            this.name = name;
            this.amount = amount;
            this.operation = operation;
            this.original = original;
        }

        public ModifierState copy() {
            return new ModifierState(uuid, name, amount, operation, original);
        }
    }

    public static class CompiledStep {
        public final String sourceLabel;
        public final boolean fromBatch;
        public final AttributeRuleEntry entry;
        public final boolean onlyIfPresent;

        public CompiledStep(String sourceLabel, boolean fromBatch, AttributeRuleEntry entry) {
            this(sourceLabel, fromBatch, entry, false);
        }

        public CompiledStep(String sourceLabel, boolean fromBatch, AttributeRuleEntry entry, boolean onlyIfPresent) {
            this.sourceLabel = sourceLabel;
            this.fromBatch = fromBatch;
            this.entry = entry;
            this.onlyIfPresent = onlyIfPresent;
        }
    }

    public record CompiledSlotPlan(List<CompiledStep> steps) {
    }

    public static class EvaluationResult {
        public final Map<String, List<ModifierState>> finalModifiers;
        public final Set<String> touchedAttributes;
        public final Map<String, List<String>> traces;

        public EvaluationResult(Map<String, List<ModifierState>> finalModifiers,
                                Set<String> touchedAttributes,
                                Map<String, List<String>> traces) {
            this.finalModifiers = finalModifiers;
            this.touchedAttributes = touchedAttributes;
            this.traces = traces;
        }
    }
}

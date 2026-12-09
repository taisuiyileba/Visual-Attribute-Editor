package com.vae.engine;

import com.vae.VisualAttributeEditor;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.enchantment.EnchantmentRuleData;
import com.vae.engine.NbtEditHistory.Property;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.NbtPropertyRule;
import com.vae.model.SlotTarget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Safe Single-ItemStack NBT Editor.
 * - Automatically preserves original default attributes (never wipes a diamond sword's base damage/speed!).
 * - Records the attribute list or adapter fields affected by an edit before writing them.
 * - Supports vanilla `AttributeModifiers`, Curios `CurioAttributeModifiers`, and all registered NBT compat adapters.
 */
public final class InstanceNbtEditor {
    public static final String TAG_SNAPSHOT = "vae_snapshot";
    public static final String TAG_INSTANCE_LOCKED = "vae_instance_locked";
    public static final String TAG_GLOBAL_NBT_REV = "vae_global_nbt_rev";
    private static final String TAG_LEGACY_GLOBAL_NBT_SNAP = "vae_global_nbt_snap";
    private static final String TAG_GLOBAL_NBT_FIELDS = "vae_global_nbt_fields";
    private static final String TAG_GLOBAL_NBT_SESSION = "vae_global_nbt_session";
    private static final String INSTANCE_FIELDS = "nbt_fields";
    private static final String BOOK_CONVERSION = "book_conversion";
    private static final String LEGACY_INSTANCE_ADAPTERS = "adapters";
    private static final Property ENCHANTMENTS = new Property(
            EnchantmentCompatAdapter.ADAPTER_ID, EnchantmentCompatAdapter.PROP_ENCHANTMENTS);
    private static final Set<Property> REPORTED_CONFLICTS = new HashSet<>();
    private static long globalNbtSession = ThreadLocalRandom.current().nextLong();

    private InstanceNbtEditor() {
    }

    public static boolean hasInstanceSnapshot(ItemStack stack) {
        return !stack.isEmpty() && stack.hasTag() && stack.getTag().contains(TAG_SNAPSHOT, Tag.TAG_COMPOUND);
    }

    public static boolean isInstanceLocked(ItemStack stack) {
        return !stack.isEmpty() && stack.hasTag() && stack.getTag().getBoolean(TAG_INSTANCE_LOCKED);
    }

    private static CompoundTag snapshot(ItemStack stack) {
        CompoundTag root = stack.getOrCreateTag();
        if (!root.contains(TAG_SNAPSHOT, Tag.TAG_COMPOUND)) {
            root.put(TAG_SNAPSHOT, new CompoundTag());
        }
        return root.getCompound(TAG_SNAPSHOT);
    }

    private static void captureAttributeList(ItemStack stack, String key, String present, String saved) {
        CompoundTag snap = snapshot(stack);
        if (snap.contains(present)) return;
        CompoundTag root = stack.getTag();
        boolean exists = root.contains(key, Tag.TAG_LIST);
        snap.putBoolean(present, exists);
        if (exists) snap.put(saved, root.getList(key, Tag.TAG_COMPOUND).copy());
    }

    public static void invalidateGlobalNbtSync() {
        globalNbtSession = ThreadLocalRandom.current().nextLong();
        REPORTED_CONFLICTS.clear();
    }

    public enum EditStatus { APPLIED, FAILED, STACKED_BOOK }

    public record EditResult(ItemStack stack, EditStatus status) {}

    public record RestoreResult(ItemStack stack, boolean restored) {}

    /** An enchantment edit is committed as a unit, including any conversion of the original book. */
    public static EditResult applyInstanceEdits(
            ItemStack stack,
            SlotTarget slot,
            List<AttributeRuleEntry> entries,
            List<NbtPropertyRule> nbtRules
    ) {
        if (stack.isEmpty()) return new EditResult(stack, EditStatus.FAILED);
        boolean editsEnchantments = false;
        boolean convertBook = false;
        if (nbtRules != null) {
            for (NbtPropertyRule rule : nbtRules) {
                if (!EnchantmentCompatAdapter.isEnchantmentRule(rule)) continue;
                EnchantmentRuleData data = EnchantmentRuleData.fromJson(rule.stringValue);
                if (data == null || !"SET".equals(rule.mode) || editsEnchantments) {
                    return new EditResult(stack, EditStatus.FAILED);
                }
                editsEnchantments = true;
                convertBook = stack.is(Items.BOOK) && !data.enchantments.isEmpty();
            }
        }
        if (convertBook && stack.getCount() != 1) return new EditResult(stack, EditStatus.STACKED_BOOK);
        ItemStack target = stack;
        if (convertBook) target = convertToEnchantedBook(stack);
        else if (editsEnchantments) target = stack.copy();
        return applyRules(target, slot, entries, nbtRules)
                ? new EditResult(target, EditStatus.APPLIED) : new EditResult(stack, EditStatus.FAILED);
    }

    private static ItemStack convertToEnchantedBook(ItemStack book) {
        ItemStack converted = withBookType(book, Items.ENCHANTED_BOOK);
        CompoundTag snap = snapshot(converted);
        CompoundTag root = converted.getTag();
        String storedEnchantments = EnchantedBookItem.TAG_STORED_ENCHANTMENTS;
        CompoundTag conversion = new CompoundTag();
        Tag previousStored = root.get(storedEnchantments);
        if (previousStored != null) conversion.put(storedEnchantments, previousStored);
        CompoundTag priorEdit = snap.getCompound(INSTANCE_FIELDS)
                .getCompound(ENCHANTMENTS.adapterId()).getCompound(ENCHANTMENTS.key());
        Tag original = NbtEditHistory.moveFieldHistory(priorEdit, ItemStack.TAG_ENCH,
                storedEnchantments, root.get(ItemStack.TAG_ENCH));
        if (original != null) conversion.put(ItemStack.TAG_ENCH, original.copy());
        snap.put(BOOK_CONVERSION, conversion);
        moveTag(root, ItemStack.TAG_ENCH, storedEnchantments);
        return converted;
    }

    private static ItemStack withBookType(ItemStack stack, Item item) {
        CompoundTag serialized = stack.save(new CompoundTag());
        serialized.putString("id", ForgeRegistries.ITEMS.getKey(item).toString());
        return ItemStack.of(serialized);
    }

    private static void moveTag(CompoundTag root, String source, String target) {
        Tag value = root.get(source);
        root.remove(source);
        if (value == null) root.remove(target);
        else root.put(target, value);
    }

    private static boolean applyRules(
            ItemStack stack,
            SlotTarget slot,
            List<AttributeRuleEntry> entries,
            List<NbtPropertyRule> nbtRules
    ) {
        if (stack.isEmpty()) return false;

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String itemId = id != null ? id.toString() : "minecraft:air";

        if (entries != null && !entries.isEmpty() && slot != null) {
            // Compute pure evaluation starting from item's baseline in this slot
            Map<String, List<RuleEngine.ModifierState>> baseline = RuleEngine.getInstance().getBaselineModifiers(stack, slot);
            List<RuleEngine.CompiledStep> steps = new ArrayList<>();
            for (AttributeRuleEntry e : entries) {
                if (e != null && e.attributeId != null && !e.attributeId.isBlank()) {
                    steps.add(new RuleEngine.CompiledStep("单件定制", false, e));
                }
            }
            RuleEngine.EvaluationResult eval = RuleEngine.evaluatePure(itemId, slot, baseline, steps);

            if (slot.isVanilla() && slot.toEquipmentSlot() != null) {
                captureAttributeList(stack, "AttributeModifiers", "had_vanilla", "vanilla_modifiers");
                writeVanillaAttributeNbt(stack, slot.toEquipmentSlot(), eval.finalModifiers);
                stack.getOrCreateTag().putBoolean(TAG_INSTANCE_LOCKED, true);
            } else if (slot.isCurio() && !slot.getCurioSlotId().isBlank()) {
                captureAttributeList(stack, "CurioAttributeModifiers", "had_curio", "curio_modifiers");
                writeCurioAttributeNbt(stack, slot.getCurioSlotId(), eval.finalModifiers);
                stack.getOrCreateTag().putBoolean(TAG_INSTANCE_LOCKED, true);
            }
        }

        if (nbtRules == null || nbtRules.isEmpty()) return true;
        Map<Property, List<NbtPropertyRule>> groups = NbtEditHistory.group(nbtRules, false);
        if (groups.isEmpty()) return false;
        CompoundTag snap = snapshot(stack);
        CompoundTag root = stack.getTag();
        Map<Property, CompoundTag> instanceFields = NbtEditHistory.read(snap.getCompound(INSTANCE_FIELDS));
        Map<Property, CompoundTag> globalFields = NbtEditHistory.read(root.getCompound(TAG_GLOBAL_NBT_FIELDS));
        boolean success = groups.values().stream().mapToInt(List::size).sum() == nbtRules.size();
        for (var group : groups.entrySet()) {
            Property property = group.getKey();
            if (property.adapterFor(stack) == null) {
                success = false;
                continue;
            }
            if (!instanceFields.containsKey(property)) {
                CompoundTag globallyApplied = globalFields.get(property);
                if (globallyApplied != null && restoreProperty(stack, property, globallyApplied)) {
                    globalFields.remove(property);
                }
            }
            CompoundTag change = instanceFields.computeIfAbsent(property, ignored -> new CompoundTag());
            boolean applied = NbtEditHistory.apply(stack, property, group.getValue(), change);
            if (applied) change.putBoolean("override", true);
            success &= applied;
        }
        putOrRemove(snap, INSTANCE_FIELDS, NbtEditHistory.write(instanceFields));
        putOrRemove(root, TAG_GLOBAL_NBT_FIELDS, NbtEditHistory.write(globalFields));
        root.remove(TAG_GLOBAL_NBT_REV);
        if (snap.isEmpty()) root.remove(TAG_SNAPSHOT);
        if (root.isEmpty()) stack.setTag(null);
        return success;
    }

    private static void writeVanillaAttributeNbt(
            ItemStack stack,
            EquipmentSlot targetSlot,
            Map<String, List<RuleEngine.ModifierState>> newSlotModifiers
    ) {
        if (targetSlot == null) return;
        CompoundTag root = stack.getOrCreateTag();
        ListTag resultList = new ListTag();

        // Keep existing modifiers belonging to OTHER slots (or seed default attributes of other slots if first time)
        if (root.contains("AttributeModifiers", Tag.TAG_LIST)) {
            ListTag existing = root.getList("AttributeModifiers", Tag.TAG_COMPOUND);
            for (int i = 0; i < existing.size(); i++) {
                CompoundTag entry = existing.getCompound(i);
                String entrySlot = entry.getString("Slot");
                if (!targetSlot.getName().equalsIgnoreCase(entrySlot)) {
                    resultList.add(entry.copy());
                }
            }
        } else {
            // Preserve default attributes on all OTHER equipment slots so nothing gets accidentally wiped!
            for (EquipmentSlot other : EquipmentSlot.values()) {
                if (other == targetSlot) continue;
                Map<String, List<RuleEngine.ModifierState>> otherBase =
                        RuleEngine.getInstance().getBaselineModifiers(stack, SlotTarget.ofVanilla(other));
                appendModifiersToTagList(resultList, other.getName(), otherBase);
            }
        }

        appendModifiersToTagList(resultList, targetSlot.getName(), newSlotModifiers);
        root.put("AttributeModifiers", resultList);
    }

    private static void writeCurioAttributeNbt(
            ItemStack stack,
            String curioSlotId,
            Map<String, List<RuleEngine.ModifierState>> newSlotModifiers
    ) {
        if (curioSlotId == null || curioSlotId.isBlank()) return;
        CompoundTag root = stack.getOrCreateTag();
        ListTag resultList = new ListTag();

        if (root.contains("CurioAttributeModifiers", Tag.TAG_LIST)) {
            ListTag existing = root.getList("CurioAttributeModifiers", Tag.TAG_COMPOUND);
            for (int i = 0; i < existing.size(); i++) {
                CompoundTag entry = existing.getCompound(i);
                if (!curioSlotId.equalsIgnoreCase(entry.getString("Slot"))) {
                    resultList.add(entry.copy());
                }
            }
        }

        appendModifiersToTagList(resultList, curioSlotId, newSlotModifiers);
        root.put("CurioAttributeModifiers", resultList);
    }

    private static void appendModifiersToTagList(
            ListTag list,
            String slotName,
            Map<String, List<RuleEngine.ModifierState>> modifiers
    ) {
        for (Map.Entry<String, List<RuleEngine.ModifierState>> entry : modifiers.entrySet()) {
            String attrId = entry.getKey();
            for (RuleEngine.ModifierState mod : entry.getValue()) {
                CompoundTag tag = new CompoundTag();
                tag.putString("AttributeName", attrId);
                tag.putString("Name", mod.name != null ? mod.name : attrId);
                tag.putDouble("Amount", mod.amount);
                tag.putInt("Operation", (mod.operation != null ? mod.operation : AttributeOperationMode.ADDITION).getCode());
                tag.put("UUID", NbtUtils.createUUID(mod.uuid));
                tag.putString("Slot", slotName);
                list.add(tag);
            }
        }
    }

    /** Restores the recorded instance changes. Fields with conflicts remain available for review. */
    public static RestoreResult restoreInstanceSnapshot(ItemStack stack) {
        if (!hasInstanceSnapshot(stack)) return new RestoreResult(stack, false);
        boolean convertedBook = stack.getTag().getCompound(TAG_SNAPSHOT).contains(BOOK_CONVERSION, Tag.TAG_COMPOUND);
        return restoreSnapshot(convertedBook ? stack.copy() : stack);
    }

    private static RestoreResult restoreSnapshot(ItemStack stack) {
        CompoundTag root = stack.getTag();
        CompoundTag snap = root.getCompound(TAG_SNAPSHOT);

        // Legacy snapshots captured both attribute lists, even for an NBT-only edit.
        if (isInstanceLocked(stack)) {
            restoreAttributeList(root, snap, "AttributeModifiers", "had_vanilla", "vanilla_modifiers");
            restoreAttributeList(root, snap, "CurioAttributeModifiers", "had_curio", "curio_modifiers");
        }
        snap.remove("had_vanilla");
        snap.remove("vanilla_modifiers");
        snap.remove("had_curio");
        snap.remove("curio_modifiers");

        Map<Property, CompoundTag> fields = NbtEditHistory.read(snap.getCompound(INSTANCE_FIELDS));
        fields.entrySet().removeIf(entry -> restoreProperty(stack, entry.getKey(), entry.getValue()));
        putOrRemove(snap, INSTANCE_FIELDS, NbtEditHistory.write(fields));

        CompoundTag conversion = snap.getCompound(BOOK_CONVERSION);
        String storedEnchantments = EnchantedBookItem.TAG_STORED_ENCHANTMENTS;
        boolean restoreBookType = snap.contains(BOOK_CONVERSION, Tag.TAG_COMPOUND)
                && stack.is(Items.ENCHANTED_BOOK) && !fields.containsKey(ENCHANTMENTS)
                && !root.contains(ItemStack.TAG_ENCH)
                && Objects.equals(root.get(storedEnchantments), conversion.get(ItemStack.TAG_ENCH));
        if (restoreBookType) {
            moveTag(root, storedEnchantments, ItemStack.TAG_ENCH);
            Tag previousStored = conversion.get(storedEnchantments);
            if (previousStored != null) root.put(storedEnchantments, previousStored);
            snap.remove(BOOK_CONVERSION);
        }
        if (snap.getCompound(LEGACY_INSTANCE_ADAPTERS).isEmpty()) snap.remove(LEGACY_INSTANCE_ADAPTERS);
        if (snap.isEmpty()) root.remove(TAG_SNAPSHOT);
        root.remove(TAG_INSTANCE_LOCKED);
        root.remove(TAG_GLOBAL_NBT_REV);
        if (root.isEmpty()) stack.setTag(null);
        return new RestoreResult(restoreBookType ? withBookType(stack, Items.BOOK) : stack, true);
    }

    public static boolean hasPendingNbtRollback(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return false;
        CompoundTag snap = root.getCompound(TAG_SNAPSHOT);
        return !snap.getCompound(LEGACY_INSTANCE_ADAPTERS).isEmpty()
                || snap.contains(BOOK_CONVERSION, Tag.TAG_COMPOUND)
                || !root.getCompound(TAG_LEGACY_GLOBAL_NBT_SNAP).isEmpty()
                || NbtEditHistory.hasPending(NbtEditHistory.read(snap.getCompound(INSTANCE_FIELDS)))
                || NbtEditHistory.hasPending(NbtEditHistory.read(root.getCompound(TAG_GLOBAL_NBT_FIELDS)));
    }

    private static void restoreAttributeList(CompoundTag root, CompoundTag snap, String key, String present, String saved) {
        if (!snap.contains(present)) return;
        if (snap.getBoolean(present)) {
            root.put(key, snap.getList(saved, Tag.TAG_COMPOUND).copy());
        } else {
            root.remove(key);
        }
    }

    /** Includes edited stacks whose rule revision stamp was invalidated by an instance edit. */
    public static boolean hasGlobalNbtHistory(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root != null && (root.contains(TAG_GLOBAL_NBT_FIELDS) || root.contains(TAG_LEGACY_GLOBAL_NBT_SNAP));
    }

    public static void syncGlobalNbtRulesToStack(ItemStack stack, long currentRevision) {
        if (stack.isEmpty()) return;
        CompoundTag root = stack.getTag();
        if (root != null && root.contains(TAG_GLOBAL_NBT_REV, Tag.TAG_LONG)
                && root.getLong(TAG_GLOBAL_NBT_REV) == currentRevision
                && root.getLong(TAG_GLOBAL_NBT_SESSION) == globalNbtSession) return;

        List<NbtPropertyRule> rules = RuleEngine.getInstance().getCompiledNbtRulesFor(stack);
        if (rules.isEmpty() && !hasGlobalNbtHistory(stack)) return;
        Map<Property, List<NbtPropertyRule>> desired = NbtEditHistory.group(rules, true);
        if (desired.isEmpty() && !hasGlobalNbtHistory(stack)) return;
        if (root == null) root = new CompoundTag();
        CompoundTag legacy = root.getCompound(TAG_LEGACY_GLOBAL_NBT_SNAP);
        CompoundTag instance = root.getCompound(TAG_SNAPSHOT);
        CompoundTag legacyInstance = instance.getCompound(LEGACY_INSTANCE_ADAPTERS);
        Map<Property, CompoundTag> instanceFields = NbtEditHistory.read(instance.getCompound(INSTANCE_FIELDS));
        Map<Property, CompoundTag> globalFields = NbtEditHistory.read(root.getCompound(TAG_GLOBAL_NBT_FIELDS));
        for (String adapterId : legacy.getAllKeys()) {
            if (REPORTED_CONFLICTS.add(new Property(adapterId, ""))) {
                VisualAttributeEditor.LOGGER.warn(
                        "Retained a legacy VAE snapshot for {}. The original edit cannot be identified safely.", adapterId);
            }
        }

        for (var iterator = globalFields.entrySet().iterator(); iterator.hasNext();) {
            var previous = iterator.next();
            Property property = previous.getKey();
            CompoundTag change = previous.getValue();
            List<NbtPropertyRule> next = desired.get(property);
            boolean masked = instanceFields.containsKey(property) || legacyInstance.contains(property.adapterId());
            if (!masked && next != null && !change.getBoolean("pending")
                    && !change.getBoolean("incomplete")
                    && NbtEditHistory.signature(next).equals(change.getList("rules", Tag.TAG_COMPOUND))) {
                desired.remove(property);
                continue;
            }
            if (masked) {
                desired.remove(property);
                continue;
            }
            if (restoreProperty(stack, property, change)) {
                iterator.remove();
            } else {
                desired.remove(property);
            }
        }

        for (var group : desired.entrySet()) {
            Property property = group.getKey();
            if (legacy.contains(property.adapterId()) || legacyInstance.contains(property.adapterId())
                    || instanceFields.containsKey(property)) continue;
            CompoundTag change = new CompoundTag();
            boolean applied = NbtEditHistory.apply(stack, property, group.getValue(), change);
            // A successful no-op still consumes this rule, including when forging later grows durability.
            if (applied || !change.getCompound("fields").isEmpty()) {
                change.put("rules", NbtEditHistory.signature(group.getValue()));
                if (!applied) change.putBoolean("incomplete", true);
                globalFields.put(property, change);
            }
        }

        // An adapter can create the item's first tag while applying a rule.
        root = stack.getTag();
        if (!globalFields.isEmpty() || !legacy.isEmpty()) {
            root = stack.getOrCreateTag();
            putOrRemove(root, TAG_GLOBAL_NBT_FIELDS, NbtEditHistory.write(globalFields));
            root.putLong(TAG_GLOBAL_NBT_REV, currentRevision);
            root.putLong(TAG_GLOBAL_NBT_SESSION, globalNbtSession);
        } else if (root != null) {
            root.remove(TAG_GLOBAL_NBT_FIELDS);
            root.remove(TAG_GLOBAL_NBT_REV);
            root.remove(TAG_GLOBAL_NBT_SESSION);
            if (root.isEmpty()) stack.setTag(null);
        }
    }

    private static boolean restoreProperty(ItemStack stack, Property property, CompoundTag change) {
        if (NbtEditHistory.restore(stack, property, change)) return true;
        if (REPORTED_CONFLICTS.add(property)) {
            VisualAttributeEditor.LOGGER.warn("Retained live values for VAE NBT property {}/{} with a pending restore.",
                    property.adapterId(), property.key());
        }
        return false;
    }

    private static void putOrRemove(CompoundTag parent, String key, CompoundTag value) {
        if (value.isEmpty()) parent.remove(key);
        else parent.put(key, value);
    }
}

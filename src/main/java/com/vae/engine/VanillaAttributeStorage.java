package com.vae.engine;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.vae.model.AttributeOperationMode;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import javax.annotation.Nullable;

/** The durable item attributes, excluding modifiers posted by Forge event listeners. */
final class VanillaAttributeStorage {
    static final String TAG = "AttributeModifiers";

    // Vanilla fingerprints used by the item tooltip and player base-value handling.
    private static final Map<String, UUID> ATTACK_BASE_UUIDS = Map.of(
            "minecraft:generic.attack_damage", UUID.fromString("cb3f55d3-645c-4f38-a497-9c13a33db5cf"),
            "minecraft:generic.attack_speed", UUID.fromString("fa233e1c-4180-4865-b01b-bcce9785aca3"));

    private VanillaAttributeStorage() {}

    static Multimap<Attribute, AttributeModifier> read(ItemStack stack, EquipmentSlot slot) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG, Tag.TAG_LIST)) {
            return stack.getItem().getAttributeModifiers(slot, stack);
        }
        // Match ItemStack#getAttributeModifiers up to (but not including) ForgeHooks.
        Multimap<Attribute, AttributeModifier> result = HashMultimap.create();
        for (Tag raw : root.getList(TAG, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            if (!matchesSlot(entry, slot)) continue;
            ResourceLocation id = attributeId(entry);
            if (id == null) continue;
            Attribute attribute = BuiltInRegistries.ATTRIBUTE.getOptional(id).orElse(null);
            if (attribute == null) continue;
            AttributeModifier modifier = AttributeModifier.load(entry);
            if (modifier != null && modifier.getId().getMostSignificantBits() != 0
                    && modifier.getId().getLeastSignificantBits() != 0) {
                result.put(attribute, modifier);
            }
        }
        return result;
    }

    static void write(ItemStack stack, EquipmentSlot target,
                      Map<String, List<RuleEngine.ModifierState>> baseline,
                      RuleEngine.EvaluationResult result) {
        CompoundTag root = stack.getOrCreateTag();
        ListTag existing = root.contains(TAG, Tag.TAG_LIST) ? root.getList(TAG, Tag.TAG_COMPOUND) : null;
        ListTag written = compose(existing, target, baseline, result,
                slot -> RuleEngine.getInstance().getStaticVanillaModifiers(stack, slot));
        root.put(TAG, written);
    }

    static ListTag compose(@Nullable ListTag existing, EquipmentSlot target,
                           Map<String, List<RuleEngine.ModifierState>> baseline,
                           RuleEngine.EvaluationResult result,
                           Function<EquipmentSlot, Map<String, List<RuleEngine.ModifierState>>> staticDefaults) {
        Map<String, List<RuleEngine.ModifierState>> edits = new LinkedHashMap<>();
        for (String id : result.touchedAttributes) {
            List<RuleEngine.ModifierState> after = result.finalModifiers.get(id);
            if (after != null && !after.isEmpty()) {
                edits.put(id, keepVanillaBaseIdentity(id, target, baseline.get(id), after));
            }
        }

        ListTag written;
        if (existing != null) {
            written = retainOtherAttributes(existing, target, result.touchedAttributes);
            InstanceNbtEditor.appendModifiersToTagList(written, target.getName(), edits);
        } else {
            // Adding even an empty list suppresses item defaults on every slot.
            written = new ListTag();
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                Map<String, List<RuleEngine.ModifierState>> stored;
                if (slot == target) {
                    stored = new LinkedHashMap<>(baseline);
                    result.touchedAttributes.forEach(stored::remove);
                    stored.putAll(edits);
                } else {
                    stored = staticDefaults.apply(slot);
                }
                InstanceNbtEditor.appendModifiersToTagList(written, slot.getName(), stored);
            }
        }
        return written;
    }

    static ListTag retainOtherAttributes(ListTag existing, EquipmentSlot target, Set<String> touched) {
        ListTag result = new ListTag();
        for (Tag raw : existing) {
            CompoundTag entry = (CompoundTag) raw;
            ResourceLocation id = attributeId(entry);
            if (!matchesSlot(entry, target) || id == null || !touched.contains(id.toString())) {
                result.add(entry.copy());
            } else if (!entry.contains("Slot", Tag.TAG_STRING)) {
                // A slotless modifier was active on every slot; remove only its target-slot contribution.
                for (EquipmentSlot other : EquipmentSlot.values()) {
                    if (other == target) continue;
                    CompoundTag kept = entry.copy();
                    kept.putString("Slot", other.getName());
                    result.add(kept);
                }
            }
        }
        return result;
    }

    static List<RuleEngine.ModifierState> keepVanillaBaseIdentity(String id, EquipmentSlot slot,
            List<RuleEngine.ModifierState> before, List<RuleEngine.ModifierState> after) {
        UUID baseId = ATTACK_BASE_UUIDS.get(id);
        if (slot != EquipmentSlot.MAINHAND || baseId == null || before == null || after.size() != 1) return after;
        RuleEngine.ModifierState replacement = after.get(0);
        if (replacement.original || replacement.operation != AttributeOperationMode.ADDITION) return after;
        for (RuleEngine.ModifierState original : before) {
            if (baseId.equals(original.uuid)) {
                return List.of(new RuleEngine.ModifierState(
                        baseId, original.name, replacement.amount, replacement.operation, true));
            }
        }
        return after;
    }

    private static boolean matchesSlot(CompoundTag entry, EquipmentSlot slot) {
        return !entry.contains("Slot", Tag.TAG_STRING) || slot.getName().equals(entry.getString("Slot"));
    }

    private static ResourceLocation attributeId(CompoundTag entry) {
        return ResourceLocation.tryParse(entry.getString("AttributeName"));
    }
}

package com.vae.engine;

import com.vae.model.AttributeOperationMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

class VanillaAttributeStorageTest {
    private static final String SPEED = "minecraft:generic.attack_speed";
    private static final String DAMAGE = "minecraft:generic.attack_damage";

    @Test
    void preservesUntouchedTagsAndExpandsOnlyTheEditedSlotlessAttribute() {
        UUID custom = UUID.randomUUID();
        CompoundTag slotlessSpeed = entry("generic.attack_speed", custom, null);
        CompoundTag slotlessDamage = entry(DAMAGE, UUID.randomUUID(), null);
        CompoundTag offhand = entry(SPEED, UUID.randomUUID(), "offhand");
        CompoundTag mainhand = entry(SPEED, UUID.randomUUID(), "mainhand");
        ListTag existing = new ListTag();
        existing.add(slotlessSpeed);
        existing.add(slotlessDamage);
        existing.add(offhand);
        existing.add(mainhand);

        ListTag kept = VanillaAttributeStorage.retainOtherAttributes(existing, EquipmentSlot.MAINHAND, Set.of(SPEED));
        assertTrue(kept.contains(slotlessDamage));
        assertTrue(kept.contains(offhand));
        assertFalse(kept.contains(mainhand));
        assertFalse(kept.contains(slotlessSpeed));
        assertEquals(4, existing.size());

        List<CompoundTag> expanded = StreamSupport.stream(kept.spliterator(), false)
                .map(CompoundTag.class::cast).filter(tag -> tag.hasUUID("UUID") && tag.getUUID("UUID").equals(custom))
                .toList();
        assertEquals(EquipmentSlot.values().length - 1, expanded.size());
        assertTrue(expanded.stream().allMatch(tag -> tag.getString("AddonData").equals("preserve me")));
        assertTrue(expanded.stream().noneMatch(tag -> tag.getString("Slot").equals("mainhand")));
    }

    @Test
    void explicitlyChangingBaseAttackAmountKeepsTheVanillaIdentity() {
        UUID baseDamage = UUID.fromString("cb3f55d3-645c-4f38-a497-9c13a33db5cf");
        var original = new RuleEngine.ModifierState(baseDamage, "Weapon modifier", 6,
                AttributeOperationMode.ADDITION, true);
        var replacement = new RuleEngine.ModifierState(UUID.randomUUID(), "VAE", 8,
                AttributeOperationMode.ADDITION, false);
        var result = VanillaAttributeStorage.keepVanillaBaseIdentity(DAMAGE, EquipmentSlot.MAINHAND,
                List.of(original), List.of(replacement));
        assertEquals(baseDamage, result.get(0).uuid);
        assertEquals(8, result.get(0).amount);
        assertEquals("Weapon modifier", result.get(0).name);
        assertEquals(replacement.uuid, VanillaAttributeStorage.keepVanillaBaseIdentity(DAMAGE,
                EquipmentSlot.OFFHAND, List.of(original), List.of(replacement)).get(0).uuid);
    }

    @Test
    void editingArmorWritesOnlyStaticModifiersAndNeverReseedsAnExplicitEmptyList() {
        String armor = "minecraft:generic.armor";
        String health = "minecraft:generic.max_health";
        String speed = "minecraft:generic.movement_speed";
        var initialArmor = new RuleEngine.ModifierState(UUID.randomUUID(), "Armor", 5,
                AttributeOperationMode.ADDITION, true);
        var updatedArmor = new RuleEngine.ModifierState(UUID.randomUUID(), "VAE Armor", 8,
                AttributeOperationMode.ADDITION, false);
        var offhandSpeed = new RuleEngine.ModifierState(UUID.randomUUID(), "Static speed", 0.1,
                AttributeOperationMode.ADDITION, true);
        var gem = new RuleEngine.ModifierState(UUID.randomUUID(), "apoth.gem_modifier", 4,
                AttributeOperationMode.ADDITION, true);
        var effectiveWithGem = Map.of(armor, List.of(initialArmor), health, List.of(gem));
        var staticArmor = Map.of(armor, List.of(initialArmor));
        var edit = new RuleEngine.EvaluationResult(Map.of(armor, List.of(updatedArmor)), Set.of(armor), Map.of());

        ListTag written = VanillaAttributeStorage.compose(null, EquipmentSlot.CHEST, staticArmor, edit,
                slot -> slot == EquipmentSlot.OFFHAND ? Map.of(speed, List.of(offhandSpeed)) : Map.of());
        assertEquals(2, written.size()); // Edited armor plus another slot's static default.
        assertTrue(effectiveWithGem.containsKey(health));
        assertFalse(StreamSupport.stream(written.spliterator(), false).map(CompoundTag.class::cast)
                .anyMatch(tag -> health.equals(tag.getString("AttributeName")) || gem.uuid.equals(tag.getUUID("UUID"))));
        assertTrue(StreamSupport.stream(written.spliterator(), false).map(CompoundTag.class::cast)
                .anyMatch(tag -> armor.equals(tag.getString("AttributeName")) && tag.getDouble("Amount") == 8));

        ListTag explicitEmpty = VanillaAttributeStorage.compose(new ListTag(), EquipmentSlot.CHEST,
                Map.of(), new RuleEngine.EvaluationResult(Map.of(), Set.of(armor), Map.of()),
                slot -> fail("An existing empty AttributeModifiers list suppresses defaults"));
        assertNotNull(explicitEmpty);
        assertTrue(explicitEmpty.isEmpty());
    }

    private static CompoundTag entry(String attribute, UUID uuid, String slot) {
        CompoundTag tag = new CompoundTag();
        tag.putString("AttributeName", attribute);
        tag.putUUID("UUID", uuid);
        tag.putString("AddonData", "preserve me");
        if (slot != null) tag.putString("Slot", slot);
        return tag;
    }
}

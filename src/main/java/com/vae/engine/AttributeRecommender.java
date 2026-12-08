package com.vae.engine;

import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Dynamic "猜你想改" (Recommended Attributes) engine that surfaces the 6 most relevant
 * attributes for whatever item the player is currently editing.
 */
public final class AttributeRecommender {
    private static final List<String> RECENTLY_USED = new ArrayList<>();

    private AttributeRecommender() {
    }

    public static void recordRecent(String attributeId) {
        if (attributeId == null || attributeId.isBlank()) return;
        RECENTLY_USED.remove(attributeId);
        RECENTLY_USED.add(0, attributeId);
        if (RECENTLY_USED.size() > 10) {
            RECENTLY_USED.remove(RECENTLY_USED.size() - 1);
        }
    }

    public static List<AttributeSemantic> getRecentlyUsed() {
        List<AttributeSemantic> out = new ArrayList<>();
        AttributeSemanticRegistry reg = AttributeSemanticRegistry.getInstance();
        for (String id : RECENTLY_USED) {
            if (isRegisteredInGame(id)) {
                out.add(reg.getOrInfer(id));
            }
        }
        return out;
    }

    public static List<AttributeSemantic> recommendFor(ItemStack stack) {
        Set<String> ids = new LinkedHashSet<>();
        Set<String> cats = ItemClassifier.classify(stack);

        if (cats.contains(ItemClassifier.CAT_MAGIC)) {
            addIfExists(ids, "irons_spellbooks:max_mana");
            addIfExists(ids, "irons_spellbooks:spell_power");
            addIfExists(ids, "irons_spellbooks:cooldown_reduction");
            addIfExists(ids, "irons_spellbooks:mana_regen");
            addIfExists(ids, "irons_spellbooks:cast_time_reduction");
            addIfExists(ids, "irons_spellbooks:fire_spell_power");
            addIfExists(ids, "minecraft:generic.attack_damage");
        } else if (cats.contains(ItemClassifier.CAT_RANGED)) {
            addIfExists(ids, "attributeslib:arrow_damage");
            addIfExists(ids, "attributeslib:draw_speed");
            addIfExists(ids, "attributeslib:arrow_velocity");
            addIfExists(ids, "attributeslib:crit_chance");
            addIfExists(ids, "attributeslib:crit_damage");
            addIfExists(ids, "minecraft:generic.attack_damage");
            addIfExists(ids, "minecraft:generic.movement_speed");
            addIfExists(ids, "minecraft:generic.luck");
        } else if (cats.contains(ItemClassifier.CAT_MELEE_ALL)) {
            addIfExists(ids, "forge:entity_reach");
            addIfExists(ids, "irons_spellbooks:spell_power");
            addIfExists(ids, "irons_spellbooks:fire_spell_power");
            addIfExists(ids, "irons_spellbooks:max_mana");
            addIfExists(ids, "attributeslib:crit_chance");
            addIfExists(ids, "attributeslib:crit_damage");
            addIfExists(ids, "attributeslib:life_steal");
            addIfExists(ids, "minecraft:generic.movement_speed");
            addIfExists(ids, "minecraft:generic.max_health");
            addIfExists(ids, "minecraft:generic.attack_knockback");
            addIfExists(ids, "minecraft:generic.armor");
            addIfExists(ids, "minecraft:generic.luck");
            addIfExists(ids, "minecraft:generic.attack_damage");
            addIfExists(ids, "minecraft:generic.attack_speed");
        } else if (cats.contains(ItemClassifier.CAT_ARMOR_ALL)) {
            addIfExists(ids, "minecraft:generic.armor");
            addIfExists(ids, "minecraft:generic.armor_toughness");
            addIfExists(ids, "minecraft:generic.max_health");
            addIfExists(ids, "minecraft:generic.knockback_resistance");
            addIfExists(ids, "irons_spellbooks:max_mana");
            addIfExists(ids, "irons_spellbooks:spell_resistance");
            addIfExists(ids, "minecraft:generic.movement_speed");
        } else if (cats.contains(ItemClassifier.CAT_CURIOS_ALL)) {
            addIfExists(ids, "minecraft:generic.max_health");
            addIfExists(ids, "minecraft:generic.attack_damage");
            addIfExists(ids, "irons_spellbooks:max_mana");
            addIfExists(ids, "irons_spellbooks:spell_power");
            addIfExists(ids, "irons_spellbooks:cooldown_reduction");
            addIfExists(ids, "minecraft:generic.movement_speed");
            addIfExists(ids, "minecraft:generic.armor");
            addIfExists(ids, "minecraft:generic.luck");
        } else if (cats.contains(ItemClassifier.CAT_TOOLS)) {
            addIfExists(ids, "forge:block_reach");
            addIfExists(ids, "attributeslib:mining_speed");
            addIfExists(ids, "minecraft:generic.attack_damage");
            addIfExists(ids, "minecraft:generic.attack_speed");
            addIfExists(ids, "minecraft:generic.luck");
        } else {
            addIfExists(ids, "minecraft:generic.attack_damage");
            addIfExists(ids, "minecraft:generic.max_health");
            addIfExists(ids, "minecraft:generic.armor");
            addIfExists(ids, "minecraft:generic.movement_speed");
            addIfExists(ids, "irons_spellbooks:max_mana");
            addIfExists(ids, "irons_spellbooks:spell_power");
            addIfExists(ids, "forge:entity_reach");
        }

        List<AttributeSemantic> result = new ArrayList<>();
        AttributeSemanticRegistry reg = AttributeSemanticRegistry.getInstance();
        for (String id : ids) {
            result.add(reg.getOrInfer(id));
            if (result.size() >= 6) break;
        }
        return result;
    }

    private static void addIfExists(Set<String> target, String attrId) {
        if (isRegisteredInGame(attrId)) {
            target.add(attrId);
        }
    }

    private static boolean isRegisteredInGame(String attrId) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(attrId);
            return rl != null && ForgeRegistries.ATTRIBUTES != null && ForgeRegistries.ATTRIBUTES.containsKey(rl);
        } catch (Throwable t) {
            return true;
        }
    }
}

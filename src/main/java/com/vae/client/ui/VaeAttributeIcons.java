package com.vae.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.vae.compat.VanillaNbtCompatAdapter;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Curated, strictly 1-to-1 attribute & NBT icon registry.
 * Rules:
 * - Every icon may be bound to AT MOST ONE attribute/property across the entire UI (no icon reuse).
 * - Zero generic keyword/category fallbacks: if no unmistakably accurate icon exists, draw nothing.
 * - Iron's Spells school spell powers use each school's authentic Scroll Forge focus catalyst item
 *   (e.g., Blood Vial for Blood, Frozen Bone for Ice, Bottle o' Lightning for Lightning, etc.),
 *   while school magic resistances intentionally omit icons so power vs resistance never collide.
 */
final class VaeAttributeIcons {
    private static final ResourceLocation GUI_ICONS = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/icons.png");
    private static final ResourceLocation EFF_SPEED = mobEffect("speed");
    private static final ResourceLocation EFF_HASTE = mobEffect("haste");
    private static final ResourceLocation EFF_LUCK = mobEffect("luck");
    private static final ResourceLocation EFF_RESISTANCE = mobEffect("resistance");
    private static final ResourceLocation EFF_REGEN = mobEffect("regeneration");
    private static final ResourceLocation EFF_HEAL = mobEffect("instant_health");
    private static final ResourceLocation EFF_HARM = mobEffect("instant_damage");
    private static final ResourceLocation EFF_DOLPHIN = mobEffect("dolphins_grace");
    private static final ResourceLocation EFF_JUMP = mobEffect("jump_boost");
    private static final ResourceLocation EFF_SLOW_FALL = mobEffect("slow_falling");
    private static final ResourceLocation PARTICLE_CRIT = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/particle/critical_hit.png");
    private static final ResourceLocation TEX_BACKPACK = ResourceLocation.fromNamespaceAndPath("vae", "textures/gui/backpack.png");
    private static final ResourceLocation TEX_DPS = vaeAttr("dps");

    private static final Map<String, IconSpec> ATTR_ICONS = new HashMap<>();
    private static final Map<String, IconSpec> NBT_ICONS = new HashMap<>();
    private static final Set<String> USED_ICON_KEYS = new HashSet<>();
    private static boolean initialized = false;

    private VaeAttributeIcons() {
    }

    private static ResourceLocation mobEffect(String name) {
        return ResourceLocation.fromNamespaceAndPath("minecraft", "textures/mob_effect/" + name + ".png");
    }

    private static ResourceLocation vaeAttr(String name) {
        return ResourceLocation.fromNamespaceAndPath("vae", "textures/gui/attr/" + name + ".png");
    }

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        ATTR_ICONS.clear();
        NBT_ICONS.clear();
        USED_ICON_KEYS.clear();

        // ===== Vanilla 1.20.1 Core Attributes =====
        putAttrItem("minecraft:generic.attack_damage", Items.IRON_SWORD);
        putAttrTexture("minecraft:generic.attack_speed", vaeAttr("attack_speed"), 16, 16);
        putAttrItem("minecraft:generic.attack_knockback", Items.PISTON);
        putAttrUnique("minecraft:generic.max_health", "hud:heart", IconSpec.hudHeart());
        putAttrUnique("minecraft:generic.armor", "hud:armor", IconSpec.hudArmor());
        putAttrItem("minecraft:generic.armor_toughness", Items.NETHERITE_CHESTPLATE);
        putAttrTexture("minecraft:generic.knockback_resistance", vaeAttr("knockback_resistance"), 16, 16);
        putAttrTexture("minecraft:generic.movement_speed", EFF_SPEED, 18, 18);
        putAttrItem("minecraft:generic.flying_speed", Items.ELYTRA);
        putAttrTexture("minecraft:generic.luck", EFF_LUCK, 18, 18);

        // ===== Forge 1.20.1 Built-in Attributes =====
        putAttrTexture("forge:entity_reach", vaeAttr("entity_reach"), 16, 16);
        putAttrTexture("forge:block_reach", vaeAttr("block_reach"), 16, 16);
        putAttrTexture("forge:swim_speed", EFF_DOLPHIN, 18, 18);
        putAttrTexture("forge:step_height_addition", EFF_JUMP, 18, 18);
        putAttrTexture("forge:entity_gravity", EFF_SLOW_FALL, 18, 18);

        // ===== Iron's Spells 'n Spellbooks Core Attributes =====
        if (!putAttrModItem("irons_spellbooks:max_mana", "irons_spellbooks:mana_upgrade_orb")) {
            putAttrItem("irons_spellbooks:max_mana", Items.HEART_OF_THE_SEA);
        }
        putAttrTexture("irons_spellbooks:mana_regen", vaeAttr("mana_regen"), 16, 16);
        if (!putAttrModItem("irons_spellbooks:spell_power", "irons_spellbooks:arcane_essence")) {
            putAttrItem("irons_spellbooks:spell_power", Items.ENCHANTED_BOOK);
        }
        putAttrItem("irons_spellbooks:cooldown_reduction", Items.CLOCK);
        putAttrTexture("irons_spellbooks:cast_time_reduction", vaeAttr("cast_time_reduction"), 16, 16);
        putAttrTexture("irons_spellbooks:spell_resistance", EFF_RESISTANCE, 18, 18);
        putAttrTexture("irons_spellbooks:summon_damage", vaeAttr("summon_damage"), 16, 16);

        // ===== Iron's Spells 9 School Spell Powers (Scroll Forge Focus Catalyst Items) =====
        // School magic resistances (*_magic_resist) deliberately have NO icon to avoid colliding with spell powers.
        putAttrItem("irons_spellbooks:fire_spell_power", Items.BLAZE_ROD);
        putAttrModItem("irons_spellbooks:ice_spell_power", "irons_spellbooks:frozen_bone");
        putAttrModItem("irons_spellbooks:lightning_spell_power",
                "irons_spellbooks:lightning_bottle", "irons_spellbooks:bottle_o_lightning");
        putAttrModItem("irons_spellbooks:holy_spell_power", "irons_spellbooks:divine_pearl");
        putAttrItem("irons_spellbooks:ender_spell_power", Items.ENDER_PEARL);
        putAttrModItem("irons_spellbooks:blood_spell_power", "irons_spellbooks:blood_vial");
        putAttrItem("irons_spellbooks:evocation_spell_power", Items.EMERALD);
        putAttrItem("irons_spellbooks:nature_spell_power", Items.POISONOUS_POTATO);
        putAttrItem("irons_spellbooks:eldritch_spell_power", Items.ECHO_SHARD);

        // ===== Apothic Attributes (AttributesLib) High-Recognition Stats =====
        putAttrTexture("attributeslib:crit_chance", PARTICLE_CRIT, 8, 8);
        putAttrTexture("attributeslib:armor_pierce", vaeAttr("armor_pierce"), 16, 16);
        putAttrTexture("attributeslib:armor_shred", vaeAttr("armor_shred"), 16, 16);
        putAttrTexture("attributeslib:life_steal", EFF_REGEN, 18, 18);
        putAttrTexture("attributeslib:current_hp_damage", EFF_HARM, 18, 18);
        putAttrItem("attributeslib:dodge_chance", Items.FEATHER);
        putAttrTexture("attributeslib:healing_received", EFF_HEAL, 18, 18);
        putAttrTexture("attributeslib:mining_speed", EFF_HASTE, 18, 18);
        putAttrItem("attributeslib:arrow_damage", Items.ARROW);
        putAttrTexture("attributeslib:draw_speed", vaeAttr("draw_speed"), 16, 16);
        putAttrItem("attributeslib:experience_gained", Items.EXPERIENCE_BOTTLE);

        // ===== Curated NBT Properties (Strictly Unique) =====
        putNbtItem(VanillaNbtCompatAdapter.ADAPTER_ID, VanillaNbtCompatAdapter.PROP_UNBREAKABLE, Items.BEDROCK);
        putNbtItem(VanillaNbtCompatAdapter.ADAPTER_ID, VanillaNbtCompatAdapter.PROP_MAX_DAMAGE, Items.ANVIL);
        putNbtItem(IronsSpellbooksCompatAdapter.ADAPTER_ID, IronsSpellbooksCompatAdapter.PROP_MAX_SPELLS, Items.WRITABLE_BOOK);
    }

    private static boolean putAttrUnique(String attrId, String iconKey, IconSpec spec) {
        if (!USED_ICON_KEYS.add(iconKey)) return false;
        ATTR_ICONS.put(attrId.toLowerCase(Locale.ROOT), spec);
        return true;
    }

    private static boolean putNbtUnique(String adapterId, String propertyKey, String iconKey, IconSpec spec) {
        if (!USED_ICON_KEYS.add(iconKey)) return false;
        NBT_ICONS.put(adapterId + ":" + propertyKey, spec);
        return true;
    }

    private static boolean putAttrItem(String attrId, Item item) {
        if (item == null || item == Items.AIR) return false;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        String iconKey = "item:" + (key != null ? key.toString() : item.getDescriptionId());
        return putAttrUnique(attrId, iconKey, IconSpec.item(new ItemStack(item)));
    }

    private static boolean putAttrModItem(String attrId, String... candidateItemIds) {
        if (ForgeRegistries.ITEMS == null) return false;
        for (String idStr : candidateItemIds) {
            ResourceLocation rl = ResourceLocation.tryParse(idStr);
            if (rl == null) continue;
            Item item = ForgeRegistries.ITEMS.getValue(rl);
            if (item != null && item != Items.AIR) {
                return putAttrItem(attrId, item);
            }
        }
        return false;
    }

    private static boolean putAttrTexture(String attrId, ResourceLocation tex, int w, int h) {
        return putAttrUnique(attrId, "tex:" + tex, IconSpec.texture(tex, w, h));
    }

    private static boolean putAttrVector(String attrId, VaeIcon icon, int color) {
        return putAttrUnique(attrId, "vec:" + icon.name(), IconSpec.vector(icon, color));
    }

    private static boolean putNbtItem(String adapterId, String propertyKey, Item item) {
        if (item == null || item == Items.AIR) return false;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        String iconKey = "item:" + (key != null ? key.toString() : item.getDescriptionId());
        return putNbtUnique(adapterId, propertyKey, iconKey, IconSpec.item(new ItemStack(item)));
    }

    /** Draws the attribute's unique icon if one exists. Returns true if an icon was drawn. */
    static boolean drawAttributeIcon(GuiGraphics gg, String attributeId, int x, int y, int size) {
        ensureInit();
        if (attributeId == null) return false;
        IconSpec spec = ATTR_ICONS.get(attributeId.toLowerCase(Locale.ROOT));
        if (spec == null) return false;
        spec.draw(gg, x, y, size);
        return true;
    }

    /** Draws the NBT property's unique icon if one exists. Returns true if an icon was drawn. */
    static boolean drawNbtIcon(GuiGraphics gg, String adapterId, String propertyKey, int x, int y, int size) {
        ensureInit();
        if (adapterId == null || propertyKey == null) return false;
        IconSpec spec = NBT_ICONS.get(adapterId + ":" + propertyKey);
        if (spec == null) return false;
        spec.draw(gg, x, y, size);
        return true;
    }

    /** Draws our 16x16 crossed-swords DPS pixel icon. */
    static void drawDpsIcon(GuiGraphics gg, int x, int y, int size) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        gg.blit(TEX_DPS, x, y, size, size, 0, 0, 16, 16, 16, 16);
    }

    /** Draws our 16x16 adventurer leather backpack pixel icon. */
    static void drawBackpackIcon(GuiGraphics gg, int x, int y, int size) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        gg.blit(TEX_BACKPACK, x, y, size, size, 0, 0, 16, 16, 16, 16);
    }

    private enum Kind { ITEM, TEXTURE, HUD_HEART, HUD_ARMOR, VECTOR }

    private record IconSpec(Kind kind, ItemStack stack, ResourceLocation tex, int tw, int th, VaeIcon icon, int color) {
        static IconSpec item(ItemStack stack) {
            return new IconSpec(Kind.ITEM, stack, null, 0, 0, null, 0);
        }

        static IconSpec texture(ResourceLocation tex, int tw, int th) {
            return new IconSpec(Kind.TEXTURE, ItemStack.EMPTY, tex, tw, th, null, 0);
        }

        static IconSpec hudHeart() {
            return new IconSpec(Kind.HUD_HEART, ItemStack.EMPTY, GUI_ICONS, 256, 256, null, 0);
        }

        static IconSpec hudArmor() {
            return new IconSpec(Kind.HUD_ARMOR, ItemStack.EMPTY, GUI_ICONS, 256, 256, null, 0);
        }

        static IconSpec vector(VaeIcon icon, int color) {
            return new IconSpec(Kind.VECTOR, ItemStack.EMPTY, null, 0, 0, icon, color);
        }

        void draw(GuiGraphics gg, int x, int y, int size) {
            switch (kind) {
                case ITEM -> {
                    float scale = size / 16.0f;
                    gg.pose().pushPose();
                    gg.pose().translate(x, y, 0);
                    gg.pose().scale(scale, scale, 1.0f);
                    gg.renderItem(stack, 0, 0);
                    gg.pose().popPose();
                }
                case TEXTURE -> {
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    gg.blit(tex, x, y, size, size, 0, 0, tw, th, tw, th);
                }
                case HUD_HEART -> {
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    gg.blit(GUI_ICONS, x, y, size, size, 16, 0, 9, 9, 256, 256);
                    gg.blit(GUI_ICONS, x, y, size, size, 52, 0, 9, 9, 256, 256);
                }
                case HUD_ARMOR -> {
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    gg.blit(GUI_ICONS, x, y, size, size, 34, 9, 9, 9, 256, 256);
                }
                case VECTOR -> icon.draw(gg, x, y, size, color);
            }
        }
    }
}

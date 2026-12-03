package com.vae.engine;

import com.google.common.collect.Multimap;
import com.vae.compat.CompatManager;
import com.vae.compat.curios.CuriosBridge;
import com.vae.model.SlotTarget;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Smart RPG functional item classifier & Auto-Slot resolver.
 * Categorizes items by capability, class hierarchy, Forge tags, attributes, and Curios slots.
 */
public final class ItemClassifier {
    public static final String CAT_ALL = "all";
    public static final String CAT_MODIFIED = "modified";
    public static final String CAT_MELEE_ALL = "melee";
    public static final String CAT_MELEE_SWORD = "melee_sword";
    public static final String CAT_MELEE_AXE = "melee_axe";
    public static final String CAT_RANGED_MAGIC = "ranged_magic";
    public static final String CAT_ARMOR_ALL = "armor";
    public static final String CAT_ARMOR_HEAD = "armor_head";
    public static final String CAT_ARMOR_CHEST = "armor_chest";
    public static final String CAT_ARMOR_LEGS = "armor_legs";
    public static final String CAT_ARMOR_FEET = "armor_feet";
    public static final String CAT_CURIOS_ALL = "curios";
    public static final String CAT_TOOLS = "tools";
    public static final String CAT_COMPAT_SPECIAL = "compat_special";
    public static final String CAT_OTHER = "other";

    private static final TagKey<Item> TAG_SWORDS = TagKey.create(ForgeRegistries.Keys.ITEMS, java.util.Objects.requireNonNull(ResourceLocation.tryBuild("forge", "tools/swords")));
    private static final TagKey<Item> TAG_AXES = TagKey.create(ForgeRegistries.Keys.ITEMS, java.util.Objects.requireNonNull(ResourceLocation.tryBuild("forge", "tools/axes")));
    private static final TagKey<Item> TAG_TOOLS = TagKey.create(ForgeRegistries.Keys.ITEMS, java.util.Objects.requireNonNull(ResourceLocation.tryBuild("forge", "tools")));
    private static final TagKey<Item> TAG_ARMORS = TagKey.create(ForgeRegistries.Keys.ITEMS, java.util.Objects.requireNonNull(ResourceLocation.tryBuild("forge", "armors")));

    private ItemClassifier() {
    }

    public static SlotTarget resolveDefaultSlot(ItemStack stack) {
        if (stack.isEmpty()) return SlotTarget.ofVanilla(EquipmentSlot.MAINHAND);
        Item item = stack.getItem();

        if (item instanceof ArmorItem armor) {
            return SlotTarget.ofVanilla(armor.getEquipmentSlot());
        }
        // Check Curios slots first for dedicated accessories / spellbooks
        Set<String> curioSlots = CuriosBridge.getValidCurioSlotsFor(stack);
        if (!curioSlots.isEmpty()) {
            // Prefer spellbook slot for spellbooks, otherwise first declared slot
            if (curioSlots.contains("spellbook")) {
                return SlotTarget.ofCurio("spellbook");
            }
            if (!(item instanceof SwordItem) && !(item instanceof DiggerItem) && !(item instanceof BowItem)) {
                return SlotTarget.ofCurio(curioSlots.iterator().next());
            }
        }
        if (item instanceof ShieldItem) {
            return SlotTarget.ofVanilla(EquipmentSlot.OFFHAND);
        }
        // Check which vanilla slot naturally has modifiers
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
        }) {
            if (!item.getDefaultAttributeModifiers(slot).isEmpty()) {
                return SlotTarget.ofVanilla(slot);
            }
        }
        return SlotTarget.ofVanilla(EquipmentSlot.MAINHAND);
    }

    public static List<SlotTarget> getAvailableSlotsFor(ItemStack stack) {
        Set<SlotTarget> slots = new LinkedHashSet<>();
        slots.add(resolveDefaultSlot(stack));
        for (String curioSlot : CuriosBridge.getValidCurioSlotsFor(stack)) {
            slots.add(SlotTarget.ofCurio(curioSlot));
        }
        for (EquipmentSlot eq : EquipmentSlot.values()) {
            slots.add(SlotTarget.ofVanilla(eq));
        }
        for (String allCurio : CuriosBridge.getAllRegisteredSlotIds()) {
            slots.add(SlotTarget.ofCurio(allCurio));
        }
        return new ArrayList<>(slots);
    }

    public static boolean isSlotNaturallyValid(ItemStack stack, SlotTarget slot) {
        if (stack.isEmpty() || slot == null) return true;
        if (slot.isCurio()) {
            String curioId = slot.getCurioSlotId();
            Set<String> valid = CuriosBridge.getValidCurioSlotsFor(stack);
            return valid.contains(curioId);
        }
        EquipmentSlot eq = slot.toEquipmentSlot();
        if (eq == null) return false;
        if (eq == EquipmentSlot.MAINHAND || eq == EquipmentSlot.OFFHAND) return true;
        if (stack.getItem() instanceof ArmorItem armor) {
            return armor.getEquipmentSlot() == eq;
        }
        return stack.canEquip(eq, null);
    }

    public static Set<String> classify(ItemStack stack) {
        Set<String> cats = classifyBase(stack);
        if (!stack.isEmpty() && (RuleEngine.getInstance().isItemModified(stack.getItem()) || InstanceNbtEditor.hasInstanceSnapshot(stack))) {
            cats.add(CAT_MODIFIED);
        }
        return cats;
    }

    /** Pure item classification without consulting RuleEngine (prevents any recursion with BatchSelector). */
    public static Set<String> classifyBase(ItemStack stack) {
        Set<String> cats = new LinkedHashSet<>();
        cats.add(CAT_ALL);
        if (stack.isEmpty()) return cats;

        Item item = stack.getItem();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";
        String ns = id != null ? id.getNamespace().toLowerCase(Locale.ROOT) : "";

        boolean classified = false;

        if (CompatManager.getInstance().hasSpecialModAdapter(item)) {
            cats.add(CAT_COMPAT_SPECIAL);
        }

        boolean isDecorativeOrMisc = item instanceof net.minecraft.world.item.BlockItem
                || item instanceof net.minecraft.world.item.SpawnEggItem
                || item instanceof net.minecraft.world.item.DyeItem
                || item instanceof net.minecraft.world.item.RecordItem
                || item instanceof net.minecraft.world.item.BannerPatternItem
                || item instanceof net.minecraft.world.item.SmithingTemplateItem
                || path.contains("pottery_sherd")
                || path.contains("smithing_template")
                || path.contains("banner_pattern")
                || path.contains("spawn_egg")
                || path.contains("music_disc")
                || path.endsWith("_shard")
                || path.endsWith("_ingot")
                || path.endsWith("_nugget")
                || path.endsWith("_dust")
                || path.endsWith("_gem");

        boolean hasAttackDmg = !item.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).isEmpty();

        // Melee weapons (never misclassify pottery sherds, templates, or materials!)
        boolean isSword = item instanceof SwordItem || stack.is(TAG_SWORDS)
                || (!isDecorativeOrMisc && (hasAttackDmg || "slashblade".equals(ns))
                && (path.contains("sword") || path.contains("katana") || path.contains("blade")
                || path.contains("dagger") || path.contains("greatsword") || path.contains("rapier") || path.contains("saber")));
        boolean isAxe = item instanceof AxeItem || stack.is(TAG_AXES)
                || (!isDecorativeOrMisc && hasAttackDmg && (path.contains("battleaxe") || path.contains("halberd") || path.contains("waraxe")));
        if (isSword) {
            cats.add(CAT_MELEE_ALL);
            cats.add(CAT_MELEE_SWORD);
            classified = true;
        }
        if (isAxe) {
            cats.add(CAT_MELEE_ALL);
            cats.add(CAT_MELEE_AXE);
            classified = true;
        }
        if (item instanceof TridentItem) {
            cats.add(CAT_MELEE_ALL);
            classified = true;
        }

        // Ranged & Magic
        if (item instanceof BowItem || item instanceof CrossbowItem
                || path.contains("staff") || path.contains("wand") || path.contains("spell_book")
                || path.contains("spellbook") || path.contains("grimoire") || path.contains("gun")
                || ("irons_spellbooks".equals(ns) && (path.contains("book") || path.contains("staff")))) {
            cats.add(CAT_RANGED_MAGIC);
            classified = true;
        }

        // Armor
        if (item instanceof ArmorItem armor) {
            cats.add(CAT_ARMOR_ALL);
            switch (armor.getEquipmentSlot()) {
                case HEAD -> cats.add(CAT_ARMOR_HEAD);
                case CHEST -> cats.add(CAT_ARMOR_CHEST);
                case LEGS -> cats.add(CAT_ARMOR_LEGS);
                case FEET -> cats.add(CAT_ARMOR_FEET);
                default -> {}
            }
            classified = true;
        } else if (stack.is(TAG_ARMORS)) {
            cats.add(CAT_ARMOR_ALL);
            classified = true;
        }

        // Curios accessories
        Set<String> curioSlots = CuriosBridge.getValidCurioSlotsFor(stack);
        if (!curioSlots.isEmpty()) {
            cats.add(CAT_CURIOS_ALL);
            for (String s : curioSlots) {
                cats.add("curios:" + s);
            }
            classified = true;
        }

        // Tools & Shields
        if ((item instanceof DiggerItem && !(item instanceof AxeItem))
                || item instanceof FishingRodItem || item instanceof ShieldItem
                || (stack.is(TAG_TOOLS) && !isSword)) {
            cats.add(CAT_TOOLS);
            classified = true;
        }

        // Catch-all for modded melee weapons with attack damage attribute
        if (!classified) {
            Multimap<Attribute, AttributeModifier> mainhand = item.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND);
            if (mainhand.containsKey(Attributes.ATTACK_DAMAGE)) {
                cats.add(CAT_MELEE_ALL);
                classified = true;
            }
        }

        if (!classified) {
            cats.add(CAT_OTHER);
        }
        return cats;
    }

    public static String getCategoryDisplayName(String catKey) {
        if (catKey == null) return "全部物品";
        if (catKey.startsWith("curios:")) {
            return SlotTarget.ofCurio(catKey.substring("curios:".length())).getDisplayName();
        }
        return switch (catKey) {
            case CAT_ALL -> "全部物品";
            case CAT_MODIFIED -> "已修改物品";
            case CAT_MELEE_ALL -> "近战武器";
            case CAT_MELEE_SWORD -> "剑 / 刀类";
            case CAT_MELEE_AXE -> "斧 / 重武";
            case CAT_RANGED_MAGIC -> "远程与法杖/法术书";
            case CAT_ARMOR_ALL -> "护甲防具";
            case CAT_ARMOR_HEAD -> "头盔";
            case CAT_ARMOR_CHEST -> "胸甲";
            case CAT_ARMOR_LEGS -> "护腿";
            case CAT_ARMOR_FEET -> "靴子";
            case CAT_CURIOS_ALL -> "饰品 (Curios)";
            case CAT_TOOLS -> "工具与盾牌";
            case CAT_COMPAT_SPECIAL -> "热门模组专属 (NBT)";
            case CAT_OTHER -> "其他 / 杂物";
            default -> catKey;
        };
    }
}

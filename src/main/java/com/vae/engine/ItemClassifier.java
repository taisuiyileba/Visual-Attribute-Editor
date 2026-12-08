package com.vae.engine;

import com.google.common.collect.Multimap;
import com.vae.compat.CompatManager;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.model.SlotTarget;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BannerPatternItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BowlFoodItem;
import net.minecraft.world.item.BrushItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.FoodOnAStickItem;
import net.minecraft.world.item.HoneyBottleItem;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.RecordItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.SpyglassItem;
import net.minecraft.world.item.SuspiciousStewItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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
    public static final String CAT_RANGED = "ranged";
    public static final String CAT_MAGIC = "magic";
    public static final String CAT_RANGED_MAGIC = "ranged_magic";
    public static final String CAT_ARMOR_ALL = "armor";
    public static final String CAT_ARMOR_HEAD = "armor_head";
    public static final String CAT_ARMOR_CHEST = "armor_chest";
    public static final String CAT_ARMOR_LEGS = "armor_legs";
    public static final String CAT_ARMOR_FEET = "armor_feet";
    public static final String CAT_CURIOS_ALL = "curios";
    public static final String CAT_TOOLS = "tools";
    public static final String CAT_FOOD = "food";
    public static final String CAT_POTION = "potion";
    public static final String CAT_MATERIAL = "material";
    public static final String CAT_BLOCK = "block";
    public static final String CAT_COMPAT_SPECIAL = "compat_special";
    public static final String CAT_OTHER = "other";

    private static final class Tags {
        static final TagKey<Item> SWORDS = itemTag("forge", "tools/swords");
        static final TagKey<Item> AXES = itemTag("forge", "tools/axes");
        static final TagKey<Item> BOWS = itemTag("forge", "tools/bows");
        static final TagKey<Item> CROSSBOWS = itemTag("forge", "tools/crossbows");
        static final TagKey<Item> TOOLS = itemTag("forge", "tools");
        static final TagKey<Item> ARMORS = itemTag("forge", "armors");
        static final TagKey<Item> FOODS = itemTag("forge", "foods");
        static final TagKey<Item> INGOTS = itemTag("forge", "ingots");
        static final TagKey<Item> GEMS = itemTag("forge", "gems");
        static final TagKey<Item> DUSTS = itemTag("forge", "dusts");
        static final TagKey<Item> NUGGETS = itemTag("forge", "nuggets");
        static final TagKey<Item> RAW_MATERIALS = itemTag("forge", "raw_materials");
        static final TagKey<Item> RODS = itemTag("forge", "rods");
        static final TagKey<Item> DYES = itemTag("forge", "dyes");
        static final TagKey<Item> LEATHER = itemTag("forge", "leather");
        static final TagKey<Item> STRING = itemTag("forge", "string");
        static final TagKey<Item> FEATHERS = itemTag("forge", "feathers");
        static final TagKey<Item> BONES = itemTag("forge", "bones");
        static final TagKey<Item> SEEDS = itemTag("forge", "seeds");
        static final TagKey<Item> CROPS = itemTag("forge", "crops");
        static final TagKey<Item> PLATES = itemTag("forge", "plates");
        static final TagKey<Item> GEARS = itemTag("forge", "gears");
        static final TagKey<Item> WIRES = itemTag("forge", "wires");

        private static TagKey<Item> itemTag(String ns, String path) {
            return TagKey.create(ForgeRegistries.Keys.ITEMS, Objects.requireNonNull(ResourceLocation.tryBuild(ns, path)));
        }
    }

    private static final Set<String> KNOWN_MATERIAL_PATHS = Set.of(
            "stick", "coal", "charcoal", "flint", "clay_ball", "brick", "nether_brick",
            "paper", "sugar", "gunpowder", "redstone", "diamond", "emerald", "lapis_lazuli",
            "quartz", "leather", "string", "feather", "bone", "bone_meal", "slime_ball",
            "ender_pearl", "blaze_rod", "blaze_powder", "ghast_tear", "magma_cream",
            "phantom_membrane", "nautilus_shell", "heart_of_the_sea", "shulker_shell",
            "rabbit_hide", "rabbit_foot", "scute", "ink_sac", "glow_ink_sac",
            "prismarine_crystals", "nether_star", "honeycomb", "wheat", "bamboo",
            "glowstone_dust", "amethyst_shard", "echo_shard", "disc_fragment_5",
            "popped_chorus_fruit", "netherite_scrap", "iron_ingot", "gold_ingot",
            "copper_ingot", "netherite_ingot"
    );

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

        boolean isPlaceableBlock = item instanceof BlockItem && !(item instanceof ItemNameBlockItem);
        boolean isDecorativeOrMisc = item instanceof BlockItem
                || item instanceof SpawnEggItem
                || item instanceof DyeItem
                || item instanceof RecordItem
                || item instanceof BannerPatternItem
                || item instanceof SmithingTemplateItem
                || isDecorativePath(path);

        boolean hasAttackDmg = !item.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).isEmpty();

        // Melee weapons (never misclassify pottery sherds, templates, blocks, or materials!)
        boolean isSword = item instanceof SwordItem || stack.is(Tags.SWORDS)
                || (!isDecorativeOrMisc && (hasAttackDmg || "slashblade".equals(ns)) && matchesSwordPath(path));
        boolean isAxe = item instanceof AxeItem || stack.is(Tags.AXES)
                || (!isDecorativeOrMisc && hasAttackDmg && matchesAxePath(path));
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

        // Ranged weapons (bows, crossbows, tridents, guns)
        boolean isRanged = item instanceof ProjectileWeaponItem
                || item instanceof BowItem
                || item instanceof CrossbowItem
                || item instanceof TridentItem
                || stack.is(Tags.BOWS)
                || stack.is(Tags.CROSSBOWS)
                || (!isDecorativeOrMisc && matchesRangedPath(path));
        if (isRanged) {
            cats.add(CAT_RANGED);
            cats.add(CAT_RANGED_MAGIC);
            classified = true;
        }

        // Magic equipment (staves, wands, spellbooks, grimoires, innate spell items)
        boolean isMagic = IronsSpellbooksBridge.isInnateSpellItem(item)
                || IronsSpellbooksBridge.isScrollItem(stack)
                || (!isDecorativeOrMisc && matchesMagicPath(ns, path));
        if (isMagic) {
            cats.add(CAT_MAGIC);
            cats.add(CAT_RANGED_MAGIC);
            classified = true;
        }

        // Armor & wearable elytra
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
        } else if (item instanceof ElytraItem) {
            cats.add(CAT_ARMOR_ALL);
            cats.add(CAT_ARMOR_CHEST);
            classified = true;
        } else if (stack.is(Tags.ARMORS)) {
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
                || item instanceof FishingRodItem
                || item instanceof ShieldItem
                || item instanceof ShearsItem
                || item instanceof FlintAndSteelItem
                || item instanceof BrushItem
                || item instanceof SpyglassItem
                || item instanceof FoodOnAStickItem
                || (stack.is(Tags.TOOLS) && !isSword)) {
            cats.add(CAT_TOOLS);
            classified = true;
        }

        // Food & Drinks
        boolean isFood = item.isEdible()
                || hasFoodPropertiesSafe(stack)
                || item instanceof BowlFoodItem
                || item instanceof SuspiciousStewItem
                || item instanceof HoneyBottleItem
                || item instanceof MilkBucketItem
                || item == Items.CAKE
                || stack.is(Tags.FOODS);
        if (isFood) {
            cats.add(CAT_FOOD);
            classified = true;
        }

        // Potions & Elixirs
        boolean isPotion = item instanceof PotionItem
                || item instanceof TippedArrowItem
                || item instanceof ExperienceBottleItem
                || item == Items.DRAGON_BREATH
                || (!isPlaceableBlock && !isFood && matchesPotionPath(path));
        if (isPotion) {
            cats.add(CAT_POTION);
            classified = true;
        }

        // Placeable Blocks (excludes ItemNameBlockItem like carrots, berries, seeds, redstone, string)
        if (isPlaceableBlock) {
            cats.add(CAT_BLOCK);
            classified = true;
        }

        // Catch-all for modded melee weapons with attack damage attribute
        if (!classified && !isFood && !isPotion && !isPlaceableBlock) {
            Multimap<Attribute, AttributeModifier> mainhand = item.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND);
            if (mainhand.containsKey(Attributes.ATTACK_DAMAGE)) {
                cats.add(CAT_MELEE_ALL);
                classified = true;
            }
        }

        // Crafting Materials & Ingredients
        if (!classified && !isPlaceableBlock && isMaterialItem(item, stack, path)) {
            cats.add(CAT_MATERIAL);
            classified = true;
        }

        if (!classified) {
            cats.add(CAT_OTHER);
        }
        return cats;
    }

    private static boolean hasFoodPropertiesSafe(ItemStack stack) {
        try {
            return stack.isEdible() || stack.getFoodProperties(null) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isMaterialItem(Item item, ItemStack stack, String path) {
        if (item instanceof DyeItem
                || item instanceof SmithingTemplateItem
                || item instanceof BoneMealItem
                || item instanceof HoneycombItem) {
            return true;
        }
        if (stack.is(Tags.INGOTS) || stack.is(Tags.GEMS) || stack.is(Tags.DUSTS)
                || stack.is(Tags.NUGGETS) || stack.is(Tags.RAW_MATERIALS) || stack.is(Tags.RODS)
                || stack.is(Tags.DYES) || stack.is(Tags.LEATHER) || stack.is(Tags.STRING)
                || stack.is(Tags.FEATHERS) || stack.is(Tags.BONES) || stack.is(Tags.SEEDS)
                || stack.is(Tags.CROPS) || stack.is(Tags.PLATES) || stack.is(Tags.GEARS)
                || stack.is(Tags.WIRES)) {
            return true;
        }
        return matchesMaterialPath(path);
    }

    static boolean isDecorativePath(String path) {
        return path.contains("pottery_sherd")
                || path.contains("smithing_template")
                || path.contains("banner_pattern")
                || path.contains("spawn_egg")
                || path.contains("music_disc")
                || path.endsWith("_shard")
                || path.endsWith("_ingot")
                || path.endsWith("_nugget")
                || path.endsWith("_dust")
                || path.endsWith("_gem")
                || path.endsWith("_powder");
    }

    static boolean matchesSwordPath(String path) {
        return path.contains("sword") || path.contains("katana") || path.contains("blade")
                || path.contains("dagger") || path.contains("greatsword")
                || path.contains("rapier") || path.contains("saber");
    }

    static boolean matchesAxePath(String path) {
        return path.contains("battleaxe") || path.contains("halberd") || path.contains("waraxe");
    }

    static boolean matchesRangedPath(String path) {
        return hasWordToken(path, "bow")
                || path.contains("longbow")
                || path.contains("shortbow")
                || path.contains("crossbow")
                || hasWordToken(path, "gun")
                || path.contains("rifle")
                || path.contains("pistol")
                || path.contains("shotgun")
                || path.contains("sniper")
                || path.contains("musket")
                || path.contains("slingshot")
                || path.contains("blowgun")
                || path.contains("boomerang");
    }

    static boolean matchesMagicPath(String ns, String path) {
        return hasWordToken(path, "staff")
                || hasWordToken(path, "wand")
                || path.contains("spell_book")
                || path.contains("spellbook")
                || path.contains("grimoire")
                || hasWordToken(path, "scepter")
                || hasWordToken(path, "sceptre")
                || path.contains("spell_scroll")
                || ("irons_spellbooks".equals(ns) && (hasWordToken(path, "book")
                || hasWordToken(path, "staff")
                || hasWordToken(path, "scroll")
                || hasWordToken(path, "wand")));
    }

    static boolean matchesPotionPath(String path) {
        return hasWordToken(path, "potion")
                || hasWordToken(path, "elixir")
                || hasWordToken(path, "flask")
                || hasWordToken(path, "vial")
                || hasWordToken(path, "brew")
                || path.contains("healing_draught");
    }

    static boolean matchesMaterialPath(String path) {
        if (KNOWN_MATERIAL_PATHS.contains(path)) return true;
        if (path.startsWith("raw_")) return true;
        return path.endsWith("_ingot")
                || path.endsWith("_nugget")
                || path.endsWith("_dust")
                || path.endsWith("_gem")
                || path.endsWith("_shard")
                || path.endsWith("_crystal")
                || path.endsWith("_powder")
                || path.endsWith("_scrap")
                || path.endsWith("_plate")
                || path.endsWith("_gear")
                || path.endsWith("_rod")
                || path.endsWith("_wire")
                || path.endsWith("_sheet")
                || path.endsWith("_pearl")
                || path.endsWith("_essence")
                || path.endsWith("_fiber")
                || path.endsWith("_hide")
                || path.endsWith("_pelt")
                || path.endsWith("_scale")
                || path.endsWith("_resin")
                || path.endsWith("_wax")
                || path.endsWith("_seeds")
                || path.endsWith("_seed")
                || path.contains("pottery_sherd")
                || path.contains("smithing_template");
    }

    static boolean hasWordToken(String path, String token) {
        if (path == null || token == null || token.isEmpty()) return false;
        int idx = path.indexOf(token);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || isWordBoundary(path.charAt(idx - 1));
            int end = idx + token.length();
            boolean rightOk = end == path.length() || isWordBoundary(path.charAt(end));
            if (leftOk && rightOk) return true;
            idx = path.indexOf(token, idx + 1);
        }
        return false;
    }

    private static boolean isWordBoundary(char c) {
        return c == '_' || c == '/' || c == '-' || c == ':';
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
            case CAT_RANGED -> "远程武器";
            case CAT_MAGIC -> "法术装备";
            case CAT_RANGED_MAGIC -> "远程与法术";
            case CAT_ARMOR_ALL -> "护甲防具";
            case CAT_ARMOR_HEAD -> "头盔";
            case CAT_ARMOR_CHEST -> "胸甲";
            case CAT_ARMOR_LEGS -> "护腿";
            case CAT_ARMOR_FEET -> "靴子";
            case CAT_CURIOS_ALL -> "饰品 (Curios)";
            case CAT_TOOLS -> "工具与盾牌";
            case CAT_FOOD -> "食物料理";
            case CAT_POTION -> "药水魔药";
            case CAT_MATERIAL -> "合成材料";
            case CAT_BLOCK -> "建筑方块";
            case CAT_COMPAT_SPECIAL -> "模组专属 (NBT)";
            case CAT_OTHER -> "其他 / 杂物";
            default -> catKey;
        };
    }
}

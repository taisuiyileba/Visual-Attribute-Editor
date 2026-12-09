package com.vae.compat.enchantment;

import com.vae.compat.enchantment.EnchantmentRuleData.EnchantmentEntry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Registry query, compatibility/conflict helper, and safe NBT reader/writer for Minecraft 1.20.1 enchantments.
 * Properly handles both normal items ("Enchantments") and Enchanted Books ("StoredEnchantments")
 * without hitting vanilla EnchantmentHelper.setEnchantments's append-only quirk on Enchanted Books.
 */
public final class EnchantmentBridge {
    public static final String GROUP_ALL = "ALL";
    public static final String GROUP_WEAPON = "WEAPON";
    public static final String GROUP_ARMOR = "ARMOR";
    public static final String GROUP_TOOL = "TOOL";
    public static final String GROUP_RANGED = "RANGED";
    public static final String GROUP_GENERAL = "GENERAL";
    public static final String GROUP_CURSE = "CURSE";

    private static final Map<String, List<String>> CURATED_SYNONYMS = Map.ofEntries(
            Map.entry("minecraft:sharpness", List.of("加伤", "攻击", "伤害", "剑伤", "锋利")),
            Map.entry("minecraft:smite", List.of("亡灵", "僵尸", "骷髅", "凋灵", "惩戒")),
            Map.entry("minecraft:bane_of_arthropods", List.of("节肢", "蜘蛛", "蠹虫")),
            Map.entry("minecraft:knockback", List.of("击退", "吹飞")),
            Map.entry("minecraft:fire_aspect", List.of("火附", "火焰", "点燃", "引燃")),
            Map.entry("minecraft:looting", List.of("抢夺", "掉落", "爆率", "掠夺")),
            Map.entry("minecraft:sweeping", List.of("横扫", "范围", "清怪")),
            Map.entry("minecraft:protection", List.of("保护", "减伤", "防御", "全保")),
            Map.entry("minecraft:fire_protection", List.of("火保", "防火", "火焰保护")),
            Map.entry("minecraft:feather_falling", List.of("羽落", "防摔", "摔落", "缓降")),
            Map.entry("minecraft:blast_protection", List.of("防爆", "爆炸保护")),
            Map.entry("minecraft:projectile_protection", List.of("防箭", "弹射物保护")),
            Map.entry("minecraft:respiration", List.of("水肺", "氧气", "水下呼吸")),
            Map.entry("minecraft:aqua_affinity", List.of("水下挖掘", "速掘")),
            Map.entry("minecraft:thorns", List.of("反伤", "荆棘")),
            Map.entry("minecraft:depth_strider", List.of("游泳", "深海探索")),
            Map.entry("minecraft:frost_walker", List.of("冰霜", "结冰", "冰霜行者")),
            Map.entry("minecraft:soul_speed", List.of("灵魂", "灵魂疾行")),
            Map.entry("minecraft:swift_sneak", List.of("潜行", "迅捷潜行")),
            Map.entry("minecraft:efficiency", List.of("效率", "挖掘", "挖矿", "加速")),
            Map.entry("minecraft:silk_touch", List.of("丝绸", "精准", "精准采集", "无损")),
            Map.entry("minecraft:unbreaking", List.of("耐久", "耐用", "不坏")),
            Map.entry("minecraft:fortune", List.of("时运", "幸运", "多爆")),
            Map.entry("minecraft:mending", List.of("修补", "经验修补", "回耐久", "自修")),
            Map.entry("minecraft:power", List.of("力量", "弓伤")),
            Map.entry("minecraft:punch", List.of("冲击", "弓击退")),
            Map.entry("minecraft:flame", List.of("火矢", "火弓")),
            Map.entry("minecraft:infinity", List.of("无限", "无限箭")),
            Map.entry("minecraft:luck_of_the_sea", List.of("海之眷顾", "钓鱼幸运")),
            Map.entry("minecraft:lure", List.of("饵钓", "钓鱼速度")),
            Map.entry("minecraft:loyalty", List.of("忠诚", "回旋", "三叉戟")),
            Map.entry("minecraft:impaling", List.of("穿刺", "水生", "三叉戟")),
            Map.entry("minecraft:riptide", List.of("激流", "飞天", "三叉戟")),
            Map.entry("minecraft:channeling", List.of("引雷", "雷电", "三叉戟")),
            Map.entry("minecraft:multishot", List.of("多重", "散射", "弩")),
            Map.entry("minecraft:quick_charge", List.of("快装", "装填", "弩")),
            Map.entry("minecraft:piercing", List.of("穿透", "破盾", "弩")),
            Map.entry("minecraft:binding_curse", List.of("绑定", "脱不下来", "诅咒")),
            Map.entry("minecraft:vanishing_curse", List.of("消失", "死亡消失", "诅咒"))
    );

    public record EnchantmentInfo(
            String id,
            String namespace,
            String displayName,
            String group,
            String groupLabel,
            Enchantment.Rarity rarity,
            String rarityLabel,
            int minLevel,
            int maxLevel,
            boolean curse,
            boolean treasureOnly,
            boolean compatibleWithStack,
            List<String> synonyms,
            Enchantment enchantment
    ) {
        public String formatNameWithLevel(int level) {
            return EnchantmentRuleData.formatDisplayName(displayName, level, maxLevel);
        }
    }

    private EnchantmentBridge() {
    }

    public static String tagKeyFor(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) ? EnchantedBookItem.TAG_STORED_ENCHANTMENTS : ItemStack.TAG_ENCH;
    }

    @Nullable
    public static Enchantment resolve(@Nullable String enchantmentId) {
        ResourceLocation rl = EnchantmentRuleData.parseId(enchantmentId);
        if (rl == null) return null;
        return ForgeRegistries.ENCHANTMENTS.getValue(rl);
    }

    @Nullable
    public static EnchantmentInfo getInfo(@Nullable String enchantmentId, @Nullable ItemStack targetStack) {
        Enchantment ench = resolve(enchantmentId);
        if (ench == null) return null;
        ResourceLocation rl = ForgeRegistries.ENCHANTMENTS.getKey(ench);
        if (rl == null) return null;
        return buildInfo(rl, ench, targetStack);
    }

    public static String getDisplayName(@Nullable String enchantmentId) {
        Enchantment ench = resolve(enchantmentId);
        if (ench == null) return enchantmentId != null ? enchantmentId : "";
        return Component.translatable(ench.getDescriptionId()).getString();
    }

    public static List<EnchantmentInfo> getAllEnchantments(@Nullable ItemStack targetStack) {
        List<EnchantmentInfo> out = new ArrayList<>();
        for (Enchantment ench : ForgeRegistries.ENCHANTMENTS.getValues()) {
            if (ench == null) continue;
            ResourceLocation rl = ForgeRegistries.ENCHANTMENTS.getKey(ench);
            if (rl == null) continue;
            out.add(buildInfo(rl, ench, targetStack));
        }
        out.sort(Comparator
                .comparing((EnchantmentInfo info) -> !info.compatibleWithStack())
                .thenComparing(EnchantmentInfo::curse)
                .thenComparing(info -> !"minecraft".equals(info.namespace()))
                .thenComparing(EnchantmentInfo::group)
                .thenComparing(EnchantmentInfo::displayName));
        return out;
    }

    public static boolean canApplyNormally(Enchantment ench, @Nullable ItemStack stack) {
        if (ench == null || stack == null || stack.isEmpty()) return false;
        if (stack.is(Items.ENCHANTED_BOOK) || stack.is(Items.BOOK)) {
            return ench.isAllowedOnBooks();
        }
        try {
            return ench.canEnchant(stack) || stack.canApplyAtEnchantingTable(ench);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns localized display names of any enchantments in otherIds that conflict with ench under vanilla rules. */
    public static List<String> findConflictNames(@Nullable Enchantment ench, Collection<String> otherIds) {
        if (ench == null || otherIds == null || otherIds.isEmpty()) return List.of();
        ResourceLocation selfKey = ForgeRegistries.ENCHANTMENTS.getKey(ench);
        String selfId = selfKey != null ? selfKey.toString() : "";
        List<String> conflicts = new ArrayList<>();
        for (String otherId : otherIds) {
            if (otherId == null || otherId.equalsIgnoreCase(selfId)) continue;
            Enchantment other = resolve(otherId);
            if (other == null || other == ench) continue;
            try {
                if (!ench.isCompatibleWith(other)) {
                    conflicts.add(Component.translatable(other.getDescriptionId()).getString());
                }
            } catch (Throwable ignored) {
            }
        }
        return conflicts;
    }

    /** Reads existing enchantments on an ItemStack (supports both normal items and Enchanted Books). */
    public static List<EnchantmentEntry> readEnchantments(@Nullable ItemStack stack) {
        List<EnchantmentEntry> out = new ArrayList<>();
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return out;
        String key = tagKeyFor(stack);
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(key, Tag.TAG_LIST)) return out;
        ListTag list = root.getList(key, Tag.TAG_COMPOUND);
        Map<String, EnchantmentEntry> dedup = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            ResourceLocation rl = readId(tag);
            if (rl == null) continue;
            String idStr = rl.toString();
            int lv = Math.max(EnchantmentRuleData.MIN_LEVEL, EnchantmentHelper.getEnchantmentLevel(tag));
            dedup.put(idStr.toLowerCase(Locale.ROOT), new EnchantmentEntry(idStr, lv));
        }
        out.addAll(dedup.values());
        return out;
    }

    /**
     * Applies the requested list while retaining the original compounds for existing enchantments.
     * Opaque entries are kept because the editor cannot represent them in a draft.
     */
    public static boolean writeEnchantments(ItemStack stack, List<EnchantmentEntry> entries) {
        if (stack == null || stack.isEmpty() || entries == null) return false;
        String key = tagKeyFor(stack);
        CompoundTag root = stack.getTag();
        Tag existing = root != null ? root.get(key) : null;
        if (existing != null && (!(existing instanceof ListTag original)
                || (!original.isEmpty() && original.getElementType() != Tag.TAG_COMPOUND))) return false;

        Map<ResourceLocation, Integer> desired = new LinkedHashMap<>();
        for (EnchantmentEntry entry : entries) {
            if (entry == null) return false;
            ResourceLocation id = EnchantmentRuleData.parseId(entry.enchantmentId);
            if (id == null) return false;
            desired.put(id, EnchantmentRuleData.clampLevel(entry.level));
        }

        ListTag list = new ListTag();
        Map<ResourceLocation, Integer> originalLevels = new LinkedHashMap<>();
        if (existing instanceof ListTag original) {
            for (int i = 0; i < original.size(); i++) {
                CompoundTag tag = original.getCompound(i);
                ResourceLocation id = readId(tag);
                if (id != null) {
                    originalLevels.put(id, Math.max(EnchantmentRuleData.MIN_LEVEL, EnchantmentHelper.getEnchantmentLevel(tag)));
                }
            }
            for (int i = 0; i < original.size(); i++) {
                CompoundTag tag = original.getCompound(i);
                ResourceLocation id = readId(tag);
                Integer level = desired.get(id);
                if (id != null && level == null) continue;
                CompoundTag kept = tag.copy();
                if (level != null && !level.equals(originalLevels.get(id))) {
                    EnchantmentHelper.setEnchantmentLevel(kept, level);
                }
                list.add(kept);
            }
        }
        for (var entry : desired.entrySet()) {
            ResourceLocation id = entry.getKey();
            if (originalLevels.containsKey(id)) continue;
            if (!ForgeRegistries.ENCHANTMENTS.containsKey(id)) return false;
            list.add(EnchantmentHelper.storeEnchantment(id, entry.getValue()));
        }
        if (list.isEmpty()) {
            if (root != null) root.remove(key);
        } else {
            stack.getOrCreateTag().put(key, list);
        }
        return true;
    }

    @Nullable
    private static ResourceLocation readId(CompoundTag tag) {
        ResourceLocation id = EnchantmentHelper.getEnchantmentId(tag);
        return id != null && !id.getPath().isEmpty() ? id : null;
    }

    public static CompoundTag readRawSnapshot(ItemStack stack) {
        CompoundTag fields = new CompoundTag();
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return fields;
        String key = tagKeyFor(stack);
        CompoundTag root = stack.getTag();
        if (root != null && root.contains(key)) {
            Tag value = root.get(key);
            if (value != null) {
                fields.put(key, value.copy());
            }
        }
        return fields;
    }

    public static boolean restoreRawField(ItemStack stack, String field, @Nullable Tag original) {
        if (stack == null || stack.isEmpty() || field == null) return false;
        if (!field.equals(tagKeyFor(stack))) return false;
        if (original != null) {
            stack.getOrCreateTag().put(field, original.copy());
        } else if (stack.hasTag()) {
            stack.getTag().remove(field);
        }
        return true;
    }

    private static EnchantmentInfo buildInfo(ResourceLocation rl, Enchantment ench, @Nullable ItemStack targetStack) {
        String id = rl.toString();
        String name = Component.translatable(ench.getDescriptionId()).getString();
        boolean curse = ench.isCurse();
        boolean treasure = ench.isTreasureOnly();
        String group = classifyGroup(ench, curse);
        String groupLabel = getGroupLabel(group);
        Enchantment.Rarity rarity = ench.getRarity();
        String rarityLabel = getRarityLabel(rarity);
        int minLv = Math.max(1, ench.getMinLevel());
        int maxLv = Math.max(minLv, ench.getMaxLevel());
        boolean compat = targetStack != null && !targetStack.isEmpty() && canApplyNormally(ench, targetStack);
        List<String> syns = CURATED_SYNONYMS.getOrDefault(id.toLowerCase(Locale.ROOT), List.of());
        return new EnchantmentInfo(id, rl.getNamespace(), name, group, groupLabel,
                rarity, rarityLabel, minLv, maxLv, curse, treasure, compat, syns, ench);
    }

    public static String classifyGroup(Enchantment ench, boolean curse) {
        if (curse) return GROUP_CURSE;
        EnchantmentCategory cat = ench.category;
        if (cat == EnchantmentCategory.WEAPON || cat == EnchantmentCategory.TRIDENT) {
            return GROUP_WEAPON;
        }
        if (cat == EnchantmentCategory.ARMOR
                || cat == EnchantmentCategory.ARMOR_HEAD
                || cat == EnchantmentCategory.ARMOR_CHEST
                || cat == EnchantmentCategory.ARMOR_LEGS
                || cat == EnchantmentCategory.ARMOR_FEET
                || cat == EnchantmentCategory.WEARABLE) {
            return GROUP_ARMOR;
        }
        if (cat == EnchantmentCategory.DIGGER || cat == EnchantmentCategory.FISHING_ROD) {
            return GROUP_TOOL;
        }
        if (cat == EnchantmentCategory.BOW || cat == EnchantmentCategory.CROSSBOW) {
            return GROUP_RANGED;
        }
        if (cat == EnchantmentCategory.BREAKABLE || cat == EnchantmentCategory.VANISHABLE) {
            return GROUP_GENERAL;
        }
        String catName = cat != null ? cat.name().toUpperCase(Locale.ROOT) : "";
        if (catName.contains("SWORD") || catName.contains("WEAPON") || catName.contains("MELEE") || catName.contains("AXE")) {
            return GROUP_WEAPON;
        }
        if (catName.contains("ARMOR") || catName.contains("HELM") || catName.contains("CHEST")
                || catName.contains("LEG") || catName.contains("BOOT") || catName.contains("SHIELD")) {
            return GROUP_ARMOR;
        }
        if (catName.contains("BOW") || catName.contains("GUN") || catName.contains("RANGED")) {
            return GROUP_RANGED;
        }
        if (catName.contains("TOOL") || catName.contains("DIG") || catName.contains("PICK") || catName.contains("HOE")) {
            return GROUP_TOOL;
        }
        return GROUP_GENERAL;
    }

    public static String getGroupLabel(String group) {
        return switch (group) {
            case GROUP_WEAPON -> "近战";
            case GROUP_ARMOR -> "护甲";
            case GROUP_TOOL -> "工具";
            case GROUP_RANGED -> "远程";
            case GROUP_CURSE -> "诅咒";
            case GROUP_GENERAL -> "通用";
            default -> "全部";
        };
    }

    public static String getRarityLabel(@Nullable Enchantment.Rarity rarity) {
        if (rarity == null) return "常见";
        return switch (rarity) {
            case COMMON -> "常见";
            case UNCOMMON -> "少见";
            case RARE -> "稀有";
            case VERY_RARE -> "极稀有";
        };
    }
}

package com.vae.semantics;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.vae.model.AttributeOperationMode;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Central dictionary of player-friendly attribute semantics (Chinese names, explanations,
 * slang synonyms, percent scaling, WYSIWYG player base offsets, soft limits).
 * Falls back to intelligent heuristic inference for any unknown third-party mod attribute.
 */
public final class AttributeSemanticRegistry {
    private static final AttributeSemanticRegistry INSTANCE = new AttributeSemanticRegistry();
    private final Map<String, AttributeSemantic> semantics = new LinkedHashMap<>();

    private AttributeSemanticRegistry() {
        registerBuiltInDefaults();
    }

    public static AttributeSemanticRegistry getInstance() {
        return INSTANCE;
    }

    public void register(AttributeSemantic semantic) {
        if (semantic != null && semantic.attributeId() != null) {
            semantics.put(semantic.attributeId().toLowerCase(Locale.ROOT), semantic);
        }
    }

    public void loadExternalOverrides(Path configDir) {
        Path file = configDir.resolve("custom_semantics.json");
        if (!Files.exists(file)) return;
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            parseJsonList(json);
        } catch (Exception ignored) {
        }
    }

    public void loadBundledResource() {
        try (InputStream is = AttributeSemanticRegistry.class.getResourceAsStream("/assets/vae/semantics/extra_semantics.json")) {
            if (is == null) return;
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[1024];
                int n;
                while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
                parseJsonList(sb.toString());
            }
        } catch (Exception ignored) {
        }
    }

    private void parseJsonList(String json) {
        if (json == null || json.isBlank()) return;
        Type listType = new TypeToken<List<JsonSemanticDto>>() {}.getType();
        List<JsonSemanticDto> items = new Gson().fromJson(json, listType);
        if (items == null) return;
        for (JsonSemanticDto dto : items) {
            if (dto.attributeId == null || dto.attributeId.isBlank()) continue;
            AttributeCategory cat = AttributeCategory.OTHER;
            try {
                if (dto.category != null) cat = AttributeCategory.valueOf(dto.category.toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
            }
            AttributeOperationMode op = AttributeOperationMode.ADDITION;
            try {
                if (dto.recommendedOperation != null) {
                    op = AttributeOperationMode.valueOf(dto.recommendedOperation.toUpperCase(Locale.ROOT));
                }
            } catch (Exception ignored) {
            }
            register(new AttributeSemantic(
                    dto.attributeId,
                    dto.zhName != null ? dto.zhName : dto.attributeId,
                    dto.shortDesc != null ? dto.shortDesc : "",
                    dto.synonyms != null ? dto.synonyms : List.of(),
                    cat,
                    dto.percentDisplay,
                    dto.displayScale > 0 ? dto.displayScale : (dto.percentDisplay ? 100.0 : 1.0),
                    dto.higherIsBetter == null || dto.higherIsBetter,
                    dto.playerBaseOffset,
                    dto.softMin,
                    dto.softMax > dto.softMin ? dto.softMax : 100.0,
                    dto.defaultStep > 0 ? dto.defaultStep : 1.0,
                    op,
                    cat.getAccentColor()
            ));
        }
    }

    public AttributeSemantic getOrInfer(String attributeId) {
        if (attributeId == null) {
            return inferFallback("unknown", null);
        }
        String key = attributeId.toLowerCase(Locale.ROOT);
        AttributeSemantic known = semantics.get(key);
        if (known != null) return known;

        Attribute attr = null;
        try {
            ResourceLocation rl = ResourceLocation.tryParse(key);
            if (rl != null && ForgeRegistries.ATTRIBUTES != null) {
                attr = ForgeRegistries.ATTRIBUTES.getValue(rl);
            }
        } catch (Throwable ignored) {
        }
        return inferFallback(key, attr);
    }

    public AttributeSemantic getOrInfer(Attribute attribute) {
        ResourceLocation key = ForgeRegistries.ATTRIBUTES.getKey(attribute);
        String id = key != null ? key.toString() : attribute.getDescriptionId();
        AttributeSemantic known = semantics.get(id.toLowerCase(Locale.ROOT));
        return known != null ? known : inferFallback(id, attribute);
    }

    public String getLocalizedName(String attributeId) {
        if (attributeId == null) return "未知属性";
        String key = attributeId.toLowerCase(Locale.ROOT);
        // Prefer our curated clear Chinese names (e.g. "移动速度" over vague "速度", "攻击距离" over "实体范围")
        AttributeSemantic curated = semantics.get(key);
        if (curated != null && curated.zhName() != null && !curated.zhName().isBlank()) {
            return curated.zhName();
        }
        try {
            ResourceLocation rl = ResourceLocation.tryParse(key);
            if (rl != null && ForgeRegistries.ATTRIBUTES != null) {
                Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(rl);
                if (attr != null) {
                    String descId = attr.getDescriptionId();
                    String translated = Component.translatable(descId).getString();
                    if (translated != null && !translated.equals(descId) && !translated.startsWith("attribute.name.")) {
                        return translated;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return getOrInfer(key).zhName();
    }

    /** Returns true for mob/mount AI-only attributes that do nothing on player equipment. */
    public static boolean isMobOnlyAttribute(String attributeId) {
        if (attributeId == null) return false;
        String low = attributeId.toLowerCase(Locale.ROOT);
        return low.equals("minecraft:generic.follow_range")
                || low.equals("minecraft:zombie.spawn_reinforcements")
                || low.equals("minecraft:horse.jump_strength");
    }

    public List<AttributeSemantic> getAllAvailableInGame() {
        return getAllAvailableInGame(false);
    }

    public List<AttributeSemantic> getAllAvailableInGame(boolean includeMobOnly) {
        Map<String, AttributeSemantic> result = new LinkedHashMap<>();
        // 1. Add curated semantics first (in player-friendly priority order!) if registered in game
        for (AttributeSemantic curated : semantics.values()) {
            if (!includeMobOnly && isMobOnlyAttribute(curated.attributeId())) continue;
            if (isRegistered(curated.attributeId())) {
                result.put(curated.attributeId().toLowerCase(Locale.ROOT), curated);
            }
        }
        // 2. Append any remaining third-party mod attributes dynamically discovered from Forge registry
        try {
            if (ForgeRegistries.ATTRIBUTES != null) {
                for (Map.Entry<net.minecraft.resources.ResourceKey<Attribute>, Attribute> entry : ForgeRegistries.ATTRIBUTES.getEntries()) {
                    String id = entry.getKey().location().toString().toLowerCase(Locale.ROOT);
                    if (!includeMobOnly && isMobOnlyAttribute(id)) continue;
                    result.putIfAbsent(id, getOrInfer(id));
                }
            }
        } catch (Throwable ignored) {
        }
        if (result.isEmpty()) {
            result.putAll(semantics);
        }
        return new ArrayList<>(result.values());
    }

    private boolean isRegistered(String id) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            return rl != null && ForgeRegistries.ATTRIBUTES != null && ForgeRegistries.ATTRIBUTES.containsKey(rl);
        } catch (Throwable t) {
            return true;
        }
    }

    public Collection<AttributeSemantic> getAllKnown() {
        return Collections.unmodifiableCollection(semantics.values());
    }

    public String getBoundsText(String attributeId) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(attributeId);
            if (rl != null && ForgeRegistries.ATTRIBUTES != null) {
                Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(rl);
                if (attr instanceof RangedAttribute ranged) {
                    AttributeSemantic sem = getOrInfer(attributeId);
                    String def = sem.percentDisplay()
                            ? AttributeSemantic.formatCompact(ranged.getDefaultValue() * sem.displayScale()) + "%"
                            : AttributeSemantic.formatCompact(ranged.getDefaultValue());
                    String max = ranged.getMaxValue() > 100000 ? "无硬上限"
                            : (sem.percentDisplay()
                            ? AttributeSemantic.formatCompact(ranged.getMaxValue() * sem.displayScale()) + "%"
                            : AttributeSemantic.formatCompact(ranged.getMaxValue()));
                    return "角色基准: " + def + " | 系统上限: " + max;
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private AttributeSemantic inferFallback(String id, @Nullable Attribute attr) {
        String lower = id.toLowerCase(Locale.ROOT);
        AttributeCategory cat = AttributeCategory.OTHER;
        if (lower.contains("spell") || lower.contains("mana") || lower.contains("magic") || lower.contains("cast") || lower.contains("cooldown") || lower.contains("arcane")) {
            cat = AttributeCategory.MAGIC;
        } else if (lower.contains("attack") || lower.contains("damage") || lower.contains("crit") || lower.contains("pierce") || lower.contains("strike") || lower.contains("arrow") || lower.contains("impact")) {
            cat = AttributeCategory.COMBAT;
        } else if (lower.contains("armor") || lower.contains("health") || lower.contains("resist") || lower.contains("dodge") || lower.contains("heal") || lower.contains("shield") || lower.contains("toughness") || lower.contains("life")) {
            cat = AttributeCategory.DEFENSE;
        } else if (lower.contains("speed") || lower.contains("reach") || lower.contains("jump") || lower.contains("gravity") || lower.contains("step") || lower.contains("swim") || lower.contains("fly") || lower.contains("luck")) {
            cat = AttributeCategory.MOBILITY;
        } else if (lower.contains("mining") || lower.contains("break") || lower.contains("exp") || lower.contains("durability")) {
            cat = AttributeCategory.UTILITY_NBT;
        }

        boolean percent = lower.contains("power") || lower.contains("reduction") || lower.contains("chance")
                || lower.contains("resist") || lower.contains("multiplier") || lower.contains("rate")
                || lower.contains("regen") || lower.contains("dodge") || lower.contains("steal")
                || (attr != null && Math.abs(attr.getDefaultValue() - 1.0) < 0.001 && !lower.contains("damage"));
        boolean higherBetter = !lower.contains("weight") && !lower.contains("gravity");

        String niceName = id;
        if (attr != null) {
            String tr = Component.translatable(attr.getDescriptionId()).getString();
            if (tr != null && !tr.equals(attr.getDescriptionId())) {
                niceName = tr;
            }
        }
        if (niceName.equals(id) && id.contains(":")) {
            niceName = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        }

        return new AttributeSemantic(
                id,
                niceName,
                "来自模组 " + (id.contains(":") ? id.substring(0, id.indexOf(':')) : "未知") + " 的自定义属性。",
                List.of(id),
                cat,
                percent,
                percent ? 100.0 : 1.0,
                higherBetter,
                0.0,
                percent ? -1.0 : -100.0,
                percent ? 5.0 : 100.0,
                percent ? 0.05 : 1.0,
                percent ? AttributeOperationMode.MULTIPLY_BASE : AttributeOperationMode.ADDITION,
                cat.getAccentColor()
        );
    }

    private void registerBuiltInDefaults() {
        // ===== Vanilla 1.20.1 Core Attributes =====
        add("minecraft:generic.attack_damage", "攻击伤害", "决定每次近战攻击的基础伤害。面板值=空手基础(1)+物品伤害，本工具自动换算。",
                List.of("伤害", "攻击", "攻击力", "面板", "atk", "dmg", "damage"),
                AttributeCategory.COMBAT, false, 1.0, true, 1.0, 0.0, 200.0, 0.5, AttributeOperationMode.ADDITION);

        add("minecraft:generic.attack_speed", "攻击速度", "每秒可完全蓄力挥击的次数（钻石剑默认1.6）。数值越高挥刀越快，已自动换算最终面板值。",
                List.of("攻速", "挥速", "出手速度", "aspd", "speed"),
                AttributeCategory.COMBAT, false, 1.0, true, 4.0, 0.2, 10.0, 0.1, AttributeOperationMode.ADDITION);

        add("minecraft:generic.attack_knockback", "攻击击退", "近战命中敌人时附加的击退力度。",
                List.of("击退", "kb", "knockback"),
                AttributeCategory.COMBAT, false, 1.0, true, 0.0, 0.0, 5.0, 0.5, AttributeOperationMode.ADDITION);

        add("minecraft:generic.max_health", "最大生命值", "增加生命上限。每 2 点等于 1 颗红心。",
                List.of("血量", "生命", "hp", "血上限", "红心", "health"),
                AttributeCategory.DEFENSE, false, 1.0, true, 0.0, -18.0, 200.0, 2.0, AttributeOperationMode.ADDITION);

        add("minecraft:generic.armor", "护甲值", "减少受到的物理伤害，每 2 点等于 1 个完整护甲图标。",
                List.of("护甲", "防御", "防具", "def", "armor"),
                AttributeCategory.DEFENSE, false, 1.0, true, 0.0, 0.0, 30.0, 1.0, AttributeOperationMode.ADDITION);

        add("minecraft:generic.armor_toughness", "盔甲韧性", "对抗高额单次爆发伤害时减少护甲穿透衰减（钻石甲每件+2，合金甲+3）。",
                List.of("韧性", "抗穿甲", "toughness"),
                AttributeCategory.DEFENSE, false, 1.0, true, 0.0, 0.0, 20.0, 1.0, AttributeOperationMode.ADDITION);

        add("minecraft:generic.knockback_resistance", "击退抗性", "减少被攻击时击退的距离，100% 表示完全免疫击退。",
                List.of("防击退", "抗击退", "霸体", "稳如泰山"),
                AttributeCategory.DEFENSE, true, 100.0, true, 0.0, 0.0, 1.0, 0.1, AttributeOperationMode.ADDITION);

        add("minecraft:generic.movement_speed", "移动速度", "加快行走与疾跑速度。建议以百分比加成（+10% ~ +50% 体验最舒适）。",
                List.of("移速", "跑速", "速度", "ms", "move"),
                AttributeCategory.MOBILITY, true, 100.0, true, 0.0, -0.5, 1.5, 0.05, AttributeOperationMode.MULTIPLY_BASE);

        add("minecraft:generic.luck", "幸运值", "提高战利品箱子与钓鱼获得高品质物品的概率。",
                List.of("幸运", "掉率", "欧气", "luck"),
                AttributeCategory.MOBILITY, false, 1.0, true, 0.0, -10.0, 20.0, 1.0, AttributeOperationMode.ADDITION);

        add("minecraft:generic.flying_speed", "飞行速度", "提升飞行状态下的移动速度。",
                List.of("飞速", "飞行", "fly"),
                AttributeCategory.MOBILITY, true, 100.0, true, 0.0, 0.0, 2.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        // ===== Forge 1.20.1 Built-in Attributes =====
        add("forge:entity_reach", "实体攻击距离", "延长近战可打到怪物的最远距离（原版默认 3 格，+1.5 即可明显变手长）。",
                List.of("手长", "攻距", "攻击距离", "距离", "范围", "reach"),
                AttributeCategory.COMBAT, false, 1.0, true, 0.0, -2.0, 10.0, 0.5, AttributeOperationMode.ADDITION);

        add("forge:block_reach", "方块触及距离", "延长挖掘、放置与打开容器的最远操作距离。",
                List.of("挖掘距离", "放置距离", "摸远", "手长", "blockreach"),
                AttributeCategory.MOBILITY, false, 1.0, true, 0.0, -2.0, 12.0, 0.5, AttributeOperationMode.ADDITION);

        add("forge:swim_speed", "游泳速度", "提高在水中的游动速度。",
                List.of("游速", "水速", "游泳", "swim"),
                AttributeCategory.MOBILITY, true, 100.0, true, 0.0, -0.5, 3.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        add("forge:step_height_addition", "跨步高度", "无需跳跃即可直接走上的台阶高度（+0.5 可直接走上整格方块）。",
                List.of("步高", "自动上坡", "爬坡", "step"),
                AttributeCategory.MOBILITY, false, 1.0, true, 0.0, 0.0, 3.0, 0.5, AttributeOperationMode.ADDITION);

        add("forge:entity_gravity", "重力倍率", "影响下落速度与跳跃滞空高度（负值=低重力漂浮感）。",
                List.of("重力", "失重", "漂浮", "gravity"),
                AttributeCategory.MOBILITY, true, 100.0, false, 0.0, -0.8, 1.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        // ===== Iron's Spells 'n Spellbooks 1.20.1 Core & 9 Schools =====
        add("irons_spellbooks:max_mana", "最大法力值", "【铁魔法】提高蓝量上限，用于施放更多或更高耗蓝的强力法术。",
                List.of("蓝", "蓝量", "魔法值", "mp", "法力", "铁魔法", "mana"),
                AttributeCategory.MAGIC, false, 1.0, true, 0.0, 0.0, 2000.0, 25.0, AttributeOperationMode.ADDITION);

        add("irons_spellbooks:mana_regen", "法力恢复", "【铁魔法】加快每秒自动回蓝速度（+20% 表示回蓝快五分之一）。",
                List.of("回蓝", "回魔", "法力回复", "mp回复", "regen"),
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        add("irons_spellbooks:spell_power", "通用法术强度", "【铁魔法】提升所有学派法术的伤害、治疗与效果强度。",
                List.of("法强", "魔强", "法伤", "ap", "全系法强", "spellpower"),
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        add("irons_spellbooks:cooldown_reduction", "法术冷却缩减", "【铁魔法】缩短法术释放后的冷却等待时间（+20% 即减 CD）。",
                List.of("cd", "减cd", "冷却", "缩减", "cdr"),
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 2.0, 0.05, AttributeOperationMode.MULTIPLY_BASE);

        add("irons_spellbooks:cast_time_reduction", "法术吟唱缩减", "【铁魔法】加快长吟唱法术的读条速度，减少施法前摇。",
                List.of("读条", "吟唱", "施法速度", "前摇", "cast"),
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 2.0, 0.05, AttributeOperationMode.MULTIPLY_BASE);

        add("irons_spellbooks:spell_resistance", "法术抗性", "【铁魔法】降低受到的各类魔法伤害。",
                List.of("魔抗", "法抗", "魔法防御", "抗性", "mr"),
                AttributeCategory.DEFENSE, true, 100.0, true, 0.0, -0.5, 2.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        add("irons_spellbooks:summon_damage", "召唤物伤害", "【铁魔法】提升魔法召唤生物造成的攻击伤害。",
                List.of("召唤", "宝宝伤害", "随从", "summon"),
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        addSchool("fire", "火焰", List.of("火", "火系", "火法", "烈焰", "fire"));
        addSchool("ice", "冰霜", List.of("冰", "冰系", "冰法", "寒冰", "ice"));
        addSchool("lightning", "雷电", List.of("雷", "电", "雷系", "闪电", "lightning"));
        addSchool("holy", "神圣", List.of("圣", "光", "圣光", "治疗", "holy"));
        addSchool("ender", "末影", List.of("末影", "虚空", "紫", "ender"));
        addSchool("blood", "鲜血", List.of("血", "血法", "猩红", "blood"));
        addSchool("evocation", "唤魔", List.of("唤魔", "尖牙", "evocation"));
        addSchool("nature", "自然", List.of("自然", "毒", "木", "草", "nature"));
        addSchool("eldritch", "幽匿", List.of("幽匿", "深渊", "古神", "eldritch"));

        // ===== Apothic Attributes (AttributesLib) Popular RPG Attributes =====
        add("attributeslib:crit_chance", "暴击率", "【神化】攻击触发暴击的概率。",
                List.of("暴击", "暴击率", "会心", "crit"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, 0.0, 2.0, 0.05, AttributeOperationMode.ADDITION);

        add("attributeslib:crit_damage", "暴击伤害", "【神化】触发暴击时的伤害倍率加成。",
                List.of("暴伤", "爆伤", "暴击伤害", "critdmg"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, 0.0, 5.0, 0.1, AttributeOperationMode.ADDITION);

        add("attributeslib:armor_pierce", "护甲穿透", "【神化】攻击时无视目标固定数值的护甲。",
                List.of("穿甲", "破甲", "穿透", "pierce"),
                AttributeCategory.COMBAT, false, 1.0, true, 0.0, 0.0, 30.0, 1.0, AttributeOperationMode.ADDITION);

        add("attributeslib:armor_shred", "护甲粉碎", "【神化】攻击时按百分比无视目标护甲。",
                List.of("百分比穿甲", "碎甲", "shred"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, 0.0, 1.0, 0.05, AttributeOperationMode.ADDITION);

        add("attributeslib:life_steal", "生命窃取", "【神化】按造成伤害的百分比回复自身血量。",
                List.of("吸血", "偷血", "回血", "lifesteal"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, 0.0, 1.0, 0.05, AttributeOperationMode.ADDITION);

        add("attributeslib:current_hp_damage", "当前生命伤害", "【神化】攻击附带目标当前生命值百分比的额外伤害。",
                List.of("百分比伤害", "斩杀", "破败", "currenthp"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, 0.0, 0.5, 0.02, AttributeOperationMode.ADDITION);

        add("attributeslib:dodge_chance", "闪避率", "【神化】完全闪避来袭近战或投射物攻击的概率。",
                List.of("闪避", "躲避", "dodge"),
                AttributeCategory.DEFENSE, true, 100.0, true, 0.0, 0.0, 0.8, 0.05, AttributeOperationMode.ADDITION);

        add("attributeslib:healing_received", "受治疗加成", "【神化】提高自身受到各类回血与治疗效果的幅度。",
                List.of("治疗", "回血加成", "奶量", "heal"),
                AttributeCategory.DEFENSE, true, 100.0, true, 0.0, -0.5, 3.0, 0.1, AttributeOperationMode.ADDITION);

        add("attributeslib:mining_speed", "挖掘速度", "【神化】加快破坏方块的速度。",
                List.of("挖速", "采掘", "效率", "mining"),
                AttributeCategory.UTILITY_NBT, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.ADDITION);

        add("attributeslib:arrow_damage", "箭矢伤害", "【神化】提高弓弩发射箭矢的伤害倍率。",
                List.of("弓伤", "箭伤", "远程伤害", "arrow"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.ADDITION);

        add("attributeslib:draw_speed", "拉弓速度", "【神化】加快拉满弓弦的速度。",
                List.of("拉弓", "射速", "draw"),
                AttributeCategory.COMBAT, true, 100.0, true, 0.0, -0.5, 3.0, 0.1, AttributeOperationMode.ADDITION);

        add("attributeslib:experience_gained", "经验获取加成", "【神化】提高获取经验值的倍率。",
                List.of("经验", "升级", "exp", "xp"),
                AttributeCategory.UTILITY_NBT, true, 100.0, true, 0.0, 0.0, 5.0, 0.1, AttributeOperationMode.ADDITION);
    }

    private void addSchool(String schoolId, String zhSchool, List<String> extraSyns) {
        List<String> syns = new ArrayList<>(extraSyns);
        syns.add("法强");
        syns.add("铁魔法");
        syns.add(zhSchool + "法强");
        add("irons_spellbooks:" + schoolId + "_spell_power",
                zhSchool + "法术强度",
                "【铁魔法】专门提升" + zhSchool + "学派法术的伤害与效果。",
                syns,
                AttributeCategory.MAGIC, true, 100.0, true, 0.0, -0.5, 5.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);

        List<String> resSyns = new ArrayList<>(extraSyns);
        resSyns.add("魔抗");
        resSyns.add("抗性");
        add("irons_spellbooks:" + schoolId + "_magic_resist",
                zhSchool + "魔法抗性",
                "【铁魔法】降低受到的" + zhSchool + "系魔法伤害。",
                resSyns,
                AttributeCategory.DEFENSE, true, 100.0, true, 0.0, -0.5, 2.0, 0.1, AttributeOperationMode.MULTIPLY_BASE);
    }

    private void add(String id, String zhName, String desc, List<String> syns, AttributeCategory cat,
                     boolean percent, double scale, boolean higherBetter, double baseOffset,
                     double softMin, double softMax, double step, AttributeOperationMode recOp) {
        register(new AttributeSemantic(id, zhName, desc, syns, cat, percent, scale, higherBetter,
                baseOffset, softMin, softMax, step, recOp, cat.getAccentColor()));
    }

    private static class JsonSemanticDto {
        String attributeId;
        String zhName;
        String shortDesc;
        List<String> synonyms;
        String category;
        boolean percentDisplay;
        double displayScale;
        Boolean higherIsBetter;
        double playerBaseOffset;
        double softMin;
        double softMax;
        double defaultStep;
        String recommendedOperation;
    }
}

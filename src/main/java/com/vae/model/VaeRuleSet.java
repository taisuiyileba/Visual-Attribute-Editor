package com.vae.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class VaeRuleSet {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public int schemaVersion = 1;
    public long revision = 1;
    public Map<String, ItemGlobalRule> itemRules = new LinkedHashMap<>();
    public List<BatchRule> batchRules = new ArrayList<>();
    public List<RulePreset> customPresets = new ArrayList<>();

    public VaeRuleSet() {
    }

    public void bumpRevision() {
        this.revision++;
    }

    public void sortBatchRules() {
        if (batchRules != null) {
            batchRules.sort(Comparator.comparingInt((BatchRule r) -> r.priority).thenComparingLong(r -> r.createdAt));
        }
    }

    public void pruneEmptyItemRules() {
        if (itemRules == null) return;
        itemRules.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isEmpty());
    }

    public VaeRuleSet deepCopy() {
        VaeRuleSet copy = new VaeRuleSet();
        copy.schemaVersion = this.schemaVersion;
        copy.revision = this.revision;
        if (this.itemRules != null) {
            for (Map.Entry<String, ItemGlobalRule> e : this.itemRules.entrySet()) {
                if (e.getValue() != null) {
                    copy.itemRules.put(e.getKey(), e.getValue().copy());
                }
            }
        }
        if (this.batchRules != null) {
            for (BatchRule b : this.batchRules) {
                if (b != null) {
                    copy.batchRules.add(b.copy());
                }
            }
        }
        if (this.customPresets != null) {
            for (RulePreset p : this.customPresets) {
                if (p != null) {
                    copy.customPresets.add(p.copy());
                }
            }
        }
        return copy;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static VaeRuleSet fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new VaeRuleSet();
        }
        VaeRuleSet parsed = GSON.fromJson(json, VaeRuleSet.class);
        if (parsed == null) {
            parsed = new VaeRuleSet();
        }
        if (parsed.itemRules == null) parsed.itemRules = new LinkedHashMap<>();
        if (parsed.batchRules == null) parsed.batchRules = new ArrayList<>();
        if (parsed.customPresets == null) parsed.customPresets = new ArrayList<>();
        parsed.sortBatchRules();
        return parsed;
    }

    public static List<RulePreset> getBuiltInPresets() {
        List<RulePreset> list = new ArrayList<>();

        RulePreset fireMage = new RulePreset("builtin_fire_mage", "烈焰法师强化包", "适合法杖/护甲/戒指：+150最大法力、+25%火焰法强、+10%冷却缩减", "magic");
        fireMage.entries.add(AttributeRuleEntry.add("irons_spellbooks:max_mana", 150.0, AttributeOperationMode.ADDITION));
        fireMage.entries.add(AttributeRuleEntry.add("irons_spellbooks:fire_spell_power", 0.25, AttributeOperationMode.MULTIPLY_BASE));
        fireMage.entries.add(AttributeRuleEntry.add("irons_spellbooks:cooldown_reduction", 0.10, AttributeOperationMode.MULTIPLY_BASE));
        list.add(fireMage);

        RulePreset berserker = new RulePreset("builtin_berserker", "狂战近战强化包", "适合武器：攻击伤害×1.5、+15%攻击速度、+1.0攻击距离", "melee");
        berserker.entries.add(AttributeRuleEntry.scale("minecraft:generic.attack_damage", 1.5, ScaleBasis.FINAL_DISPLAY_VALUE, RoundingMode.ONE_DECIMAL));
        berserker.entries.add(AttributeRuleEntry.add("minecraft:generic.attack_speed", 0.15, AttributeOperationMode.MULTIPLY_BASE));
        berserker.entries.add(AttributeRuleEntry.add("forge:entity_reach", 1.0, AttributeOperationMode.ADDITION));
        list.add(berserker);

        RulePreset guardian = new RulePreset("builtin_guardian", "坚盾生存强化包", "适合护甲/饰品：+6最大生命、+4护甲、+2韧性、+20%击退抗性", "armor");
        guardian.entries.add(AttributeRuleEntry.add("minecraft:generic.max_health", 6.0, AttributeOperationMode.ADDITION));
        guardian.entries.add(AttributeRuleEntry.add("minecraft:generic.armor", 4.0, AttributeOperationMode.ADDITION));
        guardian.entries.add(AttributeRuleEntry.add("minecraft:generic.armor_toughness", 2.0, AttributeOperationMode.ADDITION));
        guardian.entries.add(AttributeRuleEntry.add("minecraft:generic.knockback_resistance", 0.2, AttributeOperationMode.ADDITION));
        list.add(guardian);

        RulePreset explorer = new RulePreset("builtin_explorer", "轻盈跑图饰品包", "适合饰品/靴子：+20%移速、+1.5触及距离、+2幸运值", "curio");
        explorer.entries.add(AttributeRuleEntry.add("minecraft:generic.movement_speed", 0.20, AttributeOperationMode.MULTIPLY_BASE));
        explorer.entries.add(AttributeRuleEntry.add("forge:block_reach", 1.5, AttributeOperationMode.ADDITION));
        explorer.entries.add(AttributeRuleEntry.add("minecraft:generic.luck", 2.0, AttributeOperationMode.ADDITION));
        list.add(explorer);

        return list;
    }
}

package com.vae;

import com.vae.compat.CompatManager;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.enchantment.EnchantmentRuleData;
import com.vae.compat.enchantment.EnchantmentRuleData.EnchantmentEntry;
import com.vae.engine.RuleEngine;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.VaeRuleSet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnchantmentRuleDataTest {

    @Test
    void roundTripEnchantmentPayload() {
        EnchantmentRuleData payload = EnchantmentRuleData.of(List.of(
                new EnchantmentEntry("minecraft:sharpness", 10),
                new EnchantmentEntry("minecraft:mending", 1),
                new EnchantmentEntry("apotheosis:capturing", 255)
        ));
        EnchantmentRuleData restored = EnchantmentRuleData.fromJson(payload.toJson());
        assertNotNull(restored);
        assertEquals(3, restored.enchantments.size());
        assertEquals("minecraft:sharpness", restored.enchantments.get(0).enchantmentId);
        assertEquals(10, restored.enchantments.get(0).level);
        assertEquals("minecraft:mending", restored.enchantments.get(1).enchantmentId);
        assertEquals(1, restored.enchantments.get(1).level);
        assertEquals("apotheosis:capturing", restored.enchantments.get(2).enchantmentId);
        assertEquals(255, restored.enchantments.get(2).level);

        EnchantmentRuleData empty = EnchantmentRuleData.fromJson(EnchantmentRuleData.of(List.of()).toJson());
        assertNotNull(empty);
        assertTrue(empty.enchantments.isEmpty());

        assertNull(EnchantmentRuleData.fromJson(null));
        assertNull(EnchantmentRuleData.fromJson(""));
        assertNull(EnchantmentRuleData.fromJson("{broken"));
    }

    @Test
    void normalizesDeduplicatesAndClampsLevels() {
        List<EnchantmentEntry> normalized = EnchantmentRuleData.normalize(List.of(
                new EnchantmentEntry("  minecraft:sharpness ", 0),
                new EnchantmentEntry("", 5),
                new EnchantmentEntry("SHARPNESS", 999),
                new EnchantmentEntry("minecraft:unbreaking", -3)
        ));
        assertEquals(2, normalized.size());
        assertEquals("minecraft:sharpness", normalized.get(0).enchantmentId);
        assertEquals(EnchantmentRuleData.MAX_LEVEL, normalized.get(0).level);
        assertEquals("minecraft:unbreaking", normalized.get(1).enchantmentId);
        assertEquals(EnchantmentRuleData.MIN_LEVEL, normalized.get(1).level);
    }

    @Test
    void rejectsMalformedListsInsteadOfClearingEnchantments() {
        assertNull(EnchantmentRuleData.fromJson("{}"));
        assertNull(EnchantmentRuleData.fromJson("{\"enchantments\":null}"));
        assertNull(EnchantmentRuleData.fromJson("{\"enchantments\":{}}"));
        assertNull(EnchantmentRuleData.fromJson("{\"enchantments\":[null]}"));
        assertNull(EnchantmentRuleData.fromJson("{\"enchantments\":[{\"enchantmentId\":\"minecraft:mending\"}]}"));
        assertNull(EnchantmentRuleData.fromJson("""
                {"enchantments":[{"enchantmentId":"minecraft:mending","level":1},{"enchantmentId":"invalid id","level":2}]}
                """));
        assertTrue(EnchantmentRuleData.fromJson("{\"enchantments\":[]}").enchantments.isEmpty());
    }

    @Test
    void clampsLargeLevelsBeforeAnyIntegerNarrowing() {
        assertEquals(255, EnchantmentRuleData.clampLevel(Math.round(2147483648.0)));
        assertEquals(255, EnchantmentRuleData.clampLevel(Math.round(4294967301.0)));
        assertEquals(1, EnchantmentRuleData.clampLevel(Math.round(-4294967301.0)));
        assertEquals(255, EnchantmentRuleData.adjustLevel(Double.MAX_VALUE, 10));
        assertEquals(1, EnchantmentRuleData.adjustLevel(-Double.MAX_VALUE, -10));
        assertEquals(7, EnchantmentRuleData.adjustLevel(2.0, 5));
    }

    @Test
    void formatsRomanAndArabicLevelsLikeMinecraft() {
        assertEquals("I", EnchantmentRuleData.formatLevel(1));
        assertEquals("IV", EnchantmentRuleData.formatLevel(4));
        assertEquals("V", EnchantmentRuleData.formatLevel(5));
        assertEquals("X", EnchantmentRuleData.formatLevel(10));
        assertEquals("11", EnchantmentRuleData.formatLevel(11));
        assertEquals("255", EnchantmentRuleData.formatLevel(255));

        assertEquals("经验修补", EnchantmentRuleData.formatDisplayName("经验修补", 1, 1));
        assertEquals("经验修补 II", EnchantmentRuleData.formatDisplayName("经验修补", 2, 1));
        assertEquals("锋利 V", EnchantmentRuleData.formatDisplayName("锋利", 5, 5));
        assertEquals("锋利 20", EnchantmentRuleData.formatDisplayName("锋利", 20, 5));
    }

    @Test
    void countsDistinctDiffsAccurately() {
        List<EnchantmentEntry> orig = List.of(
                new EnchantmentEntry("minecraft:sharpness", 5),
                new EnchantmentEntry("minecraft:unbreaking", 3)
        );
        assertEquals(0, EnchantmentRuleData.countDiffs(orig, List.of(
                new EnchantmentEntry("minecraft:unbreaking", 3),
                new EnchantmentEntry("MINECRAFT:SHARPNESS", 5)
        )));
        // 1 level change + 1 added + 1 removed = 3 diffs
        assertEquals(3, EnchantmentRuleData.countDiffs(orig, List.of(
                new EnchantmentEntry("minecraft:sharpness", 7),
                new EnchantmentEntry("minecraft:mending", 1)
        )));
        assertEquals(2, EnchantmentRuleData.countDiffs(orig, List.of()));
    }

    @Test
    void adapterIsStrictlyInstanceOnlyAndStrippedFromGlobalRules() {
        EnchantmentCompatAdapter adapter = new EnchantmentCompatAdapter();
        assertTrue(adapter.isAvailable());
        assertFalse(adapter.supportsItem(null));
        assertTrue(adapter.isInstanceOnly(EnchantmentCompatAdapter.PROP_ENCHANTMENTS));
        assertTrue(CompatManager.getInstance().isInstanceOnly(
                EnchantmentCompatAdapter.ADAPTER_ID, EnchantmentCompatAdapter.PROP_ENCHANTMENTS));

        NbtPropertyDef def = adapter.findPropertyDef(EnchantmentCompatAdapter.PROP_ENCHANTMENTS);
        assertNotNull(def);
        assertFalse(def.supportsBatchScale());

        VaeRuleSet rules = new VaeRuleSet();
        ItemGlobalRule sword = new ItemGlobalRule("minecraft:diamond_sword");
        sword.nbtProperties.add(NbtPropertyRule.setString(
                EnchantmentCompatAdapter.ADAPTER_ID,
                EnchantmentCompatAdapter.PROP_ENCHANTMENTS,
                EnchantmentRuleData.of(List.of(new EnchantmentEntry("minecraft:sharpness", 5))).toJson()));
        rules.itemRules.put(sword.itemId, sword);

        BatchRule br = new BatchRule();
        BatchAction act = new BatchAction();
        act.type = BatchAction.ActionType.SET_NBT_PROPERTY;
        act.adapterId = EnchantmentCompatAdapter.ADAPTER_ID;
        act.nbtPropertyKey = EnchantmentCompatAdapter.PROP_ENCHANTMENTS;
        act.stringValue = EnchantmentRuleData.of(List.of()).toJson();
        br.actions.add(act);
        rules.batchRules.add(br);

        RuleEngine.getInstance().setRuleSet(rules);
        VaeRuleSet active = RuleEngine.getInstance().getRuleSet();
        assertFalse(active.itemRules.containsKey("minecraft:diamond_sword"));
        assertTrue(active.batchRules.isEmpty());
    }
}

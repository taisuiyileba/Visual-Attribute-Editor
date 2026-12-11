package com.vae;

import com.vae.compat.CompatManager;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.apotheosis.ApotheosisRuleData.AffixEntry;
import com.vae.compat.apotheosis.ApotheosisRuleData.GemSlotEntry;
import com.vae.engine.RuleEngine;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.VaeRuleSet;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ApotheosisRuleDataTest {

    @Test
    void roundTripEquipmentAndGemItemPayloads() {
        ApotheosisRuleData eq = ApotheosisRuleData.forEquipment(
                "apotheosis:mythic",
                List.of(
                        new AffixEntry("apotheosis:sword/attribute/violent", 0.85f),
                        new AffixEntry("apotheosis:sword/special/executing", 1.5f), // clamped to 1.0
                        new AffixEntry("APOTHEOSIS:SWORD/ATTRIBUTE/VIOLENT", 1.0f) // deduplicated case-insensitively
                ),
                List.of(
                        new GemSlotEntry("apotheosis:core/brawlers", "apotheosis:mythic", null),
                        new GemSlotEntry("apotheosis:the_end/endersurge", "apotheosis:ancient", "{id:\"apotheosis:gem\",Count:1b}")
                )
        );
        ApotheosisRuleData restored = ApotheosisRuleData.fromJson(eq.toJson());
        assertNotNull(restored);
        assertFalse(restored.gemItemMode);
        assertEquals("apotheosis:mythic", restored.rarityId);
        assertEquals(2, restored.affixes.size());
        assertEquals(1.0f, restored.affixes.get(0).level, 0.0001f);
        assertEquals(1.0f, restored.affixes.get(1).level, 0.0001f);
        assertEquals(2, restored.gems.size());
        assertEquals("apotheosis:core/brawlers", restored.gems.get(0).gemId);
        assertNull(restored.gems.get(0).rawStackSnbt);
        assertEquals("{id:\"apotheosis:gem\",Count:1b}", restored.gems.get(1).rawStackSnbt);

        ApotheosisRuleData gem = ApotheosisRuleData.forGemItem("apotheosis:core/tyrannical", "apotheosis:ancient");
        ApotheosisRuleData gemRestored = ApotheosisRuleData.fromJson(gem.toJson());
        assertNotNull(gemRestored);
        assertTrue(gemRestored.gemItemMode);
        assertEquals("apotheosis:core/tyrannical", gemRestored.gemItemId);
        assertEquals("apotheosis:ancient", gemRestored.rarityId);

        assertNull(ApotheosisRuleData.fromJson(null));
        assertNull(ApotheosisRuleData.fromJson(""));
        assertNull(ApotheosisRuleData.fromJson("{broken"));
    }

    @Test
    void clampsSocketsAndRollLevelsCleanly() {
        assertEquals(0, ApotheosisRuleData.clampSockets(-5));
        assertEquals(0, ApotheosisRuleData.clampSockets(0));
        assertEquals(4, ApotheosisRuleData.clampSockets(4));
        assertEquals(ApotheosisRuleData.MAX_SOCKETS, ApotheosisRuleData.clampSockets(99));

        assertEquals(0.0f, ApotheosisRuleData.clampLevel(-0.5f), 0.0001f);
        assertEquals(1.0f, ApotheosisRuleData.clampLevel(2.5f), 0.0001f);
        assertEquals(1.0f, ApotheosisRuleData.clampLevel(Float.NaN), 0.0001f);
        assertEquals(75, ApotheosisRuleData.levelToPercent(0.754f));
        assertEquals(0.85f, ApotheosisRuleData.percentToLevel(85), 0.0001f);
        assertEquals(1.0f, ApotheosisRuleData.percentToLevel(150), 0.0001f);
        assertEquals(0.0f, ApotheosisRuleData.percentToLevel(-10), 0.0001f);

        assertEquals("apotheosis:mythic", ApotheosisBridge.normalizeRarityId("mythic"));
        assertEquals("apotheosis:epic", ApotheosisBridge.normalizeRarityId("apotheosis:epic"));
        assertEquals("", ApotheosisBridge.normalizeRarityId("empty"));
        assertEquals("", ApotheosisBridge.normalizeRarityId("  "));
    }

    @Test
    void countsProfileDiffsAccurately() {
        ApotheosisRuleData base = ApotheosisRuleData.forEquipment(
                "apotheosis:epic",
                List.of(
                        new AffixEntry("apotheosis:a1", 0.5f),
                        new AffixEntry("apotheosis:a2", 0.8f)
                ),
                List.of(new GemSlotEntry("apotheosis:g1", "apotheosis:rare", null))
        );
        ApotheosisRuleData same = ApotheosisRuleData.forEquipment(
                "APOTHEOSIS:EPIC",
                List.of(
                        new AffixEntry("apotheosis:a2", 0.8f),
                        new AffixEntry("apotheosis:a1", 0.5f)
                ),
                List.of(new GemSlotEntry("APOTHEOSIS:G1", "apotheosis:rare", null))
        );
        assertEquals(0, ApotheosisRuleData.countProfileDiffs(base, same));

        // 1 rarity change + 1 affix level change + 1 affix removed + 1 affix added + 1 gem purity change = 5 diffs
        ApotheosisRuleData edited = ApotheosisRuleData.forEquipment(
                "apotheosis:mythic",
                List.of(
                        new AffixEntry("apotheosis:a1", 1.0f),
                        new AffixEntry("apotheosis:a3", 1.0f)
                ),
                List.of(new GemSlotEntry("apotheosis:g1", "apotheosis:mythic", null))
        );
        assertEquals(5, ApotheosisRuleData.countProfileDiffs(base, edited));

        ApotheosisRuleData gemA = ApotheosisRuleData.forGemItem("apotheosis:g1", "apotheosis:rare");
        ApotheosisRuleData gemB = ApotheosisRuleData.forGemItem("apotheosis:g2", "apotheosis:mythic");
        assertEquals(2, ApotheosisRuleData.countProfileDiffs(gemA, gemB));
        assertEquals(0, ApotheosisRuleData.countProfileDiffs(gemA, gemA.copy()));
    }

    @Test
    void socketsAllowedGloballyWhileProfileStrippedAsInstanceOnly() {
        ApotheosisCompatAdapter adapter = new ApotheosisCompatAdapter();
        assertFalse(adapter.supportsItem(null));
        assertFalse(adapter.isInstanceOnly(ApotheosisCompatAdapter.PROP_SOCKETS));
        assertTrue(adapter.isInstanceOnly(ApotheosisCompatAdapter.PROP_PROFILE));
        assertFalse(CompatManager.getInstance().isInstanceOnly(
                ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS));
        assertTrue(CompatManager.getInstance().isInstanceOnly(
                ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_PROFILE));

        NbtPropertyDef sockDef = adapter.findPropertyDef(ApotheosisCompatAdapter.PROP_SOCKETS);
        assertNotNull(sockDef);
        assertEquals(ApotheosisRuleData.MIN_SOCKETS, sockDef.min());
        assertEquals(ApotheosisRuleData.MAX_SOCKETS, sockDef.max());
        assertNotNull(adapter.findPropertyDef(ApotheosisCompatAdapter.PROP_PROFILE));

        VaeRuleSet rules = new VaeRuleSet();
        ItemGlobalRule sword = new ItemGlobalRule("minecraft:diamond_sword");
        sword.nbtProperties.add(NbtPropertyRule.setNumber(
                ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS, 3));
        sword.nbtProperties.add(NbtPropertyRule.setString(
                ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_PROFILE,
                ApotheosisRuleData.forEquipment("apotheosis:mythic", List.of(), List.of()).toJson()));
        rules.itemRules.put(sword.itemId, sword);

        BatchRule allowedBatch = new BatchRule();
        allowedBatch.name = "所有剑 · 神化插槽 +1孔";
        BatchAction sockAct = new BatchAction();
        sockAct.type = BatchAction.ActionType.SET_NBT_PROPERTY;
        sockAct.adapterId = ApotheosisCompatAdapter.ADAPTER_ID;
        sockAct.nbtPropertyKey = ApotheosisCompatAdapter.PROP_SOCKETS;
        sockAct.stringValue = "ADD";
        sockAct.value = 1;
        allowedBatch.actions.add(sockAct);
        rules.batchRules.add(allowedBatch);

        BatchRule forbiddenBatch = new BatchRule();
        BatchAction profAct = new BatchAction();
        profAct.type = BatchAction.ActionType.SET_NBT_PROPERTY;
        profAct.adapterId = ApotheosisCompatAdapter.ADAPTER_ID;
        profAct.nbtPropertyKey = ApotheosisCompatAdapter.PROP_PROFILE;
        profAct.stringValue = ApotheosisRuleData.forEquipment("apotheosis:mythic", List.of(), List.of()).toJson();
        forbiddenBatch.actions.add(profAct);
        rules.batchRules.add(forbiddenBatch);

        // Verify JSON serialization round-trip preserves batch ADD mode
        VaeRuleSet roundTripped = VaeRuleSet.fromJson(rules.toJson());
        assertEquals("ADD", roundTripped.batchRules.get(0).actions.get(0).stringValue);

        RuleEngine.getInstance().setRuleSet(roundTripped);
        VaeRuleSet active = RuleEngine.getInstance().getRuleSet();
        assertTrue(active.itemRules.containsKey("minecraft:diamond_sword"));
        List<NbtPropertyRule> remainingSwordNbt = active.itemRules.get("minecraft:diamond_sword").nbtProperties;
        assertEquals(1, remainingSwordNbt.size());
        assertEquals(ApotheosisCompatAdapter.PROP_SOCKETS, remainingSwordNbt.get(0).propertyKey);
        assertEquals(3.0, remainingSwordNbt.get(0).numericValue);

        // Allowed sockets batch survives; forbidden profile batch is stripped automatically
        assertEquals(1, active.batchRules.size());
        assertEquals(ApotheosisCompatAdapter.PROP_SOCKETS, active.batchRules.get(0).actions.get(0).nbtPropertyKey);
        assertEquals("ADD", active.batchRules.get(0).actions.get(0).stringValue);
    }

    @Test
    void loadsExtendedApotheosisAttributesFromBundledSemantics() {
        AttributeSemanticRegistry reg = AttributeSemanticRegistry.getInstance();
        reg.loadBundledResource();
        AttributeSemantic fireDmg = reg.getOrInfer("attributeslib:fire_damage");
        assertEquals("火焰附加伤害", fireDmg.zhName());
        assertFalse(fireDmg.percentDisplay());

        AttributeSemantic protShred = reg.getOrInfer("attributeslib:prot_shred");
        assertEquals("保护粉碎", protShred.zhName());
        assertTrue(protShred.percentDisplay());

        AttributeSemantic overheal = reg.getOrInfer("attributeslib:overheal");
        assertEquals("过量治疗", overheal.zhName());
        assertTrue(overheal.percentDisplay());
    }
}

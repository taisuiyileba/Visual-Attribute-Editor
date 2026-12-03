package com.vae;

import com.vae.compat.NbtPropertyDef;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.VaeRuleSet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SpellBindingRuleDataTest {

    @Test
    void roundTripSetContainerPayload() {
        SpellBindingRuleData payload = SpellBindingRuleData.setContainer(
                6, true, false, true, false,
                List.of(
                        new SpellEntry(0, "irons_spellbooks:fireball", 5, true),
                        new SpellEntry(1, "irons_spellbooks:teleport", 3, false)
                )
        );
        SpellBindingRuleData restored = SpellBindingRuleData.fromJson(payload.toJson());
        assertNotNull(restored);
        assertEquals(SpellBindingRuleData.MODE_SET_CONTAINER, restored.op);
        assertEquals(6, restored.maxSpells);
        assertTrue(restored.spellWheel);
        assertFalse(restored.mustEquip);
        assertTrue(restored.improved);
        assertFalse(restored.clearContainer);
        assertEquals(2, restored.spells.size());
        assertEquals("irons_spellbooks:fireball", restored.spells.get(0).spellId);
        assertEquals(5, restored.spells.get(0).level);
        assertTrue(restored.spells.get(0).locked);
        assertEquals("irons_spellbooks:teleport", restored.spells.get(1).spellId);
        assertEquals(3, restored.spells.get(1).level);
        assertFalse(restored.spells.get(1).locked);
    }

    @Test
    void roundTripIncrementalBatchPayloads() {
        SpellBindingRuleData add = SpellBindingRuleData.addSpell("irons_spellbooks:magic_missile", 4, true, true);
        SpellBindingRuleData addBack = SpellBindingRuleData.fromJson(add.toJson());
        assertNotNull(addBack);
        assertEquals(SpellBindingRuleData.MODE_ADD_SPELL, addBack.op);
        assertEquals("irons_spellbooks:magic_missile", addBack.spellId);
        assertEquals(4, addBack.level);
        assertTrue(addBack.locked);
        assertTrue(addBack.autoExpandSlots);

        SpellBindingRuleData rep = SpellBindingRuleData.replaceSpell("irons_spellbooks:firebolt", "irons_spellbooks:fireball", 7, false);
        SpellBindingRuleData repBack = SpellBindingRuleData.fromJson(rep.toJson());
        assertNotNull(repBack);
        assertEquals(SpellBindingRuleData.MODE_REPLACE_SPELL, repBack.op);
        assertEquals("irons_spellbooks:firebolt", repBack.fromSpellId);
        assertEquals("irons_spellbooks:fireball", repBack.spellId);
        assertEquals(7, repBack.level);

        SpellBindingRuleData rem = SpellBindingRuleData.removeSpell("irons_spellbooks:teleport");
        SpellBindingRuleData remBack = SpellBindingRuleData.fromJson(rem.toJson());
        assertNotNull(remBack);
        assertEquals(SpellBindingRuleData.MODE_REMOVE_SPELL, remBack.op);
        assertEquals("irons_spellbooks:teleport", remBack.spellId);

        assertNull(SpellBindingRuleData.fromJson(""));
        assertNull(SpellBindingRuleData.fromJson(null));
        assertNull(SpellBindingRuleData.fromJson("{not-valid-json"));
    }

    @Test
    void persistsSpellBindingsInGlobalAndBatchRules() {
        SpellBindingRuleData container = SpellBindingRuleData.setContainer(
                3, true, false, false, false,
                List.of(new SpellEntry(0, "irons_spellbooks:fireball", 10, false))
        );
        VaeRuleSet set = new VaeRuleSet();
        ItemGlobalRule sword = new ItemGlobalRule("minecraft:diamond_sword");
        sword.nbtProperties.add(NbtPropertyRule.setString(
                IronsSpellbooksCompatAdapter.ADAPTER_ID,
                IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS,
                container.toJson()));
        set.itemRules.put(sword.itemId, sword);

        BatchRule br = new BatchRule();
        br.name = "所有剑 · 绑定火球术 Lv.3";
        BatchAction act = new BatchAction();
        act.type = BatchAction.ActionType.SET_NBT_PROPERTY;
        act.adapterId = IronsSpellbooksCompatAdapter.ADAPTER_ID;
        act.nbtPropertyKey = IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS;
        act.stringValue = SpellBindingRuleData.addSpell("irons_spellbooks:fireball", 3, false, true).toJson();
        br.actions.add(act);
        set.batchRules.add(br);

        // Verify copy() preserves stringValue
        BatchAction copied = act.copy();
        assertEquals(act.stringValue, copied.stringValue);

        // Verify full VaeRuleSet JSON round-trip
        VaeRuleSet restored = VaeRuleSet.fromJson(set.toJson());
        NbtPropertyRule savedNbt = restored.itemRules.get("minecraft:diamond_sword").nbtProperties.get(0);
        assertEquals(IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS, savedNbt.propertyKey);
        SpellBindingRuleData parsedGlobal = SpellBindingRuleData.fromJson(savedNbt.stringValue);
        assertNotNull(parsedGlobal);
        assertEquals(1, parsedGlobal.spells.size());
        assertEquals(10, parsedGlobal.spells.get(0).level);

        BatchAction savedAct = restored.batchRules.get(0).actions.get(0);
        SpellBindingRuleData parsedBatch = SpellBindingRuleData.fromJson(savedAct.stringValue);
        assertNotNull(parsedBatch);
        assertEquals(SpellBindingRuleData.MODE_ADD_SPELL, parsedBatch.op);
        assertEquals("irons_spellbooks:fireball", parsedBatch.spellId);
        assertEquals(3, parsedBatch.level);
    }

    @Test
    void adapterResolvesAllSpellPropertyDefs() {
        IronsSpellbooksCompatAdapter adapter = new IronsSpellbooksCompatAdapter();
        NbtPropertyDef bindDef = adapter.findPropertyDef(IronsSpellbooksCompatAdapter.PROP_SPELL_BINDINGS);
        assertNotNull(bindDef);
        assertFalse(bindDef.supportsBatchScale());
        assertNotNull(adapter.findPropertyDef(IronsSpellbooksCompatAdapter.PROP_MAX_SPELLS));
        assertNotNull(adapter.findPropertyDef(IronsSpellbooksCompatAdapter.PROP_SPELL_LEVEL_BOOST));
        assertNull(adapter.findPropertyDef("unlock_all_spells"));
        assertNotNull(adapter.findPropertyDef(IronsSpellbooksCompatAdapter.PROP_MUST_EQUIP));
    }
}

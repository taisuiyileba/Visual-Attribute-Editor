package com.vae;

import com.vae.compat.slashblade.SlashBladeCompatAdapter;
import com.vae.engine.RuleEngine;
import com.vae.engine.UndoHistoryManager;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.BatchAction;
import com.vae.model.BatchRule;
import com.vae.model.ItemGlobalRule;
import com.vae.model.NbtPropertyRule;
import com.vae.model.VaeRuleSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VaeRuleSetSerializationTest {

    @Test
    void removesInstanceOnlyBladePropertiesFromLegacyGlobalAndBatchRules() {
        String adapterId = SlashBladeCompatAdapter.ADAPTER_ID;
        VaeRuleSet legacy = new VaeRuleSet();
        ItemGlobalRule blade = new ItemGlobalRule("slashblade:slashblade");
        for (String key : new String[]{"refine", "kill_count", "proud_soul", "is_broken", "base_attack_modifier"}) {
            blade.nbtProperties.add(NbtPropertyRule.setNumber(adapterId, key, 12));
        }
        legacy.itemRules.put(blade.itemId, blade);

        BatchRule progression = new BatchRule();
        BatchAction scaleRefine = new BatchAction();
        scaleRefine.type = BatchAction.ActionType.SCALE_NBT_PROPERTY;
        scaleRefine.adapterId = adapterId;
        scaleRefine.nbtPropertyKey = "refine";
        progression.actions.add(scaleRefine);
        legacy.batchRules.add(progression);

        BatchRule mixed = new BatchRule();
        mixed.actions.add(scaleRefine.copy());
        BatchAction setDurability = new BatchAction();
        setDurability.type = BatchAction.ActionType.SET_NBT_PROPERTY;
        setDurability.adapterId = adapterId;
        setDurability.nbtPropertyKey = "blade_max_damage";
        mixed.actions.add(setDurability);
        legacy.batchRules.add(mixed);

        RuleEngine engine = RuleEngine.getInstance();
        VaeRuleSet previous = engine.getRuleSet();
        try {
            engine.setRuleSet(VaeRuleSet.fromJson(legacy.toJson()));
            VaeRuleSet active = engine.getRuleSet();
            assertEquals(1, active.itemRules.get(blade.itemId).nbtProperties.size());
            assertEquals("base_attack_modifier", active.itemRules.get(blade.itemId).nbtProperties.get(0).propertyKey);
            assertEquals(1, active.batchRules.size());
            assertEquals(mixed.id, active.batchRules.get(0).id);
            assertEquals(1, active.batchRules.get(0).actions.size());
            assertEquals("blade_max_damage", active.batchRules.get(0).actions.get(0).nbtPropertyKey);
        } finally {
            engine.setRuleSet(previous);
        }
    }

    @Test
    void testJsonRoundTripAndUndoRedo() {
        VaeRuleSet set = new VaeRuleSet();
        ItemGlobalRule swordRule = new ItemGlobalRule("minecraft:diamond_sword");
        swordRule.getOrCreateSlot("vanilla:mainhand")
                .add(AttributeRuleEntry.setFinal("minecraft:generic.attack_damage", 15.0));
        swordRule.getOrCreateSlot("vanilla:mainhand")
                .add(AttributeRuleEntry.add("irons_spellbooks:fire_spell_power", 0.3, AttributeOperationMode.MULTIPLY_BASE));
        swordRule.nbtProperties.add(NbtPropertyRule.setBool("vanilla_nbt", "unbreakable", true));
        set.itemRules.put(swordRule.itemId, swordRule);

        BatchRule br = new BatchRule();
        br.name = "全剑类×1.5";
        br.selector.categories.add("melee_sword");
        BatchAction act = new BatchAction();
        act.type = BatchAction.ActionType.SCALE_ATTRIBUTE;
        act.value = 1.5;
        br.actions.add(act);
        set.batchRules.add(br);

        String json = set.toJson();
        VaeRuleSet restored = VaeRuleSet.fromJson(json);

        assertEquals(1, restored.itemRules.size());
        assertEquals(1, restored.batchRules.size());
        assertEquals(15.0, restored.itemRules.get("minecraft:diamond_sword").slots.get("vanilla:mainhand").get(0).value, 0.001);
        assertTrue(restored.itemRules.get("minecraft:diamond_sword").nbtProperties.get(0).boolValue);
        assertEquals("全剑类×1.5", restored.batchRules.get(0).name);

        // Undo / Redo check
        UndoHistoryManager undo = UndoHistoryManager.getInstance();
        undo.clear();
        VaeRuleSet empty = new VaeRuleSet();
        undo.recordBeforeMutation(empty);
        assertTrue(undo.canUndo());
        VaeRuleSet afterUndo = undo.undo(restored);
        assertNotNull(afterUndo);
        assertTrue(afterUndo.itemRules.isEmpty());
        assertTrue(undo.canRedo());
        VaeRuleSet afterRedo = undo.redo(afterUndo);
        assertNotNull(afterRedo);
        assertEquals(1, afterRedo.itemRules.size());
    }
}

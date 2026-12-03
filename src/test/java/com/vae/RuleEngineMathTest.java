package com.vae;

import com.vae.client.ui.VaeDrawHelper;
import com.vae.engine.DeterministicUuid;
import com.vae.engine.RuleEngine;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.RoundingMode;
import com.vae.model.ScaleBasis;
import com.vae.model.SlotTarget;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RuleEngineMathTest {

    private Map<String, List<RuleEngine.ModifierState>> diamondSwordBaseline() {
        Map<String, List<RuleEngine.ModifierState>> base = new LinkedHashMap<>();
        // Vanilla diamond sword: +6.0 attack_damage (display 7.0), -2.4 attack_speed (display 1.6)
        base.put("minecraft:generic.attack_damage", List.of(
                new RuleEngine.ModifierState(DeterministicUuid.BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 6.0, AttributeOperationMode.ADDITION, true)
        ));
        base.put("minecraft:generic.attack_speed", List.of(
                new RuleEngine.ModifierState(DeterministicUuid.BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.4, AttributeOperationMode.ADDITION, true)
        ));
        return base;
    }

    @Test
    void testWysiwygDiamondSwordDamageAndSpeed() {
        SlotTarget mainhand = SlotTarget.ofVanilla(EquipmentSlot.MAINHAND);
        var baseline = diamondSwordBaseline();

        assertEquals(7.0, RuleEngine.computeDisplayFinalValue("minecraft:generic.attack_damage", baseline.get("minecraft:generic.attack_damage")), 0.001);
        assertEquals(1.6, RuleEngine.computeDisplayFinalValue("minecraft:generic.attack_speed", baseline.get("minecraft:generic.attack_speed")), 0.001);

        List<RuleEngine.CompiledStep> steps = List.of(
                new RuleEngine.CompiledStep("单品规则", false, AttributeRuleEntry.setFinal("minecraft:generic.attack_damage", 12.0)),
                new RuleEngine.CompiledStep("单品规则", false, AttributeRuleEntry.setFinal("minecraft:generic.attack_speed", 2.0))
        );

        RuleEngine.EvaluationResult res = RuleEngine.evaluatePure("minecraft:diamond_sword", mainhand, baseline, steps);
        var dmgMod = res.finalModifiers.get("minecraft:generic.attack_damage").get(0);
        var spdMod = res.finalModifiers.get("minecraft:generic.attack_speed").get(0);

        // Underlying raw offsets must subtract player base (1.0 & 4.0) and preserve vanilla green tooltip UUIDs!
        assertEquals(11.0, dmgMod.amount, 0.001);
        assertEquals(DeterministicUuid.BASE_ATTACK_DAMAGE_UUID, dmgMod.uuid);
        assertEquals(-2.0, spdMod.amount, 0.001);
        assertEquals(DeterministicUuid.BASE_ATTACK_SPEED_UUID, spdMod.uuid);

        assertEquals(12.0, RuleEngine.computeDisplayFinalValue("minecraft:generic.attack_damage", res.finalModifiers.get("minecraft:generic.attack_damage")), 0.001);
        assertEquals(2.0, RuleEngine.computeDisplayFinalValue("minecraft:generic.attack_speed", res.finalModifiers.get("minecraft:generic.attack_speed")), 0.001);
    }

    @Test
    void testBatchMultiplierScalingAndMultiLayerTrace() {
        SlotTarget mainhand = SlotTarget.ofVanilla(EquipmentSlot.MAINHAND);
        var baseline = diamondSwordBaseline();

        List<RuleEngine.CompiledStep> steps = List.of(
                new RuleEngine.CompiledStep("批量「全剑强化」", true,
                        AttributeRuleEntry.scale("minecraft:generic.attack_damage", 1.5, ScaleBasis.FINAL_DISPLAY_VALUE, RoundingMode.ONE_DECIMAL), true),
                new RuleEngine.CompiledStep("单品规则", false,
                        AttributeRuleEntry.add("minecraft:generic.attack_damage", 2.0, AttributeOperationMode.ADDITION)),
                new RuleEngine.CompiledStep("单品规则", false,
                        AttributeRuleEntry.add("irons_spellbooks:fire_spell_power", 0.25, AttributeOperationMode.MULTIPLY_BASE))
        );

        RuleEngine.EvaluationResult res = RuleEngine.evaluatePure("minecraft:diamond_sword", mainhand, baseline, steps);
        // 7.0 * 1.5 = 10.5, then +2.0 = 12.5!
        double finalDmg = RuleEngine.computeDisplayFinalValue("minecraft:generic.attack_damage", res.finalModifiers.get("minecraft:generic.attack_damage"));
        assertEquals(12.5, finalDmg, 0.001);

        // Fire spell power added cleanly
        assertTrue(res.finalModifiers.containsKey("irons_spellbooks:fire_spell_power"));
        assertEquals(0.25, res.finalModifiers.get("irons_spellbooks:fire_spell_power").get(0).amount, 0.001);

        // Source breakdown trace must show original -> batch -> single
        List<String> dmgTrace = res.traces.get("minecraft:generic.attack_damage");
        assertNotNull(dmgTrace);
        assertEquals(3, dmgTrace.size());
        assertTrue(dmgTrace.get(1).contains("×1.5"));
    }

    @Test
    void testCuriosSlotAndDeterministicUuidStability() {
        SlotTarget ring = SlotTarget.ofCurio("ring");
        assertTrue(ring.isCurio());
        assertEquals("ring", ring.getCurioSlotId());
        assertEquals("饰品·戒指", ring.getDisplayName());

        UUID u1 = DeterministicUuid.forAddition("irons_spellbooks:fireward_ring", ring, "irons_spellbooks:max_mana", AttributeOperationMode.ADDITION, 1, "");
        UUID u2 = DeterministicUuid.forAddition("irons_spellbooks:fireward_ring", ring, "irons_spellbooks:max_mana", AttributeOperationMode.ADDITION, 1, "");
        UUID u3 = DeterministicUuid.forAddition("irons_spellbooks:fireward_ring", ring, "irons_spellbooks:max_mana", AttributeOperationMode.ADDITION, 2, "");
        assertEquals(u1, u2);
        assertNotEquals(u1, u3);
    }

    @Test
    void testSemanticPercentConversionAndMathParser() {
        AttributeSemantic firePower = AttributeSemanticRegistry.getInstance().getOrInfer("irons_spellbooks:fire_spell_power");
        assertTrue(firePower.percentDisplay());
        assertEquals(25.0, firePower.toDisplayValue(0.25, AttributeOperationMode.MULTIPLY_BASE), 0.001);
        assertEquals(0.25, firePower.fromDisplayValue(25.0, AttributeOperationMode.MULTIPLY_BASE), 0.001);
        assertEquals("+25%", firePower.formatValue(0.25, AttributeOperationMode.MULTIPLY_BASE, true));

        assertEquals(10.5, VaeDrawHelper.parseNumericExpression("7*1.5", 0), 0.001);
        assertEquals(25.0, VaeDrawHelper.parseNumericExpression("+25%", 0), 0.001);
        assertEquals(15.0, VaeDrawHelper.parseNumericExpression("10+5", 0), 0.001);
    }

    @Test
    void testCuratedNamesAndMobOnlyAttributeFiltering() {
        AttributeSemanticRegistry reg = AttributeSemanticRegistry.getInstance();
        assertEquals("移动速度", reg.getLocalizedName("minecraft:generic.movement_speed"));
        assertEquals("实体攻击距离", reg.getLocalizedName("forge:entity_reach"));
        assertTrue(AttributeSemanticRegistry.isMobOnlyAttribute("minecraft:generic.follow_range"));
        assertTrue(AttributeSemanticRegistry.isMobOnlyAttribute("minecraft:zombie.spawn_reinforcements"));
        assertFalse(AttributeSemanticRegistry.isMobOnlyAttribute("minecraft:generic.attack_damage"));
    }
}

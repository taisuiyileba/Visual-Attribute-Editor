package com.vae.compat.apotheosis;

import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ApotheosisSocketRebaseTest {
    @Test
    void rebasesFromOriginalAndValidatesOnlyFinalCapacity() {
        CompoundTag history = new CompoundTag();
        CompoundTag fields = new CompoundTag();
        CompoundTag sockets = new CompoundTag();
        String field = ApotheosisBridge.FIELD_SOCKETS;
        sockets.put("written", IntTag.valueOf(2));  // Originally had no base sockets.
        fields.put(field, sockets);
        history.put("fields", fields);

        CompoundTag edited = new CompoundTag();
        edited.putInt(field, 2);
        List<Integer> attempts = new ArrayList<>();
        java.util.function.IntPredicate capacityGuard = base -> {
            attempts.add(base);
            if (base < 1) return false;  // One gem is installed.
            edited.putInt(field, base);
            return true;
        };

        NbtPropertyRule addThree = sockets(3);
        addThree.mode = "ADD";
        assertTrue(ApotheosisCompatAdapter.rebaseSocketRules(List.of(addThree), history,
                () -> edited.get(field), capacityGuard));
        assertEquals(3, edited.getInt(field));
        assertEquals(List.of(3), attempts); // Never attempted to restore the original zero sockets.
        assertFalse(history.getCompound("fields").getCompound(field).contains("original"));

        assertFalse(ApotheosisCompatAdapter.rebaseSocketRules(List.of(sockets(0)), history,
                () -> edited.get(field), capacityGuard));
        assertEquals(3, edited.getInt(field));
        assertEquals(3, history.getCompound("fields").getCompound(field).getInt("written"));

        assertTrue(ApotheosisCompatAdapter.rebaseSocketRules(List.of(sockets(0), sockets(4)), history,
                () -> edited.get(field), capacityGuard));
        assertEquals(4, edited.getInt(field));

        edited.putInt(field, 5); // Foreign write must win.
        assertFalse(ApotheosisCompatAdapter.rebaseSocketRules(List.of(sockets(6)), history,
                () -> edited.get(field), capacityGuard));
        assertEquals(5, edited.getInt(field));
        assertTrue(history.getBoolean("pending"));
        assertEquals(List.of(3, 0, 4), attempts);
    }

    @Test
    void candidateSearchUsesEffectiveCapacityAndHonorsTheBaseCap() {
        assertEquals(0, ApotheosisRuleData.findBaseWithCapacity(0, 1, base -> base + 1));
        assertEquals(2, ApotheosisRuleData.findBaseWithCapacity(0, 1, base -> Math.max(0, base - 1)));
        assertEquals(-1, ApotheosisRuleData.findBaseWithCapacity(0, 12, base -> Math.max(0, base - 1)));
        assertEquals(7, ApotheosisRuleData.findBaseWithCapacity(7, 0, base -> fail("No capacity query needed")));
    }

    @Test
    void roundsAndClampsBeforeNarrowingLargeValues() {
        assertEquals(12, ApotheosisCompatAdapter.evaluateSocketRule(0, sockets(Double.MAX_VALUE)));
        assertEquals(0, ApotheosisCompatAdapter.evaluateSocketRule(0, sockets(-Double.MAX_VALUE)));
        assertEquals(2, ApotheosisCompatAdapter.evaluateSocketRule(0, sockets(1.5)));
    }

    private static NbtPropertyRule sockets(double value) {
        return NbtPropertyRule.setNumber(ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS, value);
    }
}

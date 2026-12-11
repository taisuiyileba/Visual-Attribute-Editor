package com.vae.client.ui;

import com.vae.compat.apotheosis.ApotheosisRuleData;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApotheosisDraftPreviewTest {
    @Test
    void skipsUnchangedEquipmentAndStandaloneGems() {
        var equipment = ApotheosisRuleData.forEquipment("apotheosis:rare", List.of(), List.of());
        assertFalse(WorkbenchAnalysis.hasApotheosisDraft(null));
        assertFalse(WorkbenchAnalysis.hasApotheosisDraft(new WorkbenchAnalysis.ApotheosisPreview(
                true, false, 0, 0, 0, 0, false, equipment, null)));
        assertFalse(WorkbenchAnalysis.hasApotheosisDraft(new WorkbenchAnalysis.ApotheosisPreview(
                true, false, 0, 0, 0, 0, false, equipment, equipment.copy())));
        assertFalse(WorkbenchAnalysis.hasApotheosisDraft(new WorkbenchAnalysis.ApotheosisPreview(
                true, true, 0, 0, 0, 0, false, new ApotheosisRuleData(),
                ApotheosisRuleData.forGemItem("apotheosis:test", "apotheosis:rare"))));
    }

    @Test
    void refreshesModifiersForAffixChangesAndExplicitZeroSockets() {
        var base = ApotheosisRuleData.forEquipment("apotheosis:rare", List.of(), List.of());
        var changed = base.copy();
        changed.affixes.add(new ApotheosisRuleData.AffixEntry("apotheosis:test", 0.5f));
        assertTrue(WorkbenchAnalysis.hasApotheosisDraft(new WorkbenchAnalysis.ApotheosisPreview(
                true, false, 0, 0, 0, 0, false, base, changed)));
        assertTrue(WorkbenchAnalysis.hasApotheosisDraft(new WorkbenchAnalysis.ApotheosisPreview(
                true, false, 0, 0, 0, 0, true, base, null)));
    }

    @Test
    void countsEmptySlotsFromEffectiveCapacityEvenWhenBaseIsZero() {
        var base = ApotheosisRuleData.forEquipment("apotheosis:rare", List.of(), List.of());
        var preview = new WorkbenchAnalysis.ApotheosisPreview(true, false, 0, 0, 1, 2, false, base, null);
        assertEquals(1, preview.emptyEffectiveSockets(1));
        assertEquals(0, preview.emptyEffectiveSockets(2));
        assertEquals(0, preview.emptyEffectiveSockets(3));
    }
}

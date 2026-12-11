package com.vae.client.ui;

import com.vae.compat.apotheosis.ApotheosisBridge.GemInfo;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class ApotheosisGemPicksTest {
    @Test void rejectedPickDoesNotIncrementCountOrReserveUniqueGem() {
        var picks = new ApotheosisGemPickerModal.Picks(Set.of());
        var gem = new GemInfo("test:unique", "", "", "", true, "", "", "test", true, null, List.of());
        assertFalse(picks.apply(gem, "", (g, r) -> false));
        assertEquals(0, picks.count);
        assertFalse(picks.uniques.contains(gem.id()));
        assertTrue(picks.apply(gem, "", (g, r) -> true));
        assertEquals(1, picks.count);
        assertTrue(picks.uniques.contains(gem.id()));
    }
}

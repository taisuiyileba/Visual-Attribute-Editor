package com.vae;

import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.apotheosis.ApotheosisRuleData.GemSlotEntry;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ApotheosisPortablePresetTest {
    @Test
    void portableCopyStripsOnlyGemIdentityAndLeavesSourceAndInstanceCopiesUnchanged() throws Exception {
        String raw = "{id:\"apotheosis:gem\",Count:1b,tag:{gem:\"apotheosis:example\",uuids:[[I;1,2,3,4]],custom:{uuids:[1]}}}";
        GemSlotEntry gem = new GemSlotEntry("apotheosis:example", "apotheosis:rare", raw);
        ApotheosisRuleData source = ApotheosisRuleData.forEquipment("apotheosis:rare", List.of(), List.of(gem));
        ApotheosisRuleData portable = ApotheosisBridge.forPortablePreset(source);
        var expected = TagParser.parseTag(raw);
        expected.getCompound("tag").remove("uuids");
        assertEquals(expected, TagParser.parseTag(portable.gems.get(0).rawStackSnbt));
        assertEquals("apotheosis:example", portable.gems.get(0).gemId);
        assertEquals("apotheosis:rare", portable.gems.get(0).rarityId);
        assertEquals(raw, source.gems.get(0).rawStackSnbt);
        assertEquals(raw, source.copy().gems.get(0).rawStackSnbt);
    }
}

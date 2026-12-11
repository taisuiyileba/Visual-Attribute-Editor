package com.vae.compat.apotheosis;

import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApotheosisStandaloneGemRollbackTest {
    @Test
    void removesNewIdentityWhenOriginallyAbsent() throws Exception {
        String unchanged = "{gem:\"apotheosis:example\",unrelated:{uuids:[I;9,8,7,6]}}";
        var original = TagParser.parseTag(unchanged);
        var edited = original.copy();
        edited.put(ApotheosisBridge.TAG_GEM_UUIDS, TagParser.parseTag("{uuids:[[I;1,2,3,4]]}").get("uuids"));

        ApotheosisBridge.restoreTag(edited, ApotheosisBridge.TAG_GEM_UUIDS, original.get("uuids"));

        assertEquals(original, edited);
    }

    @Test
    void restoresOriginalListAfterIdentityExtensionWithoutAliasing() throws Exception {
        var original = TagParser.parseTag("{uuids:[[I;1,2,3,4]],gem:\"apotheosis:example\",custom:42}");
        var edited = TagParser.parseTag("{uuids:[[I;1,2,3,4],[I;5,6,7,8]],gem:\"apotheosis:example\",custom:42}");

        ApotheosisBridge.restoreTag(edited, ApotheosisBridge.TAG_GEM_UUIDS, original.get("uuids"));

        assertEquals(original, edited);
        assertNotSame(original.get("uuids"), edited.get("uuids"));
    }
}

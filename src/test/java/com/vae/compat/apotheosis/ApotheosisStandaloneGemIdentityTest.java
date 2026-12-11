package com.vae.compat.apotheosis;

import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApotheosisStandaloneGemIdentityTest {
    @Test
    void editingStandaloneGemDoesNotInitializeIdentity() throws Exception {
        var clean = TagParser.parseTag("{gem:\"apotheosis:example\",affix_data:{rarity:\"apotheosis:rare\"}}");
        var edited = clean.copy();

        ApotheosisBridge.normalizeStandaloneGemIdentity(edited, 16);

        assertEquals(clean, edited);
        ApotheosisBridge.normalizeStandaloneGemIdentity(edited, 1);
        assertEquals(clean, edited);
    }

    @Test
    void retainsPreexistingIdentityOnAnEditedSingleton() throws Exception {
        var old = TagParser.parseTag("{gem:\"apotheosis:example\",uuids:[[I;1,2,3,4]]}");
        var singleton = old.copy();

        ApotheosisBridge.normalizeStandaloneGemIdentity(singleton, 1);

        assertEquals(old, singleton);
    }

    @Test
    void editedLegacyStackMergesWithEquivalentLooseGemsAndRetainsUnrelatedTags() throws Exception {
        var edited = TagParser.parseTag("{gem:\"apotheosis:example\",uuids:[[I;1,2,3,4]],custom:{uuids:[I;5,6,7,8]}}");
        var normal = TagParser.parseTag("{gem:\"apotheosis:example\",custom:{uuids:[I;5,6,7,8]}}");

        ApotheosisBridge.normalizeStandaloneGemIdentity(edited, 16);

        assertEquals(normal, edited);
    }
}

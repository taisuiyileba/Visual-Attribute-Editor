package com.vae.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemClassifierHeuristicTest {

    @Test
    void wordBoundaryMatchingPreventsClassicSubstringFalsePositives() {
        // Ranged: bows & guns match, but bowl & gunpowder must NOT!
        assertTrue(ItemClassifier.matchesRangedPath("bow"));
        assertTrue(ItemClassifier.matchesRangedPath("iron_bow"));
        assertTrue(ItemClassifier.matchesRangedPath("composite_longbow"));
        assertTrue(ItemClassifier.matchesRangedPath("flintlock_gun"));
        assertTrue(ItemClassifier.matchesRangedPath("assault_rifle"));
        assertFalse(ItemClassifier.matchesRangedPath("bowl"));
        assertFalse(ItemClassifier.matchesRangedPath("rainbow_wool"));
        assertFalse(ItemClassifier.matchesRangedPath("gunpowder"));

        // Magic: staves/wands/spellbooks match, but wandering_trader_spawn_egg must NOT!
        assertTrue(ItemClassifier.matchesMagicPath("minecraft", "arcane_staff"));
        assertTrue(ItemClassifier.matchesMagicPath("ars_nouveau", "novice_wand"));
        assertTrue(ItemClassifier.matchesMagicPath("irons_spellbooks", "netherite_spell_book"));
        assertTrue(ItemClassifier.matchesMagicPath("irons_spellbooks", "scroll"));
        assertFalse(ItemClassifier.matchesMagicPath("minecraft", "wandering_trader_spawn_egg"));
    }

    @Test
    void potionAndMaterialHeuristicsMatchExpectedItems() {
        assertTrue(ItemClassifier.matchesPotionPath("potion"));
        assertTrue(ItemClassifier.matchesPotionPath("oakskin_elixir"));
        assertTrue(ItemClassifier.matchesPotionPath("mana_flask"));
        assertFalse(ItemClassifier.matchesPotionPath("glass_bottle"));

        assertTrue(ItemClassifier.matchesMaterialPath("iron_ingot"));
        assertTrue(ItemClassifier.matchesMaterialPath("raw_gold"));
        assertTrue(ItemClassifier.matchesMaterialPath("gunpowder"));
        assertTrue(ItemClassifier.matchesMaterialPath("diamond"));
        assertTrue(ItemClassifier.matchesMaterialPath("wheat_seeds"));
        assertTrue(ItemClassifier.matchesMaterialPath("netherite_upgrade_smithing_template"));
        assertFalse(ItemClassifier.matchesMaterialPath("diamond_sword"));
    }

    @Test
    void newCategoriesHaveLocalizedDisplayNames() {
        assertEquals("远程武器", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_RANGED));
        assertEquals("法术装备", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_MAGIC));
        assertEquals("食物料理", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_FOOD));
        assertEquals("药水魔药", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_POTION));
        assertEquals("合成材料", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_MATERIAL));
        assertEquals("建筑方块", ItemClassifier.getCategoryDisplayName(ItemClassifier.CAT_BLOCK));
    }
}

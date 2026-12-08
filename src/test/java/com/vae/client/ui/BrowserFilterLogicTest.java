package com.vae.client.ui;

import com.vae.engine.ItemClassifier;
import com.vae.engine.RuleEngine;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BrowserFilterLogicTest {

    @Test
    void peerCategoriesRemoveSpecialAndIncludeExpandedPeerTypes() {
        List<String> ids = Arrays.stream(BrowserFilterLogic.PEER_CATEGORIES)
                .map(BrowserFilterLogic.CategoryOption::id)
                .toList();

        assertEquals(12, ids.size(), "Peer categories should form a clean 3x4 grid");
        assertFalse(ids.contains(ItemClassifier.CAT_COMPAT_SPECIAL), "特色 category must be removed");
        assertTrue(ids.containsAll(List.of(
                ItemClassifier.CAT_ALL,
                ItemClassifier.CAT_MELEE_ALL,
                ItemClassifier.CAT_RANGED,
                ItemClassifier.CAT_MAGIC,
                ItemClassifier.CAT_ARMOR_ALL,
                ItemClassifier.CAT_CURIOS_ALL,
                ItemClassifier.CAT_TOOLS,
                ItemClassifier.CAT_FOOD,
                ItemClassifier.CAT_POTION,
                ItemClassifier.CAT_MATERIAL,
                ItemClassifier.CAT_BLOCK,
                ItemClassifier.CAT_OTHER
        )));
    }

    @Test
    void modifyStatusFiltersComposeOrthogonallyWithModAndCategory() {
        var modFood = new BrowserFilterLogic.FilterableMeta("farmersdelight", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_FOOD), true);
        var unmodFood = new BrowserFilterLogic.FilterableMeta("farmersdelight", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_FOOD), false);
        var modSword = new BrowserFilterLogic.FilterableMeta("minecraft", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_MELEE_ALL), true);
        var unmodArmor = new BrowserFilterLogic.FilterableMeta("irons_spellbooks", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_ARMOR_ALL), false);

        // MODIFIED + mod + category
        assertTrue(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.MODIFIED, "farmersdelight", ItemClassifier.CAT_FOOD,
                modFood.modNamespace(), modFood.categories(), modFood.modified()));
        assertFalse(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.MODIFIED, "farmersdelight", ItemClassifier.CAT_FOOD,
                unmodFood.modNamespace(), unmodFood.categories(), unmodFood.modified()));
        assertFalse(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.MODIFIED, "farmersdelight", ItemClassifier.CAT_FOOD,
                modSword.modNamespace(), modSword.categories(), modSword.modified()));

        // UNMODIFIED + mod + category
        assertTrue(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.UNMODIFIED, "irons_spellbooks", ItemClassifier.CAT_ARMOR_ALL,
                unmodArmor.modNamespace(), unmodArmor.categories(), unmodArmor.modified()));
        assertFalse(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.UNMODIFIED, "farmersdelight", ItemClassifier.CAT_FOOD,
                modFood.modNamespace(), modFood.categories(), modFood.modified()));

        // ALL + category across mods
        assertTrue(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.ALL, "", ItemClassifier.CAT_FOOD,
                modFood.modNamespace(), modFood.categories(), modFood.modified()));
        assertTrue(BrowserFilterLogic.matchesAllFilters(
                BrowserFilterLogic.ModifyFilter.ALL, "", ItemClassifier.CAT_FOOD,
                unmodFood.modNamespace(), unmodFood.categories(), unmodFood.modified()));
    }

    @Test
    void contextualModCountsRespectStatusAndCategoryAndRetainSelectedZeroMod() {
        List<BrowserFilterLogic.FilterableMeta> items = List.of(
                new BrowserFilterLogic.FilterableMeta("minecraft", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_FOOD), true),
                new BrowserFilterLogic.FilterableMeta("minecraft", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_FOOD), false),
                new BrowserFilterLogic.FilterableMeta("farmersdelight", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_FOOD), true),
                new BrowserFilterLogic.FilterableMeta("irons_spellbooks", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_MAGIC), true),
                new BrowserFilterLogic.FilterableMeta("create", Set.of(ItemClassifier.CAT_ALL, ItemClassifier.CAT_BLOCK), false)
        );

        Map<String, Integer> modFoodCounts = BrowserFilterLogic.buildContextualModCounts(
                items, BrowserFilterLogic.ModifyFilter.MODIFIED, ItemClassifier.CAT_FOOD, "");
        assertEquals(Map.of("minecraft", 1, "farmersdelight", 1), modFoodCounts);

        Map<String, Integer> unmodCountsWithZeroSelected = BrowserFilterLogic.buildContextualModCounts(
                items, BrowserFilterLogic.ModifyFilter.UNMODIFIED, ItemClassifier.CAT_ALL, "irons_spellbooks");
        assertEquals(1, unmodCountsWithZeroSelected.get("minecraft"));
        assertEquals(1, unmodCountsWithZeroSelected.get("create"));
        assertEquals(0, unmodCountsWithZeroSelected.get("irons_spellbooks"));
        assertFalse(unmodCountsWithZeroSelected.containsKey("farmersdelight"));
    }

    @Test
    void emptyStateAndProvenanceLabelsAreHumanFriendly() {
        assertEquals("当前筛选条件下无匹配物品", BrowserFilterLogic.describeEmptyState(
                BrowserFilterLogic.SourceScope.CATALOG, BrowserFilterLogic.ModifyFilter.MODIFIED, true));
        assertEquals("暂未修改过任何物品", BrowserFilterLogic.describeEmptyState(
                BrowserFilterLogic.SourceScope.CATALOG, BrowserFilterLogic.ModifyFilter.MODIFIED, false));
        assertEquals("身上和背包中暂无已改物品", BrowserFilterLogic.describeEmptyState(
                BrowserFilterLogic.SourceScope.MY_GEAR, BrowserFilterLogic.ModifyFilter.MODIFIED, false));
        assertEquals("身上和背包中的物品均已修改", BrowserFilterLogic.describeEmptyState(
                BrowserFilterLogic.SourceScope.MY_GEAR, BrowserFilterLogic.ModifyFilter.UNMODIFIED, false));

        assertEquals("单品", BrowserFilterLogic.shortProvenanceLabel(RuleEngine.MOD_SINGLE, false));
        assertEquals("批量", BrowserFilterLogic.shortProvenanceLabel(RuleEngine.MOD_BATCH, false));
        assertEquals("单品+批量", BrowserFilterLogic.shortProvenanceLabel(RuleEngine.MOD_SINGLE | RuleEngine.MOD_BATCH, false));
        assertEquals("单件", BrowserFilterLogic.shortProvenanceLabel(RuleEngine.MOD_NONE, true));
        assertTrue(BrowserFilterLogic.ruleSearchTerms(RuleEngine.MOD_BATCH, false).contains("批量"));
    }
}

package com.vae;

import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import com.vae.semantics.PinyinSearchHelper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PinyinSearchHelperTest {

    @Test
    void testChinesePinyinAndInitialsMatching() {
        assertTrue(PinyinSearchHelper.matches("zsj", List.of(), "钻石剑"));
        assertTrue(PinyinSearchHelper.matches("zuanshijian", List.of(), "钻石剑"));
        assertTrue(PinyinSearchHelper.matches("bdj", List.of(), "拔刀剑"));
        assertTrue(PinyinSearchHelper.matches("tmf", List.of(), "铁魔法"));
        assertFalse(PinyinSearchHelper.matches("xyz", List.of(), "钻石剑"));
    }

    @Test
    void testPlayerSlangSynonymSearch() {
        AttributeSemantic mana = AttributeSemanticRegistry.getInstance().getOrInfer("irons_spellbooks:max_mana");
        assertTrue(PinyinSearchHelper.matches("蓝量", mana.synonyms(), mana.zhName(), mana.attributeId()));
        assertTrue(PinyinSearchHelper.matches("MP", mana.synonyms(), mana.zhName(), mana.attributeId()));

        AttributeSemantic cdr = AttributeSemanticRegistry.getInstance().getOrInfer("irons_spellbooks:cooldown_reduction");
        assertTrue(PinyinSearchHelper.matches("减cd", cdr.synonyms(), cdr.zhName(), cdr.attributeId()));

        AttributeSemantic reach = AttributeSemanticRegistry.getInstance().getOrInfer("forge:entity_reach");
        assertTrue(PinyinSearchHelper.matches("手长", reach.synonyms(), reach.zhName(), reach.attributeId()));

        AttributeSemantic hp = AttributeSemanticRegistry.getInstance().getOrInfer("minecraft:generic.max_health");
        assertTrue(PinyinSearchHelper.matches("血量", hp.synonyms(), hp.zhName(), hp.attributeId()));
    }
}

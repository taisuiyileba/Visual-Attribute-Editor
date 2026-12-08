package com.vae.client.ui;

import com.vae.engine.ItemClassifier;
import com.vae.engine.RuleEngine;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Pure filter-state & matching helpers for the left item browser in {@link MainWorkbenchScreen}.
 * Keeps orthogonal scope/status/mod/category semantics cleanly separated and directly unit-testable.
 */
final class BrowserFilterLogic {
    enum SourceScope {
        MY_GEAR,
        CATALOG
    }

    enum ModifyFilter {
        ALL,
        MODIFIED,
        UNMODIFIED
    }

    record CategoryOption(String id, String label, String tooltip) {
    }

    static final CategoryOption[] PEER_CATEGORIES = {
            new CategoryOption(ItemClassifier.CAT_ALL, "全部", "显示全部分类的物品"),
            new CategoryOption(ItemClassifier.CAT_MELEE_ALL, "近战", "剑、斧、刀、三叉戟等近战武器"),
            new CategoryOption(ItemClassifier.CAT_RANGED, "远程", "弓、弩、枪械等远程武器"),
            new CategoryOption(ItemClassifier.CAT_MAGIC, "法术", "法杖、魔杖、法术书、卷轴等法术装备"),
            new CategoryOption(ItemClassifier.CAT_ARMOR_ALL, "护甲", "头盔、胸甲、护腿、靴子、鞘翅等防具"),
            new CategoryOption(ItemClassifier.CAT_CURIOS_ALL, "饰品", "Curios 戒指、项链、护符等饰品"),
            new CategoryOption(ItemClassifier.CAT_TOOLS, "工具", "镐、铲、锄、盾牌、剪刀、钓竿等实用工具"),
            new CategoryOption(ItemClassifier.CAT_FOOD, "食物", "食物、料理与饮品"),
            new CategoryOption(ItemClassifier.CAT_POTION, "药水", "药水、药箭、魔药与附魔瓶"),
            new CategoryOption(ItemClassifier.CAT_MATERIAL, "材料", "锭、宝石、粉末、模板等合成材料"),
            new CategoryOption(ItemClassifier.CAT_BLOCK, "方块", "可放置的建筑与功能方块"),
            new CategoryOption(ItemClassifier.CAT_OTHER, "其他", "刷怪蛋、唱片、书籍、杂物等其他物品")
    };

    record FilterableMeta(String modNamespace, Set<String> categories, boolean modified) {
    }

    private BrowserFilterLogic() {
    }

    static boolean matchesModifyStatus(ModifyFilter filter, boolean modified) {
        return switch (filter) {
            case ALL -> true;
            case MODIFIED -> modified;
            case UNMODIFIED -> !modified;
        };
    }

    static boolean matchesMod(String activeModFilter, String itemNamespace) {
        if (activeModFilter == null || activeModFilter.isEmpty()) return true;
        return activeModFilter.equals(itemNamespace);
    }

    static boolean matchesCategory(String activeCategory, Set<String> itemCategories) {
        if (activeCategory == null || activeCategory.isEmpty() || ItemClassifier.CAT_ALL.equals(activeCategory)) {
            return true;
        }
        return itemCategories != null && itemCategories.contains(activeCategory);
    }

    static boolean matchesAllFilters(ModifyFilter statusFilter, String activeModFilter, String activeCategory,
                                     String itemNamespace, Set<String> itemCategories, boolean modified) {
        return matchesModifyStatus(statusFilter, modified)
                && matchesMod(activeModFilter, itemNamespace)
                && matchesCategory(activeCategory, itemCategories);
    }

    static boolean hasSubFilters(String query, String activeModFilter, String activeCategory) {
        return (query != null && !query.isBlank())
                || (activeModFilter != null && !activeModFilter.isEmpty())
                || (activeCategory != null && !activeCategory.isEmpty() && !ItemClassifier.CAT_ALL.equals(activeCategory));
    }

    static boolean hasAnyActiveFilter(ModifyFilter statusFilter, String query, String activeModFilter, String activeCategory) {
        return statusFilter != ModifyFilter.ALL || hasSubFilters(query, activeModFilter, activeCategory);
    }

    static Map<String, Integer> buildContextualModCounts(Collection<FilterableMeta> candidates,
                                                         ModifyFilter statusFilter,
                                                         String activeCategory,
                                                         String currentModFilter) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (candidates != null) {
            for (FilterableMeta meta : candidates) {
                if (meta == null || meta.modNamespace() == null || meta.modNamespace().isEmpty()) continue;
                if (!matchesModifyStatus(statusFilter, meta.modified())) continue;
                if (!matchesCategory(activeCategory, meta.categories())) continue;
                counts.merge(meta.modNamespace(), 1, Integer::sum);
            }
        }
        if (currentModFilter != null && !currentModFilter.isEmpty() && !counts.containsKey(currentModFilter)) {
            counts.put(currentModFilter, 0);
        }
        return counts;
    }

    static String getCategoryShortLabel(String categoryId) {
        for (CategoryOption opt : PEER_CATEGORIES) {
            if (opt.id().equals(categoryId)) return opt.label();
        }
        return ItemClassifier.getCategoryDisplayName(categoryId);
    }

    static String describeEmptyState(SourceScope scope, ModifyFilter status, boolean hasSubFilters) {
        if (hasSubFilters) {
            return "当前筛选条件下无匹配物品";
        }
        if (scope == SourceScope.MY_GEAR) {
            return switch (status) {
                case ALL -> "身上和背包中暂无装备";
                case MODIFIED -> "身上和背包中暂无已改物品";
                case UNMODIFIED -> "身上和背包中的物品均已修改";
            };
        }
        return switch (status) {
            case ALL -> "暂无可显示的物品";
            case MODIFIED -> "暂未修改过任何物品";
            case UNMODIFIED -> "所有物品均已修改";
        };
    }

    static String shortProvenanceLabel(int ruleMask, boolean hasInstanceSnapshot) {
        boolean single = (ruleMask & RuleEngine.MOD_SINGLE) != 0;
        boolean batch = (ruleMask & RuleEngine.MOD_BATCH) != 0;
        if (hasInstanceSnapshot) return "单件";
        if (single && batch) return "单品+批量";
        if (single) return "单品";
        if (batch) return "批量";
        return "";
    }

    static String tooltipProvenanceLine(int ruleMask, boolean hasInstanceSnapshot) {
        boolean single = (ruleMask & RuleEngine.MOD_SINGLE) != 0;
        boolean batch = (ruleMask & RuleEngine.MOD_BATCH) != 0;
        if (hasInstanceSnapshot) {
            if (single || batch) return "§d含单件铭刻（另有同类规则）";
            return "§d含单件铭刻修改";
        }
        if (single && batch) return "§e已应用单品规则 + 批量规则";
        if (single) return "§e已应用单品规则";
        if (batch) return "§e受批量规则影响";
        return "";
    }

    static String ruleSearchTerms(int ruleMask, boolean hasInstanceSnapshot) {
        StringBuilder sb = new StringBuilder();
        if (hasInstanceSnapshot) sb.append("单件 单件铭刻 实例 ");
        if ((ruleMask & RuleEngine.MOD_SINGLE) != 0) sb.append("单品 单品规则 同类 ");
        if ((ruleMask & RuleEngine.MOD_BATCH) != 0) sb.append("批量 批量规则 同类 ");
        return sb.toString();
    }
}

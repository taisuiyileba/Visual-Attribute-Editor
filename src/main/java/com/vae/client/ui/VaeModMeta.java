package com.vae.client.ui;

import com.vae.compat.CompatManager;
import com.vae.compat.NbtPropertyDef;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Friendly localized labels for mod namespaces and NBT property keys so beginners
 * never have to decipher raw registry namespaces or internal property keys.
 */
final class VaeModMeta {
    private static final Map<String, String> FRIENDLY_MOD_NAMES = Map.ofEntries(
            Map.entry("minecraft", "原版 Minecraft"),
            Map.entry("forge", "Forge"),
            Map.entry("irons_spellbooks", "铁魔法"),
            Map.entry("slashblade", "拔刀剑：重锋"),
            Map.entry("curios", "Curios 饰品"),
            Map.entry("apotheosis", "神化"),
            Map.entry("attributeslib", "神化属性"),
            Map.entry("epicfight", "史诗战斗"),
            Map.entry("ars_nouveau", "新生魔艺"),
            Map.entry("tconstruct", "匠魂 3"),
            Map.entry("tacz", "永恒枪械工坊"),
            Map.entry("cataclysm", "灾变"),
            Map.entry("botania", "植物魔法"),
            Map.entry("create", "机械动力"),
            Map.entry("mekanism", "通用机械"),
            Map.entry("twilightforest", "暮色森林"),
            Map.entry("iceandfire", "冰火传说"),
            Map.entry("aether", "天境"),
            Map.entry("goety", "诡厄巫法"),
            Map.entry("relics", "遗物"),
            Map.entry("tetra", "Tetra 模块化工具"),
            Map.entry("artifacts", "奇异饰品")
    );

    private static final List<String> FEATURED_ORDER = List.of(
            "minecraft", "irons_spellbooks", "slashblade", "curios",
            "apotheosis", "cataclysm", "epicfight", "ars_nouveau", "tconstruct", "tacz"
    );

    private VaeModMeta() {
    }

    static String getModDisplayName(String namespace) {
        if (namespace == null || namespace.isBlank()) return "全部模组";
        String low = namespace.toLowerCase(Locale.ROOT);
        String curated = FRIENDLY_MOD_NAMES.get(low);
        if (curated != null) return curated;
        try {
            if (ModList.get() != null) {
                var container = ModList.get().getModContainerById(namespace);
                if (container.isPresent()) {
                    String display = container.get().getModInfo().getDisplayName();
                    if (display != null && !display.isBlank()) return display;
                }
            }
        } catch (Throwable ignored) {
        }
        return namespace;
    }

    static List<SearchableDropdownOverlay.Option> buildModOptions(Map<String, Integer> counts, String allLabel, boolean includeAll) {
        List<SearchableDropdownOverlay.Option> out = new ArrayList<>();
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        if (includeAll) {
            out.add(new SearchableDropdownOverlay.Option(
                    "", allLabel, "", total > 0 ? String.valueOf(total) : "",
                    VaeTheme.BRASS_TEXT, "全部 all 模组"));
        }
        List<String> keys = new ArrayList<>(counts.keySet());
        keys.sort(Comparator
                .comparingInt((String ns) -> {
                    int idx = FEATURED_ORDER.indexOf(ns.toLowerCase(Locale.ROOT));
                    return idx >= 0 ? idx : 1000;
                })
                .thenComparing((String ns) -> -counts.getOrDefault(ns, 0))
                .thenComparing(VaeModMeta::getModDisplayName));

        for (String ns : keys) {
            if (ns == null || ns.isBlank()) continue;
            String display = getModDisplayName(ns);
            String sub = display.equalsIgnoreCase(ns) ? "" : ns;
            int cnt = counts.getOrDefault(ns, 0);
            int accent = switch (ns.toLowerCase(Locale.ROOT)) {
                case "irons_spellbooks" -> VaeTheme.ACCENT_PURPLE;
                case "slashblade" -> VaeTheme.ACCENT_COPPER;
                case "minecraft" -> VaeTheme.ACCENT_GREEN;
                default -> VaeTheme.TEXT_MUTED;
            };
            out.add(new SearchableDropdownOverlay.Option(
                    ns, display, sub, cnt > 0 ? String.valueOf(cnt) : "", accent, display + " " + ns));
        }
        return out;
    }

    static String getNbtDisplayName(String adapterId, String propertyKey) {
        NbtPropertyDef def = CompatManager.getInstance().findPropertyDef(adapterId, propertyKey);
        if (def != null && def.zhName() != null && !def.zhName().isBlank()) {
            return def.zhName();
        }
        return propertyKey != null ? propertyKey : "";
    }
}

package com.vae.compat.enchantment;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * JSON-serializable data payload for single-instance enchantment edits.
 * Stored inside NbtPropertyRule.stringValue so InstanceNbtEditor & NbtEditHistory
 * provide lossless snapshots, conflict detection, and one-click rollback.
 */
public final class EnchantmentRuleData {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = 255;

    private static final String[] ROMAN_1_TO_10 = {
            "", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"
    };

    public List<EnchantmentEntry> enchantments = new ArrayList<>();

    public EnchantmentRuleData() {
    }

    public static EnchantmentRuleData of(List<EnchantmentEntry> entries) {
        EnchantmentRuleData data = new EnchantmentRuleData();
        data.enchantments = normalize(entries);
        return data;
    }

    public static int clampLevel(long level) {
        return (int) Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
    }

    public static int adjustLevel(double level, int step) {
        return clampLevel(Math.round(level + step));
    }

    /**
     * Deduplicates entries by canonical enchantment ID (preserving order, latest wins)
     * and clamps levels to Minecraft's effective range [1, 255].
     */
    public static List<EnchantmentEntry> normalize(@Nullable List<EnchantmentEntry> entries) {
        if (entries == null || entries.isEmpty()) return new ArrayList<>();
        Map<String, EnchantmentEntry> dedup = new LinkedHashMap<>();
        for (EnchantmentEntry entry : entries) {
            if (entry == null) continue;
            ResourceLocation id = parseId(entry.enchantmentId);
            if (id == null) continue;
            String canonical = id.toString();
            dedup.put(canonical, new EnchantmentEntry(canonical, clampLevel(entry.level)));
        }
        return new ArrayList<>(dedup.values());
    }

    /**
     * Formats an enchantment level in human-friendly Minecraft style:
     * 1..10 -> I..X, >10 -> Arabic numerals (avoids vanilla's raw "enchantment.level.11" key).
     */
    public static String formatLevel(int level) {
        if (level >= 1 && level < ROMAN_1_TO_10.length) {
            return ROMAN_1_TO_10[level];
        }
        return String.valueOf(level);
    }

    /** Formats full enchantment display like "锋利 V" or "经验修补" (omits I when maxLevel == 1). */
    public static String formatDisplayName(String localizedName, int level, int maxLevel) {
        String name = localizedName != null ? localizedName : "";
        if (maxLevel == 1 && level == 1) {
            return name;
        }
        return name + " " + formatLevel(level);
    }

    /** Counts how many distinct enchantments were added, removed, or level-changed. */
    public static int countDiffs(@Nullable List<EnchantmentEntry> before, @Nullable List<EnchantmentEntry> after) {
        Map<String, Integer> mapBefore = toLevelMap(before);
        Map<String, Integer> mapAfter = toLevelMap(after);
        int diffs = 0;
        for (Map.Entry<String, Integer> e : mapBefore.entrySet()) {
            if (!Objects.equals(e.getValue(), mapAfter.get(e.getKey()))) {
                diffs++;
            }
        }
        for (String id : mapAfter.keySet()) {
            if (!mapBefore.containsKey(id)) {
                diffs++;
            }
        }
        return diffs;
    }

    public static Map<String, Integer> toLevelMap(@Nullable List<EnchantmentEntry> entries) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (entries == null) return map;
        for (EnchantmentEntry e : entries) {
            if (e == null) continue;
            ResourceLocation id = parseId(e.enchantmentId);
            if (id != null) map.put(id.toString(), clampLevel(e.level));
        }
        return map;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    @Nullable
    public static EnchantmentRuleData fromJson(@Nullable String json) {
        if (json == null || json.isBlank()) return null;
        try {
            JsonObject object = JsonParser.parseString(json).getAsJsonObject();
            JsonElement list = object.get("enchantments");
            if (list == null || !list.isJsonArray()) return null;
            List<EnchantmentEntry> entries = new ArrayList<>();
            for (JsonElement element : list.getAsJsonArray()) {
                if (!element.isJsonObject()) return null;
                JsonObject entry = element.getAsJsonObject();
                JsonElement id = entry.get("enchantmentId");
                JsonElement level = entry.get("level");
                if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString()
                        || parseId(id.getAsString()) == null
                        || level == null || !level.isJsonPrimitive() || !level.getAsJsonPrimitive().isNumber()) {
                    return null;
                }
                entries.add(new EnchantmentEntry(id.getAsString(), clampLevel(level.getAsBigDecimal().longValueExact())));
            }
            return of(entries);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Nullable
    static ResourceLocation parseId(@Nullable String enchantmentId) {
        if (enchantmentId == null || enchantmentId.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(enchantmentId.trim().toLowerCase(Locale.ROOT));
        return id != null && !id.getPath().isEmpty() ? id : null;
    }

    public static final class EnchantmentEntry {
        public String enchantmentId;
        public int level;

        public EnchantmentEntry() {
        }

        public EnchantmentEntry(String enchantmentId, int level) {
            this.enchantmentId = enchantmentId;
            this.level = level;
        }

        public EnchantmentEntry copy() {
            return new EnchantmentEntry(enchantmentId, level);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EnchantmentEntry that)) return false;
            return level == that.level && Objects.equals(enchantmentId, that.enchantmentId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(enchantmentId, level);
        }
    }
}

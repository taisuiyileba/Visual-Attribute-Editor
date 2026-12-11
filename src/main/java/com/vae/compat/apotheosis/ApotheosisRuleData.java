package com.vae.compat.apotheosis;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Serializable JSON payload for Apotheosis (1.20.1 Adventure Module) per-instance edits:
 * - Equipment rarity ("affix_data.rarity")
 * - Equipment affixes ("affix_data.affixes", id -> float roll in [0.0, 1.0])
 * - Socketed gems ("affix_data.gems", preserving original gem SNBT when unmodified)
 * - Standalone Gem item editing ("gem" id & "affix_data.rarity" purity)
 *
 * Socket count ("affix_data.sockets") is handled orthogonally as a separate scalar property so
 * global/batch socket rules and per-instance affix/gem edits never collide.
 */
public final class ApotheosisRuleData {
    public static final int MIN_SOCKETS = 0;
    public static final int MAX_SOCKETS = 12;
    public static final float MIN_AFFIX_LEVEL = 0.0f;
    public static final float MAX_AFFIX_LEVEL = 1.0f;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public static final class AffixEntry {
        public String affixId = "";
        public float level = 1.0f;

        public AffixEntry() {
        }

        public AffixEntry(String affixId, float level) {
            this.affixId = affixId != null ? affixId.trim() : "";
            this.level = clampLevel(level);
        }

        public AffixEntry copy() {
            return new AffixEntry(affixId, level);
        }
    }

    public static final class GemSlotEntry {
        public String gemId = "";
        public String rarityId = "";
        /** Optional serialized full gem ItemStack SNBT to preserve original UUIDs/extra tags. */
        @Nullable
        public String rawStackSnbt;

        public GemSlotEntry() {
        }

        public GemSlotEntry(String gemId, String rarityId, @Nullable String rawStackSnbt) {
            this.gemId = gemId != null ? gemId.trim() : "";
            this.rarityId = rarityId != null ? rarityId.trim() : "";
            this.rawStackSnbt = rawStackSnbt != null && !rawStackSnbt.isBlank() ? rawStackSnbt : null;
        }

        public GemSlotEntry copy() {
            return new GemSlotEntry(gemId, rarityId, rawStackSnbt);
        }
    }

    /** True when editing a standalone apotheosis:gem item instead of affixable gear. */
    public boolean gemItemMode = false;
    /** Standalone gem type id (e.g. "apotheosis:core/brawlers"). */
    public String gemItemId = "";
    /** Equipment rarity id OR standalone gem purity rarity id (empty = clear rarity). */
    public String rarityId = "";
    /** Full ordered affix list for equipment mode. */
    public List<AffixEntry> affixes = new ArrayList<>();
    /** Full ordered socketed gem list for equipment mode. */
    public List<GemSlotEntry> gems = new ArrayList<>();

    public ApotheosisRuleData() {
    }

    public static ApotheosisRuleData forEquipment(@Nullable String rarityId,
                                                  @Nullable List<AffixEntry> affixes,
                                                  @Nullable List<GemSlotEntry> gems) {
        ApotheosisRuleData d = new ApotheosisRuleData();
        d.gemItemMode = false;
        d.rarityId = normalizeId(rarityId);
        if (affixes != null) {
            Map<String, AffixEntry> dedup = new LinkedHashMap<>();
            for (AffixEntry e : affixes) {
                if (e == null || e.affixId == null || e.affixId.isBlank()) continue;
                String id = e.affixId.trim();
                dedup.put(id.toLowerCase(Locale.ROOT), new AffixEntry(id, clampLevel(e.level)));
            }
            d.affixes.addAll(dedup.values());
        }
        if (gems != null) {
            for (GemSlotEntry g : gems) {
                if (g == null) continue;
                String gid = normalizeId(g.gemId);
                String rid = normalizeId(g.rarityId);
                if (gid.isEmpty() && (g.rawStackSnbt == null || g.rawStackSnbt.isBlank())) continue;
                d.gems.add(new GemSlotEntry(gid, rid, g.rawStackSnbt));
            }
        }
        return d;
    }

    public static ApotheosisRuleData forGemItem(@Nullable String gemId, @Nullable String rarityId) {
        ApotheosisRuleData d = new ApotheosisRuleData();
        d.gemItemMode = true;
        d.gemItemId = normalizeId(gemId);
        d.rarityId = normalizeId(rarityId);
        return d;
    }

    /** Finds the first base at or above the requested count that fits the installed gems. */
    public static int findBaseWithCapacity(int startingBase, int installed,
                                           java.util.function.IntUnaryOperator effectiveAt) {
        if (installed <= 0) return startingBase;
        int highestKnownBase = Math.max(startingBase, MAX_SOCKETS);
        for (int base = startingBase; ; base++) {
            if (effectiveAt.applyAsInt(base) >= installed) return base;
            if (base >= highestKnownBase) return -1;
        }
    }

    public static int clampSockets(int sockets) {
        return Math.max(MIN_SOCKETS, Math.min(MAX_SOCKETS, sockets));
    }

    public static float clampLevel(float level) {
        if (!Float.isFinite(level)) return MAX_AFFIX_LEVEL;
        return Math.max(MIN_AFFIX_LEVEL, Math.min(MAX_AFFIX_LEVEL, level));
    }

    public static int levelToPercent(float level) {
        return Math.max(0, Math.min(100, Math.round(clampLevel(level) * 100.0f)));
    }

    public static float percentToLevel(int percent) {
        return Math.max(0, Math.min(100, percent)) / 100.0f;
    }

    public static String normalizeId(@Nullable String id) {
        return id == null ? "" : id.trim();
    }

    public static String normalizeKey(@Nullable String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    public static Map<String, Float> toAffixMap(@Nullable List<AffixEntry> list) {
        Map<String, Float> map = new LinkedHashMap<>();
        if (list == null) return map;
        for (AffixEntry e : list) {
            if (e == null || e.affixId == null || e.affixId.isBlank()) continue;
            map.put(e.affixId.trim().toLowerCase(Locale.ROOT), clampLevel(e.level));
        }
        return map;
    }

    /** Counts semantic profile differences between two equipment/gem states (excluding socket count). */
    public static int countProfileDiffs(@Nullable ApotheosisRuleData before, @Nullable ApotheosisRuleData after) {
        if (before == null && after == null) return 0;
        if (before == null || after == null) return 1;
        int diffs = 0;
        if (before.gemItemMode || after.gemItemMode) {
            if (!normalizeKey(before.gemItemId).equals(normalizeKey(after.gemItemId))) diffs++;
            if (!normalizeKey(before.rarityId).equals(normalizeKey(after.rarityId))) diffs++;
            return diffs;
        }
        if (!normalizeKey(before.rarityId).equals(normalizeKey(after.rarityId))) diffs++;

        Map<String, Float> m1 = toAffixMap(before.affixes);
        Map<String, Float> m2 = toAffixMap(after.affixes);
        Set<String> allAffixes = new LinkedHashSet<>(m1.keySet());
        allAffixes.addAll(m2.keySet());
        for (String id : allAffixes) {
            Float v1 = m1.get(id);
            Float v2 = m2.get(id);
            if (v1 == null || v2 == null || Math.abs(v1 - v2) > 0.0005f) {
                diffs++;
            }
        }

        List<GemSlotEntry> g1 = before.gems != null ? before.gems : List.of();
        List<GemSlotEntry> g2 = after.gems != null ? after.gems : List.of();
        int maxGems = Math.max(g1.size(), g2.size());
        for (int i = 0; i < maxGems; i++) {
            GemSlotEntry a = i < g1.size() ? g1.get(i) : null;
            GemSlotEntry b = i < g2.size() ? g2.get(i) : null;
            if (!gemSlotsEqual(a, b)) diffs++;
        }
        return diffs;
    }

    public static boolean gemSlotsEqual(@Nullable GemSlotEntry a, @Nullable GemSlotEntry b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return normalizeKey(a.gemId).equals(normalizeKey(b.gemId))
                && normalizeKey(a.rarityId).equals(normalizeKey(b.rarityId))
                && Objects.equals(a.rawStackSnbt, b.rawStackSnbt);
    }

    public String signature() {
        StringBuilder sb = new StringBuilder();
        sb.append(gemItemMode ? "G|" : "E|")
                .append(normalizeKey(gemItemId)).append('|')
                .append(normalizeKey(rarityId));
        if (affixes != null) {
            for (AffixEntry e : affixes) {
                if (e == null) continue;
                sb.append(";A:").append(normalizeKey(e.affixId)).append('=').append(levelToPercent(e.level));
            }
        }
        if (gems != null) {
            for (GemSlotEntry g : gems) {
                if (g == null) continue;
                sb.append(";M:").append(normalizeKey(g.gemId)).append('@').append(normalizeKey(g.rarityId));
            }
        }
        return sb.toString();
    }

    public ApotheosisRuleData copy() {
        ApotheosisRuleData c = new ApotheosisRuleData();
        c.gemItemMode = gemItemMode;
        c.gemItemId = gemItemId;
        c.rarityId = rarityId;
        if (affixes != null) {
            for (AffixEntry e : affixes) {
                if (e != null) c.affixes.add(e.copy());
            }
        }
        if (gems != null) {
            for (GemSlotEntry g : gems) {
                if (g != null) c.gems.add(g.copy());
            }
        }
        return c;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    @Nullable
    public static ApotheosisRuleData fromJson(@Nullable String json) {
        if (json == null || json.isBlank()) return null;
        try {
            ApotheosisRuleData parsed = GSON.fromJson(json, ApotheosisRuleData.class);
            if (parsed == null) return null;
            parsed.gemItemId = normalizeId(parsed.gemItemId);
            parsed.rarityId = normalizeId(parsed.rarityId);
            if (parsed.affixes == null) parsed.affixes = new ArrayList<>();
            if (parsed.gems == null) parsed.gems = new ArrayList<>();
            if (!parsed.gemItemMode) {
                return forEquipment(parsed.rarityId, parsed.affixes, parsed.gems);
            }
            return forGemItem(parsed.gemItemId, parsed.rarityId);
        } catch (Exception ignored) {
            return null;
        }
    }
}

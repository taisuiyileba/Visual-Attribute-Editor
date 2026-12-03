package com.vae.compat.irons;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java JSON-serializable data payload for Iron's Spells spell-binding rules.
 * Stored inside NbtPropertyRule.stringValue so both global rules, batch rules, and
 * single-instance edits share one clean, lossless, unit-testable contract.
 */
public final class SpellBindingRuleData {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public static final String MODE_SET_CONTAINER = "SET_CONTAINER";
    public static final String MODE_ADD_SPELL = "ADD_SPELL";
    public static final String MODE_REPLACE_SPELL = "REPLACE_SPELL";
    public static final String MODE_REMOVE_SPELL = "REMOVE_SPELL";

    /** SET_CONTAINER, ADD_SPELL, REPLACE_SPELL, or REMOVE_SPELL */
    public String op = MODE_SET_CONTAINER;

    // For SET_CONTAINER
    public int maxSpells = 1;
    public boolean spellWheel = true;
    public boolean mustEquip = false;
    public boolean improved = false;
    public boolean clearContainer = false;
    public List<SpellEntry> spells = new ArrayList<>();

    // For ADD_SPELL / REPLACE_SPELL / REMOVE_SPELL (batch & incremental rules)
    public String spellId = "";
    public String fromSpellId = "";
    public int level = 1;
    public boolean locked = true;
    public boolean autoExpandSlots = true;

    public SpellBindingRuleData() {
    }

    public static SpellBindingRuleData setContainer(int maxSpells, boolean spellWheel, boolean mustEquip,
                                                    boolean improved, boolean clearContainer, List<SpellEntry> spells) {
        SpellBindingRuleData d = new SpellBindingRuleData();
        d.op = MODE_SET_CONTAINER;
        d.maxSpells = maxSpells;
        d.spellWheel = spellWheel;
        d.mustEquip = mustEquip;
        d.improved = improved;
        d.clearContainer = clearContainer;
        d.spells = new ArrayList<>();
        if (spells != null) {
            for (SpellEntry e : spells) {
                if (e != null && e.spellId != null && !e.spellId.isBlank()) {
                    d.spells.add(e.copy());
                }
            }
        }
        return d;
    }

    public static SpellBindingRuleData addSpell(String spellId, int level, boolean locked, boolean autoExpandSlots) {
        SpellBindingRuleData d = new SpellBindingRuleData();
        d.op = MODE_ADD_SPELL;
        d.spellId = spellId != null ? spellId : "";
        d.level = Math.max(1, level);
        d.locked = locked;
        d.autoExpandSlots = autoExpandSlots;
        return d;
    }

    public static SpellBindingRuleData removeSpell(String spellId) {
        SpellBindingRuleData d = new SpellBindingRuleData();
        d.op = MODE_REMOVE_SPELL;
        d.spellId = spellId != null ? spellId : "";
        return d;
    }

    public static SpellBindingRuleData replaceSpell(String fromSpellId, String toSpellId, int level, boolean locked) {
        SpellBindingRuleData d = new SpellBindingRuleData();
        d.op = MODE_REPLACE_SPELL;
        d.fromSpellId = fromSpellId != null ? fromSpellId : "";
        d.spellId = toSpellId != null ? toSpellId : "";
        d.level = Math.max(1, level);
        d.locked = locked;
        return d;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static SpellBindingRuleData fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            SpellBindingRuleData parsed = GSON.fromJson(json, SpellBindingRuleData.class);
            if (parsed != null && parsed.spells == null) {
                parsed.spells = new ArrayList<>();
            }
            return parsed;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static final class SpellEntry {
        public int index;
        public String spellId;
        public int level;
        public boolean locked = true;

        public SpellEntry() {
        }

        public SpellEntry(int index, String spellId, int level, boolean locked) {
            this.index = index;
            this.spellId = spellId;
            this.level = level;
            this.locked = locked;
        }

        public SpellEntry copy() {
            return new SpellEntry(index, spellId, level, locked);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SpellEntry that)) return false;
            return index == that.index && level == that.level && locked == that.locked
                    && Objects.equals(spellId, that.spellId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(index, spellId, level, locked);
        }
    }
}

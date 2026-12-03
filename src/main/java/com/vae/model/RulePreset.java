package com.vae.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class RulePreset {
    public String id = UUID.randomUUID().toString();
    public String name = "自定义模板";
    public String description = "";
    public String recommendedCategory = "all";
    public List<AttributeRuleEntry> entries = new ArrayList<>();
    public List<NbtPropertyRule> nbtEntries = new ArrayList<>();

    public RulePreset() {
    }

    public RulePreset(String id, String name, String description, String recommendedCategory) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.recommendedCategory = recommendedCategory;
    }

    public RulePreset copy() {
        RulePreset c = new RulePreset(this.id, this.name, this.description, this.recommendedCategory);
        for (AttributeRuleEntry e : this.entries) {
            c.entries.add(e.copy());
        }
        for (NbtPropertyRule n : this.nbtEntries) {
            c.nbtEntries.add(n.copy());
        }
        return c;
    }
}

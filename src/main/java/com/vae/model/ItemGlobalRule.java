package com.vae.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ItemGlobalRule {
    public String itemId;
    public boolean enabled = true;
    /** Canonical SlotTarget string -> list of attribute rule entries */
    public Map<String, List<AttributeRuleEntry>> slots = new LinkedHashMap<>();
    /** Special NBT/Capability properties applied to this item */
    public List<NbtPropertyRule> nbtProperties = new ArrayList<>();
    public long updatedAt = System.currentTimeMillis();

    public ItemGlobalRule() {
    }

    public ItemGlobalRule(String itemId) {
        this.itemId = itemId;
    }

    public List<AttributeRuleEntry> getOrCreateSlot(String slotTarget) {
        return slots.computeIfAbsent(slotTarget, k -> new ArrayList<>());
    }

    public boolean isEmpty() {
        boolean noAttrs = slots == null || slots.values().stream().allMatch(l -> l == null || l.isEmpty());
        boolean noNbt = nbtProperties == null || nbtProperties.isEmpty();
        return noAttrs && noNbt;
    }

    public ItemGlobalRule copy() {
        ItemGlobalRule c = new ItemGlobalRule(this.itemId);
        c.enabled = this.enabled;
        c.updatedAt = this.updatedAt;
        if (this.slots != null) {
            for (Map.Entry<String, List<AttributeRuleEntry>> entry : this.slots.entrySet()) {
                List<AttributeRuleEntry> copied = new ArrayList<>();
                if (entry.getValue() != null) {
                    for (AttributeRuleEntry e : entry.getValue()) {
                        copied.add(e.copy());
                    }
                }
                c.slots.put(entry.getKey(), copied);
            }
        }
        if (this.nbtProperties != null) {
            for (NbtPropertyRule n : this.nbtProperties) {
                c.nbtProperties.add(n.copy());
            }
        }
        return c;
    }
}

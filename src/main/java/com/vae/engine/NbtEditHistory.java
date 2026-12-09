package com.vae.engine;

import com.vae.compat.CompatManager;
import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.VanillaNbtCompatAdapter;
import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** The fields that changed, their original values, and the values actually written by VAE. */
final class NbtEditHistory {
    private NbtEditHistory() {}

    record Property(String adapterId, String key) {
        @Nullable
        INbtCompatAdapter adapterFor(ItemStack stack) {
            INbtCompatAdapter adapter = CompatManager.getInstance().getAdapter(adapterId);
            return adapter != null && adapter.isAvailable() && adapter.supportsStack(stack) ? adapter : null;
        }
    }

    static Map<Property, List<NbtPropertyRule>> group(List<NbtPropertyRule> rules, boolean global) {
        Map<Property, List<NbtPropertyRule>> grouped = new LinkedHashMap<>();
        for (NbtPropertyRule rule : rules) {
            if (rule == null || rule.adapterId == null || rule.propertyKey == null
                    || rule.mode == null || !Double.isFinite(rule.numericValue)) continue;
            // Global vanilla durability is a live query; only instance durability writes a field.
            if (global && VanillaNbtCompatAdapter.ADAPTER_ID.equals(rule.adapterId)
                    && VanillaNbtCompatAdapter.PROP_MAX_DAMAGE.equals(rule.propertyKey)) continue;
            Property property = new Property(rule.adapterId, rule.propertyKey);
            grouped.computeIfAbsent(property, key -> new ArrayList<>()).add(rule);
        }
        return grouped;
    }

    static Map<Property, CompoundTag> read(CompoundTag saved) {
        Map<Property, CompoundTag> entries = new LinkedHashMap<>();
        for (String adapterId : saved.getAllKeys()) {
            CompoundTag adapter = saved.getCompound(adapterId);
            for (String property : adapter.getAllKeys()) {
                CompoundTag entry = adapter.getCompound(property);
                if (hasHistory(entry)) {
                    entries.put(new Property(adapterId, property), entry);
                }
            }
        }
        return entries;
    }

    static CompoundTag write(Map<Property, CompoundTag> entries) {
        CompoundTag saved = new CompoundTag();
        entries.forEach((key, entry) -> {
            if (!hasHistory(entry)) return;
            if (!saved.contains(key.adapterId())) saved.put(key.adapterId(), new CompoundTag());
            saved.getCompound(key.adapterId()).put(key.key(), entry);
        });
        return saved;
    }

    private static boolean hasHistory(CompoundTag entry) {
        return entry.getBoolean("override") || !entry.getCompound("fields").isEmpty()
                || !entry.getList("rules", Tag.TAG_COMPOUND).isEmpty();
    }

    static ListTag signature(List<NbtPropertyRule> rules) {
        ListTag signature = new ListTag();
        for (NbtPropertyRule rule : rules) {
            CompoundTag action = new CompoundTag();
            action.putString("mode", rule.mode);
            action.putDouble("number", rule.numericValue);
            action.putBoolean("flag", rule.boolValue);
            action.putString("text", rule.stringValue == null ? "" : rule.stringValue);
            signature.add(action);
        }
        return signature;
    }

    static boolean apply(ItemStack stack, Property property, List<NbtPropertyRule> rules, CompoundTag entry) {
        INbtCompatAdapter adapter = property.adapterFor(stack);
        if (adapter == null) return false;
        CompoundTag before = adapter.readFields(stack, property.key());
        boolean success = true;
        for (NbtPropertyRule rule : rules) success &= adapter.applyRule(stack, rule);
        CompoundTag written = adapter.readFields(stack, property.key());
        CompoundTag fields = entry.getCompound("fields");
        Set<String> names = new LinkedHashSet<>(before.getAllKeys());
        names.addAll(written.getAllKeys());
        for (String name : names) {
            Tag previous = before.get(name);
            Tag next = written.get(name);
            if (Objects.equals(previous, next)) continue;

            Tag original = originalValue(fields.getCompound(name), previous);
            if (Objects.equals(original, next)) {
                fields.remove(name);
                continue;
            }
            CompoundTag change = new CompoundTag();
            if (original != null) change.put("original", original.copy());
            if (next != null) change.put("written", next.copy());
            fields.put(name, change);
        }
        entry.put("fields", fields);
        return success;
    }

    /** Unresolved fields stay in the record so another restore can safely retry them. */
    static boolean restore(ItemStack stack, Property property, CompoundTag entry) {
        CompoundTag fields = entry.getCompound("fields");
        if (fields.isEmpty()) return true;
        INbtCompatAdapter adapter = property.adapterFor(stack);
        if (adapter != null) {
            CompoundTag live = adapter.readFields(stack, property.key());
            for (String name : new ArrayList<>(fields.getAllKeys())) {
                CompoundTag change = fields.getCompound(name);
                Tag current = live.get(name);
                Tag original = change.get("original");
                if (Objects.equals(current, original)) {
                    fields.remove(name);
                } else if (!Objects.equals(current, change.get("written"))) {
                    change.putBoolean("conflict", true);
                } else if (!change.getBoolean("conflict")
                        && adapter.restoreField(stack, property.key(), name, original)) {
                    fields.remove(name);
                }
            }
        }
        if (fields.isEmpty()) return true;
        entry.putBoolean("pending", true);
        return false;
    }

    static boolean hasPending(Map<Property, CompoundTag> entries) {
        return entries.values().stream().anyMatch(entry -> entry.getBoolean("pending"));
    }

    /** Moves earlier edits to their new tag and returns the value that should be restored. */
    @Nullable
    static Tag moveFieldHistory(CompoundTag entry, String from, String to, @Nullable Tag current) {
        CompoundTag fields = entry.getCompound("fields");
        CompoundTag earlier = fields.getCompound(from);
        if (!earlier.isEmpty()) {
            fields.remove(from);
            fields.put(to, earlier);
        }
        return originalValue(earlier, current);
    }

    @Nullable
    private static Tag originalValue(CompoundTag earlier, @Nullable Tag current) {
        // A deliberate new edit after gameplay changed this field starts from the live value.
        return !earlier.isEmpty() && Objects.equals(current, earlier.get("written"))
                ? earlier.get("original") : current;
    }
}

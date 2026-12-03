package com.vae.compat;

import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Pluggable compatibility adapter for attributes/properties that only take effect via
 * mod-specific NBT tags or Capabilities rather than Forge Entity Attributes.
 */
public interface INbtCompatAdapter {
    String getAdapterId();

    String getDisplayName();

    boolean isAvailable();

    boolean supportsItem(Item item);

    default boolean supportsStack(ItemStack stack) {
        return !stack.isEmpty() && supportsItem(stack.getItem());
    }

    List<NbtPropertyDef> getPropertiesFor(ItemStack stack);

    @Nullable
    default NbtPropertyDef findPropertyDef(String propertyKey) {
        return null;
    }

    default boolean isInstanceOnly(String propertyKey) {
        return false;
    }

    double readNumeric(ItemStack stack, String propertyKey);

    boolean readBoolean(ItemStack stack, String propertyKey);

    /** Apply a single property rule directly to an ItemStack. Returns true if the value was accepted. */
    boolean applyRule(ItemStack stack, NbtPropertyRule rule);

    /** Read the fields a property can write, keyed by field identity. Missing values are omitted. */
    CompoundTag readFields(ItemStack stack, String propertyKey);

    /** Restore a single field, returning false when the original value cannot safely be written. */
    boolean restoreField(ItemStack stack, String propertyKey, String field, @Nullable Tag original);
}

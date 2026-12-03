package com.vae.compat.jei;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.function.Supplier;

/**
 * Safe facade to query hovered ItemStack from JEI overlay without hard dependency.
 */
public final class JeiBridge {
    private static Supplier<ItemStack> hoveredSupplier = () -> ItemStack.EMPTY;

    private JeiBridge() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("jei");
    }

    public static void setHoveredSupplier(Supplier<ItemStack> supplier) {
        hoveredSupplier = supplier != null ? supplier : () -> ItemStack.EMPTY;
    }

    public static ItemStack getHoveredJeiStack() {
        if (!isLoaded()) return ItemStack.EMPTY;
        try {
            ItemStack stack = hoveredSupplier.get();
            return stack != null ? stack : ItemStack.EMPTY;
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }
}

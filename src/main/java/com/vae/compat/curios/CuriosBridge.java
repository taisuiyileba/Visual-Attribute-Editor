package com.vae.compat.curios;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.vae.engine.EquipmentAttributeState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Safe facade for Curios API. Never touches Curios classes unless ModList confirms "curios" is loaded.
 */
public final class CuriosBridge {
    private static boolean initialized = false;

    private CuriosBridge() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("curios");
    }

    public static void init() {
        if (initialized || !isLoaded()) return;
        initialized = true;
        CuriosCompatImpl.registerEvents();
    }

    public static void refreshEquipmentRules(LivingEntity entity, EquipmentAttributeState state, long generation) {
        if (initialized && !state.curios().isEmpty()) {
            CurioEquipmentAttributes.refresh(entity, state, generation);
        }
    }

    /** Returns all Curios slot IDs registered in the current modpack (e.g., ring, necklace, spellbook). */
    public static List<String> getAllRegisteredSlotIds() {
        if (!isLoaded()) return List.of();
        return CuriosCompatImpl.getAllRegisteredSlotIds();
    }

    /** Returns valid Curios slot IDs that the given ItemStack can be equipped into. */
    public static Set<String> getValidCurioSlotsFor(ItemStack stack) {
        if (!isLoaded() || stack.isEmpty()) return Set.of();
        return CuriosCompatImpl.getValidCurioSlotsFor(stack);
    }

    /** Returns the baseline Curios attribute modifiers for an ItemStack in a specific Curios slot. */
    public static Multimap<Attribute, AttributeModifier> getBaselineCurioModifiers(ItemStack stack, String curioSlotId) {
        if (!isLoaded() || stack.isEmpty() || curioSlotId == null || curioSlotId.isBlank()) {
            return ImmutableMultimap.of();
        }
        return CuriosCompatImpl.getBaselineCurioModifiers(stack, curioSlotId);
    }

    /** Returns non-empty equipped Curios items on the given entity (read-only snapshot for UI display). */
    public static List<EquippedCurio> getEquippedCurios(LivingEntity entity) {
        if (!isLoaded() || entity == null) return List.of();
        return CuriosCompatImpl.getEquippedCurios(entity);
    }

    /** Resolves a container GUI Slot to its Curios slot identifier & index if it is an active CurioSlot. */
    @Nullable
    public static CurioSlotRef resolveCurioSlot(@Nullable Slot slot) {
        if (!isLoaded() || slot == null) return null;
        return CuriosCompatImpl.resolveCurioSlot(slot);
    }

    /** Returns the live ItemStack currently equipped in a specific Curios slot. */
    public static ItemStack getEquippedCurioStack(LivingEntity entity, String slotId, int index) {
        if (!isLoaded() || entity == null || slotId == null || slotId.isBlank() || index < 0) return ItemStack.EMPTY;
        return CuriosCompatImpl.getEquippedCurioStack(entity, slotId, index);
    }

    /** Writes an updated ItemStack back into a specific Curios slot so Curios syncs it to clients. */
    public static boolean setEquippedCurioStack(LivingEntity entity, String slotId, int index, ItemStack stack) {
        if (!isLoaded() || entity == null || slotId == null || slotId.isBlank() || index < 0) return false;
        return CuriosCompatImpl.setEquippedCurioStack(entity, slotId, index, stack);
    }

    /** Iterates every non-empty live equipped Curios stack (used for global NBT rule sync). */
    public static void forEachEquippedCurio(LivingEntity entity, BiConsumer<CurioSlotRef, ItemStack> consumer) {
        if (!isLoaded() || entity == null || consumer == null) return;
        CuriosCompatImpl.forEachEquippedCurio(entity, consumer);
    }

    public record EquippedCurio(String slotId, int index, ItemStack stack) {
    }

    public record CurioSlotRef(String slotId, int index) {
    }
}

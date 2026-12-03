package com.vae.engine;

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** The last modifiers handed to the equipment system for each occupied slot. */
public final class EquipmentAttributeState {
    private static final int REFRESHES_PER_TICK = 128;
    private static MinecraftServer refreshServer;
    private static int refreshTick;
    private static int remainingRefreshes;

    private final Map<EquipmentSlot, AppliedSlot> vanilla = new EnumMap<>(EquipmentSlot.class);
    private final Map<CurioSlot, AppliedSlot> curios = new HashMap<>();

    public Map<EquipmentSlot, AppliedSlot> vanilla() {
        return vanilla;
    }

    public Map<CurioSlot, AppliedSlot> curios() {
        return curios;
    }

    public boolean isEmpty() {
        return vanilla.isEmpty() && curios.isEmpty();
    }

    public static boolean takeRefresh(MinecraftServer server) {
        int tick = server.getTickCount();
        if (refreshServer != server || refreshTick != tick) {
            refreshServer = server;
            refreshTick = tick;
            remainingRefreshes = REFRESHES_PER_TICK;
        }
        if (remainingRefreshes == 0) return false;
        remainingRefreshes--;
        return true;
    }

    public static void clearRefreshBudget() {
        refreshServer = null;
    }

    public record CurioSlot(String identifier, int index) {}

    public record AppliedSlot(long generation, boolean ruleApplies,
                              ImmutableListMultimap<Attribute, AttributeModifier> modifiers) {
        public static AppliedSlot capture(long generation, boolean ruleApplies,
                                          Multimap<Attribute, AttributeModifier> modifiers) {
            return new AppliedSlot(generation, ruleApplies, ImmutableListMultimap.copyOf(modifiers));
        }

        public void reconcile(Multimap<Attribute, AttributeModifier> updated,
                              Consumer<Multimap<Attribute, AttributeModifier>> remove,
                              Consumer<Multimap<Attribute, AttributeModifier>> add) {
            Multimap<Attribute, AttributeModifier> removed = difference(modifiers, updated);
            Multimap<Attribute, AttributeModifier> added = difference(updated, modifiers);
            if (!removed.isEmpty()) remove.accept(removed);
            if (!added.isEmpty()) add.accept(added);
        }

        private static Multimap<Attribute, AttributeModifier> difference(
                Multimap<Attribute, AttributeModifier> from, Multimap<Attribute, AttributeModifier> to) {
            Multimap<Attribute, AttributeModifier> difference = LinkedHashMultimap.create();
            for (Map.Entry<Attribute, AttributeModifier> entry : from.entries()) {
                AttributeModifier modifier = entry.getValue();
                boolean unchanged = to.get(entry.getKey()).stream().anyMatch(other ->
                        modifier.getId().equals(other.getId()) && modifier.getOperation() == other.getOperation()
                                && Double.compare(modifier.getAmount(), other.getAmount()) == 0
                                && Objects.equals(modifier.getName(), other.getName()));
                if (!unchanged) difference.put(entry.getKey(), modifier);
            }
            return difference;
        }
    }

    public interface Holder {
        @Nullable EquipmentAttributeState vae$equipmentAttributes();

        EquipmentAttributeState vae$createEquipmentAttributes();
    }
}

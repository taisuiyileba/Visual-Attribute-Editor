package com.vae.compat.curios;

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.vae.engine.EquipmentAttributeState;
import com.vae.engine.EquipmentAttributeState.AppliedSlot;
import com.vae.engine.EquipmentAttributeState.CurioSlot;
import com.vae.engine.RuleEngine;
import com.vae.model.SlotTarget;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotAttribute;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

/** Records Curios' final attribute query before Curios separates slot modifiers from entity modifiers. */
public final class CurioEquipmentAttributes {
    private CurioEquipmentAttributes() {}

    public static Multimap<Attribute, AttributeModifier> equipped(SlotContext context, UUID uuid, ItemStack stack) {
        RuleEngine engine = RuleEngine.getInstance();
        boolean ruleApplies = engine.hasEquipmentPlan(stack, SlotTarget.ofCurio(context.identifier()));
        Multimap<Attribute, AttributeModifier> modifiers = CuriosApi.getAttributeModifiers(context, uuid, stack);
        if (context.entity() instanceof EquipmentAttributeState.Holder holder) {
            holder.vae$createEquipmentAttributes().curios().put(slotOf(context),
                    AppliedSlot.capture(engine.getEquipmentGeneration(), ruleApplies, modifiers));
        }
        return modifiers;
    }

    public static Multimap<Attribute, AttributeModifier> unequipped(SlotContext context, UUID uuid, ItemStack stack) {
        if (context.entity() instanceof EquipmentAttributeState.Holder holder) {
            EquipmentAttributeState state = holder.vae$equipmentAttributes();
            if (state != null) {
                AppliedSlot applied = state.curios().remove(slotOf(context));
                // Curios removes its SlotAttribute entries from the returned multimap.
                if (applied != null) return LinkedHashMultimap.create(applied.modifiers());
            }
        }
        return CuriosApi.getAttributeModifiers(context, uuid, stack);
    }

    static void refresh(LivingEntity entity, EquipmentAttributeState state, long generation) {
        CuriosApi.getCuriosInventory(entity).ifPresent(inventory -> {
            RuleEngine engine = RuleEngine.getInstance();
            Map<CurioSlot, AppliedSlot> tracked = state.curios();
            for (CurioSlot slot : new ArrayList<>(tracked.keySet())) {
                AppliedSlot applied = tracked.get(slot);
                if (applied == null || applied.generation() == generation) continue;
                var result = inventory.findCurio(slot.identifier(), slot.index()).orElse(null);
                if (result == null || result.stack().isEmpty()) continue;
                boolean ruleApplies = engine.hasEquipmentPlan(result.stack(), SlotTarget.ofCurio(slot.identifier()));
                if (!applied.ruleApplies() && !ruleApplies) continue;

                SlotContext context = result.slotContext();
                Multimap<Attribute, AttributeModifier> updated =
                        CuriosApi.getAttributeModifiers(context, CuriosApi.getSlotUuid(context), result.stack());
                applied.reconcile(updated, removed -> changeModifiers(entity, inventory, removed, true),
                        added -> changeModifiers(entity, inventory, added, false));
                tracked.replace(slot, applied, AppliedSlot.capture(generation, ruleApplies, updated));
            }
        });
    }

    private static CurioSlot slotOf(SlotContext context) {
        return new CurioSlot(context.identifier(), context.index());
    }

    private static void changeModifiers(LivingEntity entity, ICuriosItemHandler inventory,
                                        Multimap<Attribute, AttributeModifier> changed, boolean remove) {
        Multimap<String, AttributeModifier> slots = LinkedHashMultimap.create();
        var attributes = ImmutableListMultimap.<Attribute, AttributeModifier>builder();
        changed.forEach((attribute, modifier) -> {
            if (attribute instanceof SlotAttribute slotAttribute) {
                slots.put(slotAttribute.getIdentifier(), modifier);
            } else {
                attributes.put(attribute, modifier);
            }
        });
        if (remove) {
            entity.getAttributes().removeAttributeModifiers(attributes.build());
            if (!slots.isEmpty()) inventory.removeSlotModifiers(slots);
        } else {
            entity.getAttributes().addTransientAttributeModifiers(attributes.build());
            if (!slots.isEmpty()) inventory.addTransientSlotModifiers(slots);
        }
    }
}

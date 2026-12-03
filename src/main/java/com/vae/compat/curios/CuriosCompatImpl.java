package com.vae.compat.curios;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.vae.engine.RuleEngine;
import com.vae.model.SlotTarget;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.ISlotType;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Isolated Curios API integration class. Only class-loaded when Curios is installed.
 */
final class CuriosCompatImpl {
    private static final UUID PROBE_UUID = UUID.fromString("00000000-0000-4000-8000-00000000cafe");

    private CuriosCompatImpl() {
    }

    static void registerEvents() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, CuriosCompatImpl::onCurioAttributeModifier);
    }

    private static void onCurioAttributeModifier(CurioAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        SlotContext ctx = event.getSlotContext();
        if (ctx == null || ctx.identifier() == null || ctx.identifier().isBlank()) return;

        SlotTarget slot = SlotTarget.ofCurio(ctx.identifier());
        RuleEngine.EvaluationResult eval = RuleEngine.getInstance()
                .evaluateForExternalModifiers(stack, slot, event.getUuid(), event.getModifiers());
        if (eval == null || eval.touchedAttributes.isEmpty()) return;

        for (String removedAttr : eval.touchedAttributes) {
            Attribute attr = RuleEngine.resolveAttribute(removedAttr);
            if (attr != null) {
                event.removeAttribute(attr);
            }
        }
        for (Map.Entry<String, List<RuleEngine.ModifierState>> entry : eval.finalModifiers.entrySet()) {
            if (!eval.touchedAttributes.contains(entry.getKey())) continue;
            Attribute attr = RuleEngine.resolveAttribute(entry.getKey());
            if (attr == null) continue;
            for (RuleEngine.ModifierState mod : entry.getValue()) {
                event.addModifier(attr, new AttributeModifier(mod.uuid, mod.name, mod.amount, mod.operation.toVanilla()));
            }
        }
    }

    static List<String> getAllRegisteredSlotIds() {
        try {
            Map<String, ISlotType> slots = CuriosApi.getSlots();
            List<String> ids = new ArrayList<>(slots.keySet());
            Collections.sort(ids);
            return ids;
        } catch (Throwable t) {
            return List.of();
        }
    }

    static Set<String> getValidCurioSlotsFor(ItemStack stack) {
        try {
            Map<String, ISlotType> slots = CuriosApi.getItemStackSlots(stack);
            return new LinkedHashSet<>(slots.keySet());
        } catch (Throwable t) {
            return Set.of();
        }
    }

    static Multimap<Attribute, AttributeModifier> getBaselineCurioModifiers(ItemStack stack, String curioSlotId) {
        try {
            SlotContext ctx = new SlotContext(curioSlotId, null, 0, false, true);
            Multimap<Attribute, AttributeModifier> raw = CuriosApi.getAttributeModifiers(ctx, PROBE_UUID, stack);
            if (raw == null || raw.isEmpty()) {
                return ImmutableMultimap.of();
            }
            Multimap<Attribute, AttributeModifier> copy = LinkedHashMultimap.create();
            copy.putAll(raw);
            return copy;
        } catch (Throwable t) {
            return ImmutableMultimap.of();
        }
    }

    static List<CuriosBridge.EquippedCurio> getEquippedCurios(LivingEntity entity) {
        List<CuriosBridge.EquippedCurio> result = new ArrayList<>();
        try {
            CuriosApi.getCuriosInventory(entity).ifPresent(inv -> {
                inv.getCurios().forEach((slotId, handler) -> {
                    var stacks = handler.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        ItemStack stack = stacks.getStackInSlot(i);
                        if (!stack.isEmpty()) {
                            result.add(new CuriosBridge.EquippedCurio(slotId, i, stack.copy()));
                        }
                    }
                });
            });
        } catch (Throwable ignored) {
        }
        return result;
    }

    @Nullable
    static CuriosBridge.CurioSlotRef resolveCurioSlot(Slot slot) {
        try {
            if (slot instanceof CurioSlot curioSlot && !curioSlot.isCosmetic()) {
                String id = curioSlot.getIdentifier();
                int idx = curioSlot.getSlotIndex();
                if (id != null && !id.isBlank() && idx >= 0) {
                    return new CuriosBridge.CurioSlotRef(id, idx);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static ItemStack getEquippedCurioStack(LivingEntity entity, String slotId, int index) {
        try {
            final ItemStack[] found = {ItemStack.EMPTY};
            CuriosApi.getCuriosInventory(entity).ifPresent(inv -> inv.getStacksHandler(slotId).ifPresent(handler -> {
                var stacks = handler.getStacks();
                if (index >= 0 && index < stacks.getSlots()) {
                    found[0] = stacks.getStackInSlot(index);
                }
            }));
            return found[0];
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    static boolean setEquippedCurioStack(LivingEntity entity, String slotId, int index, ItemStack stack) {
        try {
            final boolean[] ok = {false};
            CuriosApi.getCuriosInventory(entity).ifPresent(inv -> inv.getStacksHandler(slotId).ifPresent(handler -> {
                var stacks = handler.getStacks();
                if (index >= 0 && index < stacks.getSlots()) {
                    stacks.setStackInSlot(index, stack);
                    handler.update();
                    ok[0] = true;
                }
            }));
            return ok[0];
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void forEachEquippedCurio(LivingEntity entity, BiConsumer<CuriosBridge.CurioSlotRef, ItemStack> consumer) {
        try {
            CuriosApi.getCuriosInventory(entity).ifPresent(inv -> inv.getCurios().forEach((slotId, handler) -> {
                var stacks = handler.getStacks();
                for (int i = 0; i < stacks.getSlots(); i++) {
                    ItemStack stack = stacks.getStackInSlot(i);
                    if (!stack.isEmpty()) {
                        consumer.accept(new CuriosBridge.CurioSlotRef(slotId, i), stack);
                    }
                }
            }));
        } catch (Throwable ignored) {
        }
    }
}

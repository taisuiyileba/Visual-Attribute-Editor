package com.vae.mixin;

import com.google.common.collect.Multimap;
import com.vae.compat.curios.CuriosBridge;
import com.vae.engine.EquipmentAttributeState;
import com.vae.engine.EquipmentAttributeState.AppliedSlot;
import com.vae.engine.RuleEngine;
import com.vae.model.SlotTarget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.Map;

@Mixin(LivingEntity.class)
public abstract class LivingEntityEquipmentMixin implements EquipmentAttributeState.Holder {
    @Unique
    private EquipmentAttributeState vae$equipmentAttributes;
    @Unique
    private long vae$equipmentGeneration = RuleEngine.getInstance().getEquipmentGeneration();

    @Override
    public @Nullable EquipmentAttributeState vae$equipmentAttributes() {
        return vae$equipmentAttributes;
    }

    @Override
    public EquipmentAttributeState vae$createEquipmentAttributes() {
        if (vae$equipmentAttributes == null) vae$equipmentAttributes = new EquipmentAttributeState();
        return vae$equipmentAttributes;
    }

    @Redirect(method = "collectEquipmentChanges", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;getAttributeModifiers(Lnet/minecraft/world/entity/EquipmentSlot;)Lcom/google/common/collect/Multimap;",
            ordinal = 0))
    private Multimap<Attribute, AttributeModifier> vae$previousModifiers(ItemStack stack, EquipmentSlot slot) {
        if (vae$equipmentAttributes != null) {
            AppliedSlot applied = vae$equipmentAttributes.vanilla().remove(slot);
            if (applied != null) return applied.modifiers();
        }
        return stack.getAttributeModifiers(slot);
    }

    @Redirect(method = "collectEquipmentChanges", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;getAttributeModifiers(Lnet/minecraft/world/entity/EquipmentSlot;)Lcom/google/common/collect/Multimap;",
            ordinal = 1))
    private Multimap<Attribute, AttributeModifier> vae$currentModifiers(ItemStack stack, EquipmentSlot slot) {
        RuleEngine engine = RuleEngine.getInstance();
        boolean ruleApplies = engine.hasEquipmentPlan(stack, SlotTarget.ofVanilla(slot));
        Multimap<Attribute, AttributeModifier> modifiers = stack.getAttributeModifiers(slot);
        vae$createEquipmentAttributes().vanilla().put(slot,
                AppliedSlot.capture(engine.getEquipmentGeneration(), ruleApplies, modifiers));
        return modifiers;
    }

    @Inject(method = "detectEquipmentUpdates", at = @At("TAIL"))
    private void vae$refreshEquipmentRules(CallbackInfo ci) {
        RuleEngine engine = RuleEngine.getInstance();
        long generation = engine.getEquipmentGeneration();
        if (vae$equipmentGeneration == generation) return;
        EquipmentAttributeState state = vae$equipmentAttributes;
        if (state == null || state.isEmpty()) {
            vae$equipmentGeneration = generation;
            return;
        }
        LivingEntity entity = (LivingEntity) (Object) this;
        MinecraftServer server = entity.getServer();
        if (server == null || !EquipmentAttributeState.takeRefresh(server)) return;

        for (Map.Entry<EquipmentSlot, AppliedSlot> entry : state.vanilla().entrySet()) {
            AppliedSlot applied = entry.getValue();
            if (applied.generation() == generation) continue;
            EquipmentSlot slot = entry.getKey();
            ItemStack stack = entity.getItemBySlot(slot);
            boolean ruleApplies = engine.hasEquipmentPlan(stack, SlotTarget.ofVanilla(slot));
            if (!applied.ruleApplies() && !ruleApplies) continue;
            Multimap<Attribute, AttributeModifier> updated = stack.getAttributeModifiers(slot);
            applied.reconcile(updated, entity.getAttributes()::removeAttributeModifiers,
                    entity.getAttributes()::addTransientAttributeModifiers);
            entry.setValue(AppliedSlot.capture(generation, ruleApplies, updated));
        }
        CuriosBridge.refreshEquipmentRules(entity, state, generation);
        vae$equipmentGeneration = generation;
    }
}

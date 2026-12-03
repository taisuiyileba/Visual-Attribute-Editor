package com.vae.mixin;

import com.google.common.collect.Multimap;
import com.vae.compat.curios.CurioEquipmentAttributes;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.theillusivec4.curios.api.SlotContext;

import java.util.UUID;

@Pseudo
@Mixin(targets = "top.theillusivec4.curios.common.event.CuriosEventHandler", remap = false)
public abstract class CuriosEquipmentMixin {
    private static final String QUERY =
            "Ltop/theillusivec4/curios/api/CuriosApi;getAttributeModifiers(Ltop/theillusivec4/curios/api/SlotContext;Ljava/util/UUID;Lnet/minecraft/world/item/ItemStack;)Lcom/google/common/collect/Multimap;";

    // Select the equipment tick lambda independently of its compiler-assigned number.
    @Redirect(method = "/^lambda\\$tick\\$[0-9]+$/",
            at = @At(value = "INVOKE", target = QUERY, ordinal = 0), require = 0)
    private static Multimap<Attribute, AttributeModifier> vae$previousModifiers(
            SlotContext context, UUID uuid, ItemStack stack) {
        return CurioEquipmentAttributes.unequipped(context, uuid, stack);
    }

    @Redirect(method = "/^lambda\\$tick\\$[0-9]+$/",
            at = @At(value = "INVOKE", target = QUERY, ordinal = 1), require = 0)
    private static Multimap<Attribute, AttributeModifier> vae$currentModifiers(
            SlotContext context, UUID uuid, ItemStack stack) {
        return CurioEquipmentAttributes.equipped(context, uuid, stack);
    }
}

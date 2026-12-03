package com.vae.mixin;

import com.vae.engine.RuleEngine;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clean minimal Mixin enabling both global-rule and per-instance custom Max Durability overrides.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackMaxDamageMixin {

    @Inject(method = "getMaxDamage", at = @At("RETURN"), cancellable = true)
    private void vae$overrideMaxDamage(CallbackInfoReturnable<Integer> cir) {
        int original = cir.getReturnValue();
        if (original <= 0) return;
        ItemStack self = (ItemStack) (Object) this;
        int resolved = RuleEngine.getInstance().resolveMaxDamage(self, original);
        if (resolved > 0 && resolved != original) {
            cir.setReturnValue(resolved);
        }
    }
}

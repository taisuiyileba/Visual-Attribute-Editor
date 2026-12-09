package com.vae.compat.enchantment;

import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Instance-only NBT adapter for adding, editing, and removing enchantments on any concrete ItemStack.
 * - Marked strictly instance-only so global/batch rules never touch it.
 * - supportsItem(Item) returns false so ItemClassifier never misclassifies items as mod-special.
 * - supportsStack(ItemStack) accepts any non-empty stack (including Enchanted Books, tools, armor, curios, etc.).
 * - Provides 100% lossless snapshot & rollback via NbtEditHistory.
 */
public final class EnchantmentCompatAdapter implements INbtCompatAdapter {
    public static final String ADAPTER_ID = "vanilla_enchantments";
    public static final String PROP_ENCHANTMENTS = "enchantments";

    private static final int BADGE_COLOR = 0xFFB896D8;

    private static final NbtPropertyDef DEF_ENCHANTMENTS = new NbtPropertyDef(
            ADAPTER_ID, PROP_ENCHANTMENTS, "附魔配置",
            "【单件】直接添加、修改等级或删除此件物品上的附魔（支持原版、附魔书与所有模组附魔）。",
            NbtPropertyDef.ValueType.INT, EnchantmentRuleData.MIN_LEVEL, EnchantmentRuleData.MAX_LEVEL, 1,
            "单件附魔", BADGE_COLOR, false,
            List.of("附魔", "魔咒", "enchant", "enchantment")
    );

    @Override
    public String getAdapterId() {
        return ADAPTER_ID;
    }

    @Override
    public String getDisplayName() {
        return "单件附魔 (Enchantments)";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    /** Returns false so CompatManager.hasSpecialModAdapter never flags all items as mod-special. */
    @Override
    public boolean supportsItem(Item item) {
        return false;
    }

    @Override
    public boolean supportsStack(ItemStack stack) {
        return !stack.isEmpty();
    }

    @Override
    public boolean isInstanceOnly(String propertyKey) {
        return true;
    }

    /** Dedicated visual Enchantment Editor handles this in MainWorkbenchScreen; omit from generic scalar NBT list. */
    @Override
    public List<NbtPropertyDef> getPropertiesFor(ItemStack stack) {
        return List.of();
    }

    @Override
    @Nullable
    public NbtPropertyDef findPropertyDef(String propertyKey) {
        return PROP_ENCHANTMENTS.equals(propertyKey) ? DEF_ENCHANTMENTS : null;
    }

    @Override
    public double readNumeric(ItemStack stack, String propertyKey) {
        if (PROP_ENCHANTMENTS.equals(propertyKey)) {
            return EnchantmentBridge.readEnchantments(stack).size();
        }
        return 0;
    }

    @Override
    public boolean readBoolean(ItemStack stack, String propertyKey) {
        return false;
    }

    @Override
    public boolean applyRule(ItemStack stack, NbtPropertyRule rule) {
        if (stack == null || stack.isEmpty() || !isEnchantmentRule(rule) || !"SET".equals(rule.mode)) {
            return false;
        }
        EnchantmentRuleData data = EnchantmentRuleData.fromJson(rule.stringValue);
        if (data == null) return false;
        return EnchantmentBridge.writeEnchantments(stack, data.enchantments);
    }

    public static boolean isEnchantmentRule(@Nullable NbtPropertyRule rule) {
        return rule != null && ADAPTER_ID.equals(rule.adapterId) && PROP_ENCHANTMENTS.equals(rule.propertyKey);
    }

    @Override
    public CompoundTag readFields(ItemStack stack, String propertyKey) {
        if (!PROP_ENCHANTMENTS.equals(propertyKey)) return new CompoundTag();
        return EnchantmentBridge.readRawSnapshot(stack);
    }

    @Override
    public boolean restoreField(ItemStack stack, String propertyKey, String field, @Nullable Tag original) {
        if (!PROP_ENCHANTMENTS.equals(propertyKey)) return false;
        return EnchantmentBridge.restoreRawField(stack, field, original);
    }
}

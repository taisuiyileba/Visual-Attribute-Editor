package com.vae.compat;

import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Built-in adapter for practical vanilla NBT properties that aren't Forge Attributes:
 * - Unbreakable toggle
 * - Custom Max Durability (honored via ItemStackMaxDamageMixin)
 */
public final class VanillaNbtCompatAdapter implements INbtCompatAdapter {
    public static final String ADAPTER_ID = "vanilla_nbt";
    public static final String PROP_UNBREAKABLE = "unbreakable";
    public static final String PROP_MAX_DAMAGE = "max_damage";
    public static final String TAG_CUSTOM_MAX_DAMAGE = "vae_custom_max_damage";

    private static final NbtPropertyDef DEF_UNBREAKABLE = new NbtPropertyDef(
            ADAPTER_ID, PROP_UNBREAKABLE, "无法破坏",
            "开启后装备永不损耗耐久（对应原版 Unbreakable NBT）。",
            NbtPropertyDef.ValueType.BOOLEAN, 0, 1, 1,
            "原版NBT", 0xFFD29922, false,
            List.of("无限耐久", "不掉耐久", "不坏", "unbreakable")
    );

    private static final NbtPropertyDef DEF_MAX_DAMAGE = new NbtPropertyDef(
            ADAPTER_ID, PROP_MAX_DAMAGE, "最大耐久度",
            "直接修改装备的耐久度上限，支持批量倍率调整（如所有工具耐久×2）。",
            NbtPropertyDef.ValueType.INT, 1, 1000000, 50,
            "原版NBT", 0xFFD29922, true,
            List.of("耐久", "耐久上限", "maxdamage", "durability")
    );

    @Override
    public String getAdapterId() {
        return ADAPTER_ID;
    }

    @Override
    public String getDisplayName() {
        return "原版耐久与特质 (NBT)";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public boolean supportsItem(Item item) {
        return item != null && item.getMaxDamage() > 0;
    }

    @Override
    public List<NbtPropertyDef> getPropertiesFor(ItemStack stack) {
        List<NbtPropertyDef> list = new ArrayList<>();
        if (supportsStack(stack)) {
            list.add(DEF_MAX_DAMAGE);
            list.add(DEF_UNBREAKABLE);
        }
        return list;
    }

    @Override
    @Nullable
    public NbtPropertyDef findPropertyDef(String propertyKey) {
        if (PROP_MAX_DAMAGE.equals(propertyKey)) return DEF_MAX_DAMAGE;
        if (PROP_UNBREAKABLE.equals(propertyKey)) return DEF_UNBREAKABLE;
        return null;
    }

    @Override
    public double readNumeric(ItemStack stack, String propertyKey) {
        if (PROP_MAX_DAMAGE.equals(propertyKey)) {
            if (stack.hasTag() && stack.getTag().contains(TAG_CUSTOM_MAX_DAMAGE)) {
                return stack.getTag().getInt(TAG_CUSTOM_MAX_DAMAGE);
            }
            return stack.getMaxDamage();
        }
        return 0;
    }

    @Override
    public boolean readBoolean(ItemStack stack, String propertyKey) {
        if (PROP_UNBREAKABLE.equals(propertyKey)) {
            return stack.hasTag() && stack.getTag().getBoolean("Unbreakable");
        }
        return false;
    }

    @Override
    public boolean applyRule(ItemStack stack, NbtPropertyRule rule) {
        if (stack.isEmpty() || rule == null) return false;
        if (PROP_UNBREAKABLE.equals(rule.propertyKey)) {
            if (rule.boolValue) {
                stack.getOrCreateTag().putBoolean("Unbreakable", true);
            } else if (stack.hasTag()) {
                stack.getTag().remove("Unbreakable");
            }
            return true;
        }
        if (PROP_MAX_DAMAGE.equals(rule.propertyKey)) {
            int base = stack.getItem().getMaxDamage(stack);
            if (base <= 0) return false;
            double requested = switch (rule.mode) {
                case "SCALE" -> base * rule.numericValue;
                case "ADD" -> readNumeric(stack, PROP_MAX_DAMAGE) + rule.numericValue;
                default -> rule.numericValue;
            };
            int target = (int) Math.max(1, Math.min(Integer.MAX_VALUE, Math.round(requested)));
            if (stack.getDamageValue() >= target) return false;
            stack.getOrCreateTag().putInt(TAG_CUSTOM_MAX_DAMAGE, target);
            return true;
        }
        return false;
    }

    @Override
    public CompoundTag readFields(ItemStack stack, String propertyKey) {
        CompoundTag fields = new CompoundTag();
        String field = fieldName(propertyKey);
        if (field != null && stack.hasTag() && stack.getTag().contains(field)) {
            fields.put(field, stack.getTag().get(field).copy());
        }
        return fields;
    }

    @Override
    public boolean restoreField(ItemStack stack, String propertyKey, String field, @Nullable Tag original) {
        if (!field.equals(fieldName(propertyKey))) return false;
        if (PROP_MAX_DAMAGE.equals(propertyKey)) {
            int originalLimit = original instanceof NumericTag number ? number.getAsInt() : 0;
            if (originalLimit <= 0) originalLimit = stack.getItem().getMaxDamage(stack);
            if (originalLimit > 0 && stack.getDamageValue() >= originalLimit) return false;
        }
        if (original != null) {
            stack.getOrCreateTag().put(field, original.copy());
        } else {
            if (stack.hasTag()) stack.getTag().remove(field);
        }
        return true;
    }

    @Nullable
    private static String fieldName(String propertyKey) {
        return switch (propertyKey) {
            case PROP_UNBREAKABLE -> "Unbreakable";
            case PROP_MAX_DAMAGE -> TAG_CUSTOM_MAX_DAMAGE;
            default -> null;
        };
    }
}

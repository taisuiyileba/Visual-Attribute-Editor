package com.vae.compat.slashblade;

import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;

/**
 * Edits the live BladeState capability without a hard dependency on SlashBlade: Resharped.
 */
public final class SlashBladeCompatAdapter implements INbtCompatAdapter {
    public static final String ADAPTER_ID = "slashblade";

    public static final String PROP_BASE_ATTACK = "base_attack_modifier";
    public static final String PROP_MAX_DAMAGE = "blade_max_damage";
    public static final String PROP_REFINE = "refine";
    public static final String PROP_KILL_COUNT = "kill_count";
    public static final String PROP_PROUD_SOUL = "proud_soul";
    public static final String PROP_IS_BROKEN = "is_broken";

    private static final int BADGE_COLOR = 0xFFBC8CFF;

    private static final List<NbtPropertyDef> DEFS = List.of(
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_BASE_ATTACK, "拔刀剑基础面板伤害",
                    "【拔刀剑·专属】参与拔刀剑面板攻击力与相关招式伤害的计算。",
                    NbtPropertyDef.ValueType.DOUBLE, 0.5, 500.0, 1.0,
                    "拔刀剑专属", BADGE_COLOR, true,
                    List.of("拔刀剑", "攻击", "伤害", "面板", "baseattack", "blade")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_MAX_DAMAGE, "刀身最大耐久",
                    "【拔刀剑·专属】修改刀身耐久上限，目标值必须高于已损耗的耐久。",
                    NbtPropertyDef.ValueType.INT, 1, 100000, 20,
                    "拔刀剑专属", BADGE_COLOR, true,
                    List.of("拔刀剑耐久", "耐久", "maxdamage")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_REFINE, "锻造数 (Refine)",
                    "【拔刀剑·单件】调整这把刀的锻造数，影响拔刀剑的伤害加成。",
                    NbtPropertyDef.ValueType.INT, 0, 10000, 10,
                    "拔刀剑专属", BADGE_COLOR, true,
                    List.of("锻造", "锻造数", "精炼", "refine")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_KILL_COUNT, "斩杀数 (KillCount)",
                    "【拔刀剑·单件】调整这把刀记录的斩杀数。",
                    NbtPropertyDef.ValueType.INT, 0, 1000000, 100,
                    "拔刀剑专属", BADGE_COLOR, false,
                    List.of("杀敌数", "斩杀", "killcount", "kill")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_PROUD_SOUL, "耀魂值 (ProudSoul)",
                    "【拔刀剑·单件】调整这把刀当前积攒的耀魂值。",
                    NbtPropertyDef.ValueType.INT, 0, 1000000, 1000,
                    "拔刀剑专属", BADGE_COLOR, false,
                    List.of("耀魂", "魂", "proudsoul", "soul")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_IS_BROKEN, "断刀状态",
                    "【拔刀剑·单件】开关控制折断标记，耐久损耗单独计算。",
                    NbtPropertyDef.ValueType.BOOLEAN, 0, 1, 1,
                    "拔刀剑专属", BADGE_COLOR, false,
                    List.of("断刀", "修复", "折断", "broken")
            )
    );

    private static boolean reflectionInitialized = false;
    @Nullable
    private static Class<?> bladeItemClass, simpleStateClass;
    @Nullable
    private static Capability<?> bladeStateCapability;
    @Nullable
    private static Method mGetDamage, mIsEmpty, mSetNonEmpty;
    @Nullable
    private static Method mGetBaseAttack, mSetBaseAttack;
    @Nullable
    private static Method mGetMaxDamage, mSetMaxDamage;
    @Nullable
    private static Method mGetRefine, mSetRefine;
    @Nullable
    private static Method mGetKillCount, mSetKillCount;
    @Nullable
    private static Method mGetProudSoul, mSetProudSoul;
    @Nullable
    private static Method mIsBroken, mSetBroken;

    private static synchronized void ensureReflection() {
        if (reflectionInitialized) return;
        reflectionInitialized = true;
        if (!ModList.get().isLoaded("slashblade")) return;
        try {
            bladeItemClass = Class.forName("mods.flammpfeil.slashblade.item.ItemSlashBlade");
            Field capField = bladeItemClass.getField("BLADESTATE");
            Object capObj = capField.get(null);
            if (capObj instanceof Capability<?> cap) {
                bladeStateCapability = cap;
            }
            String statePackage = "mods.flammpfeil.slashblade.capability.slashblade.";
            Class<?> stateCls = Class.forName(statePackage + "ISlashBladeState");
            try {
                simpleStateClass = Class.forName(statePackage + "SimpleSlashBladeState");
            } catch (ClassNotFoundException ignored) {
                // Older builds may use a single state implementation.
            }
            mGetDamage = findMethod(stateCls, "getDamage");
            mIsEmpty = findMethod(stateCls, "isEmpty");
            mSetNonEmpty = findMethod(stateCls, "setNonEmpty");
            mGetBaseAttack = findMethod(stateCls, "getBaseAttackModifier");
            mSetBaseAttack = findMethod(stateCls, "setBaseAttackModifier", float.class);
            mGetMaxDamage = findMethod(stateCls, "getMaxDamage");
            mSetMaxDamage = findMethod(stateCls, "setMaxDamage", int.class);
            mGetRefine = findMethod(stateCls, "getRefine");
            mSetRefine = findMethod(stateCls, "setRefine", int.class);
            mGetKillCount = findMethod(stateCls, "getKillCount");
            mSetKillCount = findMethod(stateCls, "setKillCount", int.class);
            mGetProudSoul = findMethod(stateCls, "getProudSoulCount");
            mSetProudSoul = findMethod(stateCls, "setProudSoulCount", int.class);
            mIsBroken = findMethod(stateCls, "isBroken");
            mSetBroken = findMethod(stateCls, "setBroken", boolean.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            bladeStateCapability = null;
        }
    }

    @Nullable
    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Nullable
    private static Object resolveBladeState(ItemStack stack) {
        ensureReflection();
        return stack.isEmpty() || bladeStateCapability == null ? null : stack.getCapability(bladeStateCapability).orElse(null);
    }

    @Override
    public String getAdapterId() {
        return ADAPTER_ID;
    }

    @Override
    public String getDisplayName() {
        return "拔刀剑：重锋 · 剑身核心属性 (BladeState)";
    }

    @Override
    public boolean isAvailable() {
        return ModList.get().isLoaded("slashblade");
    }

    @Override
    public boolean supportsItem(Item item) {
        ensureReflection();
        return bladeItemClass != null && bladeItemClass.isInstance(item);
    }

    @Override
    public boolean supportsStack(ItemStack stack) {
        return resolveBladeState(stack) != null;
    }

    @Override
    public boolean isInstanceOnly(String propertyKey) {
        return switch (propertyKey) {
            case PROP_REFINE, PROP_KILL_COUNT, PROP_PROUD_SOUL, PROP_IS_BROKEN -> true;
            default -> false;
        };
    }

    public List<NbtPropertyDef> getGlobalProperties() {
        return DEFS.stream().filter(def -> !isInstanceOnly(def.key())).toList();
    }

    @Override
    public List<NbtPropertyDef> getPropertiesFor(ItemStack stack) {
        Object state = resolveBladeState(stack);
        if (state == null) return List.of();
        return DEFS.stream().filter(def -> canEdit(state, fieldFor(def.key()))).toList();
    }

    @Override
    @Nullable
    public NbtPropertyDef findPropertyDef(String propertyKey) {
        for (NbtPropertyDef def : DEFS) {
            if (def.key().equals(propertyKey)) return def;
        }
        return null;
    }

    @Override
    public double readNumeric(ItemStack stack, String propertyKey) {
        Object state = resolveBladeState(stack);
        BladeField field = fieldFor(propertyKey);
        if (field == null) return 0;
        Tag value = readValue(state, field.getter());
        return value instanceof NumericTag number ? number.getAsDouble() : field.defaultValue();
    }

    @Override
    public boolean readBoolean(ItemStack stack, String propertyKey) {
        return PROP_IS_BROKEN.equals(propertyKey) && readNumeric(stack, propertyKey) != 0;
    }

    @Override
    public boolean applyRule(ItemStack stack, NbtPropertyRule rule) {
        if (rule == null || rule.propertyKey == null || rule.mode == null || !Double.isFinite(rule.numericValue)) return false;
        Object state = resolveBladeState(stack);
        BladeField field = fieldFor(rule.propertyKey);
        if (state == null || field == null || !canEdit(state, field)) return false;

        if (PROP_IS_BROKEN.equals(rule.propertyKey)) {
            return "SET".equals(rule.mode) && writeValue(stack, field, state, ByteTag.valueOf(rule.boolValue));
        }

        if (!(readValue(state, field.getter()) instanceof NumericTag previous)) return false;
        double current = previous.getAsDouble();
        double requested = switch (rule.mode) {
            case "SCALE" -> current * rule.numericValue;
            case "ADD" -> current + rule.numericValue;
            case "SET" -> rule.numericValue;
            default -> Double.NaN;
        };
        if (!Double.isFinite(requested)) return false;
        Tag value;
        if (PROP_BASE_ATTACK.equals(rule.propertyKey)) {
            float attack = (float) Math.max(0.5, requested);
            if (!Float.isFinite(attack)) return false;
            value = FloatTag.valueOf(attack);
        } else {
            int minimum = PROP_MAX_DAMAGE.equals(rule.propertyKey) ? 1 : 0;
            value = IntTag.valueOf((int) Math.max(minimum, Math.min(Integer.MAX_VALUE, Math.round(requested))));
        }
        return writeValue(stack, field, state, value);
    }

    @Override
    public CompoundTag readFields(ItemStack stack, String propertyKey) {
        CompoundTag fields = new CompoundTag();
        Object state = resolveBladeState(stack);
        BladeField field = fieldFor(propertyKey);
        if (field != null) {
            Tag value = readValue(state, field.getter());
            if (value != null) fields.put(field.name(), value.copy());
        }
        return fields;
    }

    @Override
    public boolean restoreField(ItemStack stack, String propertyKey, String name, @Nullable Tag original) {
        Object state = resolveBladeState(stack);
        BladeField field = fieldFor(propertyKey);
        return state != null && field != null && field.name().equals(name) && writeValue(stack, field, state, original);
    }

    @Nullable
    private static BladeField fieldFor(String propertyKey) {
        return switch (propertyKey) {
            case PROP_BASE_ATTACK -> new BladeField("baseAttackModifier", mGetBaseAttack, mSetBaseAttack, 4);
            case PROP_MAX_DAMAGE -> new BladeField("maxDamage", mGetMaxDamage, mSetMaxDamage, 40);
            case PROP_REFINE -> new BladeField("RepairCounter", mGetRefine, mSetRefine, 0);
            case PROP_KILL_COUNT -> new BladeField("killCount", mGetKillCount, mSetKillCount, 0);
            case PROP_PROUD_SOUL -> new BladeField("proudSoul", mGetProudSoul, mSetProudSoul, 0);
            case PROP_IS_BROKEN -> new BladeField("isBroken", mIsBroken, mSetBroken, 0);
            default -> null;
        };
    }

    @Nullable
    private static Tag readValue(@Nullable Object state, @Nullable Method getter) {
        if (state == null || getter == null) return null;
        try {
            Object value = getter.invoke(state);
            if (value instanceof Float number) return FloatTag.valueOf(number);
            if (value instanceof Integer number) return IntTag.valueOf(number);
            if (value instanceof Boolean flag) return ByteTag.valueOf(flag);
        } catch (ReflectiveOperationException ignored) {
            // Preserve the stack if the live field cannot be read.
        }
        return null;
    }

    private static boolean canEdit(Object state, BladeField field) {
        if (field.getter() == null || field.setter() == null) return false;
        boolean maxDamage = "maxDamage".equals(field.name());
        // Starter blades ignore the attack setter and omit custom durability from their saved capability.
        if (simpleStateClass != null && simpleStateClass.isInstance(state)
                && (maxDamage || "baseAttackModifier".equals(field.name()))) return false;
        return !maxDamage || (readValue(state, mGetDamage) instanceof NumericTag damage && damage.getAsInt() >= 0
                && readValue(state, field.getter()) instanceof NumericTag maximum && maximum.getAsInt() > 0);
    }

    private static boolean writeValue(ItemStack stack, BladeField field, Object state, @Nullable Tag value) {
        Tag current = readValue(state, field.getter());
        if (current == null || !(value instanceof NumericTag number)) return false;
        if (Objects.equals(current, value)) return true;
        if (!canEdit(state, field)) return false;
        if ("maxDamage".equals(field.name()) && number.getAsInt() > 0
                && (!(readValue(state, mGetDamage) instanceof NumericTag damage) || number.getAsInt() <= damage.getAsInt())) {
            return false;
        }
        Class<?> type = field.setter().getParameterTypes()[0];
        Object argument;
        if (type == boolean.class) argument = number.getAsByte() != 0;
        else if (type == float.class) argument = number.getAsFloat();
        else argument = number.getAsInt();
        try {
            boolean emptyState = mIsEmpty != null && Boolean.TRUE.equals(mIsEmpty.invoke(state));
            if (emptyState && mSetNonEmpty == null) return false;
            field.setter().invoke(state, argument);
            Tag actual = readValue(state, field.getter());
            if (actual != null && !Objects.equals(current, actual)) {
                if (emptyState) mSetNonEmpty.invoke(state);
                // Let SlashBlade publish a complete share tag for slot and equipment synchronization.
                stack.getShareTag();
            }
            return Objects.equals(value, actual);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private record BladeField(String name, @Nullable Method getter, @Nullable Method setter, double defaultValue) {}
}

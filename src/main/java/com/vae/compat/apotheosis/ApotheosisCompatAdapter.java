package com.vae.compat.apotheosis;

import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * Apotheosis (1.20.1 Adventure Module) compatibility adapter:
 * - PROP_SOCKETS ("sockets"): supports BOTH Single-Instance AND Global/Batch rules (SET / ADD / SCALE),
 *   strictly protecting already-socketed gems from accidental truncation.
 * - PROP_PROFILE ("profile"): strictly instance-only (rarity, affixes & roll quality, socketed gems,
 *   and standalone Gem item type/purity), avoiding global overwriting of random drops or reforged gear.
 */
public final class ApotheosisCompatAdapter implements INbtCompatAdapter {
    public static final String ADAPTER_ID = "apotheosis";
    public static final String PROP_SOCKETS = "sockets";
    public static final String PROP_PROFILE = "profile";

    private static final int BADGE_COLOR = 0xFFED8A38;

    private static final NbtPropertyDef DEF_SOCKETS = new NbtPropertyDef(
            ADAPTER_ID, PROP_SOCKETS, "神化 · 宝石插槽数",
            "【神化】调整装备可镶嵌神化宝石的插槽数量（0~12，支持同类与批量；不能低于已镶嵌宝石数）。",
            NbtPropertyDef.ValueType.INT,
            ApotheosisRuleData.MIN_SOCKETS, ApotheosisRuleData.MAX_SOCKETS, 1,
            "神化", BADGE_COLOR, false,
            List.of("神化", "宝石", "插槽", "孔", "开孔", "打孔", "socket", "sockets", "apotheosis")
    );

    private static final NbtPropertyDef DEF_PROFILE = new NbtPropertyDef(
            ADAPTER_ID, PROP_PROFILE, "神化 · 稀有度/词条/宝石",
            "【神化·单件】编辑装备稀有度、神化词条与品质（Roll）、已镶嵌宝石，或定制神化宝石纯度。",
            NbtPropertyDef.ValueType.INT, 0, 100, 1,
            "神化单件", BADGE_COLOR, false,
            List.of("神化", "词条", "稀有度", "神话", "宝石", "affix", "rarity", "gem", "apotheosis")
    );

    @Override
    public String getAdapterId() {
        return ADAPTER_ID;
    }

    @Override
    public String getDisplayName() {
        return "神化 · 插槽 / 稀有度 / 词条 / 宝石";
    }

    @Override
    public boolean isAvailable() {
        return ApotheosisBridge.isLoaded();
    }

    /** Returns false so ItemClassifier never flags all vanilla swords/armor as mod-special. */
    @Override
    public boolean supportsItem(Item item) {
        return false;
    }

    @Override
    public boolean supportsStack(ItemStack stack) {
        return !stack.isEmpty() && isAvailable() && ApotheosisBridge.supportsStack(stack);
    }

    @Override
    public boolean isInstanceOnly(String propertyKey) {
        return PROP_PROFILE.equals(propertyKey);
    }

    /** Dedicated visual Apotheosis section handles editing in MainWorkbenchScreen; omit from generic scalar NBT list. */
    @Override
    public List<NbtPropertyDef> getPropertiesFor(ItemStack stack) {
        return List.of();
    }

    @Override
    @Nullable
    public NbtPropertyDef findPropertyDef(String propertyKey) {
        if (PROP_SOCKETS.equals(propertyKey)) return DEF_SOCKETS;
        if (PROP_PROFILE.equals(propertyKey)) return DEF_PROFILE;
        return null;
    }

    @Override
    public double readNumeric(ItemStack stack, String propertyKey) {
        if (PROP_SOCKETS.equals(propertyKey)) {
            return ApotheosisBridge.readBaseSockets(stack);
        }
        return 0;
    }

    @Override
    public boolean readBoolean(ItemStack stack, String propertyKey) {
        return false;
    }

    @Override
    public boolean applyRule(ItemStack stack, NbtPropertyRule rule) {
        if (stack == null || stack.isEmpty() || rule == null || rule.propertyKey == null || rule.mode == null) {
            return false;
        }
        if (PROP_SOCKETS.equals(rule.propertyKey)) {
            if (ApotheosisBridge.isGemItem(stack)) return false;
            int target = evaluateSocketRule(ApotheosisBridge.readBaseSockets(stack), rule);
            return target >= 0 && ApotheosisBridge.writeSockets(stack, target);
        }
        if (PROP_PROFILE.equals(rule.propertyKey)) {
            if (!"SET".equals(rule.mode)) return false;
            ApotheosisRuleData data = ApotheosisRuleData.fromJson(rule.stringValue);
            if (data == null) return false;
            return ApotheosisBridge.writeProfile(stack, data);
        }
        return false;
    }

    @Override
    public CompoundTag readFields(ItemStack stack, String propertyKey) {
        if (PROP_SOCKETS.equals(propertyKey)) {
            return ApotheosisBridge.readSocketSnapshot(stack);
        }
        if (PROP_PROFILE.equals(propertyKey)) {
            return ApotheosisBridge.readProfileSnapshot(stack);
        }
        return new CompoundTag();
    }

    @Override
    public boolean restoreField(ItemStack stack, String propertyKey, String field, @Nullable Tag original) {
        if (PROP_SOCKETS.equals(propertyKey)) {
            return ApotheosisBridge.restoreSocketField(stack, field, original);
        }
        if (PROP_PROFILE.equals(propertyKey)) {
            return ApotheosisBridge.restoreProfileField(stack, field, original);
        }
        return false;
    }

    /** Rebase the saved socket field without committing an intermediate count. */
    public static boolean replaceSocketRules(ItemStack stack, List<NbtPropertyRule> rules, CompoundTag record) {
        if (stack.isEmpty() || ApotheosisBridge.isGemItem(stack)) return false;
        return rebaseSocketRules(rules, record,
                () -> ApotheosisBridge.readSocketSnapshot(stack).get(ApotheosisBridge.FIELD_SOCKETS),
                base -> ApotheosisBridge.writeSockets(stack, base));
    }

    static boolean rebaseSocketRules(List<NbtPropertyRule> rules, CompoundTag record,
                                     Supplier<Tag> readSockets, IntPredicate writeSockets) {
        if (rules.isEmpty()) return false;
        String field = ApotheosisBridge.FIELD_SOCKETS;
        Tag live = readSockets.get();
        CompoundTag previous = record.getCompound("fields").getCompound(field);
        Tag original = previous.isEmpty() ? live : previous.get("original");
        if (!previous.isEmpty() && (previous.getBoolean("conflict")
                || (!Objects.equals(live, original) && !Objects.equals(live, previous.get("written"))))) {
            previous.putBoolean("conflict", true);
            record.putBoolean("pending", true);
            return false;
        }

        int base = ApotheosisBridge.socketBase(original);
        for (NbtPropertyRule rule : rules) {
            base = evaluateSocketRule(base, rule);
            if (base < 0) return false;
        }
        if (!writeSockets.test(base)) return false;

        Tag written = readSockets.get();
        CompoundTag fields = new CompoundTag();
        if (!Objects.equals(original, written)) {
            CompoundTag fieldChange = new CompoundTag();
            if (original != null) fieldChange.put("original", original.copy());
            if (written != null) fieldChange.put("written", written.copy());
            fields.put(field, fieldChange);
        }
        record.put("fields", fields);
        return true;
    }

    /** Evaluates one action against a base count, without changing the item. */
    public static int evaluateSocketRule(int current, NbtPropertyRule rule) {
        if (!isSocketsRule(rule) || rule.mode == null || !Double.isFinite(rule.numericValue)) return -1;
        double requested = switch (rule.mode) {
            case "ADD" -> current + rule.numericValue;
            case "SCALE" -> current * rule.numericValue;
            case "SET" -> rule.numericValue;
            default -> Double.NaN;
        };
        if (!Double.isFinite(requested)) return -1;
        // Clamp before narrowing so large valid numeric rule inputs cannot wrap the int.
        return (int) Math.round(Math.max(ApotheosisRuleData.MIN_SOCKETS,
                Math.min(ApotheosisRuleData.MAX_SOCKETS, requested)));
    }

    public static boolean isSocketsRule(@Nullable NbtPropertyRule rule) {
        return rule != null && ADAPTER_ID.equals(rule.adapterId) && PROP_SOCKETS.equals(rule.propertyKey);
    }

    public static boolean isProfileRule(@Nullable NbtPropertyRule rule) {
        return rule != null && ADAPTER_ID.equals(rule.adapterId) && PROP_PROFILE.equals(rule.propertyKey);
    }
}

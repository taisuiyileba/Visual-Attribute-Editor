package com.vae.model;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public enum AttributeOperationMode {
    ADDITION(0, "固定数值 (+N)", "直接加减具体数值（适合伤害、护甲、最大生命、最大法力）"),
    MULTIPLY_BASE(1, "基础百分比 (+N%)", "按基础值加算百分比，多件装备互相相加（适合法强、攻速、移速）"),
    MULTIPLY_TOTAL(2, "独立乘区 (×N%)", "在所有加成后再独立相乘，多件装备叠乘（终局高收益乘区）");

    private final int code;
    private final String friendlyLabel;
    private final String explanation;

    AttributeOperationMode(int code, String friendlyLabel, String explanation) {
        this.code = code;
        this.friendlyLabel = friendlyLabel;
        this.explanation = explanation;
    }

    public int getCode() {
        return code;
    }

    public String getFriendlyLabel() {
        return friendlyLabel;
    }

    public String getExplanation() {
        return explanation;
    }

    public AttributeModifier.Operation toVanilla() {
        return switch (this) {
            case ADDITION -> AttributeModifier.Operation.ADDITION;
            case MULTIPLY_BASE -> AttributeModifier.Operation.MULTIPLY_BASE;
            case MULTIPLY_TOTAL -> AttributeModifier.Operation.MULTIPLY_TOTAL;
        };
    }

    public static AttributeOperationMode fromVanilla(AttributeModifier.Operation op) {
        if (op == null) return ADDITION;
        return switch (op) {
            case ADDITION -> ADDITION;
            case MULTIPLY_BASE -> MULTIPLY_BASE;
            case MULTIPLY_TOTAL -> MULTIPLY_TOTAL;
        };
    }

    public static AttributeOperationMode fromCode(int code) {
        return switch (code) {
            case 1 -> MULTIPLY_BASE;
            case 2 -> MULTIPLY_TOTAL;
            default -> ADDITION;
        };
    }

    public AttributeOperationMode next() {
        AttributeOperationMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}

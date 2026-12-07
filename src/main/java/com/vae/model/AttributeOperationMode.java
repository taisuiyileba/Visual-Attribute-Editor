package com.vae.model;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public enum AttributeOperationMode {
    ADDITION(0, "直接加减 (+N)", "直接加减固定数值（如攻击伤害、护甲、生命值）"),
    MULTIPLY_BASE(1, "百分比加成 (+N%)", "按基础值加百分比，多件装备相加（如移速、法强）"),
    MULTIPLY_TOTAL(2, "最终倍率 (×N%)", "所有加成算完后再整体相乘（进阶算法）");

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

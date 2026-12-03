package com.vae.model;

public enum AttributeRuleAction {
    SET_FINAL_VALUE("设定面板值"),
    ADD("叠加属性"),
    SCALE("倍率缩放"),
    REMOVE("移除固有属性");

    private final String displayName;

    AttributeRuleAction(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}

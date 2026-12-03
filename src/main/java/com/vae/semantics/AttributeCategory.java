package com.vae.semantics;

public enum AttributeCategory {
    COMBAT("物理战斗", 0xFFE5534B),
    DEFENSE("防御生存", 0xFF3FB950),
    MAGIC("魔法元素", 0xFFA371F7),
    MOBILITY("机动探索", 0xFF58A6FF),
    UTILITY_NBT("工具与NBT", 0xFFD29922),
    OTHER("其他属性", 0xFF8B949E);

    private final String displayName;
    private final int accentColor;

    AttributeCategory(String displayName, int accentColor) {
        this.displayName = displayName;
        this.accentColor = accentColor;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getAccentColor() {
        return accentColor;
    }
}

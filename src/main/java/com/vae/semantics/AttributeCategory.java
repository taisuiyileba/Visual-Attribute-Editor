package com.vae.semantics;

public enum AttributeCategory {
    COMBAT("战斗", 0xFFD97268),
    DEFENSE("防御与生命", 0xFF82C478),
    MAGIC("魔法", 0xFFB896D8),
    MOBILITY("移动与探索", 0xFFD49A6A),
    UTILITY_NBT("实用", 0xFFE0B25A),
    OTHER("其他", 0xFF948B80);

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

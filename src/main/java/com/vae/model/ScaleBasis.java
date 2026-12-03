package com.vae.model;

public enum ScaleBasis {
    FINAL_DISPLAY_VALUE("按面板最终值缩放（推荐）"),
    RAW_MODIFIER_VALUE("仅缩放物品附加值");

    private final String displayName;

    ScaleBasis(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ScaleBasis next() {
        return this == FINAL_DISPLAY_VALUE ? RAW_MODIFIER_VALUE : FINAL_DISPLAY_VALUE;
    }
}

package com.vae.model;

public enum RoundingMode {
    ONE_DECIMAL("保留1位小数"),
    ROUND_INT("四舍五入取整"),
    FLOOR_INT("向下取整"),
    NONE("不取整");

    private final String displayName;

    RoundingMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public double apply(double value) {
        if (!Double.isFinite(value)) return 0.0;
        return switch (this) {
            case ONE_DECIMAL -> Math.round(value * 10.0) / 10.0;
            case ROUND_INT -> Math.rint(value);
            case FLOOR_INT -> Math.floor(value);
            case NONE -> Math.round(value * 10000.0) / 10000.0;
        };
    }

    public RoundingMode next() {
        RoundingMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}

package com.vae.compat;

import java.util.List;

/**
 * Metadata descriptor for a special NBT/Capability-backed virtual property.
 */
public record NbtPropertyDef(
        String adapterId,
        String key,
        String zhName,
        String description,
        ValueType valueType,
        double min,
        double max,
        double step,
        String badgeLabel,
        int badgeColor,
        boolean supportsBatchScale,
        List<String> synonyms
) {
    public enum ValueType {
        INT, DOUBLE, BOOLEAN
    }
}

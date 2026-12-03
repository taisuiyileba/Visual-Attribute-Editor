package com.vae.semantics;

import com.vae.model.AttributeOperationMode;

import java.util.List;

/**
 * Rich player-friendly metadata for an attribute:
 * Chinese fallback name, plain-language explanation, slang synonyms,
 * percent/flat unit display rules, player base offset (WYSIWYG), and safe slider bounds.
 */
public record AttributeSemantic(
        String attributeId,
        String zhName,
        String shortDesc,
        List<String> synonyms,
        AttributeCategory category,
        boolean percentDisplay,
        double displayScale,
        boolean higherIsBetter,
        double playerBaseOffset,
        double softMin,
        double softMax,
        double defaultStep,
        AttributeOperationMode recommendedOperation,
        int accentColor
) {
    /** Convert raw internal modifier value to user-friendly display number (e.g. 0.25 -> 25.0 when percentDisplay). */
    public double toDisplayValue(double rawAmount, AttributeOperationMode op) {
        if (op != AttributeOperationMode.ADDITION || percentDisplay) {
            return rawAmount * (percentDisplay ? displayScale : 100.0);
        }
        return rawAmount;
    }

    /** Convert user input display number back to internal raw modifier value. */
    public double fromDisplayValue(double displayNumber, AttributeOperationMode op) {
        if (op != AttributeOperationMode.ADDITION || percentDisplay) {
            double scale = percentDisplay ? displayScale : 100.0;
            return scale == 0.0 ? displayNumber : displayNumber / scale;
        }
        return displayNumber;
    }

    public boolean showsAsPercent(AttributeOperationMode op) {
        return percentDisplay || op != AttributeOperationMode.ADDITION;
    }

    public String formatValue(double value, AttributeOperationMode op, boolean signed) {
        double shown = toDisplayValue(value, op);
        String num = formatCompact(shown);
        String prefix = (signed && shown > 0) ? "+" : "";
        return showsAsPercent(op) ? prefix + num + "%" : prefix + num;
    }

    public static String formatCompact(double v) {
        if (!Double.isFinite(v)) return "0";
        double rounded = Math.round(v * 100.0) / 100.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.005) {
            return Long.toString(Math.round(rounded));
        }
        if (Math.abs(rounded * 10.0 - Math.rint(rounded * 10.0)) < 0.05) {
            return String.format(java.util.Locale.ROOT, "%.1f", rounded);
        }
        return String.format(java.util.Locale.ROOT, "%.2f", rounded);
    }
}

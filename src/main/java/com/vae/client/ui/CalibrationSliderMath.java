package com.vae.client.ui;

/**
 * Adaptive piecewise slider mapping for Minecraft attribute & NBT calibration:
 * - For narrow ranges (span <= 40 steps), maps linearly so every step feels natural.
 * - For wide ranges (e.g. attack_damage 0..200 or max_mana 0..2000), allocates the first 75%
 *   of track travel to the everyday gameplay sweet-spot around the item's baseline and reserves
 *   the remaining 25% for high-tier/overpowered values.
 * - Provides a gentle magnetic detent when dragging across the item's original baseline notch.
 */
final class CalibrationSliderMath {
    static final double PRACTICAL_TRACK_SPLIT = 0.75;
    static final double BASELINE_SNAP_RATIO = 0.018;

    private CalibrationSliderMath() {
    }

    /**
     * Computes the knee value where the practical zone ends and the extended high-value zone begins.
     * Returns >= max when a pure linear scale is already comfortable.
     */
    static double computeKnee(double min, double max, double step, double anchorValue, boolean hasAnchor) {
        double span = max - min;
        if (!Double.isFinite(span) || span <= 1e-6) return max;
        double safeStep = Math.max(1e-4, Math.abs(step));
        if (span <= safeStep * 40.0) {
            return max;
        }
        double baseRef = hasAnchor ? Math.max(min, anchorValue) : Math.max(min, 0.0);
        double practicalFromAnchor = hasAnchor
                ? Math.max(baseRef * 3.0, baseRef + safeStep * 24.0)
                : baseRef + safeStep * 25.0;
        double minKnee = min + span * 0.18;
        double maxKnee = min + span * 0.65;
        double knee = Math.max(minKnee, Math.min(maxKnee, practicalFromAnchor));
        if (knee <= min + 1e-6 || knee >= max - 1e-6) {
            return max;
        }
        return knee;
    }

    static double valueToRatio(double value, double min, double max, double step, double anchorValue, boolean hasAnchor) {
        double span = max - min;
        if (!Double.isFinite(span) || span <= 1e-6) return 0.0;
        if (value <= min) return (value - min) / span; // negative signals out-of-range low
        if (value >= max) return 1.0 + (value - max) / span; // >1 signals out-of-range high

        double knee = computeKnee(min, max, step, anchorValue, hasAnchor);
        if (knee >= max - 1e-6) {
            return (value - min) / span;
        }
        if (value <= knee) {
            return PRACTICAL_TRACK_SPLIT * (value - min) / (knee - min);
        }
        return PRACTICAL_TRACK_SPLIT + (1.0 - PRACTICAL_TRACK_SPLIT) * (value - knee) / (max - knee);
    }

    static double ratioToValue(double ratio, double min, double max, double step, double anchorValue, boolean hasAnchor) {
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        double span = max - min;
        if (!Double.isFinite(span) || span <= 1e-6) return min;

        if (hasAnchor && anchorValue >= min && anchorValue <= max) {
            double anchorRatio = valueToRatio(anchorValue, min, max, step, anchorValue, true);
            if (Math.abs(clamped - anchorRatio) <= BASELINE_SNAP_RATIO) {
                return anchorValue;
            }
        }

        double knee = computeKnee(min, max, step, anchorValue, hasAnchor);
        double raw;
        if (knee >= max - 1e-6) {
            raw = min + clamped * span;
        } else if (clamped <= PRACTICAL_TRACK_SPLIT) {
            raw = min + (clamped / PRACTICAL_TRACK_SPLIT) * (knee - min);
        } else {
            raw = knee + ((clamped - PRACTICAL_TRACK_SPLIT) / (1.0 - PRACTICAL_TRACK_SPLIT)) * (max - knee);
        }

        double safeStep = Math.max(0.01, Math.abs(step));
        double snapped = Math.round(raw / safeStep) * safeStep;
        return Math.round(Math.max(min, Math.min(max, snapped)) * 1000.0) / 1000.0;
    }
}

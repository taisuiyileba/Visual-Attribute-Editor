package com.vae.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CalibrationSliderMathTest {

    @Test
    void givesWideRangesPracticalPrecisionOnFirstThreeQuarters() {
        // Attack damage: 0..200, step 0.5, vanilla diamond sword baseline 7.0
        double ratio7 = CalibrationSliderMath.valueToRatio(7.0, 0.0, 200.0, 0.5, 7.0, true);
        double ratio12_5 = CalibrationSliderMath.valueToRatio(12.5, 0.0, 200.0, 0.5, 7.0, true);
        // Previously 7 -> 3.5% and 12.5 -> 6.25% (barely 2.75% gap!). Now comfortably spread out.
        assertTrue(ratio7 > 0.10 && ratio7 < 0.30, "Baseline 7 should sit cleanly in practical zone, got " + ratio7);
        assertTrue(ratio12_5 - ratio7 > 0.10, "5.5 damage jump should span >10% of track, got " + (ratio12_5 - ratio7));
        assertEquals(1.0, CalibrationSliderMath.valueToRatio(200.0, 0.0, 200.0, 0.5, 7.0, true), 1e-6);
    }

    @Test
    void staysPureLinearForCompactRanges() {
        // Armor 0..30, step 1.0 (30 steps <= 40 -> linear)
        assertEquals(30.0, CalibrationSliderMath.computeKnee(0.0, 30.0, 1.0, 8.0, true), 1e-6);
        assertEquals(0.5, CalibrationSliderMath.valueToRatio(15.0, 0.0, 30.0, 1.0, 8.0, true), 1e-6);
        assertEquals(15.0, CalibrationSliderMath.ratioToValue(0.5, 0.0, 30.0, 1.0, 8.0, true), 1e-6);
    }

    @Test
    void snapsGentlyToVanillaBaselineAnchor() {
        double anchorRatio = CalibrationSliderMath.valueToRatio(7.0, 0.0, 200.0, 0.5, 7.0, true);
        double slightlyOff = anchorRatio + 0.008;
        assertEquals(7.0, CalibrationSliderMath.ratioToValue(slightlyOff, 0.0, 200.0, 0.5, 7.0, true), 1e-6);
    }

    @Test
    void monotonicAcrossEntireTrack() {
        double prev = -Double.MAX_VALUE;
        for (int i = 0; i <= 100; i++) {
            double r = i / 100.0;
            double v = CalibrationSliderMath.ratioToValue(r, -18.0, 200.0, 2.0, 0.0, false);
            assertTrue(v >= prev, "Non-monotonic at ratio=" + r + ": " + v + " < " + prev);
            prev = v;
        }
        assertEquals(-18.0, CalibrationSliderMath.ratioToValue(0.0, -18.0, 200.0, 2.0, 0.0, false), 1e-6);
        assertEquals(200.0, CalibrationSliderMath.ratioToValue(1.0, -18.0, 200.0, 2.0, 0.0, false), 1e-6);
    }
}

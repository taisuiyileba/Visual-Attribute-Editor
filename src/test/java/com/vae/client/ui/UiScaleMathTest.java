package com.vae.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiScaleMathTest {

    @Test
    void matchesGuiScale4AcrossAllVanillaScalesOn1080p() {
        int fbW = 1920, fbH = 1080;
        float refAt4 = ScaledVaeScreen.computeScaleFor(4.0, fbW, fbH, fbW / 4, fbH / 4, "AUTO");
        double expectedPhys = 4.0 * refAt4; // 2.5
        assertEquals(2.5, expectedPhys, 0.001);

        for (int vanillaScale : new int[]{1, 2, 3, 4, 5}) {
            int guiW = (int) Math.ceil((double) fbW / vanillaScale);
            int guiH = (int) Math.ceil((double) fbH / vanillaScale);
            float uiScale = ScaledVaeScreen.computeScaleFor(vanillaScale, fbW, fbH, guiW, guiH, "AUTO");
            assertEquals(expectedPhys, vanillaScale * uiScale, 0.001, "Failed for vanillaScale=" + vanillaScale);
            assertEquals(768, (int) Math.floor(guiW / uiScale), 1);
            assertEquals(432, (int) Math.floor(guiH / uiScale), 1);
        }
    }

    @Test
    void matchesGuiScale4AcrossAllVanillaScalesOn1440pAnd720p() {
        int[][] resolutions = {{2560, 1440}, {1600, 900}, {1280, 720}, {854, 480}};
        for (int[] res : resolutions) {
            int fbW = res[0], fbH = res[1];
            float refAt4 = ScaledVaeScreen.computeScaleFor(4.0, fbW, fbH,
                    (int) Math.ceil(fbW / 4.0), (int) Math.ceil(fbH / 4.0), "AUTO");
            double expectedPhys = 4.0 * refAt4;
            for (int vanillaScale : new int[]{1, 2, 3, 4}) {
                int guiW = (int) Math.ceil((double) fbW / vanillaScale);
                int guiH = (int) Math.ceil((double) fbH / vanillaScale);
                float uiScale = ScaledVaeScreen.computeScaleFor(vanillaScale, fbW, fbH, guiW, guiH, "AUTO");
                assertEquals(expectedPhys, vanillaScale * uiScale, 0.02,
                        "Mismatch at " + fbW + "x" + fbH + " vanillaScale=" + vanillaScale);
            }
        }
    }
}

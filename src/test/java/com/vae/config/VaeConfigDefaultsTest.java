package com.vae.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class VaeConfigDefaultsTest {
    @Test
    void newInstallationsShareRulesAcrossWorldsByDefault() {
        assertTrue(VaeConfig.COMMON.useGlobalConfigStorage.getDefault());
    }
}

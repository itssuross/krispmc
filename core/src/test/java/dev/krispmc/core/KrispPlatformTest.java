package dev.krispmc.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KrispPlatformTest {

    @Test
    void acceptsMacOs26Arm64() {
        assertTrue(KrispPlatform.isSupportedHost("Mac OS X", "aarch64", "26.0"));
        assertTrue(KrispPlatform.isSupportedHost("Mac OS X", "arm64", "26.7.3"));
    }

    @Test
    void rejectsOlderMacOsOrNonArm64() {
        assertFalse(KrispPlatform.isSupportedHost("Mac OS X", "aarch64", "15.4"));
        assertFalse(KrispPlatform.isSupportedHost("Mac OS X", "x86_64", "26.0"));
        assertFalse(KrispPlatform.isSupportedHost("Linux", "aarch64", "26.0"));
        assertFalse(KrispPlatform.isSupportedHost("Mac OS X", "aarch64", ""));
    }
}

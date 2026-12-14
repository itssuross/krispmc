package dev.krispmc.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KrispNativeEnvTest {

    @Test
    void setenvGetenvUnsetenvRoundTrip() {
        String key = "KRISPMC_TEST_ENV_VAR";
        KrispNativeEnv.unsetenv(key);
        assertNull(KrispNativeEnv.getenv(key));

        KrispNativeEnv.setenv(key, "/tmp/kosmickrisp/libkosmickrisp_icd.json");
        assertEquals("/tmp/kosmickrisp/libkosmickrisp_icd.json", KrispNativeEnv.getenv(key));

        KrispNativeEnv.setenv(key, "/tmp/kosmickrisp/updated.json");
        assertEquals("/tmp/kosmickrisp/updated.json", KrispNativeEnv.getenv(key));

        KrispNativeEnv.unsetenv(key);
        assertNull(KrispNativeEnv.getenv(key));
    }
}

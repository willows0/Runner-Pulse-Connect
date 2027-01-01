package com.runnerpulse.connect;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class NativeHealthNonceRegistryTest {
    private final NativeHealthNonceRegistry registry = NativeHealthNonceRegistry.get();

    @Before
    public void clearRegistry() {
        registry.clear();
    }

    @Test
    public void nonceIsBoundToActionAndConsumedOnce() {
        long now = 1_000_000L;
        String nonce = registry.issue("sync", now);
        assertNotNull(nonce);
        assertFalse(registry.matches("steps", nonce, now));
        assertFalse(registry.consume("sync", "forged", now));
        assertTrue(registry.matches("sync", nonce, now));
        assertTrue(registry.consume("sync", nonce, now));
        assertFalse(registry.consume("sync", nonce, now));
    }

    @Test
    public void nonceExpires() {
        long now = 2_000_000L;
        String nonce = registry.issue("home", now);
        assertTrue(registry.matches("home", nonce, now + NativeHealthNonceRegistry.TTL_MS - 1));
        assertFalse(registry.matches("home", nonce, now + NativeHealthNonceRegistry.TTL_MS));
    }

    @Test
    public void issuingAgainRevokesPreviousNonce() {
        long now = 3_000_000L;
        String first = registry.issue("vitals", now);
        String second = registry.issue("vitals", now);
        assertFalse(registry.matches("vitals", first, now));
        assertTrue(registry.matches("vitals", second, now));
    }
}

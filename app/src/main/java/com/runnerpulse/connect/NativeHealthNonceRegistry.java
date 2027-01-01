package com.runnerpulse.connect;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One-use, short-lived capability linking a Health Connect request launched by
 * the trusted WebView to the result Intent delivered back to it.
 *
 * The registry is process-local on purpose. If Android kills the process, the
 * pending request is abandoned and the user can retry; an exported Activity
 * cannot resurrect it by forging result extras.
 */
final class NativeHealthNonceRegistry {
    static final String EXTRA_NONCE = "rp_health_nonce";
    static final long TTL_MS = 5L * 60L * 1000L;

    private static final NativeHealthNonceRegistry INSTANCE = new NativeHealthNonceRegistry();
    private final Map<String, Entry> pending = new HashMap<>();

    private static final class Entry {
        final String nonce;
        final long expiresAt;
        Entry(String nonce, long expiresAt) {
            this.nonce = nonce;
            this.expiresAt = expiresAt;
        }
    }

    private NativeHealthNonceRegistry() { }

    static NativeHealthNonceRegistry get() {
        return INSTANCE;
    }

    synchronized String issue(String action) {
        return issue(action, System.currentTimeMillis());
    }

    synchronized String issue(String action, long nowMs) {
        if (action == null || action.isEmpty()) return null;
        prune(nowMs);
        String nonce = UUID.randomUUID().toString();
        pending.put(action, new Entry(nonce, nowMs + TTL_MS));
        return nonce;
    }

    synchronized boolean matches(String action, String nonce) {
        return matches(action, nonce, System.currentTimeMillis());
    }

    synchronized boolean matches(String action, String nonce, long nowMs) {
        if (action == null || nonce == null) return false;
        prune(nowMs);
        Entry entry = pending.get(action);
        return entry != null && constantTimeEquals(entry.nonce, nonce);
    }

    synchronized boolean consume(String action, String nonce) {
        return consume(action, nonce, System.currentTimeMillis());
    }

    synchronized boolean consume(String action, String nonce, long nowMs) {
        if (!matches(action, nonce, nowMs)) return false;
        pending.remove(action);
        return true;
    }

    synchronized void revoke(String action) {
        if (action != null) pending.remove(action);
    }

    synchronized void clear() {
        pending.clear();
    }

    private void prune(long nowMs) {
        pending.entrySet().removeIf(entry -> entry.getValue().expiresAt <= nowMs);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null || expected.length() != actual.length()) return false;
        int difference = 0;
        for (int i = 0; i < expected.length(); i++) {
            difference |= expected.charAt(i) ^ actual.charAt(i);
        }
        return difference == 0;
    }
}

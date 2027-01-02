package com.runnerpulse.connect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NativeBridgeSecurityTest {
    private static final String ID =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    public void healthPayloadIsParsedAndReserialized() {
        String canonical = NativeBridgeSecurity.canonicalHealthPayload(
                "{\"error\":\"x\\\"};alert(1);//\"}");
        assertEquals("{\"error\":\"x\\\"};alert(1);//\"}", canonical);
    }

    @Test
    public void healthPayloadRejectsTrailingJavaScript() {
        assertNull(NativeBridgeSecurity.canonicalHealthPayload(
                "{\"records\":[]};alert(document.cookie);//"));
        assertNull(NativeBridgeSecurity.canonicalHealthPayload(
                "alert(document.cookie)"));
        assertNull(NativeBridgeSecurity.canonicalHealthPayload("[1,2,3]"));
        assertEquals("{\"records\":[]}", NativeBridgeSecurity.canonicalHealthPayload(
                "  {\"records\":[]} \n"));
    }

    @Test
    public void healthPayloadRejectsOversizedInput() {
        StringBuilder payload = new StringBuilder("{\"error\":\"");
        while (payload.length() <= NativeBridgeSecurity.MAX_HEALTH_PAYLOAD_CHARS) {
            payload.append('x');
        }
        payload.append("\"}");
        assertNull(NativeBridgeSecurity.canonicalHealthPayload(payload.toString()));
    }

    @Test
    public void notificationPathAcceptsOnlyGeneratedDestinations() {
        assertEquals("/index.html?weeklyCoach=1",
                NativeBridgeSecurity.canonicalNotificationPath("/index.html?weeklyCoach=1"));
        assertEquals("/index.html?community=1&social=chat&callId=" + ID + "&callAction=answer",
                NativeBridgeSecurity.canonicalNotificationPath(
                        "/index.html?callAction=answer&callId=" + ID
                                + "&social=chat&community=1"));
        assertEquals("/index.html?community=1&social=groups&group=" + ID
                        + "&groupCallId=" + ID + "&groupCallAction=answer",
                NativeBridgeSecurity.canonicalNotificationPath(
                        "/index.html?community=1&social=groups&group=" + ID
                                + "&groupCallId=" + ID + "&groupCallAction=answer"));
    }

    @Test
    public void notificationPathRejectsArbitraryOrEncodedDestinations() {
        assertNull(NativeBridgeSecurity.canonicalNotificationPath("/api/admin"));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "/index.html?community=1&redirect=https://example.invalid"));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "/index.html?community=1&community=1"));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "/index.html?community=1%26callId=" + ID));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "//example.invalid/index.html?community=1"));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "/index.html?community=1&callId=not-an-id"));
        assertNull(NativeBridgeSecurity.canonicalNotificationPath(
                "/index.html?community=1&callAction=answer"));
    }

    @Test
    public void bridgeActionsAreAllowlisted() {
        assertTrue(NativeBridgeSecurity.isBridgeAction("requestExerciseSync"));
        assertTrue(NativeBridgeSecurity.isBridgeAction("requestPushToken"));
        assertFalse(NativeBridgeSecurity.isBridgeAction("postMessage"));
        assertFalse(NativeBridgeSecurity.isBridgeAction("requestAnything"));
        assertFalse(NativeBridgeSecurity.isBridgeAction(null));
    }
}

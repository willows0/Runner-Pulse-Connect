package com.runnerpulse.connect;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pure validation helpers for data crossing Android Intent and WebMessage
 * boundaries. Nothing returned by this class is raw caller-controlled text
 * intended for JavaScript evaluation.
 */
final class NativeBridgeSecurity {
    static final int MAX_HEALTH_PAYLOAD_CHARS = 1_000_000;
    static final int MAX_NOTIFICATION_PATH_CHARS = 512;

    private static final Set<String> BRIDGE_ACTIONS = new HashSet<>(Arrays.asList(
            "shareActivityPng", "speakCoach", "speakCoachMale", "preparePhoneGps",
            "setPhoneGpsScreen", "speakCoachFixed", "stopCoachSpeech",
            "openCoachVoiceSettings", "startCoachConversation", "stopCoachConversation",
            "exportRunnerPulseFile", "requestSpeechInput", "openTestUpdate",
            "requestPushToken", "requestPushStatusToken", "requestPermissionStatus",
            "requestHealthAuthorization", "requestHealthRevocation", "requestSteps",
            "requestSamsungHomeHealth", "requestHomeHealth", "requestSleep",
            "requestVitals", "requestExerciseSync"));

    private NativeBridgeSecurity() { }

    static boolean isBridgeAction(String action) {
        return action != null && BRIDGE_ACTIONS.contains(action);
    }

    /**
     * Parses and re-serializes a Health Connect result. Re-serialization is
     * essential: a syntactically valid JSON prefix must never be concatenated
     * into evaluateJavascript together with caller-controlled trailing text.
     */
    static String canonicalHealthPayload(String payload) {
        if (payload == null || payload.isEmpty()
                || payload.length() > MAX_HEALTH_PAYLOAD_CHARS) return null;
        try {
            // JSONObject(String) alone ignores trailing text on Android, so
            // require the object to consume the whole payload (apart from
            // whitespace) before re-serializing it.
            JSONTokener tokener = new JSONTokener(payload);
            Object value = tokener.nextValue();
            if (!(value instanceof JSONObject) || tokener.nextClean() != 0) return null;
            return ((JSONObject) value).toString();
        } catch (JSONException | RuntimeException ignored) {
            return null;
        }
    }

    static JSONObject parseHealthPayload(String payload) {
        String canonical = canonicalHealthPayload(payload);
        if (canonical == null) return null;
        try {
            return new JSONObject(canonical);
        } catch (JSONException ignored) {
            return null;
        }
    }

    /**
     * Accepts only notification destinations Runner Pulse itself generates and
     * rebuilds the query from validated values. In particular, arbitrary
     * same-host paths, fragments, encoded separators, duplicate parameters and
     * unknown parameters are rejected instead of being navigated to.
     */
    static String canonicalNotificationPath(String path) {
        if (path == null || path.length() > MAX_NOTIFICATION_PATH_CHARS) return null;
        if ("/index.html?weeklyCoach=1".equals(path)
                || "/index.html?appUpdate=1".equals(path)
                || "/index.html?appUpdateTest=1".equals(path)) return path;
        if (!path.startsWith("/index.html?")) return null;

        String query = path.substring("/index.html?".length());
        if (query.isEmpty() || query.indexOf('#') >= 0 || query.indexOf('%') >= 0
                || query.indexOf('+') >= 0 || query.indexOf('\\') >= 0) return null;

        Map<String, String> values = new HashMap<>();
        for (String pair : query.split("&", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0 || equals != pair.lastIndexOf('=') || equals == pair.length() - 1) {
                return null;
            }
            String key = pair.substring(0, equals);
            String value = pair.substring(equals + 1);
            if (values.put(key, value) != null) return null;
        }

        if (!"1".equals(values.get("community"))) return null;
        Set<String> allowed = new HashSet<>(Arrays.asList(
                "community", "social", "callId", "group", "groupCallId", "notice",
                "callAction", "groupCallAction"));
        if (!allowed.containsAll(values.keySet())) return null;

        String social = values.get("social");
        if (social != null && !Arrays.asList("chat", "groups", "friends").contains(social)) {
            return null;
        }
        for (String idKey : Arrays.asList("callId", "group", "groupCallId", "notice")) {
            String id = values.get(idKey);
            if (id != null && !id.matches("[a-f0-9]{64}")) return null;
        }
        String callAction = values.get("callAction");
        if (callAction != null && !Arrays.asList("answer", "decline").contains(callAction)) {
            return null;
        }
        String groupCallAction = values.get("groupCallAction");
        if (groupCallAction != null && !"answer".equals(groupCallAction)) return null;
        if (callAction != null && values.get("callId") == null) return null;
        if (groupCallAction != null
                && (values.get("group") == null || values.get("groupCallId") == null)) return null;

        StringBuilder out = new StringBuilder("/index.html?community=1");
        append(out, "social", social);
        append(out, "callId", values.get("callId"));
        append(out, "group", values.get("group"));
        append(out, "groupCallId", values.get("groupCallId"));
        append(out, "notice", values.get("notice"));
        append(out, "callAction", callAction);
        append(out, "groupCallAction", groupCallAction);
        return out.toString();
    }

    private static void append(StringBuilder out, String key, String value) {
        if (value != null) out.append('&').append(key).append('=').append(value);
    }
}

package com.runnerpulse.connect;

/** Pure update policy; no network or Android dependencies. */
final class UpdatePolicy {
    static final String DOWNLOAD_PATH = "/runner-pulse.apk";
    static boolean validRelease(long installed, long offered, String name, String path) {
        return installed > 0 && offered > installed && offered <= 2100000000L
            && name != null && !name.trim().isEmpty() && name.length() <= 100
            && DOWNLOAD_PATH.equals(path);
    }
    static boolean shouldPrompt(long offered, long dismissedThisVisit, long cooldownUntil, long now) {
        return offered != dismissedThisVisit && now >= cooldownUntil;
    }
    private UpdatePolicy() {}
}

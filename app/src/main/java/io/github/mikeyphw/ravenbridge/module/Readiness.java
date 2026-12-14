package io.github.mikeyphw.ravenbridge.module;

/** Per-entry lifecycle guard. No Android objects or user data are retained. */
public final class Readiness {
    private static final String TARGET = "com.instagram.android";
    private boolean initialized;
    private boolean eligible;
    private boolean reported;

    public synchronized void moduleLoaded(int api, boolean systemServer, String process) {
        if (initialized) return;
        initialized = true;
        eligible = api >= 102 && !systemServer && TARGET.equals(process);
    }

    public synchronized boolean packageReady(String name, boolean firstPackage) {
        if (!eligible || reported || !firstPackage || !TARGET.equals(name)) return false;
        reported = true;
        return true;
    }
}

package io.github.mikeyphw.ravenbridge;

/** Explicit state boundary: package visibility is not hook or account compatibility. */
public final class FoundationStatus {
    public static final String TARGET = "com.instagram.android";
    public enum Presence { INSTALLED, NOT_VISIBLE, UNAVAILABLE }
    private final Presence presence;
    private final String version;

    private FoundationStatus(Presence presence, String version) {
        this.presence = presence;
        this.version = version;
    }
    public static FoundationStatus installed(String version) {
        String value = version == null ? "" : version.trim();
        return new FoundationStatus(Presence.INSTALLED, value);
    }
    public static FoundationStatus notVisible() {
        return new FoundationStatus(Presence.NOT_VISIBLE, "");
    }
    public static FoundationStatus unavailable() {
        return new FoundationStatus(Presence.UNAVAILABLE, "");
    }
    public Presence presence() { return presence; }
    public String version() { return version; }
    public boolean actionsAvailable() { return false; }
}

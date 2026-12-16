package io.github.mikeyphw.ravenbridge;

/** Bounded presentation-only configuration; no identifiers or native result inference. */
final class ConfigurationStatus {
    enum Appearance {
        SYSTEM, LIGHT, DARK;
        static Appearance parse(String value) {
            if ("LIGHT".equals(value)) return LIGHT;
            if ("DARK".equals(value)) return DARK;
            return SYSTEM;
        }
    }
    enum Trust { ABSENT_OR_UNSUPPORTED, NOT_APPROVED, IDENTITY_CHANGED, APPROVED }
    private ConfigurationStatus() { }

    static Trust trust(boolean valid, boolean approved, boolean enrolled) {
        if (!valid) return Trust.ABSENT_OR_UNSUPPORTED;
        if (approved) return Trust.APPROVED;
        return enrolled ? Trust.IDENTITY_CHANGED : Trust.NOT_APPROVED;
    }

    /** Fixed vocabulary only. No package version text, paths, pins, IDs or request data. */
    static String summary(FoundationStatus.Presence presence, Trust trust, int sdk, Appearance appearance) {
        return "RavenBridge RB10 diagnostic v1\n"
                + "Android API: " + sdk + "\n"
                + "Appearance: " + appearance.name() + "\n"
                + "Instagram package: " + presence.name() + "\n"
                + "Client signing approval: " + trust.name() + "\n"
                + "Protocol maximum: " + BridgeProtocol.MAX_VERSION + "\n"
                + "Native transport platform: " + (sdk >= 34 ? "SUPPORTED_PLATFORM_ONLY" : "UNSUPPORTED_PLATFORM") + "\n"
                + "Exact APK compatibility: NOT_VERIFIED_BY_SUMMARY\n"
                + "Module activation: UNKNOWN\n"
                + "Account binding: UNKNOWN\n"
                + "Native outcome: UNVERIFIED";
    }
}

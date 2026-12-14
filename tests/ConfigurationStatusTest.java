package io.github.mikeyphw.ravenbridge;

final class ConfigurationStatusTest {
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("configuration check " + checks);
    }
    public static void main(String[] args) {
        check(ConfigurationStatus.Appearance.parse(null) == ConfigurationStatus.Appearance.SYSTEM);
        check(ConfigurationStatus.Appearance.parse("SYSTEM") == ConfigurationStatus.Appearance.SYSTEM);
        check(ConfigurationStatus.Appearance.parse("LIGHT") == ConfigurationStatus.Appearance.LIGHT);
        check(ConfigurationStatus.Appearance.parse("DARK") == ConfigurationStatus.Appearance.DARK);
        for (String invalid : new String[]{"dark", "LIGHT ", "", "3", "account:123", "DARK\n"}) {
            check(ConfigurationStatus.Appearance.parse(invalid) == ConfigurationStatus.Appearance.SYSTEM);
        }
        for (boolean valid : new boolean[]{false,true}) {
            for (boolean approved : new boolean[]{false,true}) {
                for (boolean enrolled : new boolean[]{false,true}) {
                    ConfigurationStatus.Trust expected = !valid ? ConfigurationStatus.Trust.ABSENT_OR_UNSUPPORTED
                            : approved ? ConfigurationStatus.Trust.APPROVED
                            : enrolled ? ConfigurationStatus.Trust.IDENTITY_CHANGED : ConfigurationStatus.Trust.NOT_APPROVED;
                    check(ConfigurationStatus.trust(valid, approved, enrolled) == expected);
                }
            }
        }
        for (FoundationStatus.Presence presence : FoundationStatus.Presence.values()) {
            for (ConfigurationStatus.Trust trust : ConfigurationStatus.Trust.values()) {
                for (ConfigurationStatus.Appearance appearance : ConfigurationStatus.Appearance.values()) {
                    for (int sdk : new int[]{26,27,33,34,35,36}) {
                        String report = ConfigurationStatus.summary(presence, trust, sdk, appearance);
                        check(report.contains("Android API: " + sdk + "\n"));
                        check(report.contains("Instagram package: " + presence.name()));
                        check(report.contains("Client signing approval: " + trust.name()));
                        check(report.contains("Appearance: " + appearance.name()));
                        check(report.contains("Protocol maximum: 6"));
                        check(report.contains("Native transport platform: " + (sdk >= 34 ? "SUPPORTED_PLATFORM_ONLY" : "UNSUPPORTED_PLATFORM")));
                        check(report.contains("Exact APK compatibility: NOT_VERIFIED_BY_SUMMARY"));
                        check(report.contains("Module activation: UNKNOWN"));
                        check(report.contains("Account binding: UNKNOWN"));
                        check(report.endsWith("Native outcome: UNVERIFIED"));
                        check(report.split("\n").length == 11 && report.length() < 512);
                    }
                }
            }
        }
        System.out.println("RB10 configuration assertions: " + checks);
    }
}

package io.github.mikeyphw.ravenbridge;
public final class FoundationStatusTest {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) {
        check(FoundationStatus.TARGET.equals("com.instagram.android"));
        check(FoundationStatus.installed(" 455.0 ").version().equals("455.0"));
        check(FoundationStatus.installed(null).version().isEmpty());
        check(FoundationStatus.installed("").presence() == FoundationStatus.Presence.INSTALLED);
        check(FoundationStatus.notVisible().presence() == FoundationStatus.Presence.NOT_VISIBLE);
        check(FoundationStatus.unavailable().presence() == FoundationStatus.Presence.UNAVAILABLE);
        for (FoundationStatus s : new FoundationStatus[] { FoundationStatus.installed("1"), FoundationStatus.notVisible(), FoundationStatus.unavailable() }) check(!s.actionsAvailable());
        System.out.println("FoundationStatus: 9 assertions PASS");
    }
}

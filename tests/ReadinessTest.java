package io.github.mikeyphw.ravenbridge.module;

public final class ReadinessTest {
    private static int checks;
    private static final String IG = "com.instagram.android";
    private static void expect(boolean value) {
        if (!value) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
    public static void main(String[] args) throws InterruptedException {
        Readiness r = new Readiness();
        expect(!r.packageReady(IG, true));
        r.moduleLoaded(102, false, IG);
        expect(!r.packageReady("other", true));
        expect(!r.packageReady(IG, false));
        expect(r.packageReady(IG, true));
        expect(!r.packageReady(IG, true));
        for (String process : new String[] {null, "android", IG + ":service", IG + ".fake"}) {
            r = new Readiness(); r.moduleLoaded(102, false, process);
            expect(!r.packageReady(IG, true));
        }
        r = new Readiness(); r.moduleLoaded(101, false, IG);
        expect(!r.packageReady(IG, true));
        r.moduleLoaded(102, false, IG); expect(!r.packageReady(IG, true));
        r = new Readiness(); r.moduleLoaded(102, true, IG); expect(!r.packageReady(IG, true));
        r = new Readiness(); r.moduleLoaded(103, false, IG); expect(r.packageReady(IG, true));
        Readiness shared = new Readiness(); shared.moduleLoaded(102, false, IG);
        java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
        Thread[] threads = new Thread[16];
        for (int i=0; i<threads.length; i++) { threads[i] = new Thread(() -> { if (shared.packageReady(IG, true)) count.incrementAndGet(); }); threads[i].start(); }
        for (Thread t : threads) t.join();
        expect(count.get() == 1);
        System.out.println("Readiness: " + checks + " assertions PASS");
    }
}

package io.github.mikeyphw.ravenbridge;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Exercises the exact production scanner without Android, network, or private account fixtures. */
public final class NavigationDiscoveryTest {
    private static int count;
    private static final String TARGET = NavigationDiscovery.TARGET;
    private static final String CERT = NavigationDiscovery.sha256("fixture signer".getBytes(StandardCharsets.UTF_8));
    private static final String BASE_SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        count++;
    }

    private static class Fixture implements NavigationDiscovery.Provider {
        final Path base;
        final Path split;
        String version = "455.0.0.8.72";
        String pkg = TARGET;
        String cert = CERT;
        long code = 455;
        long updated = 1;
        int calls;
        boolean reorder;
        boolean duplicate;
        boolean omitBase;
        boolean noSigner;
        boolean vanish;
        List<NavigationDiscovery.Candidate> matches = new ArrayList<>();
        Fixture(Path root) throws IOException {
            base = root.resolve("private-path-base.apk");
            split = root.resolve("private-path-split.apk");
            Files.write(base, "abc".getBytes(StandardCharsets.UTF_8));
            Files.write(split, "split fixture".getBytes(StandardCharsets.UTF_8));
        }
        @Override public NavigationDiscovery.Snapshot snapshot() throws IOException, NavigationDiscovery.Failure {
            calls++;
            if (vanish) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.NOT_VISIBLE);
            List<NavigationDiscovery.Part> parts = new ArrayList<>();
            if (!omitBase) parts.add(new NavigationDiscovery.Part("base.apk", base));
            parts.add(new NavigationDiscovery.Part("split_config.arm64_v8a.apk", split));
            if (duplicate) parts.add(new NavigationDiscovery.Part("base.apk", split));
            if (reorder && calls % 2 == 0) Collections.reverse(parts);
            return new NavigationDiscovery.Snapshot(pkg, version, code, updated,
                    noSigner ? Collections.emptyList() : Collections.singletonList(cert), parts);
        }
        @Override public List<NavigationDiscovery.Candidate> candidates() throws IOException, NavigationDiscovery.Failure {
            return matches;
        }
    }

    private static NavigationDiscovery.Candidate row(NavigationDiscovery.Kind kind, String name) {
        return new NavigationDiscovery.Candidate(kind, TARGET, name, true, true, false);
    }
    private static void failed(NavigationDiscovery.Provider provider, NavigationDiscovery.Status status, String label) {
        NavigationDiscovery.Report r = NavigationDiscovery.scan(provider);
        check(r.status() == status, label + " status: " + r.status());
        check(!r.hasEvidence() && r.text().isEmpty() && !r.actionsAvailable(), label + " fail closed");
    }
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Fixture f = new Fixture(root);
        f.matches.add(row(NavigationDiscovery.Kind.HTTPS_INBOX, "com.instagram.FixtureActivity"));
        f.matches.add(row(NavigationDiscovery.Kind.DECLARED_NAME_HINT, "com.instagram.direct.FixtureThreadActivity"));
        f.matches.add(f.matches.get(0));
        f.reorder = true;
        NavigationDiscovery.Report r = NavigationDiscovery.scan(f);
        check(r.status() == NavigationDiscovery.Status.CANDIDATES_ONLY, "candidate status");
        check(r.hasEvidence() && !r.actionsAvailable(), "candidate never actionable");
        check(r.text().contains(BASE_SHA) && r.text().contains(CERT), "actual APK and signer digests");
        check(r.text().contains("Candidate count: 2") && r.text().contains("455.0.0.8.72"), "deduplicated and version-bound");
        check(!r.text().contains("private-path") && !r.text().contains(root.toString()), "no local paths");
        String first = r.text();
        Collections.reverse(f.matches);
        check(first.equals(NavigationDiscovery.scan(f).text()), "deterministic sorting and fingerprint");
        f.matches.clear();
        r = NavigationDiscovery.scan(f);
        check(r.status() == NavigationDiscovery.Status.NO_CANDIDATES && r.hasEvidence(), "empty resolver evidence");
        check(!r.actionsAvailable() && r.text().contains("Candidate count: 0"), "empty route not enabled");
        f.matches.add(row(NavigationDiscovery.Kind.SCHEME_INBOX_HYPOTHESIS, "com.instagram.FixtureActivity"));
        check(NavigationDiscovery.scan(f).text().contains("SCHEME_INBOX_HYPOTHESIS"), "hypothesis explicitly distinguished");
        f.matches.add(new NavigationDiscovery.Candidate(NavigationDiscovery.Kind.SCHEME_INBOX_HYPOTHESIS,
                TARGET, "com.instagram.FixtureActivity", false, true, false));
        failed(f, NavigationDiscovery.Status.STALE, "contradictory metadata");
        f.matches.clear();
        f.vanish = true;
        failed(f, NavigationDiscovery.Status.NOT_VISIBLE, "not visible");
        f.vanish = false;
        f.pkg = "other.package";
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "foreign package");
        f.pkg = TARGET;
        f.noSigner = true;
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "missing signer");
        f.noSigner = false;
        f.version = "unsafe\nreport injection";
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "unsafe version");
        f.version = "455";
        f.duplicate = true;
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "duplicate archive");
        f.duplicate = false;
        f.omitBase = true;
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "missing base");
        f.omitBase = false;
        f.code = 0;
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "invalid version code");
        f.code = 455;
        f.cert = "not a fingerprint";
        failed(f, NavigationDiscovery.Status.UNAVAILABLE, "invalid signer digest");
        f.cert = CERT;
        for (int i = 0; i <= NavigationDiscovery.MAX_CANDIDATES; i++) f.matches.add(row(NavigationDiscovery.Kind.HTTPS_INBOX, "Fixture" + i));
        failed(f, NavigationDiscovery.Status.LIMIT, "bounded candidate roster");
        f.matches.clear();
        Thread.currentThread().interrupt();
        failed(f, NavigationDiscovery.Status.CANCELLED, "cancelled before scan");
        check(Thread.interrupted(), "interrupt retained");
        Fixture stale = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() {
                updated++;
                return matches;
            }
        };
        failed(stale, NavigationDiscovery.Status.STALE, "package replacement");
        Fixture changed = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() throws IOException {
                Files.write(split, new byte[] {1, 2, 3, 4, 5});
                Files.setLastModifiedTime(split, FileTime.fromMillis(System.currentTimeMillis() + 1000));
                return matches;
            }
        };
        failed(changed, NavigationDiscovery.Status.STALE, "split changed");
        Fixture interrupted = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() {
                Thread.currentThread().interrupt();
                return matches;
            }
        };
        failed(interrupted, NavigationDiscovery.Status.CANCELLED, "cancelled during scan");
        check(Thread.interrupted(), "interrupt not swallowed");
        Fixture denied = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() { throw new SecurityException("private detail"); }
        };
        failed(denied, NavigationDiscovery.Status.UNAVAILABLE, "denied metadata");
        Fixture missing = new Fixture(root);
        Files.delete(missing.split);
        failed(missing, NavigationDiscovery.Status.UNAVAILABLE, "unreadable split");
        Files.createSymbolicLink(missing.split, missing.base);
        failed(missing, NavigationDiscovery.Status.UNAVAILABLE, "symlink archive refused");
        Files.delete(missing.split);
        Fixture foreign = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() {
                return Arrays.asList(new NavigationDiscovery.Candidate(NavigationDiscovery.Kind.HTTPS_INBOX,
                        "foreign", "ForeignActivity", true, true, false));
            }
        };
        failed(foreign, NavigationDiscovery.Status.UNAVAILABLE, "foreign candidate");
        Fixture absentList = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() { return null; }
        };
        failed(absentList, NavigationDiscovery.Status.UNAVAILABLE, "missing candidate roster");
        Fixture brokenProvider = new Fixture(root) {
            @Override public List<NavigationDiscovery.Candidate> candidates() { throw new IllegalStateException("binder unavailable"); }
        };
        failed(brokenProvider, NavigationDiscovery.Status.UNAVAILABLE, "provider runtime failure");
        Fixture large = new Fixture(root);
        try (RandomAccessFile sparse = new RandomAccessFile(large.base.toFile(), "rw")) {
            sparse.setLength(NavigationDiscovery.MAX_BYTES + 1);
        }
        failed(large, NavigationDiscovery.Status.LIMIT, "archive byte budget");
        Fixture partsLimit = new Fixture(root) {
            @Override public NavigationDiscovery.Snapshot snapshot() throws IOException, NavigationDiscovery.Failure {
                return new NavigationDiscovery.Snapshot(TARGET, version, code, updated, Collections.singletonList(cert),
                        Collections.nCopies(NavigationDiscovery.MAX_PARTS + 1, new NavigationDiscovery.Part("base.apk", base)));
            }
        };
        failed(partsLimit, NavigationDiscovery.Status.LIMIT, "archive count budget");
        Fixture different = new Fixture(root);
        String identityBefore = NavigationDiscovery.scan(different).text().split("\n")[3];
        Files.write(different.split, "changed".getBytes(StandardCharsets.UTF_8));
        String identityAfter = NavigationDiscovery.scan(different).text().split("\n")[3];
        check(identityBefore.startsWith("APK-set identity SHA-256:") && !identityBefore.equals(identityAfter), "split changes fingerprint at same version");
        check(NavigationDiscovery.nameHint("com.instagram.direct.FragmentHostActivity"), "direct name hint");
        check(NavigationDiscovery.nameHint("X.MessageThreadActivity"), "thread name hint");
        check(!NavigationDiscovery.nameHint("com.instagram.feed.FeedActivity") && !NavigationDiscovery.nameHint(null), "unrelated names excluded");
        System.out.println("NavigationDiscovery: " + count + " assertions PASS");
    }
}

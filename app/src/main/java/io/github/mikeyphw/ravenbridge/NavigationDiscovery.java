package io.github.mikeyphw.ravenbridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/** Read-only, version-bound navigation evidence. A candidate is never an action authorization. */
public final class NavigationDiscovery {
    public static final String TARGET = FoundationStatus.TARGET;
    public static final String HTTPS_INBOX = "https://www.instagram.com/direct/inbox/";
    public static final String SCHEME_INBOX = "instagram://direct-inbox";
    static final int MAX_PARTS = 128;
    static final int MAX_CANDIDATES = 256;
    static final long MAX_BYTES = 4L * 1024 * 1024 * 1024;
    private static final long MAX_NANOS = TimeUnit.MINUTES.toNanos(3);

    public enum Status { CANDIDATES_ONLY, NO_CANDIDATES, NOT_VISIBLE, UNAVAILABLE, STALE, CANCELLED, LIMIT }
    public enum Kind { HTTPS_INBOX, SCHEME_INBOX_HYPOTHESIS, DECLARED_NAME_HINT }

    public static final class Failure extends Exception {
        private static final long serialVersionUID = 1L;
        final Status status;
        public Failure(Status status) {
            super(status.name());
            if (status == Status.CANDIDATES_ONLY || status == Status.NO_CANDIDATES) {
                throw new IllegalArgumentException("Success is not a failure");
            }
            this.status = status;
        }
    }

    public interface Provider {
        Snapshot snapshot() throws IOException, Failure;
        List<Candidate> candidates() throws IOException, Failure;
    }

    /** Local archive metadata is never printed or retained after the scan. */
    public static final class Part {
        final String label;
        final Path path;
        final BasicFileAttributes attrs;
        public Part(String label, Path path) throws IOException {
            this.label = checked(label, "[A-Za-z0-9_.-]{1,180}");
            this.path = Objects.requireNonNull(path).toAbsolutePath().normalize();
            attrs = attributes(this.path);
            if (!attrs.isRegularFile() || attrs.size() <= 0) throw new IOException("Invalid archive");
        }
        boolean same(Part other) {
            return label.equals(other.label) && path.equals(other.path) && sameAttributes(attrs, other.attrs);
        }
    }

    public static final class Snapshot {
        final String version;
        final long versionCode;
        final long updated;
        final List<String> signers;
        final List<Part> parts;
        public Snapshot(String packageName, String version, long versionCode, long updated,
                        List<String> signers, List<Part> parts) throws Failure {
            if (!TARGET.equals(packageName)) throw new Failure(Status.UNAVAILABLE);
            this.version = checked(version, "[A-Za-z0-9_.+ -]{1,128}");
            if (versionCode <= 0 || updated <= 0 || signers == null || signers.isEmpty()
                    || signers.size() > 16 || parts == null || parts.isEmpty()) throw new Failure(Status.UNAVAILABLE);
            if (parts.size() > MAX_PARTS) throw new Failure(Status.LIMIT);
            this.versionCode = versionCode;
            this.updated = updated;
            ArrayList<String> certs = new ArrayList<>();
            for (String signer : signers) certs.add(checked(signer, "[0-9a-f]{64}"));
            Collections.sort(certs);
            if (new HashSet<>(certs).size() != certs.size()) throw new Failure(Status.UNAVAILABLE);
            this.signers = Collections.unmodifiableList(certs);
            ArrayList<Part> ordered = new ArrayList<>(parts);
            ordered.sort(Comparator.comparing(part -> part.label));
            HashSet<String> labels = new HashSet<>();
            HashSet<Path> paths = new HashSet<>();
            long size = 0;
            for (Part part : ordered) {
                if (!labels.add(part.label) || !paths.add(part.path)) throw new Failure(Status.UNAVAILABLE);
                if (part.attrs.size() > MAX_BYTES - size) throw new Failure(Status.LIMIT);
                size += part.attrs.size();
            }
            if (!labels.contains("base.apk")) throw new Failure(Status.UNAVAILABLE);
            this.parts = Collections.unmodifiableList(ordered);
        }
        boolean same(Snapshot other) {
            if (!version.equals(other.version) || versionCode != other.versionCode || updated != other.updated
                    || !signers.equals(other.signers) || parts.size() != other.parts.size()) return false;
            for (int i = 0; i < parts.size(); i++) if (!parts.get(i).same(other.parts.get(i))) return false;
            return true;
        }
    }

    public static final class Candidate {
        final Kind kind;
        final String name;
        final boolean exported;
        final boolean declaredEnabled;
        final boolean permissionRequired;
        public Candidate(Kind kind, String packageName, String name, boolean exported,
                         boolean declaredEnabled, boolean permissionRequired) {
            if (!TARGET.equals(packageName)) throw new IllegalArgumentException("Foreign component");
            this.kind = Objects.requireNonNull(kind);
            this.name = checked(name, "[A-Za-z0-9_.$]{1,220}");
            this.exported = exported;
            this.declaredEnabled = declaredEnabled;
            this.permissionRequired = permissionRequired;
        }
        String key() { return kind.name() + ":" + name; }
        String line() {
            return kind.name() + " " + name + " exported=" + exported
                    + " declaredEnabled=" + declaredEnabled + " permissionRequired=" + permissionRequired;
        }
    }

    public static final class Report {
        private final Status status;
        private final String text;
        private Report(Status status, String text) { this.status = status; this.text = text; }
        public Status status() { return status; }
        public String text() { return text; }
        public boolean hasEvidence() { return status == Status.CANDIDATES_ONLY || status == Status.NO_CANDIDATES; }
        public boolean actionsAvailable() { return false; }
    }

    public static boolean nameHint(String name) {
        if (name == null) return false;
        String s = name.toLowerCase(Locale.ROOT);
        return s.contains(".direct.") || s.contains("directinbox") || s.contains("directthread")
                || s.contains("inbox") || s.contains("messagethread") || s.contains("threadactivity");
    }

    public static String sha256(byte[] bytes) { return hex(digest().digest(bytes)); }

    public static Report scan(Provider provider) {
        long started = System.nanoTime();
        try {
            check(started);
            Snapshot before = provider.snapshot();
            StringBuilder identity = new StringBuilder(TARGET).append('\n').append(before.version).append('\n')
                    .append(before.versionCode).append('\n');
            for (String signer : before.signers) identity.append("signer sha256=").append(signer).append('\n');
            for (Part part : before.parts) {
                identity.append(part.label).append(" size=").append(part.attrs.size()).append(" sha256=")
                        .append(hashPart(part, started)).append('\n');
            }
            List<Candidate> candidates = provider.candidates();
            if (candidates == null) throw new Failure(Status.UNAVAILABLE);
            if (candidates.size() > MAX_CANDIDATES) throw new Failure(Status.LIMIT);
            TreeMap<String, String> rows = new TreeMap<>();
            for (Candidate candidate : candidates) {
                check(started);
                String prior = rows.putIfAbsent(candidate.key(), candidate.line());
                if (prior != null && !prior.equals(candidate.line())) throw new Failure(Status.STALE);
            }
            check(started);
            if (!before.same(provider.snapshot())) throw new Failure(Status.STALE);
            check(started);
            String fingerprint = sha256(identity.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder report = new StringBuilder("RB02 navigation evidence v1\n")
                    .append("Target package name only; publisher and live route not verified.\n")
                    .append("Version-bound snapshot; actions unavailable.\n")
                    .append("APK-set identity SHA-256: ").append(fingerprint).append('\n')
                    .append(identity).append("Package update time (ms): ").append(before.updated).append('\n')
                    .append("Fixed probes: ").append(HTTPS_INBOX).append(" ; ").append(SCHEME_INBOX)
                    .append(" (scheme hypothesis)\n")
                    .append("Candidate count: ").append(rows.size()).append('\n');
            for (String row : rows.values()) report.append(row).append('\n');
            report.append("Declared names and intent matches are hints, not proof of inbox/thread routing.\n")
                    .append("No launch, private method call, account access, hook, or message/media read performed.");
            return new Report(rows.isEmpty() ? Status.NO_CANDIDATES : Status.CANDIDATES_ONLY, report.toString());
        } catch (Failure e) {
            return new Report(e.status, "");
        } catch (IOException | RuntimeException e) {
            return new Report(Thread.currentThread().isInterrupted() ? Status.CANCELLED : Status.UNAVAILABLE, "");
        }
    }

    private static String hashPart(Part part, long started) throws IOException, Failure {
        check(started);
        if (!sameAttributes(part.attrs, attributes(part.path))) throw new Failure(Status.STALE);
        MessageDigest digest = digest();
        long size = 0;
        byte[] buffer = new byte[128 * 1024];
        try (InputStream input = Files.newInputStream(part.path, LinkOption.NOFOLLOW_LINKS)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                check(started);
                if (count <= 0 || count > part.attrs.size() - size) throw new Failure(Status.STALE);
                digest.update(buffer, 0, count);
                size += count;
            }
        }
        if (size != part.attrs.size() || !sameAttributes(part.attrs, attributes(part.path))) throw new Failure(Status.STALE);
        return hex(digest.digest());
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }
    private static boolean sameAttributes(BasicFileAttributes a, BasicFileAttributes b) {
        return b.isRegularFile() && a.size() == b.size() && a.lastModifiedTime().equals(b.lastModifiedTime())
                && Objects.equals(a.fileKey(), b.fileKey());
    }
    private static void check(long started) throws Failure {
        if (Thread.currentThread().isInterrupted()) throw new Failure(Status.CANCELLED);
        if (System.nanoTime() - started > MAX_NANOS) throw new Failure(Status.LIMIT);
    }
    private static String checked(String value, String regex) {
        if (value == null || !value.matches(regex)) throw new IllegalArgumentException("Invalid metadata");
        return value;
    }
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }
    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        String digits = "0123456789abcdef";
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 255;
            result[i * 2] = digits.charAt(v >>> 4);
            result[i * 2 + 1] = digits.charAt(v & 15);
        }
        return new String(result);
    }
    private NavigationDiscovery() { }
}

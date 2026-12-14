package io.github.mikeyphw.ravenbridge;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;

/** Ephemeral, single-use existing-thread requests. Never persist or log identifiers. */
public final class ChatRequest {
    public static final String ACTION = "io.github.mikeyphw.ravenbridge.OPEN_EXISTING_CHAT";
    /** Distinct action prevents a new media request from becoming an old chat request. */
    public static final String MEDIA_HANDOFF_ACTION = "io.github.mikeyphw.ravenbridge.REVIEW_TEMPORARY_MEDIA";
    public static final String REPLAY_HANDOFF_ACTION = "io.github.mikeyphw.ravenbridge.REVIEW_NATIVE_REPLAY";
    public static final String COMPOSER_HANDOFF_ACTION = "io.github.mikeyphw.ravenbridge.REVIEW_NATIVE_COMPOSER";
    public static final String PERMISSION = "io.github.mikeyphw.ravenbridge.permission.NATIVE_NAVIGATION";
    public static final String COMPANION = "io.github.mikeyphw.ravenbridge";
    public static final String TARGET = "com.instagram.android";
    public static final long TTL = 90_000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    public final String account, thread, message, nonce;
    public final long issued;
    public enum Kind { NAVIGATION, MEDIA_HANDOFF, REPLAY_HANDOFF, COMPOSER_HANDOFF }
    public final Kind kind;
    public final boolean mediaHandoff, replayHandoff, composerHandoff;
    private ChatRequest(String account, String thread, String message, String nonce, long issued, Kind kind) {
        this.account = account; this.thread = thread; this.message = message; this.nonce = nonce; this.issued = issued;
        this.kind = kind;
        this.mediaHandoff = kind == Kind.MEDIA_HANDOFF;
        this.replayHandoff = kind == Kind.REPLAY_HANDOFF;
        this.composerHandoff = kind == Kind.COMPOSER_HANDOFF;
    }
    public static boolean accountValid(String s) { return s != null && s.matches("[1-9][0-9]{0,31}"); }
    public static boolean threadValid(String s) { return s != null && s.matches("[1-9][0-9]{0,127}"); }
    /** Canonical native decimal message item ID only; no OTID, local UUID or opaque GraphQL fallback. */
    public static boolean messageValid(String s) { return s != null && s.matches("[1-9][0-9]{0,127}"); }
    public static ChatRequest create(String account, String thread, long now) {
        return createInternal(account, thread, null, now, Kind.NAVIGATION);
    }
    public static ChatRequest createMessage(String account, String thread, String message, long now) {
        return messageValid(message) ? createInternal(account, thread, message, now, Kind.NAVIGATION) : null;
    }
    /** Only an explicit, user-controlled native handoff; no direct viewer or replay capability. */
    public static ChatRequest createMediaHandoff(String account, String thread, String message, long now) {
        return messageValid(message) ? createInternal(account, thread, message, now, Kind.MEDIA_HANDOFF) : null;
    }
    /** Replay handoff locates the item only; Instagram alone decides whether a replay is available. */
    public static ChatRequest createReplayHandoff(String account, String thread, String message, long now) {
        return messageValid(message) ? createInternal(account, thread, message, now, Kind.REPLAY_HANDOFF) : null;
    }
    /** Composer handoff carries no text or attachment; the user composes in the native conversation. */
    public static ChatRequest createComposerHandoff(String account, String thread, long now) {
        return createInternal(account, thread, null, now, Kind.COMPOSER_HANDOFF);
    }
    public boolean itemHandoff() { return mediaHandoff || replayHandoff; }
    public String broadcastAction() {
        switch (kind) {
            case MEDIA_HANDOFF: return MEDIA_HANDOFF_ACTION;
            case REPLAY_HANDOFF: return REPLAY_HANDOFF_ACTION;
            case COMPOSER_HANDOFF: return COMPOSER_HANDOFF_ACTION;
            default: return ACTION;
        }
    }
    private static ChatRequest createInternal(String account, String thread, String message, long now, Kind kind) {
        byte[] bytes = new byte[16]; RANDOM.nextBytes(bytes);
        StringBuilder nonce = new StringBuilder(32);
        for (byte value : bytes) { nonce.append(Character.forDigit((value >> 4) & 15, 16)); nonce.append(Character.forDigit(value & 15, 16)); }
        return parseInternal(account, thread, message, nonce.toString(), now, now, kind);
    }
    public static ChatRequest parse(String account, String thread, String nonce, long issued, long now) {
        return parseInternal(account, thread, null, nonce, issued, now, Kind.NAVIGATION);
    }
    public static ChatRequest parseMessage(String account, String thread, String message, String nonce, long issued, long now) {
        return messageValid(message) ? parseInternal(account, thread, message, nonce, issued, now, Kind.NAVIGATION) : null;
    }
    public static ChatRequest parseMediaHandoff(String account, String thread, String message, String nonce, long issued, long now) {
        return messageValid(message) ? parseInternal(account, thread, message, nonce, issued, now, Kind.MEDIA_HANDOFF) : null;
    }
    public static ChatRequest parseReplayHandoff(String account, String thread, String message, String nonce, long issued, long now) {
        return messageValid(message) ? parseInternal(account, thread, message, nonce, issued, now, Kind.REPLAY_HANDOFF) : null;
    }
    public static ChatRequest parseComposerHandoff(String account, String thread, String nonce, long issued, long now) {
        return parseInternal(account, thread, null, nonce, issued, now, Kind.COMPOSER_HANDOFF);
    }
    private static ChatRequest parseInternal(String account, String thread, String message, String nonce, long issued, long now, Kind kind) {
        if (!accountValid(account) || !threadValid(thread) || nonce == null || !nonce.matches("[0-9a-f]{32}")) return null;
        if (kind == null || ((kind == Kind.MEDIA_HANDOFF || kind == Kind.REPLAY_HANDOFF) && !messageValid(message))
                || (kind == Kind.COMPOSER_HANDOFF && message != null)) return null;
        ChatRequest result = new ChatRequest(account, thread, message, nonce, issued, kind);
        return result.fresh(now) ? result : null;
    }
    public boolean fresh(long now) { return issued >= 0 && issued <= Long.MAX_VALUE - TTL && now >= issued && now - issued <= TTL; }
    public boolean matches(String activeAccount, long now) { return fresh(now) && account.equals(activeAccount); }
    public static final class ReplayGate {
        private final Map<String, Long> consumed = new LinkedHashMap<>();
        public synchronized boolean admit(ChatRequest request, long now) {
            Iterator<Long> expiry = consumed.values().iterator();
            while (expiry.hasNext()) if (expiry.next() < now) expiry.remove();
            if (request == null || !request.fresh(now) || consumed.containsKey(request.nonce) || consumed.size() >= 64) return false;
            consumed.put(request.nonce, request.issued + TTL);
            return true;
        }
    }
}

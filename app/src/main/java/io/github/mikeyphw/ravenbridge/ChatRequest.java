package io.github.mikeyphw.ravenbridge;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;

/** Ephemeral, single-use existing-thread requests. Never persist or log identifiers. */
public final class ChatRequest {
    public static final String ACTION = "io.github.mikeyphw.ravenbridge.OPEN_EXISTING_CHAT";
    public static final String PERMISSION = "io.github.mikeyphw.ravenbridge.permission.NATIVE_NAVIGATION";
    public static final String COMPANION = "io.github.mikeyphw.ravenbridge";
    public static final String TARGET = "com.instagram.android";
    public static final long TTL = 90_000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    public final String account, thread, message, nonce;
    public final long issued;
    private ChatRequest(String account, String thread, String message, String nonce, long issued) {
        this.account = account; this.thread = thread; this.message = message; this.nonce = nonce; this.issued = issued;
    }
    public static boolean accountValid(String s) { return s != null && s.matches("[1-9][0-9]{0,31}"); }
    public static boolean threadValid(String s) { return s != null && s.matches("[1-9][0-9]{0,127}"); }
    /** Canonical native decimal message item ID only; no OTID, local UUID or opaque GraphQL fallback. */
    public static boolean messageValid(String s) { return s != null && s.matches("[1-9][0-9]{0,127}"); }
    public static ChatRequest create(String account, String thread, long now) {
        return createInternal(account, thread, null, now);
    }
    public static ChatRequest createMessage(String account, String thread, String message, long now) {
        return messageValid(message) ? createInternal(account, thread, message, now) : null;
    }
    private static ChatRequest createInternal(String account, String thread, String message, long now) {
        byte[] bytes = new byte[16]; RANDOM.nextBytes(bytes);
        StringBuilder nonce = new StringBuilder(32);
        for (byte value : bytes) { nonce.append(Character.forDigit((value >> 4) & 15, 16)); nonce.append(Character.forDigit(value & 15, 16)); }
        return parseInternal(account, thread, message, nonce.toString(), now, now);
    }
    public static ChatRequest parse(String account, String thread, String nonce, long issued, long now) {
        return parseInternal(account, thread, null, nonce, issued, now);
    }
    public static ChatRequest parseMessage(String account, String thread, String message, String nonce, long issued, long now) {
        return messageValid(message) ? parseInternal(account, thread, message, nonce, issued, now) : null;
    }
    private static ChatRequest parseInternal(String account, String thread, String message, String nonce, long issued, long now) {
        if (!accountValid(account) || !threadValid(thread) || nonce == null || !nonce.matches("[0-9a-f]{32}")) return null;
        ChatRequest result = new ChatRequest(account, thread, message, nonce, issued);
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

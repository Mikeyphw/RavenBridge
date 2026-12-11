package io.github.mikeyphw.ravenbridge;

import android.os.SystemClock;

/** A single process-local pending request; no overwrite, persistence, or implicit action. */
final class ChatQueue {
    static final class Pending {
        final ChatRequest request;
        final int uid;
        Pending(ChatRequest request, int uid) { this.request = request; this.uid = uid; }
    }
    private static Pending pending;
    private ChatQueue() { }
    static synchronized boolean offer(ChatRequest request, int uid) {
        if (request == null || peek() != null) return false;
        pending = new Pending(request, uid);
        return true;
    }
    static synchronized Pending peek() {
        if (pending != null && !pending.request.fresh(SystemClock.elapsedRealtime())) pending = null;
        return pending;
    }
    static synchronized boolean take(Pending expected) {
        if (peek() != expected || expected == null) return false;
        pending = null;
        return true;
    }
    static synchronized void clear() { pending = null; }
}

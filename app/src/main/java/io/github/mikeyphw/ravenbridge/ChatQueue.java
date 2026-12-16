package io.github.mikeyphw.ravenbridge;

import android.os.SystemClock;
import java.util.UUID;

/** Single-flight process-local request and one bounded, opaque v6 receipt. */
final class ChatQueue {
    enum State { QUEUED_FOR_REVIEW, DISPATCHING, SUBMITTED_UNVERIFIED, SUBMISSION_UNCONFIRMED, CANCELLED }
    private static final class Receipt {
        final String handle = UUID.randomUUID().toString();
        final int uid;
        final long expires;
        State state = State.QUEUED_FOR_REVIEW;
        Receipt(int uid, long expires) { this.uid = uid; this.expires = expires; }
    }
    static final class Pending {
        final ChatRequest request;
        final int uid;
        private final Receipt receipt;
        private boolean claimed, attempted;
        Pending(ChatRequest request, int uid, Receipt receipt) {
            this.request = request; this.uid = uid; this.receipt = receipt;
        }
        String handle() { return receipt == null ? null : receipt.handle; }
    }
    private static Pending pending, dispatching;
    private static Receipt receipt;
    private static long epoch;
    private ChatQueue() { }
    static synchronized long epoch() { return epoch; }
    private static void expire() {
        long now = SystemClock.elapsedRealtime();
        if (pending != null && !pending.request.fresh(now)) pending = null;
        if (dispatching != null && !dispatching.request.fresh(now)) dispatching = null;
        if (receipt != null && (now < receipt.expires - ChatRequest.TTL || now > receipt.expires)) receipt = null;
    }
    static synchronized Pending offer(ChatRequest request, int uid, boolean tracked, long expectedEpoch) {
        expire();
        if (expectedEpoch != epoch || uid < 0 || request == null || !request.fresh(SystemClock.elapsedRealtime())
                || pending != null || dispatching != null || (tracked && receipt != null)) return null;
        Receipt next = tracked ? new Receipt(uid, request.issued + ChatRequest.TTL) : null;
        if (tracked) receipt = next;
        pending = new Pending(request, uid, next);
        return pending;
    }
    static synchronized Pending peek() { expire(); return pending; }
    /** Cancel pending only; never recall or replay a broadcast that may already be sent. */
    static synchronized boolean take(Pending expected) { return removePending(expected, State.CANCELLED); }
    static synchronized boolean reject(Pending expected) { return removePending(expected, State.SUBMISSION_UNCONFIRMED); }
    private static boolean removePending(Pending expected, State terminal) {
        if (peek() != expected || expected == null) return false;
        pending = null;
        if (receipt != null && receipt == expected.receipt) receipt.state = terminal;
        return true;
    }
    static synchronized void invalidateIfPending(Pending expected) {
        if (expected != null && peek() == expected) clear();
    }
    static synchronized boolean beginDispatch(Pending expected) {
        if (peek() != expected || expected == null || dispatching != null) return false;
        pending = null;
        dispatching = expected;
        if (receipt != null && receipt == expected.receipt) receipt.state = State.DISPATCHING;
        return true;
    }
    static synchronized boolean canDispatch(Pending expected) {
        expire(); return expected != null && dispatching == expected;
    }
    static synchronized boolean claimDispatch(Pending expected) {
        if (!canDispatch(expected) || expected.claimed) return false;
        expected.claimed = true;
        return true;
    }
    /** Linearize final submission with trust invalidation and expiry. No trust-lock acquisition here. */
    static synchronized boolean submit(Pending expected, Runnable broadcast) {
        if (!canDispatch(expected) || !expected.claimed || expected.attempted) return false;
        expected.attempted = true;
        broadcast.run();
        return true;
    }
    static synchronized void finishDispatch(Pending expected, boolean submitted) {
        if (!canDispatch(expected)) return;
        dispatching = null;
        if (receipt != null && receipt == expected.receipt) {
            receipt.state = submitted && expected.attempted ? State.SUBMITTED_UNVERIFIED : State.SUBMISSION_UNCONFIRMED;
        }
    }
    static boolean validHandle(String handle) {
        return handle != null && handle.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }
    private static boolean matches(String handle, int uid, long expectedEpoch) {
        expire();
        return expectedEpoch == epoch && receipt != null && receipt.uid == uid && receipt.handle.equals(handle);
    }
    static synchronized String status(String handle, int uid, long expectedEpoch) {
        return matches(handle, uid, expectedEpoch) ? receipt.state.name() : "UNKNOWN_OR_EXPIRED";
    }
    static synchronized String cancel(String handle, int uid, long expectedEpoch) {
        if (!matches(handle, uid, expectedEpoch)) return "UNKNOWN_OR_EXPIRED";
        if (pending != null && pending.receipt == receipt && take(pending)) return State.CANCELLED.name();
        return "NOT_CANCELLABLE";
    }
    static synchronized String acknowledge(String handle, int uid, long expectedEpoch) {
        if (!matches(handle, uid, expectedEpoch)) return "UNKNOWN_OR_EXPIRED";
        if (receipt.state == State.QUEUED_FOR_REVIEW || receipt.state == State.DISPATCHING) return "NOT_TERMINAL";
        receipt = null;
        return "ACKNOWLEDGED";
    }
    static synchronized void clear() { pending = null; dispatching = null; receipt = null; epoch++; }
}

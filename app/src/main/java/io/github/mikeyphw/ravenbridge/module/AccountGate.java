package io.github.mikeyphw.ravenbridge.module;

import io.github.mikeyphw.ravenbridge.ChatRequest;

/** Main-thread, in-memory account/session binding for one explicit navigation request. */
final class AccountGate {
    enum State { EMPTY, WAITING_ACCOUNT, SESSION_UNAVAILABLE, READY, REVIEWING }

    static final class Snapshot {
        final Object activity, session;
        final String account;
        Snapshot(Object activity, Object session, String account) {
            this.activity = activity;
            this.session = session;
            this.account = account;
        }
        boolean valid() {
            return activity != null && session != null && ChatRequest.accountValid(account);
        }
        boolean same(Snapshot other) {
            return valid() && other != null && other.valid() && activity == other.activity
                    && session == other.session && account.equals(other.account);
        }
    }

    static final class Approval {
        final ChatRequest request;
        private final Snapshot reviewed;
        private boolean accepted, claimed;
        private Approval(ChatRequest request, Snapshot reviewed) {
            this.request = request;
            this.reviewed = reviewed;
        }
        boolean matches(Snapshot current, long now) {
            return reviewed.same(current) && request.matches(current.account, now);
        }
        boolean claim(Snapshot current, long now) {
            if (!accepted || claimed) return false;
            claimed = true; // Failed confirmation is not replayable either.
            return matches(current, now);
        }
    }

    private ChatRequest pending;
    private Approval reviewing;

    private void expire(long now) {
        if (pending != null && !pending.fresh(now)) pending = null;
        if (reviewing != null && !reviewing.request.fresh(now)) reviewing = null;
    }
    boolean offer(ChatRequest request, long now) {
        expire(now);
        if (request == null || !request.fresh(now) || pending != null || reviewing != null) return false;
        pending = request;
        return true;
    }
    State inspect(Snapshot current, long now) {
        expire(now);
        if (reviewing != null) return State.REVIEWING;
        if (pending == null) return State.EMPTY;
        if (current == null || !current.valid()) return State.SESSION_UNAVAILABLE;
        return pending.matches(current.account, now) ? State.READY : State.WAITING_ACCOUNT;
    }
    Approval begin(Snapshot current, long now) {
        if (inspect(current, now) != State.READY) return null;
        reviewing = new Approval(pending, current);
        pending = null;
        return reviewing;
    }
    Approval take(Approval expected, Snapshot current, long now) {
        expire(now);
        if (expected == null || reviewing != expected) return null;
        reviewing = null;
        if (!expected.matches(current, now)) return null;
        expected.accepted = true;
        return expected;
    }
    boolean reviewValid(Snapshot current, long now) {
        expire(now);
        return reviewing != null && reviewing.matches(current, now);
    }
    void cancel(Approval expected) {
        if (reviewing == expected) reviewing = null;
    }
    /** Waiting requests can survive manual switching; a displayed approval never survives pause. */
    void lostForeground() { reviewing = null; }
    boolean waiting(long now) {
        expire(now);
        return pending != null;
    }
}

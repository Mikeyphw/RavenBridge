package io.github.mikeyphw.ravenbridge;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class BridgeProtocolTest {
    private static int checks;
    private static final String A = "a".repeat(64), B = "b".repeat(64), C = "c".repeat(64);
    private static void check(boolean actual, String label) {
        checks++;
        if (!actual) throw new AssertionError(label);
    }
    private static boolean allowed(String pkg, int uid, int installed, boolean exclusive, List<String> approved, List<String> current) {
        return BridgeProtocol.authorized(pkg, uid, installed, exclusive, approved, current);
    }
    public static void main(String[] args) {
        String client = BridgeProtocol.CLIENT;
        List<String> a = List.of(A), b = List.of(B), ab = List.of(A, B), empty = List.of();
        check(allowed(client, 1234, 1234, true, a, a), "approved identity");
        check(!allowed(client, 1234, 1234, true, empty, a), "not enrolled");
        check(!allowed(client, 1234, 1234, true, a, empty), "missing current signers");
        check(!allowed(client, 1234, 1234, true, a, b), "certificate rotation");
        check(!allowed("com.instagram.android", 1234, 1234, true, a, a), "Instagram is not the module identity");
        check(!allowed("other.package", 1234, 1234, true, a, a), "foreign package");
        check(!allowed(null, 1234, 1234, true, a, a), "missing package");
        check(!allowed(client, 1, 1234, true, a, a), "UID mismatch");
        check(!allowed(client, -1, -1, true, a, a), "invalid UID");
        check(!allowed(client, 1234, 1234, false, a, a), "shared UID");
        check(allowed(client, 1234, 1234, true, ab, List.of(B,A)), "order independent");
        check(!allowed(client, 1234, 1234, true, ab, a), "missing signer");
        check(!allowed(client, 1234, 1234, true, a, ab), "extra signer");
        check(!allowed(client, 1234, 1234, true, ab, List.of(A,C)), "different co-signer");
        check(!allowed(client, 1234, 1234, true, a, List.of(A,A)), "duplicate current signer");
        check(!allowed(client, 1234, 1234, true, List.of(A,A), a), "duplicate stored signer");
        check(!allowed(client, 1234, 1234, true, null, a), "null store");
        check(!allowed(client, 1234, 1234, true, a, null), "null current");
        check(BridgeProtocol.pins(List.of("a".repeat(63))).isEmpty(), "short pin");
        check(BridgeProtocol.pins(List.of("A".repeat(64))).isEmpty(), "noncanonical pin");
        check(BridgeProtocol.pins(List.of("g".repeat(64))).isEmpty(), "invalid hex");
        check(BridgeProtocol.pins(Arrays.asList(A, null)).isEmpty(), "null entry");
        check(BridgeProtocol.pins(Collections.nCopies(9,A)).isEmpty(), "signer count limit");
        try { BridgeProtocol.pins(a).clear(); throw new AssertionError("mutable pins"); }
        catch (UnsupportedOperationException expected) { checks++; }
        for (String method : List.of("negotiate", "status")) {
            check(BridgeProtocol.dispatch(method,"1",false)==BridgeProtocol.Result.OK, method);
            check(BridgeProtocol.dispatch(method,"2",false)==BridgeProtocol.Result.OK, "version 2 negotiation");
            check(BridgeProtocol.dispatch(method,"3",false)==BridgeProtocol.Result.OK, "version 3 negotiation");
            check(BridgeProtocol.dispatch(method,"4",false)==BridgeProtocol.Result.OK, "version 4 negotiation");
            check(BridgeProtocol.dispatch(method,"5",false)==BridgeProtocol.Result.OK, "version 5 negotiation");
            check(BridgeProtocol.dispatch(method,"6",false)==BridgeProtocol.Result.OK, "version 6 negotiation");
            check(BridgeProtocol.dispatch(method,"7",false)==BridgeProtocol.Result.UNSUPPORTED_VERSION, "future version");
            check(BridgeProtocol.dispatch(method,"0",false)==BridgeProtocol.Result.UNSUPPORTED_VERSION, "old version");
            check(BridgeProtocol.dispatch(method,"01",false)==BridgeProtocol.Result.UNSUPPORTED_VERSION, "noncanonical version");
            check(BridgeProtocol.dispatch(method,"1",true)==BridgeProtocol.Result.INVALID_REQUEST, "all extras denied");
            check(BridgeProtocol.dispatch(method,null,false)==BridgeProtocol.Result.INVALID_REQUEST, "null version");
        }
        for (String method : List.of("openChat","openMedia","enroll","revoke","STATUS","")) {
            check(BridgeProtocol.dispatch(method,"1",false)==BridgeProtocol.Result.UNSUPPORTED_OPERATION, "unknown method " + method);
        }
        check(BridgeProtocol.dispatch(null,"1",false)==BridgeProtocol.Result.INVALID_REQUEST, "null method");
        check(BridgeProtocol.dispatch("x".repeat(33),"1",false)==BridgeProtocol.Result.INVALID_REQUEST, "method limit");
        check(BridgeProtocol.dispatch("status","1".repeat(9),false)==BridgeProtocol.Result.INVALID_REQUEST, "version limit");
        System.out.println("BridgeProtocol: " + checks + " assertions PASS");
    }
}

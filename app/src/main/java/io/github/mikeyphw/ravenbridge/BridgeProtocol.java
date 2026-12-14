package io.github.mikeyphw.ravenbridge;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** Pure, versioned authorization and dispatch boundary. */
public final class BridgeProtocol {
    public static final String CLIENT = "io.github.mikeyphw.instadmx";
    public static final String AUTHORITY = "io.github.mikeyphw.ravenbridge.ipc";
    public static final String VERSION = "1";
    public static final int MAX_VERSION = 6;
    public static final String MEDIA_HANDOFF = "request_media_handoff";
    public static final String REPLAY_HANDOFF = "request_replay_handoff";
    public static final String COMPOSER_HANDOFF = "request_composer_handoff";
    static boolean mediaVersion(String version) { return "4".equals(version) || handoffVersion(version); }
    static boolean handoffVersion(String version) { return "5".equals(version) || receiptVersion(version); }
    static boolean receiptVersion(String version) { return "6".equals(version); }
    static boolean receiptOperation(String method) {
        return "request_status".equals(method) || "cancel_request".equals(method) || "acknowledge_request".equals(method);
    }
    static boolean chatVersion(String version) { return "2".equals(version) || messageVersion(version); }
    static boolean messageVersion(String version) { return "3".equals(version) || mediaVersion(version); }
    public static final String NEGOTIATE = "negotiate";
    public static final String STATUS = "status";
    public enum Result { OK, UNSUPPORTED_VERSION, UNSUPPORTED_OPERATION, INVALID_REQUEST }
    private BridgeProtocol() { }

    /** Current signer set, never signing history. Shared UIDs are not supported. */
    public static Set<String> pins(Collection<String> values) {
        if (values == null || values.isEmpty() || values.size() > 8) return Collections.emptySet();
        Set<String> result = new TreeSet<>();
        for (String value : values) {
            if (value == null || !value.matches("[0-9a-f]{64}") || !result.add(value)) {
                return Collections.emptySet();
            }
        }
        return Collections.unmodifiableSet(result);
    }

    static boolean authorized(String callingPackage, int callingUid, int installedUid,
                              boolean exclusiveUid, Collection<String> enrolled, Collection<String> current) {
        if (!CLIENT.equals(callingPackage) || callingUid < 0 || callingUid != installedUid || !exclusiveUid) return false;
        Set<String> trusted = pins(enrolled);
        Set<String> observed = pins(current);
        return !trusted.isEmpty() && trusted.equals(observed);
    }

    static Result dispatch(String method, String version, boolean hasExtras) {
        if (hasExtras || method == null || method.length() > 32 || version == null || version.length() > 8) {
            return Result.INVALID_REQUEST;
        }
        if (!VERSION.equals(version) && !chatVersion(version)) return Result.UNSUPPORTED_VERSION;
        if (NEGOTIATE.equals(method) || STATUS.equals(method)) return Result.OK;
        return Result.UNSUPPORTED_OPERATION;
    }
}

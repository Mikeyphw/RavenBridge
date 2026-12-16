package io.github.mikeyphw.ravenbridge;

import android.content.ContentProvider;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Build;
import android.os.SystemClock;
import java.util.ArrayList;

/** Exported call-only protocol. The OS-verified package/UID and user-approved signer set gate every call. */
public final class BridgeProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        final int uid = Binder.getCallingUid();
        final String caller = getCallingPackage();
        final Context context = getContext();
        final long epoch = ChatQueue.epoch();
        final long token = Binder.clearCallingIdentity();
        try {
            if (context == null || !BridgeTrust.authorized(context, caller, uid)) {
                throw new SecurityException("RavenBridge client not authorized");
            }
            // v6 receipts are caller-scoped, process-local and never assert a native outcome.
            boolean tracked = BridgeProtocol.receiptVersion(arg);
            if (tracked && BridgeProtocol.receiptOperation(method)) {
                Bundle result = new Bundle();
                result.putInt("protocol_min", 1); result.putInt("protocol_max", BridgeProtocol.MAX_VERSION);
                result.putString("status", "INVALID_REQUEST");
                if (Build.VERSION.SDK_INT < 34) { result.putString("status", "UNAVAILABLE"); return result; }
                try {
                    if (extras == null || extras.size() != 1 || !extras.containsKey("request_id")) return result;
                    String handle = extras.getString("request_id");
                    if (!ChatQueue.validHandle(handle)) return result;
                    String state = "request_status".equals(method) ? ChatQueue.status(handle, uid, epoch)
                            : "cancel_request".equals(method) ? ChatQueue.cancel(handle, uid, epoch)
                            : ChatQueue.acknowledge(handle, uid, epoch);
                    result.putString("status", state);
                } catch (RuntimeException e) { /* malformed payload */ }
                return result;
            }
            // Versions 1–5 retain their request semantics and response roster.
            boolean mediaRequest = BridgeProtocol.mediaVersion(arg) && BridgeProtocol.MEDIA_HANDOFF.equals(method);
            boolean messageRequest = BridgeProtocol.messageVersion(arg) && "request_message".equals(method);
            boolean replayRequest = BridgeProtocol.handoffVersion(arg) && BridgeProtocol.REPLAY_HANDOFF.equals(method);
            boolean composerRequest = BridgeProtocol.handoffVersion(arg) && BridgeProtocol.COMPOSER_HANDOFF.equals(method);
            boolean itemRequest = messageRequest || mediaRequest || replayRequest;
            if (itemRequest || composerRequest || (BridgeProtocol.chatVersion(arg) && "request_chat".equals(method))) {
                Bundle result = new Bundle();
                result.putInt("protocol_min", 1); result.putInt("protocol_max", BridgeProtocol.MAX_VERSION);
                result.putString("status", "INVALID_REQUEST");
                if (Build.VERSION.SDK_INT < 34) { result.putString("status", "UNAVAILABLE"); return result; }
                try {
                    if (extras == null || !extras.containsKey("account") || !extras.containsKey("long_thread_id")) return result;
                    if (itemRequest ? extras.size() != 3 || !extras.containsKey("message_id") : extras.size() != 2) return result;
                    String account = extras.getString("account"), thread = extras.getString("long_thread_id");
                    long now = SystemClock.elapsedRealtime();
                    ChatRequest request = replayRequest ? ChatRequest.createReplayHandoff(account, thread, extras.getString("message_id"), now)
                            : composerRequest ? ChatRequest.createComposerHandoff(account, thread, now)
                            : mediaRequest ? ChatRequest.createMediaHandoff(account, thread, extras.getString("message_id"), now)
                            : messageRequest ? ChatRequest.createMessage(account, thread, extras.getString("message_id"), now)
                            : ChatRequest.create(account, thread, now);
                    if (request == null) return result;
                    ChatQueue.Pending queued = ChatQueue.offer(request, uid, tracked, epoch);
                    result.putString("status", queued != null ? "QUEUED_FOR_REVIEW" : "BUSY");
                    if (tracked && queued != null) result.putString("request_id", queued.handle());
                } catch (RuntimeException e) { /* malformed payload */ }
                return result;
            }
            BridgeProtocol.Result result = BridgeProtocol.dispatch(method, arg, extras != null);
            Bundle response = new Bundle();
            response.putString("status", result.name());
            response.putInt("protocol_min", 1);
            response.putInt("protocol_max", BridgeProtocol.MAX_VERSION);
            if (result == BridgeProtocol.Result.OK) {
                response.putBoolean("navigation_available", false);
                response.putBoolean("chat_request_supported", Build.VERSION.SDK_INT >= 34 && BridgeProtocol.chatVersion(arg));
                response.putBoolean("message_request_supported", Build.VERSION.SDK_INT >= 34 && BridgeProtocol.messageVersion(arg));
                response.putBoolean("media_handoff_supported", Build.VERSION.SDK_INT >= 34 && BridgeProtocol.mediaVersion(arg));
                // Handoff capabilities do not assert access, replay eligibility, a focused editor or successful delivery.
                response.putBoolean("replay_handoff_supported", Build.VERSION.SDK_INT >= 34 && BridgeProtocol.handoffVersion(arg));
                response.putBoolean("composer_handoff_supported", Build.VERSION.SDK_INT >= 34 && BridgeProtocol.handoffVersion(arg));
                response.putBoolean("direct_replay_available", false);
                response.putBoolean("direct_composer_available", false);
                // Transport support is not proof of a native viewer, access or successful navigation.
                response.putBoolean("direct_media_view_available", false);
                response.putBoolean("module_activation_verified", false);
                if (tracked) {
                    response.putBoolean("request_receipt_supported", Build.VERSION.SDK_INT >= 34);
                    response.putBoolean("native_outcome_verified", false);
                    response.putBoolean("automatic_return_available", false);
                }
            }
            return response;
        } finally { Binder.restoreCallingIdentity(token); }
    }

    private static SecurityException unsupported() { return new SecurityException("RavenBridge call-only endpoint"); }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { throw unsupported(); }
    @Override public String getType(Uri uri) { throw unsupported(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw unsupported(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw unsupported(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw unsupported(); }
    @Override public int bulkInsert(Uri uri, ContentValues[] values) { throw unsupported(); }
    @Override public ContentProviderResult[] applyBatch(ArrayList<ContentProviderOperation> operations) { throw unsupported(); }
    @Override public Uri canonicalize(Uri uri) { throw unsupported(); }
    @Override public Uri uncanonicalize(Uri uri) { throw unsupported(); }
    @Override public boolean refresh(Uri uri, Bundle extras, CancellationSignal signal) { throw unsupported(); }
}

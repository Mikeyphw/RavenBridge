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
        final long token = Binder.clearCallingIdentity();
        try {
            if (context == null || !BridgeTrust.authorized(context, caller, uid)) {
                throw new SecurityException("RavenBridge client not authorized");
            }
            // Version 1 remains action-free. Versions 2 and 3 submit explicit existing-thread requests.
            boolean messageRequest = "3".equals(arg) && "request_message".equals(method);
            if (messageRequest || (("2".equals(arg) || "3".equals(arg)) && "request_chat".equals(method))) {
                Bundle result = new Bundle();
                result.putInt("protocol_min", 1); result.putInt("protocol_max", 3);
                result.putString("status", "INVALID_REQUEST");
                if (Build.VERSION.SDK_INT < 34) { result.putString("status", "UNAVAILABLE"); return result; }
                try {
                    if (extras == null || !extras.containsKey("account") || !extras.containsKey("long_thread_id")) return result;
                    if (messageRequest ? extras.size() != 3 || !extras.containsKey("message_id") : extras.size() != 2) return result;
                    String account = extras.getString("account"), thread = extras.getString("long_thread_id");
                    long now = SystemClock.elapsedRealtime();
                    ChatRequest request = messageRequest ? ChatRequest.createMessage(account, thread, extras.getString("message_id"), now)
                            : ChatRequest.create(account, thread, now);
                    if (request == null) return result;
                    result.putString("status", ChatQueue.offer(request, uid) ? "QUEUED_FOR_REVIEW" : "BUSY");
                } catch (RuntimeException e) { /* malformed payload */ }
                return result;
            }
            BridgeProtocol.Result result = BridgeProtocol.dispatch(method, arg, extras != null);
            Bundle response = new Bundle();
            response.putString("status", result.name());
            response.putInt("protocol_min", 1);
            response.putInt("protocol_max", 3);
            if (result == BridgeProtocol.Result.OK) {
                response.putBoolean("navigation_available", false);
                response.putBoolean("chat_request_supported", Build.VERSION.SDK_INT >= 34 && ("2".equals(arg) || "3".equals(arg)));
                response.putBoolean("message_request_supported", Build.VERSION.SDK_INT >= 34 && "3".equals(arg));
                response.putBoolean("module_activation_verified", false);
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

package io.github.mikeyphw.ravenbridge.module;

import android.app.Activity;
import io.github.mikeyphw.ravenbridge.ChatRequest;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Exact-build reviewed route; public member shapes must all match. No guessed alternatives. */
final class NativeChatRoute {
    static final String MAIN = "com.instagram.mainactivity.InstagramMainActivity";
    private final Class<?> activityClass, sessionClass;
    private final Method session, userId, ended, factory, launch, source;
    private final Field logger, thread, scrollMessage;
    private final Constructor<?> key;
    NativeChatRoute(ClassLoader loader) throws ReflectiveOperationException {
        activityClass = Class.forName(MAIN, false, loader);
        sessionClass = Class.forName("com.instagram.common.session.UserSession", false, loader);
        Class<?> baseSession = Class.forName("X.02be", false, loader);
        Class<?> route = Class.forName("X.016B", false, loader);
        Class<?> impl = Class.forName("X.016P", false, loader);
        Class<?> log = Class.forName("X.0kBE", false, loader);
        Class<?> target = Class.forName("X.04Tv", false, loader);
        Class<?> targetType = Class.forName("X.0roX", false, loader);
        Class<?> handler = Class.forName("com.instagram.urlhandlers.direct.DirectUrlHandlerActivity", false, loader);
        if (!Activity.class.isAssignableFrom(activityClass) || !baseSession.isAssignableFrom(sessionClass)
                || !route.isAssignableFrom(impl) || !targetType.isAssignableFrom(target)) throw new NoSuchMethodException("RB04 shape");
        session = declaredMethod(activityClass, "A20");
        userId = declaredMethod(sessionClass, "getUserId");
        ended = declaredMethod(sessionClass, "hasEnded");
        factory = declaredMethod(route, "A00", Activity.class, log, sessionClass, String.class);
        launch = declaredMethod(route, "A0C");
        source = declaredMethod(Class.forName("X.0000", false, loader), "A00", int.class);
        logger = declaredField(handler, "A00");
        thread = declaredField(impl, "A0I");
        key = target.getConstructor(String.class);
        scrollMessage = declaredField(impl, "A0u"); // IG459 native scroll-to-message argument, not media auto-open.
        if (scrollMessage.getType() != String.class || !Modifier.isPublic(scrollMessage.getModifiers())
                || Modifier.isStatic(scrollMessage.getModifiers()) || Modifier.isFinal(scrollMessage.getModifiers())) {
            throw new NoSuchFieldException("RB06 shape");
        }
        if (session.getReturnType() != baseSession || userId.getReturnType() != String.class || ended.getReturnType() != boolean.class
                || factory.getReturnType() != impl || launch.getReturnType() != void.class || source.getReturnType() != String.class
                || logger.getType() != log || thread.getType() != targetType || Modifier.isFinal(thread.getModifiers())
                || Modifier.isStatic(session.getModifiers()) || Modifier.isStatic(userId.getModifiers())
                || Modifier.isStatic(ended.getModifiers()) || Modifier.isStatic(launch.getModifiers())
                || Modifier.isStatic(thread.getModifiers()) || !Modifier.isStatic(factory.getModifiers()) || !Modifier.isStatic(logger.getModifiers()) || !Modifier.isStatic(source.getModifiers())) throw new NoSuchMethodException("RB04 shape");
        for (Method m : new Method[]{session,userId,ended,factory,launch,source}) if (!Modifier.isPublic(m.getModifiers())) throw new NoSuchMethodException("RB04 visibility");
        if (!Modifier.isPublic(logger.getModifiers()) || !Modifier.isPublic(thread.getModifiers())) throw new NoSuchFieldException("RB04 visibility");
    }
    // DEX names can start with digits. Lint's Java PSI parser cannot parse those names
    // when inferring the receiver type of getDeclaredMethod/getDeclaredField. Enumerate
    // declared members and require the exact name and parameter classes instead.
    static Method declaredMethod(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        Method found = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            if (!name.equals(candidate.getName()) || !Arrays.equals(parameters, candidate.getParameterTypes())) continue;
            if (found != null) throw new NoSuchMethodException("Ambiguous reviewed method");
            found = candidate;
        }
        if (found == null) throw new NoSuchMethodException("Missing reviewed method");
        return found;
    }
    static Field declaredField(Class<?> owner, String name) throws NoSuchFieldException {
        Field found = null;
        for (Field candidate : owner.getDeclaredFields()) {
            if (!name.equals(candidate.getName())) continue;
            if (found != null) throw new NoSuchFieldException("Ambiguous reviewed field");
            found = candidate;
        }
        if (found == null) throw new NoSuchFieldException("Missing reviewed field");
        return found;
    }
    Method focusMethod() throws NoSuchMethodException {
        Method method = declaredMethod(activityClass, "onWindowFocusChanged", boolean.class);
        if (!Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class) throw new NoSuchMethodException("RB04 focus shape");
        return method;
    }
    AccountGate.Snapshot snapshot(Activity activity) throws ReflectiveOperationException {
        if (activity == null || activity.getClass() != activityClass || activity.isFinishing() || activity.isDestroyed()) return null;
        Object current = session.invoke(activity);
        if (!sessionClass.isInstance(current) || Boolean.TRUE.equals(ended.invoke(current))) return null;
        AccountGate.Snapshot observed = new AccountGate.Snapshot(activity, current, (String) userId.invoke(current));
        return observed.valid() ? observed : null;
    }
    boolean open(Activity activity, AccountGate.Approval approval, long now) throws ReflectiveOperationException {
        if (approval == null || (approval.request.itemHandoff() && !ChatRequest.messageValid(approval.request.message))
                || (approval.request.composerHandoff && approval.request.message != null)) return false;
        AccountGate.Snapshot current = snapshot(activity);
        if (!approval.claim(current, now)) return false;
        Object origin = source.invoke(null, 0x4e7); // Native direct-thread route's own entry source.
        Object launcher = factory.invoke(null, activity, logger.get(null), current.session, origin);
        if (launcher == null) return false;
        thread.set(launcher, key.newInstance(approval.request.thread));
        // Each request gets a new launcher. Do not allow an inherited or stale scroll target.
        // RB07/RB08 use only the existing scroll path: no notification-share auto-open,
        // no viewer invocation, no media lookup, and no consumption-status changes.
        scrollMessage.set(launcher, approval.request.message);
        if (!approval.matches(snapshot(activity), android.os.SystemClock.elapsedRealtime())) return false;
        launch.invoke(launcher);
        return true; // Native request dispatched, not proof of displayed destination.
    }
}

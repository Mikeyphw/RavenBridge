package io.github.mikeyphw.ravenbridge.module;

import android.app.Activity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

/** Exact-build reviewed route; public member shapes must all match. No guessed alternatives. */
final class NativeChatRoute {
    static final String MAIN = "com.instagram.mainactivity.InstagramMainActivity";
    private final Class<?> activityClass, sessionClass;
    private final Method session, userId, ended, factory, launch, source;
    private final Field logger, thread;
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
        session = activityClass.getDeclaredMethod("A20");
        userId = sessionClass.getDeclaredMethod("getUserId");
        ended = sessionClass.getDeclaredMethod("hasEnded");
        factory = route.getDeclaredMethod("A00", Activity.class, log, sessionClass, String.class);
        launch = route.getDeclaredMethod("A0C");
        source = Class.forName("X.0000", false, loader).getDeclaredMethod("A00", int.class);
        logger = handler.getDeclaredField("A00");
        thread = impl.getDeclaredField("A0I");
        key = target.getConstructor(String.class);
        if (session.getReturnType() != baseSession || userId.getReturnType() != String.class || ended.getReturnType() != boolean.class
                || factory.getReturnType() != impl || launch.getReturnType() != void.class || source.getReturnType() != String.class
                || logger.getType() != log || thread.getType() != targetType || Modifier.isFinal(thread.getModifiers())
                || !Modifier.isStatic(factory.getModifiers()) || !Modifier.isStatic(logger.getModifiers()) || !Modifier.isStatic(source.getModifiers())) throw new NoSuchMethodException("RB04 shape");
        for (Method m : new Method[]{session,userId,ended,factory,launch,source}) if (!Modifier.isPublic(m.getModifiers())) throw new NoSuchMethodException("RB04 visibility");
        if (!Modifier.isPublic(logger.getModifiers()) || !Modifier.isPublic(thread.getModifiers())) throw new NoSuchFieldException("RB04 visibility");
    }
    Method focusMethod() throws NoSuchMethodException { return activityClass.getDeclaredMethod("onWindowFocusChanged", boolean.class); }
    AccountGate.Snapshot snapshot(Activity activity) throws ReflectiveOperationException {
        if (activity == null || activity.getClass() != activityClass || activity.isFinishing() || activity.isDestroyed()) return null;
        Object current = session.invoke(activity);
        if (!sessionClass.isInstance(current) || Boolean.TRUE.equals(ended.invoke(current))) return null;
        AccountGate.Snapshot observed = new AccountGate.Snapshot(activity, current, (String) userId.invoke(current));
        return observed.valid() ? observed : null;
    }
    boolean open(Activity activity, AccountGate.Approval approval, long now) throws ReflectiveOperationException {
        if (approval == null) return false;
        AccountGate.Snapshot current = snapshot(activity);
        if (!approval.claim(current, now)) return false;
        Object origin = source.invoke(null, 0x4e7); // Native direct-thread route's own entry source.
        Object launcher = factory.invoke(null, activity, logger.get(null), current.session, origin);
        if (launcher == null) return false;
        thread.set(launcher, key.newInstance(approval.request.thread));
        if (!approval.matches(snapshot(activity), android.os.SystemClock.elapsedRealtime())) return false;
        launch.invoke(launcher);
        return true; // Native request dispatched, not proof of displayed destination.
    }
}

package io.github.mikeyphw.ravenbridge.module;

import android.util.Log;
import android.app.Activity;
import android.os.Build;
import io.github.mikeyphw.ravenbridge.ReviewedInstagram;
import io.github.libxposed.api.XposedModule;

/** API 102 entry point with one exact-build foreground navigation hook. */
public final class RavenModule extends XposedModule {
    private final Readiness readiness = new Readiness();

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        readiness.moduleLoaded(getApiVersion(), param.isSystemServer(), param.getProcessName());
    }

    @Override public boolean onHotReloading(HotReloadingParam param) { return false; }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (readiness.packageReady(param.getPackageName(), param.isFirstPackage())) {
            log(Log.INFO, "RavenBridge", "RB01_READY: main Instagram process");
            if (Build.VERSION.SDK_INT < 34) return;
            final android.content.pm.ApplicationInfo info = param.getApplicationInfo();
            final ClassLoader loader = param.getClassLoader();
            new Thread(() -> {
                if (!ReviewedInstagram.matches(info)) return;
                try {
                    NativeChatRoute route = new NativeChatRoute(loader);
                    ChatReceiver receiver = new ChatReceiver(route);
                    hook(route.focusMethod()).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            if (Boolean.TRUE.equals(chain.getArg(0)) && chain.getThisObject() instanceof Activity) {
                                receiver.focus((Activity) chain.getThisObject());
                            }
                        } catch (RuntimeException | LinkageError e) { /* preserve original call */ }
                        return result;
                    });
                    log(Log.INFO, "RavenBridge", "RB04_HOOK_INSTALLED: foreground route only");
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    log(Log.WARN, "RavenBridge", "RB04_UNAVAILABLE: reviewed shape not installed");
                }
            }, "RavenBridge-RB04-review").start();
        }
    }
}

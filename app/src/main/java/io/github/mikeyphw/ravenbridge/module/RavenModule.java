package io.github.mikeyphw.ravenbridge.module;

import android.util.Log;
import io.github.libxposed.api.XposedModule;

/** API 102 entry point; intentionally does not register hooks or perform IPC. */
public final class RavenModule extends XposedModule {
    private final Readiness readiness = new Readiness();

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        readiness.moduleLoaded(getApiVersion(), param.isSystemServer(), param.getProcessName());
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (readiness.packageReady(param.getPackageName(), param.isFirstPackage())) {
            log(Log.INFO, "RavenBridge", "RB01_READY: main Instagram process; passive only");
        }
    }
}

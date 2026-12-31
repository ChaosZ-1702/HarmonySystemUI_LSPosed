package io.github.chaosz.harmonysystemui;

import android.app.Application;
import io.github.chaosz.harmonysystemui.host.Target;
import java.util.concurrent.Executors;

/** This Application runs only in the settings and preview process. */
public final class ModuleApp extends Application {
    private final Companion client = new Companion(Target.currentBuild(), Executors.newSingleThreadExecutor());

    @Override public void onCreate() {
        super.onCreate();
        client.start(this);
    }

    Companion client() { return client; }
}

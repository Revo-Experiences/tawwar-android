package dev.tawwar.helper;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.display.DisplayManager;
import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** A system context that presents itself as the shell package (the same trick scrcpy uses). */
final class Ctx {
    static Context sys;
    static Context fake;
    private static DisplayManager dm;

    static void init() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Constructor<?> c = at.getDeclaredConstructor();
        c.setAccessible(true);
        Object thread = c.newInstance();
        Field cur = at.getDeclaredField("sCurrentActivityThread");
        cur.setAccessible(true);
        cur.set(null, thread);
        try {
            Field sysF = at.getDeclaredField("mSystemThread");
            sysF.setAccessible(true);
            sysF.setBoolean(thread, true);
        } catch (Throwable ignored) {}
        Method gsc = at.getDeclaredMethod("getSystemContext");
        gsc.setAccessible(true);
        sys = (Context) gsc.invoke(thread);
        fake = new Fake(sys);
    }

    static synchronized DisplayManager displayManager() throws Exception {
        if (dm == null) {
            Constructor<DisplayManager> c = DisplayManager.class.getDeclaredConstructor(Context.class);
            c.setAccessible(true);
            dm = c.newInstance(fake);
        }
        return dm;
    }

    static final class Fake extends ContextWrapper {
        Fake(Context base) { super(base); }

        @Override public String getPackageName() { return "com.android.shell"; }

        @Override public String getOpPackageName() { return "com.android.shell"; }

        @Override public Context getApplicationContext() { return this; }

        @Override
        public AttributionSource getAttributionSource() {
            if (Build.VERSION.SDK_INT >= 31) {
                return new AttributionSource.Builder(2000).setPackageName("com.android.shell").build();
            }
            return super.getAttributionSource();
        }
    }

    private Ctx() {}
}

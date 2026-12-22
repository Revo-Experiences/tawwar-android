package dev.tawwar.app;

import android.app.Application;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Saves the reason for any crash so the next launch can show it and Claude can read it. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        L.load(this);
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try (FileOutputStream fo = new FileOutputStream(new File(getFilesDir(), "crash.txt"))) {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                fo.write(("Tawwar " + AgentService.VERSION + " · " + new java.util.Date() + "\n" + sw).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    static String readCrash(android.content.Context c, boolean delete) {
        File f = new File(c.getFilesDir(), "crash.txt");
        if (!f.exists()) return null;
        try {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (delete) f.delete();
            return s;
        } catch (Exception e) { return null; }
    }
}

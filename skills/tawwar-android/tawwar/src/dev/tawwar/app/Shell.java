package dev.tawwar.app;

import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/** Runs shell commands with ADB-shell rights through Shizuku. */
final class Shell {
    private Shell() {}

    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";

    static final class Result {
        int code;
        byte[] out = new byte[0];
        byte[] err = new byte[0];
        boolean truncated;
        boolean timedOut;
    }

    /** "ok", "no_permission", "not_running". */
    static String state() {
        try {
            if (!Shizuku.pingBinder()) return "not_running";
            if (Shizuku.getVersion() < 11) return "too_old";
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? "ok" : "no_permission";
        } catch (Throwable t) {
            return "not_running";
        }
    }

    static boolean ready() { return "ok".equals(state()); }

    static Process start(String cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
    }

    private static Thread pump(InputStream in, ByteArrayOutputStream sink, int max, boolean[] trunc) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[65536];
            try {
                int n;
                while ((n = in.read(buf)) > 0) {
                    synchronized (sink) {
                        int room = max - sink.size();
                        if (room > 0) sink.write(buf, 0, Math.min(room, n));
                        if (n > room) trunc[0] = true;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    static Result exec(String cmd, byte[] stdin, long timeoutMs, int maxOut) throws Exception {
        if (!ready()) throw new IllegalStateException("shizuku_" + state());
        Process p = start(cmd);
        Result r = new Result();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        boolean[] trunc = {false};
        Thread to = pump(p.getInputStream(), out, maxOut, trunc);
        Thread te = pump(p.getErrorStream(), err, 256 * 1024, new boolean[1]);

        Thread tin = new Thread(() -> {
            try (OutputStream os = p.getOutputStream()) {
                if (stdin != null) {
                    int off = 0;
                    while (off < stdin.length) {
                        int n = Math.min(65536, stdin.length - off);
                        os.write(stdin, off, n);
                        off += n;
                    }
                    os.flush();
                }
            } catch (Exception ignored) {}
        });
        tin.setDaemon(true);
        tin.start();

        // Shizuku's process throws IllegalArgumentException from exitValue() while
        // running, so wait on a helper thread instead of polling exitValue().
        int[] code = {-1};
        boolean[] done = {false};
        Thread tw = new Thread(() -> {
            try { code[0] = p.waitFor(); done[0] = true; } catch (Throwable ignored) {}
        });
        tw.setDaemon(true);
        tw.start();
        tw.join(timeoutMs);
        if (!done[0]) {
            r.timedOut = true;
            try { p.destroy(); } catch (Throwable ignored) {}
            tw.join(2000);
        }
        r.code = done[0] ? code[0] : -1;
        to.join(3000);
        te.join(1000);
        synchronized (out) { r.out = out.toByteArray(); }
        synchronized (err) { r.err = err.toByteArray(); }
        r.truncated = trunc[0];
        return r;
    }
}

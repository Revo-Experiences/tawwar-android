package dev.tawwar.app;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Keeps one helper process open through Shizuku ("Main pipe") and sends it one JSON line per
 * request. Starting a new process for every command cost about a second; this costs nothing.
 * Every session has its own pipe, so a slow command of one does not hold up another.
 */
final class HelperPipe {
    private static final java.util.Map<String, HelperPipe> all = new java.util.concurrent.ConcurrentHashMap<>();

    private HelperPipe() {}

    static JSONObject call(String session, JSONObject req, long timeoutMs) throws Exception {
        return all.computeIfAbsent(session, k -> new HelperPipe()).call(req, timeoutMs);
    }

    static void closeAll() {
        for (String k : all.keySet()) drop(k);
    }

    static void drop(String session) {
        HelperPipe p = all.remove(session);
        if (p != null) p.close();
    }

    static final String JAR = "/data/local/tmp/tw/helper.jar";
    private volatile Process proc;
    private OutputStream out;
    private LinkedBlockingQueue<String> lines;
    private long seq;

    /** Puts the helper that ships inside this app on the device, if this version is not there yet. */
    private static synchronized void install() throws Exception {
        android.content.Context c = AgentService.instance;
        if (c == null) return;
        String ver = AgentService.VERSION, dir = "/data/local/tmp/tw";
        Shell.Result r = Shell.exec("[ -s " + JAR + " ] && cat " + dir + "/helper.ver 2>/dev/null", null, 10000, 256);
        if (ver.equals(new String(r.out, StandardCharsets.UTF_8).trim())) return;
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try (java.io.InputStream in = c.getAssets().open("helper.jar")) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        }
        Shell.exec("pkill -f 'tawwar.helper.Main s[e]rve'", null, 5000, 256); // the old version's daemon
        Shell.Result w = Shell.exec("mkdir -p " + dir + " && cat > " + JAR + ".new && [ $(stat -c %s " + JAR + ".new) = " + bo.size()
                + " ] && mv -f " + JAR + ".new " + JAR + " && chmod 444 " + JAR + " && echo " + ver + " > " + dir + "/helper.ver",
                bo.toByteArray(), 20000, 4096);
        if (w.code != 0) throw new IllegalStateException("helper install failed: " + new String(w.err, StandardCharsets.UTF_8));
    }

    private void open() throws Exception {
        if (!Shell.ready()) throw new IllegalStateException("shizuku_" + Shell.state());
        install();
        Process p = Shell.start("CLASSPATH=" + JAR + " exec app_process /system/bin dev.tawwar.helper.Main pipe");
        LinkedBlockingQueue<String> q = new LinkedBlockingQueue<>();
        Thread rd = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8), 1 << 16)) {
                String l;
                while ((l = br.readLine()) != null) q.offer(l);
            } catch (Exception ignored) {
            } finally {
                q.offer("\u0000eof");
            }
        }, "helper-pipe");
        rd.setDaemon(true);
        rd.start();
        Thread er = new Thread(() -> {
            try { byte[] b = new byte[4096]; while (p.getErrorStream().read(b) > 0) {} } catch (Exception ignored) {}
        });
        er.setDaemon(true);
        er.start();
        proc = p;
        out = p.getOutputStream();
        lines = q;
    }

    private void close() {
        try { if (proc != null) proc.destroy(); } catch (Throwable ignored) {}
        proc = null;
        out = null;
        lines = null;
    }

    /** Sends one request and waits for its reply. */
    private synchronized JSONObject call(JSONObject req, long timeoutMs) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (proc == null) open();
            String id = "p" + (++seq);
            req.put("_id", id);
            try {
                out.write((req.toString().replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Exception e) {
                close();          // the process died: start a fresh one and try once more
                continue;
            }
            long until = System.currentTimeMillis() + timeoutMs;
            while (true) {
                long left = until - System.currentTimeMillis();
                String l = left > 0 ? lines.poll(left, TimeUnit.MILLISECONDS) : null;
                if (l == null) { close(); throw new IllegalStateException("helper timed out"); }
                if (l.equals("\u0000eof")) { close(); break; }
                JSONObject r;
                try { r = new JSONObject(l); } catch (Exception e) { continue; }
                if (!id.equals(r.optString("_id"))) continue;   // a late reply to an earlier request
                r.remove("_id");
                return r;
            }
        }
        throw new IllegalStateException("helper pipe could not start");
    }
}

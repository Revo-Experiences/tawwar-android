package dev.tawwar.helper;

import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Tawwar helper. Runs with ADB-shell rights (started through Shizuku with app_process).
 *   serve        : long-lived daemon holding the hidden display and the accessibility link
 *   call <json|->: send one request to the daemon (starting it if needed) and print the JSON reply
 *   pipe         : stay running; one JSON request per stdin line, one JSON reply per stdout line
 *                  (Tawwar keeps this open so each command skips starting a new process)
 * Only shell (uid 2000) and root may talk to the daemon.
 */
public class Main {
    static final String SOCK = "tawwar_helper";
    static final String DIR = "/data/local/tmp/tw";
    static volatile long lastUse = System.currentTimeMillis();

    public static void main(String[] a) throws Exception {
        if (a.length > 0 && a[0].equals("serve")) {
            serve();
            return;
        }
        if (a.length > 0 && a[0].equals("call")) {
            String req = (a.length > 1 && !a[1].equals("-")) ? a[1] : new String(readAll(System.in), StandardCharsets.UTF_8);
            System.out.println(call(req.trim()));
            return;
        }
        if (a.length > 0 && a[0].equals("pipe")) {
            pipe();
            return;
        }
        System.err.println("usage: serve | call <json|-> | pipe");
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        return bo.toByteArray();
    }

    // ------------------------------------------------------------------ client

    static String call(String req) throws Exception {
        LocalSocket s = connect();
        if (s == null) {
            String cp = System.getenv("CLASSPATH");
            Runtime.getRuntime().exec(new String[]{"sh", "-c",
                    "mkdir -p " + DIR + "; CLASSPATH=" + cp + " nohup app_process /system/bin dev.tawwar.helper.Main serve >" + DIR + "/helper.log 2>&1 &"}).waitFor();
            for (int i = 0; i < 40 && s == null; i++) {
                Thread.sleep(250);
                s = connect();
            }
            if (s == null) return "{\"ok\":false,\"error\":\"helper did not start\"}";
        }
        try {
            s.setSoTimeout(300000);
            OutputStream os = s.getOutputStream();
            os.write((req.replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = br.readLine();
            return line == null ? "{\"ok\":false,\"error\":\"no reply\"}" : line;
        } finally {
            s.close();
        }
    }

    static void pipe() throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        java.io.PrintStream out = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), false, "UTF-8");
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String reply;
            try { reply = call(line); } catch (Throwable t) {
                reply = new JSONObject().put("ok", false).put("error", String.valueOf(t)).toString();
            }
            out.print(reply.replace('\n', ' ') + "\n");
            out.flush();
        }
    }

    static LocalSocket connect() {
        try {
            LocalSocket s = new LocalSocket();
            s.connect(new LocalSocketAddress(SOCK));
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ daemon

    static void serve() throws Exception {
        Looper.prepareMainLooper();
        Ctx.init();
        LocalServerSocket ss = new LocalServerSocket(SOCK);
        Thread acceptor = new Thread(() -> {
            while (true) {
                try {
                    LocalSocket s = ss.accept();
                    Credentials cr = s.getPeerCredentials();
                    if (cr.getUid() != 2000 && cr.getUid() != 0) { s.close(); continue; }
                    new Thread(() -> handle(s)).start();
                } catch (Exception e) {
                    log("accept: " + e);
                }
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
        // Leave after 30 idle minutes; the hidden display goes with us.
        Thread idle = new Thread(() -> {
            while (true) {
                try { Thread.sleep(60000); } catch (InterruptedException ignored) {}
                VD.closeIdle(20 * 60 * 1000L);
                if (System.currentTimeMillis() - lastUse > 30 * 60 * 1000L) {
                    VD.closeAll();
                    System.exit(0);
                }
            }
        });
        idle.setDaemon(true);
        idle.start();
        log("helper serving");
        Looper.loop();
    }

    static void handle(LocalSocket s) {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = br.readLine();
            JSONObject res;
            JSONObject req = null;
            try {
                req = new JSONObject(line);
                res = Engine.exec(req);
            } catch (Throwable t) {
                res = new JSONObject().put("ok", false).put("error", String.valueOf(t));
            }
            // Send the picture back in the reply itself: saves a second trip to read the file.
            if (req != null && req.optBoolean("inline") && res.has("shot")) {
                try {
                    byte[] b = java.nio.file.Files.readAllBytes(new java.io.File(res.getString("shot")).toPath());
                    res.put("jpg_b64", android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP));
                } catch (Throwable t) {
                    res.put("inline_error", String.valueOf(t));
                }
            }
            if (req != null && req.has("_id")) res.put("_id", req.get("_id"));
            OutputStream os = s.getOutputStream();
            os.write((res.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
        } catch (Exception e) {
            log("handle: " + e);
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    static void log(String s) {
        System.err.println(s);
    }
}

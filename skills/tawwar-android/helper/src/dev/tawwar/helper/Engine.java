package dev.tawwar.helper;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

/**
 * Commands (all JSON). "d" picks the display: "v" = the hidden screen, 0 = the real screen.
 * Without "d" the hidden screen is used when it exists, otherwise the real one.
 *  ping | display {w,h,dpi} | close | shot {path,maxW,q} | tree
 *  click {i|text|id} | type {text, into:{i|text|id|edit:true}} | scroll {dir:"down"|"up", i?}
 *  tap {x,y} | swipe {x1,y1,x2,y2,ms} | key {key} | launch {pkg|url|component}
 *  wait {text|id, gone?, timeout} | sleep {ms} | run {steps:[...], tree?:true} | look (shot + tree)
 *  back | home | recents | enter are short for key; {op} or {do} is read as {cmd}
 *  "s" names the session: each has its own hidden screen, and sessions work side by side
 *  click, type and scroll wait up to 3 s for their element ("wait" ms changes it, 0 = no waiting)
 *  any request: inline:true puts the JPEG in the reply as jpg_b64
 */
final class Engine {

    /** The device's own screen {w, h, dpi}, so the hidden one matches it: tablets lying down, phones upright. */
    static int[] screen() {
        try { return parseScreen(sh("wm size; wm density", 10000)); } catch (Exception e) { return parseScreen(""); }
    }

    static int[] parseScreen(String t) {
        int a = 1080, b = 2400, dpi = 420;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("size: (\\d+)x(\\d+)").matcher(t);
        while (m.find()) { a = Integer.parseInt(m.group(1)); b = Integer.parseInt(m.group(2)); } // an override comes last
        m = java.util.regex.Pattern.compile("density: (\\d+)").matcher(t);
        while (m.find()) dpi = Integer.parseInt(m.group(1));
        int lo = Math.min(a, b), hi = Math.max(a, b);
        return lo * 160 / dpi >= 600 ? new int[]{hi, lo, dpi} : new int[]{lo, hi, dpi};
    }

    static int display(JSONObject q) throws Exception {
        Object d = q.opt("d");
        VD v = VD.of(q.optString("s"));
        if (d == null) return v.vd != null ? v.id() : 0;
        if ("v".equals(String.valueOf(d))) {
            if (v.vd == null) { int[] s = screen(); hidden(v, s[0], s[1], s[2]); } // the helper may have restarted: make the hidden screen again
            return v.id();
        }
        return q.optInt("d", 0);
    }

    static JSONObject exec(JSONObject q) throws Exception {
        VD v = VD.of(q.optString("s"));
        synchronized (v) { // in order within a session; other sessions do not wait
            Main.lastUse = v.lastUse = System.currentTimeMillis();
            try { return exec(q, v); } finally { v.lastUse = System.currentTimeMillis(); }
        }
    }

    private static JSONObject exec(JSONObject q, VD v) throws Exception {
        String cmd = q.optString("cmd", q.optString("do", q.optString("op"))).trim();
        if (cmd.equals("back") || cmd.equals("home") || cmd.equals("enter") || cmd.equals("recents")) {
            q.put("key", cmd.equals("recents") ? "APP_SWITCH" : cmd);
            cmd = "key";
        }
        JSONObject r = new JSONObject().put("ok", true).put("cmd", cmd);
        switch (cmd) {
            case "ping":
                r.put("display", v.id()).put("flags", v.flagsUsed);
                return r;
            case "display": {
                int[] s = screen();
                int id = hidden(v, q.optInt("w", s[0]), q.optInt("h", s[1]), q.optInt("dpi", s[2]));
                return r.put("display", id).put("w", v.w).put("h", v.h).put("flags", v.flagsUsed);
            }
            case "close":
                v.close();
                return r;
            case "shot": {
                int d = display(q);
                String path = q.optString("path", Main.DIR + "/shot" + (v.session.isEmpty() ? "" : "_" + v.session) + ".jpg");
                if (d == 0) {
                    String full = Main.DIR + "/full" + v.session + ".png";
                    sh("screencap -p " + full, 20000);
                    android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(full);
                    int maxW = q.optInt("maxW", 1280);
                    if (b.getWidth() > maxW) b = android.graphics.Bitmap.createScaledBitmap(b, maxW, Math.round(b.getHeight() * (maxW / (float) b.getWidth())), true);
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(path)) {
                        b.compress(android.graphics.Bitmap.CompressFormat.JPEG, q.optInt("q", 80), fo);
                    }
                    return r.put("shot", path).put("w", b.getWidth()).put("h", b.getHeight()).put("display", 0);
                }
                v.waitFrame(4000); // an app that is just opening
                int[] wh = v.shot(path, q.optInt("maxW", 0), q.optInt("q", 80));
                return r.put("shot", path).put("w", wh[0]).put("h", wh[1]).put("display", d).put("fullW", v.w).put("fullH", v.h);
            }
            case "look": {
                // picture and element list in one go
                JSONObject sq = new JSONObject(q.toString()).put("cmd", "shot");
                JSONObject sr = exec(sq);
                for (String k : new String[]{"shot", "w", "h", "fullW", "fullH", "display"}) if (sr.has(k)) r.put(k, sr.get(k));
                return r.put("out", Ui.tree(display(q)));
            }
            case "tree": {
                int d = display(q);
                return r.put("display", d).put("out", Ui.tree(d));
            }
            case "click": {
                int d = display(q);
                AccessibilityNodeInfo n = Ui.await(d, q, q.optLong("wait", 3000));
                return r.put("did", Ui.click(d, n)).put("target", label(n));
            }
            case "type": {
                int d = display(q);
                JSONObject into = q.optJSONObject("into");
                if (into == null) into = new JSONObject().put("edit", true);
                if (!into.has("edit") && into.isNull("i")) into.put("edit", true);
                AccessibilityNodeInfo n = Ui.await(d, into, q.optLong("wait", 3000));
                boolean ok = Ui.setText(n, q.optString("text"));
                return r.put("ok", ok).put("target", label(n));
            }
            case "scroll": {
                int d = display(q);
                AccessibilityNodeInfo n = (!q.isNull("i") || q.has("text") || q.has("id")) ? Ui.await(d, q, q.optLong("wait", 3000)) : Ui.firstScrollable(d);
                if (n == null) throw new IllegalStateException("nothing scrollable");
                return r.put("ok", Ui.scroll(n, !"up".equals(q.optString("dir", "down"))));
            }
            case "tap": {
                int d = display(q);
                return r.put("out", sh("input -d " + d + " tap " + q.getInt("x") + " " + q.getInt("y"), 10000));
            }
            case "swipe": {
                int d = display(q);
                return r.put("out", sh("input -d " + d + " swipe " + q.getInt("x1") + " " + q.getInt("y1") + " "
                        + q.getInt("x2") + " " + q.getInt("y2") + " " + q.optInt("ms", 300), 15000));
            }
            case "key": {
                int d = display(q);
                String k = q.getString("key").replaceAll("[^A-Za-z0-9_]", "");
                if (!k.startsWith("KEYCODE_") && !k.matches("\\d+")) k = "KEYCODE_" + k.toUpperCase();
                return r.put("out", sh("input -d " + d + " keyevent " + k, 10000));
            }
            case "launch": {
                int d = display(q);
                String disp = " --display " + d;
                String out;
                if (q.has("url")) {
                    String url = q.getString("url").replace("'", "%27");
                    // NEW_TASK | MULTIPLE_TASK | NEW_DOCUMENT: a separate window, so the person's own one stays put
                    String browser = q.optString("pkg", "com.android.chrome");
                    out = sh("am start" + disp + " -W -a android.intent.action.VIEW -d '" + url + "' -f 0x18080000 " + safe(browser), 30000);
                } else {
                    String comp = q.optString("component", "");
                    if (comp.isEmpty()) {
                        String pkg = safe(q.getString("pkg"));
                        String res = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + pkg, 10000).trim();
                        String[] lines = res.split("\n");
                        comp = lines[lines.length - 1].trim();
                        if (!comp.contains("/")) throw new IllegalStateException("no launcher activity for " + pkg + ": " + res);
                    }
                    String flags = q.optBoolean("newInstance") ? " -f 0x18000000" : " -f 0x10000000";
                    out = sh("am start" + disp + " -W" + flags + " -n " + safe(comp), 30000);
                }
                return r.put("out", out).put("display", d);
            }
            case "wait": {
                int d = display(q);
                long until = System.currentTimeMillis() + q.optLong("timeout", 10000);
                boolean gone = q.optBoolean("gone");
                while (true) {
                    boolean found;
                    try { Ui.find(d, q); found = true; } catch (IllegalStateException e) { found = false; }
                    if (found != gone) return r;
                    if (System.currentTimeMillis() > until) return r.put("ok", false).put("error", "timeout waiting for " + q);
                    Thread.sleep(300);
                }
            }
            case "sleep":
                Thread.sleep(Math.min(q.optLong("ms", 500), 60000));
                return r;
            case "run": {
                JSONArray steps = q.getJSONArray("steps");
                JSONArray log = new JSONArray();
                boolean ok = true;
                for (int i = 0; i < steps.length(); i++) {
                    JSONObject st = steps.getJSONObject(i);
                    if (!st.has("d") && q.has("d")) st.put("d", q.get("d"));
                    st.put("s", v.session);
                    JSONObject sr;
                    try { sr = exec(st); } catch (Throwable t) { sr = new JSONObject().put("ok", false).put("error", String.valueOf(t)); }
                    sr.put("step", i);
                    sr.remove("out");
                    if (sr.has("shot")) for (String k : new String[]{"shot", "w", "h", "fullW", "fullH"}) if (sr.has(k)) r.put(k, sr.get(k));
                    log.put(sr);
                    if (!sr.optBoolean("ok") && !st.optBoolean("optional")) { ok = false; break; }
                }
                r.put("ok", ok).put("log", log);
                if (q.optBoolean("tree", true)) {
                    JSONObject tq = new JSONObject().put("cmd", "tree").put("s", v.session);
                    if (q.has("d")) tq.put("d", q.get("d"));
                    try { r.put("out", exec(tq).optString("out")); } catch (Throwable ignored) {}
                }
                return r;
            }
            default:
                if (cmd.startsWith("web.")) return Web.exec(cmd, q, r);
                return r.put("ok", false).put("error", (cmd.isEmpty() ? "no cmd" : "unknown cmd " + cmd)
                        + "; use one of: display close shot tree look click type scroll tap swipe key back home enter launch wait sleep run");
        }
    }

    static String label(AccessibilityNodeInfo n) {
        String t = Ui.s(n.getText());
        if (t.isEmpty()) t = Ui.s(n.getContentDescription());
        Rect b = Ui.bounds(n);
        return t + " @" + b.centerX() + "," + b.centerY();
    }

    static String safe(String s) { return s.replaceAll("[^A-Za-z0-9._/$-]", ""); }

    /** Makes (or reuses) the hidden screen; its keyboard never shows on the person's screen. */
    static int hidden(VD v, int w, int h, int dpi) throws Exception {
        int id = v.ensure(w, h, dpi);
        if (id != v.imeFixed) {
            try {
                // IWindowManager.setDisplayImePolicy(id, DISPLAY_IME_POLICY_HIDE = 2), as scrcpy does
                Class<?> sm = Class.forName("android.os.ServiceManager");
                Object binder = sm.getMethod("getService", String.class).invoke(null, "window");
                Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
                Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, binder);
                wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class).invoke(wm, id, 2);
            } catch (Throwable t) {
                Main.log("ime policy: " + t);
            }
            v.imeFixed = id;
        }
        return id;
    }

    static String sh(String cmd, long timeoutMs) throws Exception {
        Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Thread t = new Thread(() -> {
            try (InputStream in = p.getInputStream(); InputStream er = p.getErrorStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) synchronized (bo) { bo.write(b, 0, n); }
                while ((n = er.read(b)) > 0) synchronized (bo) { bo.write(b, 0, n); }
            } catch (Exception ignored) {}
        });
        t.start();
        t.join(timeoutMs);
        if (t.isAlive()) p.destroy();
        synchronized (bo) { return new String(bo.toByteArray(), StandardCharsets.UTF_8); }
    }

    private Engine() {}
}

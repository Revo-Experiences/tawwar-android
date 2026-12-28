package dev.tawwar.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Who is working on the device. Every chat names its session ("s"); each has its own queue and hidden
 * screen. An app can be open on one screen only, so the session that opens it holds it until it is done.
 */
final class Sessions {
    private Sessions() {}

    static final long ACTIVE = 5 * 60 * 1000L;   // still counted as working this long after its last command
    static final long HOLD = 10 * 60 * 1000L;    // and keeps the apps it opened this long
    private static final Pattern TOUCHES = Pattern.compile(
            "\\b(am\\s+(start|start-activity|force-stop|kill|instrument)|monkey|pm\\s+(install|uninstall|clear)|cmd\\s+package\\s+(install|uninstall))\\b");

    private static final class One {
        String task = "";
        long last;
        int running;
        final Set<String> apps = new LinkedHashSet<>();
    }

    private static final Map<String, One> all = new ConcurrentHashMap<>();

    static String name(JSONObject q) { return q.optString("s").replaceAll("[^A-Za-z0-9_-]", ""); }

    private static long quiet(One o) { return o.running > 0 ? 0 : System.currentTimeMillis() - o.last; }

    /** Notes the start of a command. Returns the refusal when it would take an app from another session, else null. */
    static synchronized JSONObject begin(String s, JSONObject q) throws Exception {
        Set<String> opens = new LinkedHashSet<>();
        JSONObject req = q.optJSONObject("req");
        if (req != null) {
            opened(req, opens);
            JSONArray steps = req.optJSONArray("steps");
            if (steps != null) for (int i = 0; i < steps.length(); i++) if (steps.optJSONObject(i) != null) opened(steps.getJSONObject(i), opens);
        }
        String cmd = "exec".equals(q.optString("op")) ? q.optString("cmd") : "";
        boolean touches = TOUCHES.matcher(cmd).find(), force = q.optBoolean("force");
        for (Map.Entry<String, One> e : all.entrySet()) {
            One o = e.getValue();
            if (e.getKey().equals(s) || quiet(o) > HOLD) continue;
            for (String app : o.apps) {
                if (!opens.contains(app) && !(touches && has(cmd, app))) continue;
                if (force) { o.apps.remove(app); break; }
                return new JSONObject().put("ok", false).put("busy", true).put("app", app).put("by", line(e.getKey(), o))
                        .put("error", app + " is being tested by another chat (" + line(e.getKey(), o)
                                + "). Not run. Do other work, look again with {op:\"who\"}, and tell the user your test is waiting for that chat");
            }
        }
        One me = all.computeIfAbsent(s, k -> new One());
        if (quiet(me) > HOLD) me.apps.clear();
        if (!q.optString("task").isEmpty()) me.task = q.optString("task");
        me.apps.addAll(opens);
        me.running++;
        me.last = System.currentTimeMillis();
        return null;
    }

    static synchronized void end(String s) {
        One me = all.get(s);
        if (me == null) return;
        me.running = Math.max(0, me.running - 1);
        me.last = System.currentTimeMillis();
    }

    static synchronized void done(String s) { all.remove(s); }

    private static boolean has(String cmd, String app) {
        return Pattern.compile("(?<![A-Za-z0-9_.])" + Pattern.quote(app) + "(?![A-Za-z0-9_]|\\.[a-z])").matcher(cmd).find();
    }

    private static void opened(JSONObject step, Set<String> out) {
        String c = step.optString("cmd", step.optString("do", step.optString("op")));
        if (!"launch".equals(c) || step.has("url") || "0".equals(step.optString("d"))) return;
        String app = step.optString("pkg");
        if (app.isEmpty()) app = step.optString("component").split("/")[0];
        if (!app.isEmpty()) out.add(app);
    }

    private static String line(String s, One o) {
        return (s.isEmpty() ? "unnamed chat" : s) + (o.task.isEmpty() ? "" : ": " + o.task)
                + (o.running > 0 ? ", working now" : ", last command " + quiet(o) / 1000 + " s ago");
    }

    /** The other sessions at work, or null when there are none. */
    static synchronized JSONArray others(String s) throws Exception {
        JSONArray a = new JSONArray();
        for (Map.Entry<String, One> e : all.entrySet()) {
            One o = e.getValue();
            if (e.getKey().equals(s) || quiet(o) > ACTIVE) continue;
            a.put(new JSONObject().put("s", e.getKey()).put("task", o.task).put("working", o.running > 0)
                    .put("lastSec", quiet(o) / 1000).put("apps", new JSONArray(o.apps)));
        }
        return a.length() == 0 ? null : a;
    }
}

package dev.tawwar.helper;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.SparseArray;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads and drives what is on a display through the accessibility tree (text, buttons, fields). */
final class Ui {
    private static UiAutomation ua;
    private static HandlerThread thread;
    private static final Map<Integer, List<AccessibilityNodeInfo>> last = new java.util.concurrent.ConcurrentHashMap<>();

    static synchronized UiAutomation get() throws Exception {
        if (ua != null) return ua;
        Class<?> iConn = Class.forName("android.app.IUiAutomationConnection");
        Object conn = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        thread = new HandlerThread("ua");
        thread.start();
        UiAutomation u = null;
        Throwable err = null;
        for (Constructor<?> c : UiAutomation.class.getDeclaredConstructors()) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length != 2 || p[1] != iConn) continue;
            try {
                c.setAccessible(true);
                if (p[0] == Looper.class) { u = (UiAutomation) c.newInstance(thread.getLooper(), conn); break; }
                if (Context.class.isAssignableFrom(p[0])) u = (UiAutomation) c.newInstance(Ctx.fake, conn);
            } catch (Throwable t) { err = t; }
        }
        if (u == null) throw new IllegalStateException("UiAutomation unavailable: " + err);
        Method connect = null;
        for (Method m : UiAutomation.class.getDeclaredMethods()) {
            if (!m.getName().equals("connect")) continue;
            if (m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == int.class) { connect = m; break; }
            if (m.getParameterTypes().length == 0 && connect == null) connect = m;
        }
        if (connect == null) throw new IllegalStateException("UiAutomation.connect missing");
        connect.setAccessible(true);
        // 1 = FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES: never switch off the person's own accessibility apps
        if (connect.getParameterTypes().length == 1) connect.invoke(u, 1); else connect.invoke(u);
        AccessibilityServiceInfo info = u.getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            u.setServiceInfo(info);
        }
        ua = u;
        return ua;
    }

    static List<AccessibilityWindowInfo> windows(int display) throws Exception {
        UiAutomation u = get();
        SparseArray<List<AccessibilityWindowInfo>> all = u.getWindowsOnAllDisplays();
        List<AccessibilityWindowInfo> ws = all.get(display);
        return ws == null ? new ArrayList<>() : ws;
    }

    /** All meaningful nodes on a display, top window first. */
    static List<AccessibilityNodeInfo> nodes(int display) throws Exception {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityWindowInfo w : windows(display)) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null) walk(root, out, 0);
        }
        return out;
    }

    private static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 80) return;
        if (!n.isVisibleToUser()) return;
        if (meaningful(n)) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, depth + 1);
    }

    private static boolean meaningful(AccessibilityNodeInfo n) {
        return s(n.getText()).length() > 0 || s(n.getContentDescription()).length() > 0 || n.isClickable()
                || n.isEditable() || n.isScrollable() || n.isCheckable() || s(n.getHintText()).length() > 0;
    }

    static String s(CharSequence c) { return c == null ? "" : c.toString().replace('\n', ' ').trim(); }

    static String q(String v) {
        if (v.length() > 120) v = v.substring(0, 117) + "...";
        return '"' + v.replace("\"", "'") + '"';
    }

    /** One line per element: index, centre x,y, class, "text", desc, hint, #id, flags. */
    static String tree(int display) throws Exception {
        List<AccessibilityNodeInfo> ns = nodes(display);
        last.put(display, ns);
        StringBuilder sb = new StringBuilder();
        Rect r = new Rect();
        for (int i = 0; i < ns.size(); i++) {
            AccessibilityNodeInfo n = ns.get(i);
            n.getBoundsInScreen(r);
            sb.append(i).append(' ').append(r.centerX()).append(',').append(r.centerY()).append(' ');
            String cls = s(n.getClassName());
            sb.append(cls.substring(cls.lastIndexOf('.') + 1));
            String t = s(n.getText()), d = s(n.getContentDescription()), hnt = s(n.getHintText());
            if (t.length() > 0) sb.append(' ').append(q(t));
            if (d.length() > 0 && !d.equals(t)) sb.append(" desc=").append(q(d));
            if (hnt.length() > 0 && !hnt.equals(t)) sb.append(" hint=").append(q(hnt));
            String id = s(n.getViewIdResourceName());
            if (id.length() > 0) sb.append(" #").append(id.substring(id.indexOf('/') + 1));
            if (n.isClickable()) sb.append(" click");
            if (n.isEditable()) sb.append(" edit");
            if (n.isScrollable()) sb.append(" scroll");
            if (n.isCheckable()) sb.append(n.isChecked() ? " checked" : " unchecked");
            if (n.isFocused()) sb.append(" focused");
            if (!n.isEnabled()) sb.append(" disabled");
            String pkg = s(n.getPackageName());
            if (i == 0 || !pkg.equals(s(ns.get(i - 1).getPackageName()))) sb.append(" [").append(pkg).append(']');
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Finds an element by "i" (index in the last tree), "id", or "text" (text, description or hint). */
    static AccessibilityNodeInfo find(int display, JSONObject q) throws Exception {
        if (!q.isNull("i")) {
            List<AccessibilityNodeInfo> l = last.get(display);
            int i = q.getInt("i");
            if (l != null && i >= 0 && i < l.size()) {
                AccessibilityNodeInfo n = l.get(i);
                if (n.refresh()) return n;
            }
            throw new IllegalStateException("element " + i + " is gone; read the screen again");
        }
        List<AccessibilityNodeInfo> ns = nodes(display);
        String id = q.optString("id", "");
        String want = q.optString("text", "").toLowerCase(Locale.ROOT);
        boolean edit = q.optBoolean("edit");
        AccessibilityNodeInfo partial = null;
        for (AccessibilityNodeInfo n : ns) {
            if (edit && !n.isEditable()) continue;
            if (id.length() > 0) {
                String rid = s(n.getViewIdResourceName());
                if (rid.equals(id) || rid.endsWith("/" + id)) return n;
                continue;
            }
            if (want.isEmpty()) { if (edit) return n; continue; }
            String[] fields = {s(n.getText()), s(n.getContentDescription()), s(n.getHintText())};
            for (String f : fields) {
                String lf = f.toLowerCase(Locale.ROOT);
                if (lf.equals(want)) return n;
                if (partial == null && lf.contains(want)) partial = n;
            }
        }
        if (partial != null) return partial;
        throw new IllegalStateException("not found: " + q);
    }

    /** Like find, but gives a screen that is still loading some time. Says what was on it when nothing turns up. */
    static AccessibilityNodeInfo await(int display, JSONObject q, long ms) throws Exception {
        long until = System.currentTimeMillis() + Math.min(ms, 60000);
        while (true) {
            try {
                return find(display, q);
            } catch (IllegalStateException e) {
                if (!q.isNull("i")) throw e; // a number from an old list never comes back
                if (System.currentTimeMillis() >= until) throw new IllegalStateException(e.getMessage() + ". " + seen(display));
            }
            Thread.sleep(250);
        }
    }

    /** The names on the screen, in short. */
    private static String seen(int display) throws Exception {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (AccessibilityNodeInfo n : nodes(display)) {
            String t = s(n.getText());
            if (t.isEmpty()) t = s(n.getContentDescription());
            if (t.isEmpty()) t = s(n.getHintText());
            if (!t.isEmpty()) names.add(t.length() > 40 ? t.substring(0, 37) + "..." : t);
            if (names.size() >= 25) break;
        }
        return names.isEmpty() ? "The screen names no elements: launch the app first, or use shot and tap" : "On screen: " + String.join(" | ", names);
    }

    static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    /** Clicks the element (or its nearest clickable parent); falls back to a real tap at its centre. */
    static String click(int display, AccessibilityNodeInfo n) throws Exception {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "clicked";
        Rect r = bounds(n);
        Engine.sh("input -d " + display + " tap " + r.centerX() + " " + r.centerY(), 10000);
        return "tapped " + r.centerX() + "," + r.centerY();
    }

    static boolean setText(AccessibilityNodeInfo n, String text) {
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    static boolean scroll(AccessibilityNodeInfo n, boolean forward) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isScrollable()) c = c.getParent();
        if (c == null) return false;
        return c.performAction(forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    static AccessibilityNodeInfo firstScrollable(int display) throws Exception {
        for (AccessibilityNodeInfo n : nodes(display)) if (n.isScrollable()) return n;
        return null;
    }

    private Ui() {}
}

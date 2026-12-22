package dev.tawwar.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small persisted counters and the last thing Claude did, shown in the app and the widget. */
final class State {
    private State() {}

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("tawwar", 0); }

    private static String today() { return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()); }

    static void record(Context c, String action, boolean install) {
        SharedPreferences sp = p(c);
        String d = today();
        int n = d.equals(sp.getString("day", "")) ? sp.getInt("n", 0) : 0;
        SharedPreferences.Editor e = sp.edit()
                .putString("day", d).putInt("n", n + 1)
                .putString("last", action).putLong("lastT", System.currentTimeMillis());
        if (install) e.putInt("installs", sp.getInt("installs", 0) + 1);
        e.apply();
        TawwarWidget.updateAll(c);
    }

    static int todayCount(Context c) {
        SharedPreferences sp = p(c);
        return today().equals(sp.getString("day", "")) ? sp.getInt("n", 0) : 0;
    }

    static int installs(Context c) { return p(c).getInt("installs", 0); }

    static String lastLine(Context c) {
        SharedPreferences sp = p(c);
        String a = sp.getString("last", null);
        if (a == null) return L.s("لسه Claude ما عملش حاجة");
        return L.s("آخر حاجة: ") + L.now(a) + " · " + ago(sp.getLong("lastT", 0));
    }

    static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (L.en) return s < 60 ? "just now" : s < 3600 ? s / 60 + " min ago" : s < 86400 ? s / 3600 + " h ago" : s / 86400 + " d ago";
        if (s < 60) return "دلوقتي";
        if (s < 3600) return "من " + (s / 60) + " دقيقة";
        if (s < 86400) return "من " + (s / 3600) + " ساعة";
        return "من " + (s / 86400) + " يوم";
    }

    /** The link of the bridge page this device listens to; null until the person adds one. */
    static BridgeLink bridge(Context c) { return BridgeLink.parse(p(c).getString("bridge", null)); }

    /** Links used before on this device, newest first. */
    static java.util.List<String> bridges(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String s : p(c).getString("bridges", "").split("\n")) if (!s.isEmpty()) l.add(s);
        return l;
    }

    static void setBridge(Context c, BridgeLink b) {
        java.util.List<String> l = bridges(c);
        l.remove(b.url);
        l.add(0, b.url);
        while (l.size() > 5) l.remove(l.size() - 1);
        p(c).edit().putString("bridge", b.url).putString("bridges", String.join("\n", l)).commit();
    }

    static boolean wantOn(Context c) { return p(c).getBoolean("on", true); }

    static void setWantOn(Context c, boolean on) { p(c).edit().putBoolean("on", on).apply(); }
}

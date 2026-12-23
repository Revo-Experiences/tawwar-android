package dev.tawwar.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;
import android.webkit.WebView;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

/**
 * One WebView profile, with its own cookies, for each bridge. Every Claude account so keeps its own
 * sign-in, and moving between accounts takes one tap. The first bridge gets the default profile,
 * which holds the sign-in from before this existed.
 */
final class Prof {
    private Prof() {}

    /** False on an old WebView: then all bridges share one sign-in, as before. */
    static boolean ok() {
        try { return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE); } catch (Throwable t) { return false; }
    }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("profiles", 0); }

    private static synchronized String name(Context c, BridgeLink b) {
        if (b == null) return Profile.DEFAULT_PROFILE_NAME;
        SharedPreferences p = p(c);
        String n = p.getString(b.url, null);
        if (n != null) return n;
        n = p.getBoolean("defaultTaken", false) ? "b" + Integer.toHexString(b.url.hashCode()) : Profile.DEFAULT_PROFILE_NAME;
        p.edit().putString(b.url, n).putBoolean("defaultTaken", true).commit();
        return n;
    }

    static CookieManager cookies(Context c, BridgeLink b) {
        if (!ok()) return CookieManager.getInstance();
        try { return ProfileStore.getInstance().getOrCreateProfile(name(c, b)).getCookieManager(); }
        catch (Throwable t) { return CookieManager.getInstance(); }
    }

    /** Must run right after the WebView is made, before it does anything. */
    static void apply(Context c, WebView w, BridgeLink b) {
        if (!ok()) return;
        String n = name(c, b);
        ProfileStore.getInstance().getOrCreateProfile(n);
        WebViewCompat.setProfile(w, n);
    }

    static boolean signedIn(Context c, BridgeLink b) {
        String k = cookies(c, b).getCookie("https://claude.ai");
        return k != null && k.contains("sessionKey=");
    }

    static String label(Context c, String url) { return p(c).getString("label:" + url, ""); }

    /** The account's name, or the end of its link when it has none. */
    static String title(Context c, String url) {
        String l = label(c, url);
        return l.isEmpty() ? "…" + url.substring(Math.max(0, url.length() - 6)) : l;
    }

    static void setLabel(Context c, String url, String v) { p(c).edit().putString("label:" + url, v).apply(); }
}

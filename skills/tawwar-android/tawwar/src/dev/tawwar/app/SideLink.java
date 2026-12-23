package dev.tawwar.app;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewCompat;

import org.json.JSONObject;

import java.util.Collections;

/**
 * The connection to one more account's bridge, next to the chosen one. Every signed-in account stays
 * connected, so nobody has to switch. It never shows a page: signing in happens on the chosen bridge.
 */
final class SideLink {
    final BridgeLink bridge;
    volatile boolean linked;
    private final AgentService service;
    private WebView web;
    private long lastPage;
    private int tries;
    private boolean signedOut;

    SideLink(AgentService s, BridgeLink b) {
        service = s;
        bridge = b;
        open();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void open() {
        lastPage = System.currentTimeMillis();
        web = new WebView(service);
        Prof.apply(service, web, bridge);
        AgentService.basics(web);
        CookieManager cm = Prof.cookies(service, bridge);
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                return req.isForMainFrame() && !AgentService.allowedHost(req.getUrl().getHost());
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (v == web) { linked = false; lastPage = 0; } // check() opens a new page
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                Prof.cookies(service, bridge).flush();
                String path = url == null ? null : Uri.parse(url).getPath();
                if (path != null && path.startsWith("/login")) { signedOut = true; set(false); }
            }
        });
        WebViewCompat.addWebMessageListener(web, "claudeAgent", Collections.singleton(bridge.origin), (v, msg, origin, main, reply) -> {
            if (origin == null || !bridge.origin.equals(origin.toString().replaceAll("/$", ""))) return;
            JSONObject q;
            try { q = new JSONObject(msg.getData()); } catch (Exception e) { return; }
            lastPage = System.currentTimeMillis();
            if ("status".equals(q.optString("op"))) {
                boolean on = q.optBoolean("linked", linked);
                if (on) { tries = 0; signedOut = false; }
                set(on);
                try { reply.postMessage(new JSONObject().put("id", q.opt("id")).put("ok", true).toString()); } catch (Exception ignored) {}
                return;
            }
            service.run(q, reply);
        });
        web.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, 1280, 800);
        web.loadUrl(bridge.url);
    }

    private void set(boolean on) {
        if (linked == on) return;
        linked = on;
        service.changed();
    }

    /** Once a minute: a page that went quiet or never answered is replaced. */
    void check() {
        if (signedOut) return;
        long quiet = System.currentTimeMillis() - lastPage;
        if (quiet > (linked ? AgentService.QUIET_MS : Math.min(5, 1 + tries) * 60 * 1000L)) renew();
    }

    void renew() {
        tries++;
        close();
        open();
    }

    void close() {
        set(false);
        if (web != null) { web.destroy(); web = null; }
    }
}

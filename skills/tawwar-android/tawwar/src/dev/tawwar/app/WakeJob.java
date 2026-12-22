package dev.tawwar.app;

import android.annotation.SuppressLint;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.util.Collections;

/**
 * Every ~15 minutes, while Tawwar is off, takes a quick silent look at the bridge
 * page. If Claude has asked for the tablet (or left commands waiting), it starts
 * the full connection; otherwise it closes again within a minute.
 */
public class WakeJob extends JobService {
    private static final int JOB_ID = 42;
    private WebView web;
    private BridgeLink bridge;
    private JobParameters params;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = () -> finish();

    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, WakeJob.class))
                    .setPeriodic(15 * 60 * 1000L, 5 * 60 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build());
        } catch (Throwable ignored) {
            // A missing wake-up check must never stop the app from opening.
        }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        if (AgentService.instance != null) return false; // already connected
        bridge = State.bridge(this);
        if (bridge == null) return false; // no bridge link yet
        params = p;
        open();
        main.postDelayed(giveUp, 90 * 1000L);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        cleanup();
        return false;
    }

    private void finish() {
        cleanup();
        if (params != null) {
            JobParameters p = params;
            params = null;
            jobFinished(p, false);
        }
    }

    private void cleanup() {
        main.removeCallbacks(giveUp);
        if (web != null) {
            web.destroy();
            web = null;
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void open() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) { finish(); return; }
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                return !AgentService.allowedHost(u.getHost()); // never leave claude.ai here
            }
        });
        web.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, 1280, 800);
        WebViewCompat.addWebMessageListener(web, "claudeAgent",
                Collections.singleton(bridge.origin), this::onMessage);
        web.loadUrl(bridge.url);
    }

    private void onMessage(WebView v, WebMessageCompat msg, Uri origin, boolean mainFrame, JavaScriptReplyProxy reply) {
        if (origin == null || !bridge.origin.equals(origin.toString().replaceAll("/$", ""))) return;
        try {
            JSONObject q = new JSONObject(msg.getData());
            JSONObject r = new JSONObject();
            r.put("id", q.opt("id"));
            String op = q.optString("op");
            switch (op) {
                case "mode": r.put("ok", true); r.put("mode", "check"); break;
                case "wake":
                    r.put("ok", true);
                    try {
                        startForegroundService(new Intent(this, AgentService.class));
                    } catch (Exception e) {
                        r.put("ok", false);
                        r.put("error", String.valueOf(e));
                    }
                    main.postDelayed(this::finish, 1500);
                    break;
                case "sleep": r.put("ok", true); main.postDelayed(this::finish, 500); break;
                default: r.put("ok", false); r.put("error", "not connected"); break;
            }
            reply.postMessage(r.toString());
        } catch (Exception ignored) {}
    }
}

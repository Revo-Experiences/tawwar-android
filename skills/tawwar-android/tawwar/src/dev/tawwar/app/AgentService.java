package dev.tawwar.app;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps one WebView open on the owner's private "bridge" page on claude.ai.
 * The page reads commands that Claude writes to the page's database and
 * passes them here; results go back the same way. Only the bridge page's
 * own origin can talk to this service.
 */
public class AgentService extends Service {
    static final String VERSION = "2.9.0";
    static String NO_BRIDGE = L.s("دوس «رابط الجسر» والصق الرابط بتاعك");
    static final String ACTION_STOP = "dev.tawwar.app.STOP";
    static final String CH = "link";          // the connection notice: silent, can be swiped or turned off
    static final String CH_MSG = "messages";  // Claude's "done" messages: normal notifications
    private static final int NID = 1;
    private static int msgId = 100;

    static AgentService instance;
    static volatile String bridgeState = L.s("بيفتح صفحة الجسر…");
    static volatile boolean linked;
    /** True while claude.ai is showing its sign-in page: only then does the app show the page. */
    static volatile boolean needsLogin;
    /** Shows the page in the app even when no sign-in was noticed (button, or no answer from the bridge). */
    static volatile boolean showPage;
    private int bounces;
    static final long IDLE_MS = 60 * 60 * 1000L; // stops itself an hour after the last work or use of the device
    static volatile long lastUse;
    private final Runnable idleCheck = new Runnable() {
        @Override public void run() {
            if (instance == null) return;
            if (screenOn()) lastUse = System.currentTimeMillis();
            if (System.currentTimeMillis() - lastUse > IDLE_MS && !charging()) { stopSelf(); return; }
            watch();
            syncSides();
            for (SideLink s : sides) if (!offline) s.check();
            main.postDelayed(this, 60000);
        }
    };
    static Runnable onStateChange;

    // ---- keeping the connection alive
    /** The connection worked and then stopped; it is being brought back. */
    static volatile boolean dropped;
    static volatile boolean offline;
    static final long QUIET_MS = 240 * 1000L; // the page speaks up every 2 minutes; twice that means it sleeps
    private long lastPage = System.currentTimeMillis();
    private int tries;
    private android.net.ConnectivityManager.NetworkCallback net;
    private final Runnable again = this::reconnect;

    /** The other signed-in accounts, connected at the same time. */
    private final java.util.List<SideLink> sides = new java.util.concurrent.CopyOnWriteArrayList<>();

    private boolean screenOn() {
        android.os.PowerManager p = getSystemService(android.os.PowerManager.class);
        return p != null && p.isInteractive();
    }

    /** Opens a connection for every signed-in account besides the chosen one, and drops those no longer wanted. */
    private void syncSides() {
        if (instance != this) return;
        java.util.Map<String, BridgeLink> want = new java.util.LinkedHashMap<>();
        if (Prof.ok() && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            BridgeLink cur = State.bridge(this);
            for (String u : State.bridges(this)) {
                BridgeLink b = BridgeLink.parse(u);
                if (b != null && (cur == null || !b.url.equals(cur.url)) && Prof.signedIn(this, b)) want.put(b.url, b);
            }
        }
        for (SideLink s : sides) if (want.remove(s.bridge.url) == null) { sides.remove(s); s.close(); }
        for (BridgeLink b : want.values()) sides.add(new SideLink(this, b));
    }

    /** Is this account's bridge connected right now? */
    static boolean linkedTo(android.content.Context c, String url) {
        AgentService a = instance;
        if (a == null) return false;
        BridgeLink cur = State.bridge(c);
        if (cur != null && cur.url.equals(url)) return linked;
        for (SideLink s : a.sides) if (s.bridge.url.equals(url)) return s.linked;
        return false;
    }

    static boolean anyLinked() {
        AgentService a = instance;
        if (a == null) return false;
        if (linked) return true;
        for (SideLink s : a.sides) if (s.linked) return true;
        return false;
    }

    /** "Main ✓ · Second ✓": every account and whether it is connected. */
    static String accountsLine(android.content.Context c) {
        StringBuilder b = new StringBuilder();
        for (String u : State.bridges(c)) b.append(b.length() > 0 ? " · " : "").append(Prof.title(c, u)).append(linkedTo(c, u) ? " ✓" : " ✗");
        return b.toString();
    }

    void changed() {
        main.post(() -> {
            TawwarWidget.updateAll(this);
            Runnable r = onStateChange;
            if (r != null) r.run();
        });
    }

    private boolean charging() {
        android.os.BatteryManager b = getSystemService(android.os.BatteryManager.class);
        return b != null && b.isCharging();
    }

    /** Once a minute: a page that went quiet, or a try that got no answer, is replaced by a new page. */
    private void watch() {
        if (bridge == null || web == null || needsLogin || offline || web.getParent() != null) return;
        long quiet = System.currentTimeMillis() - lastPage;
        long wait = linked ? QUIET_MS : Math.min(5, 1 + tries) * 60 * 1000L;
        if (quiet > wait) reconnect();
    }

    private void reconnect() {
        main.removeCallbacks(again);
        if (instance != this || bridge == null || needsLogin || offline) return;
        if (web != null && web.getParent() != null) return; // the person is looking at the page
        if (linked) dropped = true;
        tries++;
        lastPage = System.currentTimeMillis();
        renewWeb();
        setState(L.s("بيحاول يرجع لوحده. لو طوّل دوس «إعادة الاتصال»"));
    }

    /** The reconnect button. */
    void reconnectNow() {
        tries = 0;
        showPage = false;
        if (bridge != null && !needsLogin) { lastPage = System.currentTimeMillis(); renewWeb(); setState(L.s("بيفتح صفحة الجسر…")); }
        else openBridge();
    }

    private void watchNetwork() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        if (cm == null) return;
        net = new android.net.ConnectivityManager.NetworkCallback() {
            @Override public void onLost(android.net.Network n) {
                main.post(() -> {
                    if (instance != AgentService.this) return;
                    offline = true;
                    if (linked) dropped = true;
                    linked = false;
                    setState(L.s("مفيش إنترنت. هيرجع لوحده أول ما النت يرجع"));
                });
            }

            @Override public void onAvailable(android.net.Network n) {
                main.post(() -> {
                    if (instance != AgentService.this || !offline) return;
                    offline = false;
                    tries = 0;
                    main.postDelayed(again, 1500);
                    for (SideLink s : sides) s.renew();
                });
            }
        };
        try { cm.registerDefaultNetworkCallback(net); } catch (Throwable t) { net = null; }
    }

    WebView web;
    private volatile BridgeLink bridge;
    private boolean listening;
    /** The page has been on screen. Once taken off again it counts as hidden, and a hidden page goes to sleep. */
    boolean wasShown;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** One queue per session: in order within a chat, side by side between chats. */
    private final java.util.Map<String, ExecutorService> pools = new java.util.concurrent.ConcurrentHashMap<>();
    private final ExecutorService quick = Executors.newCachedThreadPool();

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        try { nm.deleteNotificationChannel("agent"); } catch (Throwable ignored) {} // old channel from 1.1
        NotificationChannel c = new NotificationChannel(CH, L.s("الاتصال (ممكن تقفله)"), NotificationManager.IMPORTANCE_MIN);
        c.setDescription(L.s("إشعار صامت إن طوّر شغال. تقدر تقفله من هنا، وطوّر هيفضل متصل عادي."));
        c.setShowBadge(false);
        nm.createNotificationChannel(c);
        NotificationChannel m = new NotificationChannel(CH_MSG, L.s("رسايل Claude"), NotificationManager.IMPORTANCE_HIGH);
        m.setDescription(L.s("لما Claude يخلص تطبيق أو يحتاجك"));
        nm.createNotificationChannel(m);
        startForeground(NID, notif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        lastUse = System.currentTimeMillis();
        main.postDelayed(idleCheck, 60000);
        offline = false;
        dropped = false;
        watchNetwork();
        WakeJob.schedule(this);
        setupWeb();
        syncSides();
        quick.submit(this::keepAwake);
        TawwarWidget.updateAll(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        instance = null;
        HelperPipe.closeAll();
        main.removeCallbacks(idleCheck);
        main.removeCallbacks(noAnswer);
        main.removeCallbacks(again);
        if (net != null) try { getSystemService(android.net.ConnectivityManager.class).unregisterNetworkCallback(net); } catch (Throwable ignored) {}
        dropped = false;
        for (SideLink s : sides) s.close();
        sides.clear();
        if (web != null) {
            ViewGroup p = (ViewGroup) web.getParent();
            if (p != null) p.removeView(web);
            web.destroy();
            web = null;
        }
        for (ExecutorService p : pools.values()) p.shutdownNow();
        quick.shutdownNow();
        linked = false;
        bridgeState = L.s("واقف");
        TawwarWidget.updateAll(this);
        Runnable r = onStateChange;
        if (r != null) r.run();
        super.onDestroy();
    }

    private Notification notif() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_fg)
                .setContentTitle(L.s("طوّر شغال"))
                .setContentText(L.s("هيقفل لوحده لما يخلص. تقدر تسحب الإشعار ده"))
                .setOngoing(false)
                .setShowWhen(false)
                .setContentIntent(pi)
                .build();
    }

    /** A normal notification from Claude, e.g. "your app is ready". Opens the app it names, else Claude. */
    void message(String title, String text, String pkg) {
        Intent i = null;
        if (pkg != null && !pkg.isEmpty()) i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) i = getPackageManager().getLaunchIntentForPackage("com.anthropic.claude");
        if (i == null) i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int id = ++msgId;
        PendingIntent pi = PendingIntent.getActivity(this, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CH_MSG)
                .setSmallIcon(R.drawable.ic_fg)
                .setColor(0xFF00463C)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        getSystemService(NotificationManager.class).notify(id, n);
    }

    void setState(String s) {
        bridgeState = s;
        changed();
    }

    /** Lets the agent keep working while other apps are on screen. */
    private void keepAwake() {
        try {
            for (int i = 0; i < 60 && !Shell.ready(); i++) Thread.sleep(2000);
            if (!Shell.ready()) return;
            String pkg = getPackageName();
            Shell.exec("dumpsys deviceidle whitelist +" + pkg + "; cmd appops set " + pkg
                    + " RUN_ANY_IN_BACKGROUND allow; cmd appops set " + pkg + " RUN_IN_BACKGROUND allow",
                    null, 10000, 4096);
        } catch (Exception ignored) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    static void basics(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        w.setWebChromeClient(new WebChromeClient());
    }

    private void setupWeb() {
        web = new WebView(this);
        BridgeLink b = State.bridge(this);
        Prof.apply(this, web, b);
        basics(web);
        CookieManager cm = Prof.cookies(this, b);
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (!req.isForMainFrame()) return false;
                Uri u = req.getUrl();
                String to = String.valueOf(u.getHost());
                if (to.equals("claude.com") || to.equals("www.claude.com")) { openLogin(); return true; } // signed out: sent to the public site
                if (allowedHost(u.getHost())) return false;
                String host = String.valueOf(u.getHost());
                if (host.endsWith("accounts.google.com") || host.endsWith("appleid.apple.com")) {
                    android.widget.Toast.makeText(AgentService.this,
                            L.s("الدخول بجوجل أو أبل مش بيشتغل هنا. انزل تحت واختار الدخول بالإيميل."),
                            android.widget.Toast.LENGTH_LONG).show();
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {}
                return true;
            }

            // Android may close the page's process when memory is short: open a new page instead of crashing.
            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                if (v == web) main.postDelayed(() -> { if (instance != null && v == web) renewWeb(); }, 1000);
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                Prof.cookies(AgentService.this, bridge).flush();
                arrived(url);
            }

            // claude.ai moves between its own pages without loading them again
            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) { arrived(url); }
        });
        // A real size so the page lays out even while no screen shows it.
        web.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, 1280, 800);

        openBridge();
    }

    private final Runnable noAnswer = () -> {
        if (linked || needsLogin || bridge == null || offline) return;
        if (tries < 3 && dropped) return; // it worked before: watch() tries again first
        showPage = true; // let the person see what claude.ai is saying
        setState(L.s("مفيش رد. اتأكد إن الحساب اللي داخل بيه هو صاحب الجسر"));
    };

    /** After sign-in: replaces a page that was on screen with a new one that never was, so it stays awake. */
    void freshIfNeeded() {
        if (!wasShown || web == null || needsLogin || showPage) return;
        renewWeb();
    }

    private void renewWeb() {
        WebView old = web;
        web = null;
        if (old != null) {
            ViewGroup p = (ViewGroup) old.getParent();
            if (p != null) p.removeView(old);
            old.destroy();
        }
        linked = false;
        listening = false;
        wasShown = false;
        setupWeb();
    }

    /** Opens the sign-in page itself instead of waiting to be sent there. */
    void openLogin() {
        if (web == null) return;
        main.removeCallbacks(noAnswer);
        needsLogin = true;
        setState(L.s("سجّل دخول في Claude"));
        web.loadUrl("https://claude.ai/login");
    }

    private void arrived(String url) {
        if (web == null || bridge == null || url == null) return;
        Uri u = Uri.parse(url);
        if (!"claude.ai".equals(u.getHost())) return;
        String path = u.getPath() == null ? "" : u.getPath();
        boolean login = path.startsWith("/login") || path.startsWith("/magic-link") || path.startsWith("/signup")
                || path.startsWith("/onboarding") || path.contains("verify");
        if (login != needsLogin) { needsLogin = login; setState(login ? L.s("سجّل دخول في Claude") : L.s("بيفتح صفحة الجسر…")); }
        if (login || path.startsWith("/artifact")) return;
        // Signed in but sent somewhere else (e.g. the chat list): go to the bridge page, without looping forever.
        if (++bounces <= 3) main.post(this::reload);
        else if (!showPage) { showPage = true; setState(L.s("كمّل في الصفحة اللي تحت، وبعدها دوس «إعادة الاتصال»")); }
    }

    /** Only the chosen bridge page's own origin gets the claudeAgent object. */
    private void openBridge() {
        bridge = State.bridge(this);
        if (web == null) return;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            setState(L.s("الـ WebView قديم: حدّث Android System WebView من المتجر"));
            return;
        }
        if (listening) { WebViewCompat.removeWebMessageListener(web, "claudeAgent"); listening = false; }
        if (bridge == null) { setState(NO_BRIDGE); return; }
        WebViewCompat.addWebMessageListener(web, "claudeAgent", Collections.singleton(bridge.origin), this::onMessage);
        listening = true;
        bounces = 0;
        if (!Prof.signedIn(this, bridge)) openLogin(); // if already signed in, claude.ai moves on by itself
        else reload();
    }

    /** Signs this bridge's account out here, and asks for a new sign-in. Other accounts keep theirs. */
    void signOut() {
        if (web == null || bridge == null) return;
        web.stopLoading();
        CookieManager cm = Prof.cookies(this, bridge);
        cm.removeAllCookies(ok -> {
            cm.flush();
            tries = 0;
            showPage = false;
            if (instance == this) openLogin();
        });
    }

    /** Moves to another bridge. Without profiles claude.ai keeps one sign-in, so that one is cleared first. */
    static void switchBridge(android.content.Context c, BridgeLink b, Runnable done) {
        AgentService a = instance;
        if (Prof.ok()) {
            State.setBridge(c, b);
            needsLogin = false;
            showPage = false;
            dropped = false;
            bridgeState = L.s("بيفتح صفحة الجسر…");
            if (a != null) {
                a.main.removeCallbacks(a.again);
                a.main.removeCallbacks(a.noAnswer);
                a.tries = 0;
                a.lastPage = System.currentTimeMillis();
                a.syncSides(); // first closes the side connection to the bridge that is now the chosen one
                a.renewWeb(); // a page belongs to one profile, so the other account needs a new one
            }
            linked = false;
            done.run();
            return;
        }
        if (a != null && a.web != null) { a.web.stopLoading(); a.web.loadUrl("about:blank"); }
        CookieManager.getInstance().removeAllCookies(ok -> {
            CookieManager.getInstance().flush();
            android.webkit.WebStorage.getInstance().deleteAllData();
            State.setBridge(c, b);
            linked = false;
            needsLogin = false;
            showPage = false;
            bridgeState = L.s("بيفتح صفحة الجسر…");
            if (a != null && a == instance) a.openBridge();
            done.run();
        });
    }

    static boolean allowedHost(String h) {
        if (h == null) return false;
        return h.equals("claude.ai") || h.endsWith(".claude.ai")
                || h.endsWith(".claudeusercontent.com")
                || h.equals("anthropic.com") || h.endsWith(".anthropic.com");
    }

    void reload() {
        if (web == null || bridge == null) return;
        web.loadUrl(bridge.url);
        main.removeCallbacks(noAnswer);
        main.postDelayed(noAnswer, 30000);
    }

    // ---------------------------------------------------------------- bridge

    private void onMessage(WebView v, WebMessageCompat msg, Uri origin, boolean mainFrame, JavaScriptReplyProxy reply) {
        if (origin == null || bridge == null || !bridge.origin.equals(origin.toString().replaceAll("/$", ""))) return;
        String data = msg.getData();
        if (data == null) return;
        lastPage = System.currentTimeMillis();
        JSONObject req;
        try { req = new JSONObject(data); } catch (Exception e) { return; }
        run(req, reply);
    }

    /** Carries out one request. Each session has its own queue, whichever account it comes from. */
    void run(JSONObject req, JavaScriptReplyProxy reply) {
        String op = req.optString("op");
        String s = Sessions.name(req);
        boolean work = !("mode".equals(op) || "hello".equals(op) || "status".equals(op) || "activity".equals(op) || "notify".equals(op) || "who".equals(op));
        ExecutorService ex = work ? pools.computeIfAbsent(s, k -> Executors.newSingleThreadExecutor()) : quick;
        ex.submit(() -> {
            JSONObject res;
            try {
                res = work ? Sessions.begin(s, req) : null;
                if (res == null) try { res = handle(req); } finally { if (work) Sessions.end(s); }
                if (work) { org.json.JSONArray o = Sessions.others(s); if (o != null) res.put("others", o); }
                if ("done".equals(op)) Sessions.done(s);
            } catch (Throwable t) {
                res = new JSONObject();
                if (String.valueOf(t).contains("shizuku_not_running")) askShizuku();
                try { res.put("ok", false); res.put("error", String.valueOf(t)); } catch (Exception ignored) {}
            }
            try { res.put("id", req.opt("id")); } catch (Exception ignored) {}
            String out = res.toString();
            main.post(() -> { try { reply.postMessage(out); } catch (Exception ignored) {} });
        });
    }

    private volatile boolean asked;

    /** Claude needs the device but Shizuku has stopped, as after a restart: says so once, and a tap opens Shizuku. */
    private void askShizuku() {
        if (asked) return;
        asked = true;
        main.post(() -> message(L.s("Shizuku واقف"), L.s("Claude محتاج الجهاز. دوس هنا وشغّل Shizuku"), Shell.SHIZUKU_PKG));
    }

    private JSONObject handle(JSONObject q) throws Exception {
        JSONObject r = new JSONObject();
        String op = q.optString("op");
        if (!"mode".equals(op) && !"hello".equals(op) && !"status".equals(op) && !"activity".equals(op)) lastUse = System.currentTimeMillis();
        switch (op) {
            case "hello": {
                r.put("ok", true);
                r.put("agent", VERSION);
                r.put("lang", L.en ? "en" : "ar");
                String sz = Shell.state();
                if ("ok".equals(sz)) asked = false;
                r.put("shizuku", sz);
                r.put("model", Build.MODEL);
                r.put("android", Build.VERSION.RELEASE);
                r.put("sdk", Build.VERSION.SDK_INT);
                return r;
            }
            case "status": {
                if (q.has("linked")) { if (linked && !q.optBoolean("linked")) dropped = true; linked = q.optBoolean("linked"); }
                if (linked) main.postDelayed(this::freshIfNeeded, 500);
                if (linked) { dropped = false; tries = 0; showPage = false; needsLogin = false; bounces = 0; main.removeCallbacks(noAnswer); }
                if (q.has("linked") && !linked) {
                    if (tries < 3) { main.removeCallbacks(again); main.postDelayed(again, 5000L * (1 + tries)); }
                    else showPage = true;
                }
                setState(linked ? L.s("متصل") : L.s("الاتصال فصل"));
                r.put("ok", true);
                return r;
            }
            case "exec": {
                byte[] in = q.has("stdin_b64") ? Base64.decode(q.getString("stdin_b64"), Base64.DEFAULT) : null;
                Shell.Result x = Shell.exec(q.getString("cmd"), in, q.optLong("timeout", 30000),
                        q.optInt("max", 4 * 1024 * 1024));
                r.put("ok", !x.timedOut);
                if (x.timedOut) r.put("error", "timed out after " + q.optLong("timeout", 30000) + " ms; the output so far is in out");
                r.put("code", x.code);
                if (q.optBoolean("bin")) r.put("out_b64", Base64.encodeToString(x.out, Base64.NO_WRAP));
                else r.put("out", new String(x.out, StandardCharsets.UTF_8));
                r.put("err", new String(x.err, StandardCharsets.UTF_8));
                if (x.truncated) r.put("truncated", true);
                if (x.timedOut) r.put("timedOut", true);
                return r;
            }
            case "hp": {
                // helper request over the kept-open pipe (fast path)
                JSONObject req = q.optJSONObject("req");
                if (req == null) req = new JSONObject();
                req.put("s", Sessions.name(q));
                return HelperPipe.call(Sessions.name(q), req, q.optLong("timeout", 60000));
            }
            case "hp_reset": {
                HelperPipe.drop(Sessions.name(q));
                r.put("ok", true);
                return r;
            }
            case "who": {
                org.json.JSONArray o = Sessions.others(Sessions.name(q));
                r.put("ok", true);
                r.put("others", o == null ? new org.json.JSONArray() : o);
                return r;
            }
            case "done": {
                // this chat has finished testing: its screen goes, and the apps it held are free
                String s = Sessions.name(q);
                if (!s.isEmpty() && Shell.ready()) HelperPipe.call(s, new JSONObject().put("cmd", "close").put("s", s), 15000);
                HelperPipe.drop(s);
                r.put("ok", true);
                return r;
            }
            case "install": {
                byte[] apk = Base64.decode(q.getString("b64"), Base64.DEFAULT);
                Shell.Result x = Shell.exec("pm install -r -t -S " + apk.length, apk, 180000, 65536);
                String out = new String(x.out, StandardCharsets.UTF_8) + new String(x.err, StandardCharsets.UTF_8);
                r.put("ok", out.contains("Success"));
                r.put("code", x.code);
                r.put("out", out.trim());
                return r;
            }
            case "shot": {
                Shell.Result x = Shell.exec("screencap -p", null, 20000, 64 * 1024 * 1024);
                Bitmap b = BitmapFactory.decodeByteArray(x.out, 0, x.out.length);
                if (b == null) throw new IllegalStateException("screencap failed: " + new String(x.err, StandardCharsets.UTF_8));
                int maxW = q.optInt("maxW", 1280);
                int w = b.getWidth(), h = b.getHeight();
                Bitmap s = b;
                if (w > maxW) {
                    s = Bitmap.createScaledBitmap(b, maxW, Math.round(h * (maxW / (float) w)), true);
                    b.recycle();
                }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                s.compress(Bitmap.CompressFormat.JPEG, q.optInt("q", 78), bo);
                r.put("ok", true);
                r.put("w", s.getWidth());
                r.put("h", s.getHeight());
                r.put("fullW", w);
                r.put("fullH", h);
                r.put("jpg_b64", Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP));
                s.recycle();
                return r;
            }
            case "crash": {
                String c = App.readCrash(this, q.optBoolean("clear"));
                r.put("ok", true);
                r.put("out", c == null ? "" : c);
                return r;
            }
            case "mode": {
                r.put("ok", true);
                r.put("mode", "full");
                return r;
            }
            case "paste": {
                // Arabic and any other text: put it on the clipboard, then press Paste in the focused field.
                String text = q.optString("text", "");
                java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                main.post(() -> {
                    try {
                        android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                        android.content.ClipData cd = android.content.ClipData.newPlainText("tawwar", text);
                        android.os.PersistableBundle extras = new android.os.PersistableBundle();
                        extras.putBoolean("android.content.extra.IS_SENSITIVE", true); // no "copied" preview on screen
                        cd.getDescription().setExtras(extras);
                        cm.setPrimaryClip(cd);
                    } catch (Throwable ignored) {}
                    latch.countDown();
                });
                latch.await(3, java.util.concurrent.TimeUnit.SECONDS);
                Thread.sleep(150);
                Shell.Result x = Shell.exec(q.optBoolean("ctrlv") ? "input keycombination 113 50" : "input keyevent 279",
                        null, 10000, 4096);
                r.put("ok", x.code == 0);
                r.put("code", x.code);
                r.put("err", new String(x.err, StandardCharsets.UTF_8));
                return r;
            }
            case "notify": {
                String t = q.optString("title", "Claude"), x = q.optString("text", ""), pkg = q.optString("pkg", "");
                main.post(() -> message(t, x, pkg));
                r.put("ok", true);
                return r;
            }
            case "activity": {
                State.record(this, q.optString("text", L.s("أمر")), q.optBoolean("install"));
                main.post(() -> { Runnable x = onStateChange; if (x != null) x.run(); });
                r.put("ok", true);
                return r;
            }
            default:
                r.put("ok", false);
                r.put("error", "unknown op " + op);
                return r;
        }
    }
}

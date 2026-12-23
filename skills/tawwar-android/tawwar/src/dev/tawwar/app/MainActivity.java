package dev.tawwar.app;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int GREEN = 0xFF00463C, CARD = 0xFF0B5A4E, LIME = 0xFFE6F5C8, CORAL = 0xFFFF6F59,
            OK = 0xFFB8F06A, WAIT = 0xFFFFC857;

    private Card cShizuku, cLink, cToday;
    private Button fixBtn, toggleBtn;
    private FrameLayout holder;
    private LinearLayout linkRow, calm;
    private TextView calmTitle, calmBody;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean visible, previewing;

    private final Shizuku.OnBinderReceivedListener binderL = this::refreshSoon;
    private final Shizuku.OnBinderDeadListener deadL = this::refreshSoon;
    private final Shizuku.OnRequestPermissionResultListener permL = (c, r) -> refreshSoon();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            if (visible) h.postDelayed(this, 2000);
        }
    };

    /** One status tile: coloured dot, label, big value, hint line. */
    private final class Card {
        final LinearLayout box;
        final View dot;
        final TextView value, hint;

        Card(String label) {
            box = new LinearLayout(MainActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(framed(CARD, 20, 0x1FFFFFFF));
            box.setPadding(dp(18), dp(16), dp(18), dp(16));
            LinearLayout top = new LinearLayout(MainActivity.this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            dot = new View(MainActivity.this);
            top.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
            TextView l = text(label, 13, LIME, false);
            l.setIncludeFontPadding(false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.setMarginStart(dp(8));
            top.addView(l, llp);
            box.addView(top);
            value = text("—", 24, Color.WHITE, true);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = dp(10);
            box.addView(value, vlp);
            hint = text("", 12, 0xB3FFFFFF, false);
            hint.setMaxLines(2);
            hint.setLineSpacing(dp(3), 1f);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = dp(6);
            box.addView(hint, hlp);
        }

        void set(int color, String v, String hnt) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color);
            dot.setBackground(d);
            value.setText(v);
            hint.setText(hnt);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(GREEN);
        getWindow().setNavigationBarColor(GREEN);
        handleStartExtra(getIntent());
        if (getIntent() != null && getIntent().getBooleanExtra("preview_widget", false)) {
            previewing = true;
            showWidgetPreview(); // for Claude's own checks on the hidden screen
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L.dir());
        root.setPadding(dp(24), dp(22), dp(24), dp(24));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setBackgroundColor(GREEN);
        scroll.setFillViewport(true);
        scroll.addView(root);
        // Android 15+ draws apps edge to edge: keep content clear of the status and navigation bars.
        scroll.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets bars = ins.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            // Keep the content a comfortable width in the middle on a wide screen.
            int side = Math.max(dp(28), (v.getWidth() - bars.left - bars.right - dp(960)) / 2);
            root.setPadding(side + bars.left, dp(26) + bars.top, side + bars.right, dp(28) + bars.bottom);
            return ins;
        });
        // The width is known only after layout (and changes on rotation): work the sides out again then.
        scroll.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(v::requestApplyInsets);
        });

        // Header: logo, name, and the on/off switch at the far end
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_fg);
        logo.setBackground(framed(CARD, 18, 0x26FFFFFF));
        logo.setPadding(dp(6), dp(6), dp(6), dp(6));
        head.addView(logo, new LinearLayout.LayoutParams(dp(60), dp(60)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(L.s("طوّر"), 28, Color.WHITE, true);
        name.setIncludeFontPadding(false);
        titles.addView(name);
        TextView tag = text(L.s("Claude بيبرمج ويجرّب على جهازك"), 14, LIME, false);
        tag.setIncludeFontPadding(false);
        tag.setPadding(0, dp(6), 0, 0);
        titles.addView(tag);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(dp(16));
        head.addView(titles, tlp);
        toggleBtn = button("", Color.WHITE, GREEN);
        ((LinearLayout.LayoutParams) toggleBtn.getLayoutParams()).setMarginEnd(0);
        head.addView(toggleBtn);
        root.addView(head);

        // Status tiles
        LinearLayout cards = new LinearLayout(this);
        cards.setBaselineAligned(false);
        cShizuku = new Card("Shizuku");
        cLink = new Card(L.s("الاتصال بـ Claude"));
        cToday = new Card(L.s("النهاردة"));
        Card[] all = {cShizuku, cLink, cToday};
        for (int i = 0; i < all.length; i++) {
            cards.addView(all[i].box);
        }
        layCards(cards, getResources().getConfiguration().screenWidthDp);
        cards.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(() -> layCards(cards, getResources().getConfiguration().screenWidthDp));
        });
        root.addView(cards, spaced(26));

        // What the person sees normally: a short note, sized to its text
        calm = new LinearLayout(this);
        calm.setGravity(Gravity.CENTER_VERTICAL);
        calm.setBackground(framed(CARD, 24, 0x59E6F5C8));
        calm.setPadding(dp(24), dp(22), dp(24), dp(22));
        ImageView big = new ImageView(this);
        big.setImageResource(R.drawable.ic_fg);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(GREEN);
        ring.setStroke(dp(1), 0x40E6F5C8);
        big.setBackground(ring);
        big.setPadding(dp(8), dp(8), dp(8), dp(8));
        calm.addView(big, new LinearLayout.LayoutParams(dp(68), dp(68)));
        LinearLayout calmText = new LinearLayout(this);
        calmText.setOrientation(LinearLayout.VERTICAL);
        calmTitle = text("", 22, Color.WHITE, true);
        calmText.addView(calmTitle);
        calmBody = text("", 15, LIME, false);
        calmBody.setPadding(0, dp(6), 0, 0);
        calmBody.setLineSpacing(dp(4), 1f);
        calmText.addView(calmBody);
        LinearLayout.LayoutParams ctl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        ctl.setMarginStart(dp(22));
        calm.addView(calmText, ctl);
        root.addView(calm, spaced(18));

        // Tools
        TextView toolsLabel = text(L.s("أدوات"), 13, LIME, true);
        root.addView(toolsLabel, spaced(30));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setBaselineAligned(false); // Arabic and Latin letters sit on different lines
        fixBtn = button("", LIME, GREEN);
        Button widgetBtn = button(L.s("ضيف الويدجت"), 0x26FFFFFF, Color.WHITE);
        Button reload = button(L.s("إعادة الاتصال"), 0x26FFFFFF, Color.WHITE);
        Button hideBtn = button(L.s("اخفي إشعار الاتصال"), 0x26FFFFFF, Color.WHITE);
        Button bridgeBtn = button(L.s(Prof.ok() ? "الحسابات" : "رابط الجسر"), 0x26FFFFFF, Color.WHITE);
        bridgeBtn.setOnClickListener(v -> askBridge());
        row.addView(fixBtn);
        row.addView(bridgeBtn);
        Button loginBtn = button(L.s("صفحة الدخول"), 0x26FFFFFF, Color.WHITE);
        loginBtn.setOnClickListener(v -> {
            AgentService a = AgentService.instance;
            if (State.bridge(this) == null) { askBridge(); return; }
            if (a == null) { startAgent(); refreshSoon(); return; }
            if (AgentService.needsLogin || AgentService.showPage) { AgentService.needsLogin = false; AgentService.showPage = false; }
            else if (AgentService.linked) AgentService.showPage = true;
            else if (Prof.signedIn(this, State.bridge(this))) askSignOut(a);
            else a.openLogin();
            refresh();
        });
        row.addView(loginBtn);
        row.addView(widgetBtn);
        row.addView(reload);
        row.addView(hideBtn);
        Button langBtn = button(L.en ? "العربية" : "English", 0x26FFFFFF, Color.WHITE);
        langBtn.setOnClickListener(v -> { L.set(this, !L.en); TawwarWidget.updateAll(this); recreate(); });
        row.addView(langBtn);
        hs.addView(row);
        root.addView(hs, spaced(12));

        // Signing in to Claude: shown only when needed
        linkRow = new LinearLayout(this);
        linkRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText link = new EditText(this);
        link.setHint(L.s("لو جالك رابط دخول Claude على الإيميل، الصقه هنا"));
        link.setHintTextColor(0x88FFFFFF);
        link.setTextColor(Color.WHITE);
        link.setTextSize(14);
        link.setSingleLine(true);
        link.setBackground(round(CARD, 14));
        link.setPadding(dp(14), dp(10), dp(14), dp(10));
        Button openLink = button(L.s("افتح الرابط"), 0x26FFFFFF, Color.WHITE);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        llp.setMarginEnd(dp(8));
        linkRow.addView(link, llp);
        linkRow.addView(openLink);
        root.addView(linkRow, spaced(22));

        holder = new FrameLayout(this);
        holder.setBackground(round(Color.WHITE, 18));
        holder.setClipToOutline(true);
        int webH = Math.max(dp(420), getResources().getDisplayMetrics().heightPixels - dp(220));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, webH);
        hlp.topMargin = dp(12);
        root.addView(holder, hlp);
        setContentView(scroll);

        toggleBtn.setOnClickListener(v -> {
            if (AgentService.instance != null) {
                State.setWantOn(this, false);
                startService(new Intent(this, AgentService.class).setAction(AgentService.ACTION_STOP));
            } else {
                State.setWantOn(this, true);
                startAgent();
            }
            h.postDelayed(this::refresh, 300);
        });
        reload.setOnClickListener(v -> { if (AgentService.instance != null) AgentService.instance.reconnectNow(); else startAgent(); });
        widgetBtn.setOnClickListener(v -> {
            AppWidgetManager m = getSystemService(AppWidgetManager.class);
            if (m != null && m.isRequestPinAppWidgetSupported()) {
                m.requestPinAppWidget(new ComponentName(this, TawwarWidget.class), null, null);
            } else {
                Toast.makeText(this, L.s("دوس مطوّل على الشاشة الرئيسية ← Widgets ← طوّر"), Toast.LENGTH_LONG).show();
            }
        });
        openLink.setOnClickListener(v -> {
            String s = link.getText().toString().trim();
            Uri u = Uri.parse(s);
            AgentService a = AgentService.instance;
            if (a != null && a.web != null && "https".equals(u.getScheme()) && AgentService.allowedHost(u.getHost())) {
                a.web.loadUrl(s);
                link.setText("");
            } else {
                link.setError(L.s("رابط claude.ai بس"));
            }
        });
        fixBtn.setOnClickListener(v -> fixShizuku());
        hideBtn.setOnClickListener(v -> {
            // Turning off this one channel hides the notice; the connection keeps running.
            Intent i = new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, AgentService.CH);
            try { startActivity(i); } catch (Exception e) {
                Toast.makeText(this, L.s("اسحب الإشعار لجنب عشان تشيله"), Toast.LENGTH_LONG).show();
            }
        });

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Shizuku.addBinderReceivedListenerSticky(binderL);
        Shizuku.addBinderDeadListener(deadL);
        Shizuku.addRequestPermissionResultListener(permL);
        AgentService.onStateChange = this::refreshSoon;

        String crash = App.readCrash(this, false);
        if (crash != null) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle(L.s("طوّر قفل المرة اللي فاتت"))
                    .setMessage(L.s("السبب اتسجّل، وClaude يقدر يقراه أول ما يتصل.\n\n") + crash.substring(0, Math.min(1200, crash.length())))
                    .setPositiveButton(L.s("تمام"), null)
                    .show();
        }
        WakeJob.schedule(this);
        startAgent(); // opening the app means "I want Claude on the tablet now"
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.getBooleanExtra("preview_widget", false)) { previewing = true; showWidgetPreview(); return; }
        if (previewing) { previewing = false; setIntent(i); recreate(); return; }
        if (handleStartExtra(i)) startAgent();
    }

    private boolean handleStartExtra(Intent i) {
        if (i != null && i.getBooleanExtra("start", false)) {
            State.setWantOn(this, true);
            return true;
        }
        return false;
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderL);
        Shizuku.removeBinderDeadListener(deadL);
        Shizuku.removeRequestPermissionResultListener(permL);
        AgentService.onStateChange = null;
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        h.post(tick);
    }

    @Override
    protected void onStop() {
        visible = false;
        h.removeCallbacks(tick);
        // The page keeps running inside the service while other apps are on screen.
        AgentService a = AgentService.instance;
        if (holder != null && a != null && a.web != null && a.web.getParent() == holder) holder.removeView(a.web);
        TawwarWidget.updateAll(this);
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        AgentService a = AgentService.instance;
        if (a != null && a.web != null && a.web.getParent() == holder && a.web.canGoBack()) {
            a.web.goBack();
        } else {
            moveTaskToBack(true);
        }
    }

    /** Side by side on a tablet, one under the other on a phone. */
    private void layCards(LinearLayout cards, int widthDp) {
        boolean wide = widthDp >= 600;
        cards.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (int i = 0; i < cards.getChildCount(); i++) {
            LinearLayout.LayoutParams lp = wide
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < cards.getChildCount() - 1) { if (wide) lp.setMarginEnd(dp(12)); else lp.bottomMargin = dp(12); }
            cards.getChildAt(i).setLayoutParams(lp);
        }
    }

    /** Asks for the link of the person's own bridge page. Whoever owns that page controls this device. */
    private void askBridge() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(L.dir());
        box.setPadding(dp(24), dp(8), dp(24), 0);
        TextView note = new TextView(this);
        note.setText(L.s("الصق رابط جسر عملته من حسابك انت بس. صاحب الجسر يقدر يتحكم في الجهاز كله، فما تحطش رابط من حد تاني.\n\nبعدها هتسجّل دخول بنفس الحساب صاحب الجسر."));
        note.setTextDirection(L.textDir());
        box.addView(note);
        EditText in = new EditText(this);
        in.setHint("https://claude.ai/artifact/…");
        in.setSingleLine(true);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(in, spaced(12));
        EditText name = new EditText(this);
        name.setHint(L.s("اسم الحساب (اختياري)، مثلًا: حسابي الأساسي"));
        name.setSingleLine(true);
        box.addView(name, spaced(4));
        boolean many = Prof.ok();
        android.app.AlertDialog[] dlg = new android.app.AlertDialog[1];
        if (many && !State.bridges(this).isEmpty()) {
            TextView how = new TextView(this);
            how.setText(L.s("كل حساب داخل بيفضل متصل مع الباقي، فمش محتاج تبدّل. دوس على حساب تسجّل دخوله، ودوس مطوّل تعدّل الاسم."));
            how.setTextDirection(L.textDir());
            box.addView(how, spaced(14));
        }
        BridgeLink cur = State.bridge(this);
        for (String u : State.bridges(this)) {
            boolean now = cur != null && u.equals(cur.url);
            Button b = new Button(this);
            b.setAllCaps(false);
            BridgeLink link = BridgeLink.parse(u);
            String label = Prof.title(this, u);
            if (many && link != null) {
                boolean on = AgentService.linkedTo(this, u);
                b.setText(label + L.s(on ? " · متصل ✓" : Prof.signedIn(this, link) ? " · بيتصل…" : " · محتاج دخول"));
                b.setOnClickListener(v -> {
                    dlg[0].dismiss();
                    if (AgentService.linkedTo(this, u)) Toast.makeText(this, L.s("متصل خلاص، مش محتاج تبدّل"), Toast.LENGTH_SHORT).show();
                    else if (!now) useBridge(link);
                    else if (AgentService.instance != null) AgentService.instance.reconnectNow();
                    else startAgent();
                });
            } else {
                b.setText((now ? L.s("الحالي: ") : L.s("استخدمته قبل كده: ")) + label);
                b.setOnClickListener(v -> in.setText(u));
            }
            b.setOnLongClickListener(v -> { in.setText(u); name.setText(Prof.label(this, u)); name.requestFocus(); return true; });
            box.addView(b, spaced(4));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(L.s(many ? "الحسابات" : "رابط الجسر")).setView(sv)
                .setPositiveButton(L.s(many ? "ضيف / احفظ" : "اربط"), null).setNegativeButton(L.s("إلغاء"), null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            BridgeLink b = BridgeLink.parse(in.getText().toString());
            if (b == null) { in.setError(L.s("ده مش رابط أرتيفاكت من claude.ai")); return; }
            d.dismiss();
            boolean known = State.bridges(this).contains(b.url);
            String n = name.getText().toString().trim();
            if (known || !n.isEmpty()) Prof.setLabel(this, b.url, n);
            if (many && known) { refreshSoon(); return; } // only its name was edited
            useBridge(b);
        }));
        dlg[0] = d;
        d.show();
    }

    private void useBridge(BridgeLink b) {
        AgentService.switchBridge(getApplicationContext(), b, () -> {
            State.setWantOn(getApplicationContext(), true);
            startAgent();
            refreshSoon();
        });
    }

    /** Signed in, but the bridge does not answer: perhaps with an account that does not own it. */
    private void askSignOut(AgentService a) {
        new android.app.AlertDialog.Builder(this)
                .setTitle(L.s("تدخل بحساب تاني؟"))
                .setMessage(L.s("الجسر ده مش بيرد. لو داخل بالحساب الغلط، سجّل دخول من جديد بصاحب الجسر. باقي الحسابات مش هتتأثر."))
                .setPositiveButton(L.s("سجّل من جديد"), (d, w) -> { a.signOut(); refreshSoon(); })
                .setNegativeButton(L.s("إلغاء"), null)
                .show();
    }

    private void startAgent() {
        startForegroundService(new Intent(this, AgentService.class));
    }

    /** The claude.ai page shows only while signing in is needed; otherwise it stays hidden. */
    private void attachWeb() {
        AgentService a = AgentService.instance;
        boolean show = a != null && a.web != null && (AgentService.needsLogin || AgentService.showPage);
        holder.setVisibility(show ? View.VISIBLE : View.GONE);
        linkRow.setVisibility(show ? View.VISIBLE : View.GONE);
        calm.setVisibility(show ? View.GONE : View.VISIBLE);
        if (!show) {
            if (a != null && a.web != null && a.web.getParent() == holder) holder.removeView(a.web);
            if (a != null && AgentService.linked) a.freshIfNeeded();
            return;
        }
        if (a.web.getParent() == holder) return;
        if (a.web.getParent() != null) ((ViewGroup) a.web.getParent()).removeView(a.web);
        holder.removeAllViews();
        a.wasShown = true;
        holder.addView(a.web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Draws the home-screen widget at two sizes on a wallpaper-like background. */
    private void showWidgetPreview() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xFF6A5A8E);
        int[][] sizes = {{170, 64}, {250, 64}, {170, 80}};
        for (int[] sz : sizes) {
            View w = TawwarWidget.build(this).apply(this, box);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sz[0]), dp(sz[1]));
            lp.topMargin = dp(20);
            box.addView(w, lp);
        }
        setContentView(box);
    }

    private void refreshSoon() { h.post(this::refresh); }

    private void refresh() {
        if (!visible || cShizuku == null) return;
        attachWeb();
        String st = Shell.state();
        boolean installed = isInstalled(Shell.SHIZUKU_PKG);
        switch (st) {
            case "ok":
                cShizuku.set(OK, L.s("جاهز"), L.s("Claude يقدر ياخد سكرين شوت ويدوس ويثبّت"));
                fixBtn.setVisibility(View.GONE);
                break;
            case "no_permission":
                cShizuku.set(WAIT, L.s("محتاج إذن"), L.s("دوس «اسمح لـ Claude» واختار Allow all the time"));
                fixBtn.setText(L.s("اسمح لـ Claude"));
                fixBtn.setVisibility(View.VISIBLE);
                break;
            case "too_old":
                cShizuku.set(CORAL, L.s("نسخة قديمة"), L.s("حدّث Shizuku من المتجر"));
                fixBtn.setText(L.s("حدّث Shizuku"));
                fixBtn.setVisibility(View.VISIBLE);
                break;
            default:
                if (installed) {
                    cShizuku.set(CORAL, L.s("واقف"), L.s("افتح Shizuku ودوس Start"));
                    fixBtn.setText(L.s("افتح Shizuku"));
                } else {
                    cShizuku.set(CORAL, L.s("مش متثبت"), L.s("ثبّته من Google Play، مجاني"));
                    fixBtn.setText(L.s("ثبّت Shizuku"));
                }
                fixBtn.setVisibility(View.VISIBLE);
        }
        boolean on = AgentService.instance != null;
        if (!on) { calmTitle.setText(L.s("طوّر مقفول")); calmBody.setText(L.s("دوس «شغّل» لما تحب Claude يشتغل على الجهاز.")); }
        else if (State.bridge(this) == null) { calmTitle.setText(L.s("محتاج رابط الجسر")); calmBody.setText(L.s("اطلب من Claude يعمل لك «جسر طوّر»، وبعدها دوس «رابط الجسر» والصقه.")); }
        else if (!"ok".equals(st)) { calmTitle.setText(L.s("محتاج Shizuku")); calmBody.setText(L.s("شغّل Shizuku الأول، وبعدها Claude يقدر يتحكم في الجهاز.")); }
        else if (AgentService.anyLinked()) { calmTitle.setText(L.s("جاهز")); calmBody.setText(L.s("قول لـ Claude في المحادثة عايز تطوّر إيه.\nهيبني ويجرّب هنا، ويبعت لك إشعار لما يخلص.")); }
        else if (AgentService.dropped) { calmTitle.setText(L.s("الاتصال فصل")); calmBody.setText(L.now(AgentService.bridgeState)); }
        else { calmTitle.setText(L.s("بيتصل…")); calmBody.setText(L.s("ثواني وClaude هيكون متصل بالجهاز.")); }
        if (!on) cLink.set(0x66FFFFFF, L.s("مقفول"), L.s("دوس «شغّل» لما تحب Claude يشتغل على الجهاز"));
        else if (AgentService.anyLinked()) cLink.set(OK, L.s("متصل"), State.bridges(this).size() > 1 ? AgentService.accountsLine(this) : L.s("بيفضل متصل طول ما بتستخدم الجهاز"));
        else if (AgentService.dropped) cLink.set(CORAL, L.s("الاتصال فصل"), L.now(AgentService.bridgeState));
        else cLink.set(WAIT, L.s("بيتصل…"), L.now(AgentService.bridgeState));
        toggleBtn.setText(on ? L.s("وقّف") : L.s("شغّل"));

        int n = State.todayCount(this), inst = State.installs(this);
        cToday.set(n > 0 ? OK : 0x66FFFFFF, n + L.s(" أمر"),
                (inst > 0 ? inst + L.s(" تطبيق اتثبت · ") : "") + State.lastLine(this));
    }

    private void fixShizuku() {
        String st = Shell.state();
        if ("no_permission".equals(st)) {
            try { Shizuku.requestPermission(7); } catch (Throwable ignored) {}
            return;
        }
        if (!"too_old".equals(st) && isInstalled(Shell.SHIZUKU_PKG)) {
            Intent i = getPackageManager().getLaunchIntentForPackage(Shell.SHIZUKU_PKG);
            if (i != null) { startActivity(i); return; }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + Shell.SHIZUKU_PKG)));
        } catch (Exception e) {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + Shell.SHIZUKU_PKG)));
        }
    }

    private boolean isInstalled(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        // Arabic paragraphs that start with a Latin word (Claude, Shizuku) must still read from the right.
        t.setTextDirection(L.textDir());
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable framed(int color, int radiusDp, int stroke) {
        GradientDrawable d = round(color, radiusDp);
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private Button button(String text, int bgColor, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextDirection(L.textDir());
        b.setBackground(round(bgColor, 22));
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

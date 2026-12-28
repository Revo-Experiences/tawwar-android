package dev.tawwar.app;

import android.content.Context;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

/** The app's two languages. Texts are written in Arabic in the code; this holds their English. */
final class L {
    private L() {}

    static volatile boolean en;
    private static final Map<String, String> EN = new HashMap<>(), AR = new HashMap<>();

    static void load(Context c) {
        String v = c.getSharedPreferences("tawwar", 0).getString("lang", "");
        en = v.isEmpty() ? !"ar".equals(java.util.Locale.getDefault().getLanguage()) : "en".equals(v);
    }

    static void set(Context c, boolean english) {
        en = english;
        c.getSharedPreferences("tawwar", 0).edit().putString("lang", english ? "en" : "ar").apply();
    }

    static String s(String ar) {
        if (!en) return ar;
        String t = EN.get(ar);
        return t == null ? ar : t;
    }

    /** A text saved earlier, in the language of now. */
    static String now(String t) {
        String o = (en ? EN : AR).get(t);
        return o == null ? t : o;
    }

    static int dir() { return en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL; }

    static int textDir() { return en ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_RTL; }

    private static void t(String ar, String e) { EN.put(ar, e); AR.put(e, ar); }

    static {
        t("دوس «رابط الجسر» والصق الرابط بتاعك", "Tap \"Bridge link\" and paste your link");
        t("بيفتح صفحة الجسر…", "Opening the bridge page…");
        t("بيحاول يرجع لوحده. لو طوّل دوس «إعادة الاتصال»", "Reconnecting by itself. If it takes long, tap \"Reconnect\"");
        t("مفيش إنترنت. هيرجع لوحده أول ما النت يرجع", "No internet. It reconnects by itself when the internet is back");
        t("الاتصال (ممكن تقفله)", "Connection (you can turn this off)");
        t("إشعار صامت إن طوّر شغال. تقدر تقفله من هنا، وطوّر هيفضل متصل عادي.", "A silent notice that Tawwar is running. You can turn it off here; Tawwar stays connected.");
        t("رسايل Claude", "Messages from Claude");
        t("لما Claude يخلص تطبيق أو يحتاجك", "When Claude finishes an app or needs you");
        t("واقف", "Stopped");
        t("Shizuku واقف", "Shizuku has stopped");
        t("Claude محتاج الجهاز. دوس هنا وشغّل Shizuku", "Claude needs this device. Tap here and start Shizuku");
        t("طوّر شغال", "Tawwar is running");
        t("هيقفل لوحده لما يخلص. تقدر تسحب الإشعار ده", "It stops by itself when done. You can swipe this away");
        t("الدخول بجوجل أو أبل مش بيشتغل هنا. انزل تحت واختار الدخول بالإيميل.", "Google and Apple sign-in don't work here. Scroll down and use your email.");
        t("مفيش رد. اتأكد إن الحساب اللي داخل بيه هو صاحب الجسر", "No answer. Check that you signed in with the account that owns the bridge");
        t("سجّل دخول في Claude", "Sign in to Claude");
        t("كمّل في الصفحة اللي تحت، وبعدها دوس «إعادة الاتصال»", "Continue on the page below, then tap \"Reconnect\"");
        t("الـ WebView قديم: حدّث Android System WebView من المتجر", "WebView is too old: update Android System WebView from the store");
        t("متصل", "Connected");
        t("الاتصال فصل", "Connection lost");
        t("أمر", "command");
        t("طوّر", "Tawwar");
        t("Claude بيبرمج ويجرّب على جهازك", "Claude builds and tests on your device");
        t("الاتصال بـ Claude", "Connection to Claude");
        t("النهاردة", "Today");
        t("أدوات", "Tools");
        t("ضيف الويدجت", "Add the widget");
        t("إعادة الاتصال", "Reconnect");
        t("اخفي إشعار الاتصال", "Hide the connection notice");
        t("رابط الجسر", "Bridge link");
        t("صفحة الدخول", "Sign-in page");
        t("لو جالك رابط دخول Claude على الإيميل، الصقه هنا", "Got a Claude sign-in link by email? Paste it here");
        t("افتح الرابط", "Open link");
        t("دوس مطوّل على الشاشة الرئيسية ← Widgets ← طوّر", "Long-press the home screen → Widgets → Tawwar");
        t("رابط claude.ai بس", "claude.ai links only");
        t("اسحب الإشعار لجنب عشان تشيله", "Swipe the notice away to remove it");
        t("طوّر قفل المرة اللي فاتت", "Tawwar closed last time");
        t("السبب اتسجّل، وClaude يقدر يقراه أول ما يتصل.\n\n", "The reason was saved, and Claude can read it once connected.\n\n");
        t("تمام", "OK");
        t("الصق رابط جسر عملته من حسابك انت بس. صاحب الجسر يقدر يتحكم في الجهاز كله، فما تحطش رابط من حد تاني.\n\nبعدها هتسجّل دخول بنفس الحساب صاحب الجسر.", "Only paste a link to a bridge you made in your own account. Whoever owns the bridge controls this whole device, so never use a link from someone else.\n\nThen sign in with the account that owns the bridge.");
        t("الحالي: ", "Current: ");
        t("استخدمته قبل كده: ", "Used before: ");
        t("اربط", "Connect");
        t("إلغاء", "Cancel");
        t("ده مش رابط أرتيفاكت من claude.ai", "That is not a claude.ai artifact link");
        t("جاهز", "Ready");
        t("Claude يقدر ياخد سكرين شوت ويدوس ويثبّت", "Claude can take screenshots, tap and install");
        t("محتاج إذن", "Needs permission");
        t("دوس «اسمح لـ Claude» واختار Allow all the time", "Tap \"Allow Claude\" and choose Allow all the time");
        t("اسمح لـ Claude", "Allow Claude");
        t("نسخة قديمة", "Old version");
        t("حدّث Shizuku من المتجر", "Update Shizuku from the store");
        t("حدّث Shizuku", "Update Shizuku");
        t("افتح Shizuku ودوس Start", "Open Shizuku and tap Start");
        t("افتح Shizuku", "Open Shizuku");
        t("مش متثبت", "Not installed");
        t("ثبّته من Google Play، مجاني", "Get it from Google Play, free");
        t("ثبّت Shizuku", "Install Shizuku");
        t("طوّر مقفول", "Tawwar is off");
        t("دوس «شغّل» لما تحب Claude يشتغل على الجهاز.", "Tap \"Start\" when you want Claude to work on this device.");
        t("محتاج رابط الجسر", "Needs a bridge link");
        t("اطلب من Claude يعمل لك «جسر طوّر»، وبعدها دوس «رابط الجسر» والصقه.", "Ask Claude to make you a Tawwar bridge, then tap \"Bridge link\" and paste it.");
        t("محتاج Shizuku", "Needs Shizuku");
        t("شغّل Shizuku الأول، وبعدها Claude يقدر يتحكم في الجهاز.", "Start Shizuku first, then Claude can control this device.");
        t("قول لـ Claude في المحادثة عايز تطوّر إيه.\nهيبني ويجرّب هنا، ويبعت لك إشعار لما يخلص.", "Tell Claude in the chat what you want to build.\nIt builds and tests here, and notifies you when it is done.");
        t("بيتصل…", "Connecting…");
        t("ثواني وClaude هيكون متصل بالجهاز.", "Claude will be connected to this device in seconds.");
        t("مقفول", "Off");
        t("دوس «شغّل» لما تحب Claude يشتغل على الجهاز", "Tap \"Start\" when you want Claude to work on this device");
        t("وقّف", "Stop");
        t("شغّل", "Start");
        t(" أمر", " commands");
        t(" تطبيق اتثبت · ", " apps installed · ");
        t("فصل", "Lost");
        t("شغّال", "On");
        t("لسه Claude ما عملش حاجة", "Claude has not done anything yet");
        t("آخر حاجة: ", "Last: ");
        t("الحسابات", "Accounts");
        t("ضيف / احفظ", "Add / save");
        t("اسم الحساب (اختياري)، مثلًا: حسابي الأساسي", "Account name (optional), e.g. My main account");
        t(" · محتاج دخول", " · needs sign-in");
        t("تدخل بحساب تاني؟", "Sign in with another account?");
        t("الجسر ده مش بيرد. لو داخل بالحساب الغلط، سجّل دخول من جديد بصاحب الجسر. باقي الحسابات مش هتتأثر.", "This bridge does not answer. If you used the wrong account, sign in again with the one that owns the bridge. Your other accounts are not affected.");
        t("سجّل من جديد", "Sign in again");
        t("كل حساب داخل بيفضل متصل مع الباقي، فمش محتاج تبدّل. دوس على حساب تسجّل دخوله، ودوس مطوّل تعدّل الاسم.", "Every signed-in account stays connected with the others, so there is no need to switch. Tap an account to sign it in, long-press to rename.");
        t(" · متصل ✓", " · connected ✓");
        t(" · بيتصل…", " · connecting…");
        t("متصل خلاص، مش محتاج تبدّل", "Already connected, no need to switch");
        t("بيفضل متصل طول ما بتستخدم الجهاز", "Stays connected while you use the device");
        // names of the last command, sent by the bridge page
        t("سكرين شوت", "Screenshot");
        t("قراءة الشاشة", "Read screen");
        t("لمسة", "Tap");
        t("سحب", "Swipe");
        t("كتابة", "Type");
        t("زر", "Key");
        t("فتح تطبيق", "Open app");
        t("تثبيت تطبيق", "Install app");
        t("سجل الأعطال", "Error log");
        t("سلام", "Hello");
        t("إشعار", "Notification");
        t("سجل قفل طوّر", "Tawwar crash log");
        t("نقل ملف", "Copy file");
        t("تحكم ذكي", "Smart control");
        AR.put("Shell command", "أمر");
    }
}

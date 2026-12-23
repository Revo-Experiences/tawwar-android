package dev.tawwar.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Small home-screen widget: Tawwar's state and one start/stop button. */
public class TawwarWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, build(c));
    }

    static void updateAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, TawwarWidget.class));
            if (ids.length > 0) m.updateAppWidget(ids, build(c));
        } catch (Exception ignored) {}
    }

    static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        boolean running = AgentService.instance != null;
        boolean linked = AgentService.anyLinked();
        String sz = Shell.state();

        String title;
        int dot;
        if (!running) { title = L.s("واقف"); dot = R.drawable.dot_off; }
        else if (!"ok".equals(sz)) { title = L.s("محتاج Shizuku"); dot = R.drawable.dot_wait; }
        else if (!linked && AgentService.dropped) { title = L.s("فصل"); dot = R.drawable.dot_wait; }
        else if (!linked) { title = L.s("بيتصل…"); dot = R.drawable.dot_wait; }
        else { title = L.s("شغّال"); dot = R.drawable.dot_on; }
        v.setInt(R.id.w_root, "setLayoutDirection", L.dir());
        v.setTextViewText(R.id.w_name, L.s("طوّر"));
        v.setTextViewText(R.id.w_title, title);
        v.setImageViewResource(R.id.w_dot, dot);
        v.setTextViewText(R.id.w_toggle, running ? L.s("وقّف") : L.s("شغّل"));

        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent po = PendingIntent.getActivity(c, 10, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(R.id.w_root, po);

        PendingIntent pt;
        if (running) {
            Intent stop = new Intent(c, AgentService.class).setAction(AgentService.ACTION_STOP);
            pt = PendingIntent.getService(c, 11, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        } else {
            // Starting needs the app on screen once, so the page can load.
            Intent start = new Intent(c, MainActivity.class).putExtra("start", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            pt = PendingIntent.getActivity(c, 12, start, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        v.setOnClickPendingIntent(R.id.w_toggle, pt);
        return v;
    }
}

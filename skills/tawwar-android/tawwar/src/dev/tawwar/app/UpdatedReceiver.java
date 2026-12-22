package dev.tawwar.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After Claude updates Tawwar, bring the connection back without anyone opening the app. */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        WakeJob.schedule(c);
        try {
            c.startForegroundService(new Intent(c, AgentService.class));
        } catch (Throwable ignored) {}
    }
}

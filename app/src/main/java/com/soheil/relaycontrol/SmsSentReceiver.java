package com.soheil.relaycontrol;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class SmsSentReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        int relay = intent.getIntExtra("relay", 0);
        if (relay != 1 && relay != 2) return;
        SharedPreferences p = AppState.prefs(context);
        long now = System.currentTimeMillis();
        if (getResultCode() == Activity.RESULT_OK) {
            p.edit().putLong("lock_until", now + AppState.COOLDOWN_MS)
                    .putLong("timer_end_" + relay, 0L)
                    .putBoolean("timer_enabled_" + relay, false)
                    .putBoolean("auto_off_pending_" + relay, false).apply();
            AppState.cancelAutoOff(context, relay);
            AppState.cancelTimerNotification(context, relay);
            Intent update = new Intent("com.soheil.relaycontrol.SMS_UPDATED");
            update.setPackage(context.getPackageName());
            context.sendBroadcast(update);
        } else {
            // Keep the timer active and retry if Android/modem reports a send failure.
            p.edit().putBoolean("auto_off_pending_" + relay, false).apply();
            AppState.scheduleAutoOff(context, relay, now + 60000L);
        }
    }
}

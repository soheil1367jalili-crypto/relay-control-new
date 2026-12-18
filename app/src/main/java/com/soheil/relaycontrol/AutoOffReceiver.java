package com.soheil.relaycontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.telephony.SmsManager;

public class AutoOffReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        int relay = intent.getIntExtra("relay", 1);
        if (relay != 1 && relay != 2) return;
        long now = System.currentTimeMillis();
        SharedPreferences p = AppState.prefs(context);
        long end = p.getLong("timer_end_" + relay, 0L);
        if (end == 0L || !p.getBoolean("timer_enabled_"+relay,false)) return;
        if (now < end) { AppState.scheduleAutoOff(context, relay, end); return; }

        long lockUntil = p.getLong("lock_until", 0L);
        if (now < lockUntil) { AppState.scheduleAutoOff(context, relay, lockUntil + 1000L); return; }
        String phone = p.getString("phone", "");
        if (phone.trim().isEmpty()) { AppState.scheduleAutoOff(context, relay, now + 60_000L); return; }
        try {
            String command = relay == 1 ? "#R1OF" : "#R2OF";
            SmsManager.getDefault().sendTextMessage(phone, null, command, null, null);
            p.edit().putLong("lock_until", now + AppState.COOLDOWN_MS)
                    .putLong("timer_end_" + relay, 0L)
                    .putBoolean("timer_enabled_"+relay,false)
                    .putBoolean("auto_off_pending_" + relay, true).apply();
            AppState.cancelTimerNotification(context,relay);
            Intent update = new Intent("com.soheil.relaycontrol.SMS_UPDATED");
            update.setPackage(context.getPackageName()); context.sendBroadcast(update);
        } catch (Exception ignored) {
            AppState.scheduleAutoOff(context, relay, now + 60_000L);
        }
    }
}

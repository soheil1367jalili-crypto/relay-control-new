package com.soheil.relaycontrol;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.telephony.SmsManager;

public class AutoOffReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        final PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wakeLock = pm == null ? null :
                pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RelayControl:AutoOff");
        if (wakeLock != null) wakeLock.acquire(120000L);

        int relay = intent.getIntExtra("relay", 1);
        if (relay != 1 && relay != 2) { release(wakeLock); return; }
        long now = System.currentTimeMillis();
        SharedPreferences p = AppState.prefs(context);
        long end = p.getLong("timer_end_" + relay, 0L);
        if (end == 0L || !p.getBoolean("timer_enabled_" + relay, false)) { release(wakeLock); return; }
        if (now < end) { AppState.scheduleAutoOff(context, relay, end); release(wakeLock); return; }

        long lockUntil = p.getLong("lock_until", 0L);
        if (now < lockUntil) { AppState.scheduleAutoOff(context, relay, lockUntil + 1000L); release(wakeLock); return; }
        String phone = p.getString("phone", "");
        if (phone == null || phone.trim().isEmpty()) { AppState.scheduleAutoOff(context, relay, now + 60000L); release(wakeLock); return; }

        try {
            String command = relay == 1 ? "#R1OF" : "#R2OF";
            Intent sent = new Intent(context, SmsSentReceiver.class).putExtra("relay", relay);
            sent.setAction("com.soheil.relaycontrol.AUTO_OFF_SMS_SENT_" + relay);
            PendingIntent sentPi = PendingIntent.getBroadcast(context, 700 + relay, sent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            SmsManager.getDefault().sendTextMessage(phone.trim(), null, command, sentPi, null);
            // Do not clear the timer here. SmsSentReceiver clears it only after
            // Android confirms that the SMS was successfully handed to the modem.
        } catch (Exception ex) {
            AppState.scheduleAutoOff(context, relay, now + 60000L);
            release(wakeLock);
        }
    }

    private static void release(PowerManager.WakeLock lock) {
        if (lock != null && lock.isHeld()) lock.release();
    }
}

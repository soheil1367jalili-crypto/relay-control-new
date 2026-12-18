package com.soheil.relaycontrol;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AppState {
    static final String PREF = "relay_control_preferences";
    static final long COOLDOWN_MS = 30_000L;
    private AppState() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static String commandForRelay(int relay, boolean on) {
        if (relay == 1) return on ? "#R1ON" : "#R1OF";
        if (relay == 2) return on ? "#R2ON" : "#R2OF";
        if (relay == 3 && on) return "#R3ON";
        if (relay == 4 && on) return "#R4ON";
        return null;
    }

    static void scheduleAutoOff(Context c, int relay, long endAt) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(c, AutoOffReceiver.class).putExtra("relay", relay);
        PendingIntent pi = PendingIntent.getBroadcast(c, relay, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        long when = Math.max(System.currentTimeMillis() + 1000L, endAt);
        // Alarm-clock alarms are exact, wake the device from Doze, and are
        // prioritized by Android even when the app process is not alive.
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                Intent open = new Intent(c, MainActivity.class);
                PendingIntent show = PendingIntent.getActivity(c, 900 + relay, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, show), pi);
            } else if (android.os.Build.VERSION.SDK_INT >= 19) {
                am.setExact(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, when, pi);
            }
        } catch (SecurityException ex) {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, when, pi);
            }
        }
        showTimerNotification(c, relay, when);
    }

    static void cancelAutoOff(Context c, int relay) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(c, AutoOffReceiver.class).putExtra("relay", relay);
        PendingIntent pi = PendingIntent.getBroadcast(c, relay, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    static void restoreTimers(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        for (int relay = 1; relay <= 2; relay++) {
            long end = p.getLong("timer_end_" + relay, 0L);
            if (end > 0 && p.getBoolean("timer_enabled_"+relay,false)) scheduleAutoOff(c, relay, Math.max(end, now + 1000L));
        }
    }

    static void showTimerNotification(Context c, int relay, long endAt) {
        NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE); if(nm==null)return;
        String channel="relay_timers";
        if(android.os.Build.VERSION.SDK_INT>=26){ NotificationChannel ch=new NotificationChannel(channel,"اعلان تایمر رله‌ها",NotificationManager.IMPORTANCE_LOW); ch.setDescription("نمایش وضعیت تایمر خاموشی خودکار"); nm.createNotificationChannel(ch); }
        Intent open=new Intent(c,MainActivity.class); PendingIntent content=PendingIntent.getActivity(c,relay,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String label="رله "+relay; String when=new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new java.util.Date(endAt));
        Notification.Builder b=android.os.Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel):new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("تایمر "+label+" فعال است").setContentText("خاموشی خودکار در ساعت "+when+" • برنامه می‌تواند بسته باشد").setContentIntent(content).setOngoing(true).setOnlyAlertOnce(true).setWhen(endAt).setShowWhen(true).setCategory(Notification.CATEGORY_ALARM);
        try { nm.notify(5100+relay,b.build()); } catch (SecurityException ignored) {}
    }
    static void cancelTimerNotification(Context c,int relay){ NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE); if(nm!=null)nm.cancel(5100+relay); }

    static void handleReply(Context c, String raw) {
        if (raw == null || raw.trim().isEmpty()) return;
        String normalized = normalize(raw);
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit().putString("last_sms", raw);
        if (normalized.contains("SAVE PHONE NUMBER")) e.putBoolean("phone_saved_on_board", true);

        Integer r1 = relayState(normalized, 1);
        Integer r2 = relayState(normalized, 2);
        if (normalized.contains("ALL RELAYS OFF")) { r1 = 0; r2 = 0; }
        else if (normalized.contains("ALL RELAYS ON")) { r1 = 1; r2 = 1; }

        updateRelay(c, p, e, 1, r1);
        updateRelay(c, p, e, 2, r2);

        String temp1 = findTemperature(normalized, 1);
        String temp2 = findTemperature(normalized, 2);
        if (temp1 != null) appendTemperature(p, e, 1, temp1);
        if (temp2 != null) appendTemperature(p, e, 2, temp2);

        if (containsAny(normalized, "MEMORY=ON", "MEMORY:ON", "MEMORY ON", "MEMORY  ON", "RAMON"))
            e.putString("memory_state", "فعال");
        else if (containsAny(normalized, "MEMORY=OFF", "MEMORY:OFF", "MEMORY OFF", "MEMORY  OFF", "RAMOFF"))
            e.putString("memory_state", "غیرفعال");
        e.apply();
    }

    private static void updateRelay(Context c, SharedPreferences p, SharedPreferences.Editor e, int relay, Integer state) {
        if (state == null) return;
        int oldState = p.getInt("relay_state_" + relay, -1);
        e.putInt("relay_state_" + relay, state);
        if (state == 1) {
            // A status reply while the relay is already ON must not restart its timer.
            if (oldState != 1) {
                long duration = p.getLong("timer_duration_" + relay, 0L);
                boolean enabled = p.getBoolean("timer_enabled_"+relay,false);
                long end = duration > 0 && enabled ? System.currentTimeMillis() + duration : 0L;
                e.putLong("timer_end_" + relay, end);
                if (end > 0) scheduleAutoOff(c, relay, end);
            }
        } else {
            e.putLong("timer_end_" + relay, 0L);
            e.putBoolean("auto_off_pending_" + relay, false);
            cancelAutoOff(c, relay); cancelTimerNotification(c, relay);
        }
    }

    private static String normalize(String raw) {
        return raw.toUpperCase(Locale.ROOT)
                .replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4')
                .replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9')
                .replace('٠','0').replace('١','1').replace('٢','2').replace('٣','3').replace('٤','4')
                .replace('٥','5').replace('٦','6').replace('٧','7').replace('٨','8').replace('٩','9');
    }

    private static Integer relayState(String s, int relay) {
        String n = Integer.toString(relay);
        Pattern on = Pattern.compile("(?:R" + n + "|RELAY\\s*" + n + ")\\s*(?:=|:|\\s)\\s*ON\\b");
        Pattern off = Pattern.compile("(?:R" + n + "|RELAY\\s*" + n + ")\\s*(?:=|:|\\s)\\s*OFF\\b");
        boolean isOn = on.matcher(s).find() || s.contains("RELAY" + n + "ON");
        boolean isOff = off.matcher(s).find() || s.contains("RELAY" + n + "OFF");
        if (relay == 1 && s.contains("TEMP:HIGH") && isOn) return 0; // board temperature interlock keeps relay 1 OFF
        if (isOn) return 1;
        if (isOff) return 0;
        return null;
    }

    private static String findTemperature(String s, int sensor) {
        String label = sensor == 1 ? "(?:TEMP\\s*1|TEMP\\s*ONE|TEMPERATURE\\s*1)" :
                "(?:TEMP\\s*2|TEMP\\s*TWO|TEMPERATURE\\s*2)";
        // Whitespace includes line breaks, so both "TEMP2 :56C" and "TEMP TWO\n56" are accepted.
        Matcher m = Pattern.compile(label + "\\s*(?:=|:)?\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:°?C)?").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static void appendTemperature(SharedPreferences p, SharedPreferences.Editor e, int sensor, String value) {
        e.putString("temp_" + sensor, value);
        String old = p.getString("history_" + sensor, "");
        String[] parts = old.isEmpty() ? new String[0] : old.split(",");
        String oldTimes = p.getString("history_ts_" + sensor, "");
        String[] timeParts = oldTimes.isEmpty() ? new String[0] : oldTimes.split(",");
        List<String> values = new ArrayList<>();
        List<String> times = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].trim().isEmpty()) {
                values.add(parts[i].trim());
                // Older samples have no known timestamp; keep them explicitly marked as legacy.
                times.add(i < timeParts.length ? timeParts[i].trim() : "0");
            }
        }
        values.add(value);
        times.add(Long.toString(System.currentTimeMillis()));
        while (values.size() > 20) { values.remove(0); times.remove(0); }
        StringBuilder joined = new StringBuilder();
        StringBuilder joinedTimes = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (joined.length() > 0) { joined.append(','); joinedTimes.append(','); }
            joined.append(values.get(i)); joinedTimes.append(times.get(i));
        }
        e.putString("history_" + sensor, joined.toString());
        e.putString("history_ts_" + sensor, joinedTimes.toString());
    }

    private static boolean containsAny(String s, String... values) {
        for (String value : values) if (s.contains(value)) return true;
        return false;
    }
}

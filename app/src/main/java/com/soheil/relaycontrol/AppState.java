package com.soheil.relaycontrol;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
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
        PendingIntent pi = PendingIntent.getBroadcast(
                c, relay, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        long when = Math.max(System.currentTimeMillis() + 1000L, endAt);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }

    static void cancelAutoOff(Context c, int relay) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(c, AutoOffReceiver.class).putExtra("relay", relay);
        PendingIntent pi = PendingIntent.getBroadcast(
                c, relay, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    static void restoreTimers(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        for (int relay = 1; relay <= 2; relay++) {
            long end = p.getLong("timer_end_" + relay, 0L);
            if (end > 0) scheduleAutoOff(c, relay, Math.max(end, now + 1000L));
        }
    }

    static void handleReply(Context c, String raw) {
        if (raw == null || raw.trim().isEmpty()) return;
        String normalized = raw.toUpperCase(Locale.ROOT)
                .replace('۰','0').replace('۱','1').replace('۲','2')
                .replace('۳','3').replace('۴','4').replace('۵','5')
                .replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9');
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        e.putString("last_sms", raw);

        Integer r1 = relayState(normalized, 1);
        Integer r2 = relayState(normalized, 2);
        if (r1 != null) {
            e.putInt("relay_state_1", r1);
            if (r1 == 1) {
                long duration = p.getLong("timer_duration_1", 0L);
                long end = duration > 0 ? System.currentTimeMillis() + duration : 0L;
                e.putLong("timer_end_1", end);
                if (end > 0) scheduleAutoOff(c, 1, end);
            } else {
                e.putLong("timer_end_1", 0L);
                cancelAutoOff(c, 1);
            }
        }
        if (r2 != null) {
            e.putInt("relay_state_2", r2);
            if (r2 == 1) {
                long duration = p.getLong("timer_duration_2", 0L);
                long end = duration > 0 ? System.currentTimeMillis() + duration : 0L;
                e.putLong("timer_end_2", end);
                if (end > 0) scheduleAutoOff(c, 2, end);
            } else {
                e.putLong("timer_end_2", 0L);
                cancelAutoOff(c, 2);
            }
        }

        String temp1 = findTemperature(normalized, 1);
        String temp2 = findTemperature(normalized, 2);
        if (temp1 != null) appendTemperature(p, e, 1, temp1);
        if (temp2 != null) appendTemperature(p, e, 2, temp2);

        if (containsAny(normalized, "MEMORY=ON", "MEMORY:ON", "RAMON", "MEMORY ON"))
            e.putString("memory_state", "فعال");
        else if (containsAny(normalized, "MEMORY=OFF", "MEMORY:OFF", "RAMOFF", "MEMORY OFF"))
            e.putString("memory_state", "غیرفعال");

        e.apply();
    }

    private static Integer relayState(String s, int relay) {
        String n = Integer.toString(relay);
        Pattern on = Pattern.compile("(?:R" + n + "|RELAY\\s*" + n + ")\\s*(?:=|:|\\s)\\s*ON\\b");
        Pattern off = Pattern.compile("(?:R" + n + "|RELAY\\s*" + n + ")\\s*(?:=|:|\\s)\\s*OFF\\b");
        if (on.matcher(s).find() || s.contains("RELAY" + n + "ON")) return 1;
        if (off.matcher(s).find() || s.contains("RELAY" + n + "OFF")) return 0;
        return null;
    }

    private static String findTemperature(String s, int sensor) {
        String label = sensor == 1 ? "(?:TEMP\\s*1|TEMP\\s*ONE|TEMPERATURE\\s*1)" :
                "(?:TEMP\\s*2|TEMP\\s*TWO|TEMPERATURE\\s*2)";
        Matcher m = Pattern.compile(label + "\\s*(?:=|:)?\\s*(-?\\d+(?:\\.\\d+)?)").matcher(s);
        if (m.find()) return m.group(1);
        // Supports board replies that put TEMP ONE / TEMP TWO on one line and the value on the next.
        m = Pattern.compile(label + "\\s*[\\r\\n]+\\s*(-?\\d+(?:\\.\\d+)?)").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static void appendTemperature(SharedPreferences p, SharedPreferences.Editor e, int sensor, String value) {
        e.putString("temp_" + sensor, value);
        String old = p.getString("history_" + sensor, "");
        String[] parts = old.isEmpty() ? new String[0] : old.split(",");
        List<String> values = new ArrayList<>();
        for (String part : parts) if (!part.trim().isEmpty()) values.add(part.trim());
        values.add(value);
        while (values.size() > 20) values.remove(0);
        StringBuilder joined = new StringBuilder();
        for (String v : values) {
            if (joined.length() > 0) joined.append(',');
            joined.append(v);
        }
        e.putString("history_" + sensor, joined.toString());
    }

    private static boolean containsAny(String s, String... values) {
        for (String value : values) if (s.contains(value)) return true;
        return false;
    }
}

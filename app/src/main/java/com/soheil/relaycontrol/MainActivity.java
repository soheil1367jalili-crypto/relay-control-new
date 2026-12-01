package com.soheil.relaycontrol;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.telephony.SmsManager;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private final Handler handler = new Handler();
    private LinearLayout root, relayContainer;
    private TextView phoneView, cooldownView, temp1View, temp2View, memoryView, lastReplyView;
    private TextView[] stateViews = new TextView[4];
    private Button[] onButtons = new Button[4];
    private Button[] offButtons = new Button[4];
    private Button[] timerButtons = new Button[2];
    private String phone = "";
    private String[] relayNames = {"رله ۱", "رله ۲", "رله ۳ (لحظه‌ای)", "رله ۴ (لحظه‌ای)"};
    private String[] tempNames = {"دمای سنسور ۱", "دمای سنسور ۲"};
    private final int navy = Color.rgb(13, 20, 35);
    private final int panel = Color.rgb(29, 43, 65);
    private final int red = Color.rgb(184, 59, 75);
    private final int green = Color.rgb(22, 134, 94);
    private final Runnable ticker = new Runnable() {
        @Override public void run() { refreshAll(); handler.postDelayed(this, 500); }
    };
    private final BroadcastReceiver replyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshAll(); }
    };

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable rounded(int color) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(13)); return d;
    }
    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private Button button(String value, int color) {
        Button b = new Button(this); b.setText(value); b.setTextColor(Color.WHITE);
        b.setTextSize(13); b.setAllCaps(false); b.setBackground(rounded(color)); return b;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(navy); getWindow().setNavigationBarColor(navy);
        loadSettings();
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(28)); root.setBackgroundColor(navy);
        scroll.addView(root); setContentView(scroll);
        buildScreen();
        requestSmsPermissions();
        AppState.restoreTimers(this);
        handler.post(ticker);
    }

    private void loadSettings() {
        SharedPreferences p = AppState.prefs(this);
        phone = p.getString("phone", "");
        for (int i = 0; i < 4; i++) relayNames[i] = p.getString("relay_name_" + i, relayNames[i]);
        for (int i = 0; i < 2; i++) tempNames[i] = p.getString("temp_name_" + i, tempNames[i]);
    }

    private void buildScreen() {
        TextView title = text("کنترل هوشمند رله", 25, Color.WHITE);
        title.setTypeface(null, Typeface.BOLD); root.addView(title);
        TextView subtitle = text("کنترل پیامکی • نمایش دما • تایمر خاموشی", 12, 0xffaab8cf);
        root.addView(subtitle);

        phoneView = text("", 13, 0xffdce5f4); phoneView.setPadding(0, dp(14), 0, dp(6)); root.addView(phoneView);
        Button phoneButton = button("تنظیم شماره سیم‌کارت دستگاه", 0xff30445f); root.addView(phoneButton);
        phoneButton.setOnClickListener(v -> editPhone());

        cooldownView = text("", 13, 0xff9ee6bd); cooldownView.setPadding(0, dp(9), 0, dp(10)); root.addView(cooldownView);

        LinearLayout allRow = new LinearLayout(this); root.addView(allRow);
        Button allOn = button("روشن کردن هر دو", green);
        Button allOff = button("خاموش کردن هر دو", red);
        allRow.addView(allOn, new LinearLayout.LayoutParams(0, dp(48), 1));
        allRow.addView(allOff, new LinearLayout.LayoutParams(0, dp(48), 1));
        allOn.setOnClickListener(v -> sendSms("#RAON"));
        allOff.setOnClickListener(v -> sendSms("#RAOF"));

        addHeading("کنترل خروجی‌ها");
        relayContainer = new LinearLayout(this); relayContainer.setOrientation(LinearLayout.VERTICAL); root.addView(relayContainer);
        buildRelayCards();

        addHeading("پایش دما");
        temp1View = text("", 16, Color.WHITE); temp1View.setPadding(0, dp(5), 0, 0); root.addView(temp1View);
        root.addView(new TemperatureChart(this, 1));
        temp2View = text("", 16, Color.WHITE); temp2View.setPadding(0, dp(8), 0, 0); root.addView(temp2View);
        root.addView(new TemperatureChart(this, 2));
        Button status = button("دریافت آخرین وضعیت و دماها", 0xff2866a6);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, dp(48)); statusLp.topMargin = dp(8); root.addView(status, statusLp);
        status.setOnClickListener(v -> sendSms("#RAVZ"));

        addHeading("حافظه دستگاه");
        memoryView = text("", 14, Color.WHITE); root.addView(memoryView);
        LinearLayout memoryRow = new LinearLayout(this); root.addView(memoryRow);
        Button memOn = button("فعال‌سازی حافظه", green), memOff = button("غیرفعال‌سازی حافظه", red);
        memoryRow.addView(memOn, new LinearLayout.LayoutParams(0, dp(48), 1));
        memoryRow.addView(memOff, new LinearLayout.LayoutParams(0, dp(48), 1));
        memOn.setOnClickListener(v -> sendSms("#RAMO")); memOff.setOnClickListener(v -> sendSms("#RAMF"));

        Button names = button("ویرایش نام رله‌ها و سنسورها", 0xff30445f);
        LinearLayout.LayoutParams namesLp = new LinearLayout.LayoutParams(-1, dp(48)); namesLp.topMargin = dp(14); root.addView(names, namesLp);
        names.setOnClickListener(v -> editNames());

        addHeading("آخرین پاسخ دریافتی از برد");
        lastReplyView = text("هنوز پاسخی دریافت نشده است", 11, 0xffaab8cf); root.addView(lastReplyView);
        TextView note = text("توجه: برای تطبیق کامل نمایش وضعیت و دما، متن واقعی پاسخ پیامکی برد باید بررسی شود.", 11, 0xffffcc80);
        note.setPadding(0, dp(14), 0, 0); root.addView(note);
    }

    private void addHeading(String value) {
        TextView h = text(value, 18, Color.WHITE); h.setTypeface(null, Typeface.BOLD);
        h.setPadding(0, dp(19), 0, dp(8)); root.addView(h);
    }

    private void buildRelayCards() {
        relayContainer.removeAllViews();
        for (int i = 0; i < 4; i++) {
            final int index = i;
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(12)); card.setBackground(rounded(panel));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.bottomMargin = dp(10);
            relayContainer.addView(card, cp);
            TextView name = text(relayNames[i], 16, Color.WHITE); name.setTypeface(null, Typeface.BOLD); card.addView(name);
            stateViews[i] = text("وضعیت: نامشخص", 12, 0xffb7c4d8); card.addView(stateViews[i]);
            LinearLayout controls = new LinearLayout(this); card.addView(controls);
            onButtons[i] = button("روشن", red); offButtons[i] = button("خاموش", red);
            controls.addView(onButtons[i], new LinearLayout.LayoutParams(0, dp(44), 1));
            controls.addView(offButtons[i], new LinearLayout.LayoutParams(0, dp(44), 1));
            onButtons[i].setOnClickListener(v -> sendSms(AppState.commandForRelay(index + 1, true)));
            offButtons[i].setOnClickListener(v -> {
                String command = AppState.commandForRelay(index + 1, false);
                if (command != null) sendSms(command);
            });
            if (i < 2) {
                timerButtons[i] = button("تنظیم تایمر خاموشی", 0xff435b7b);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, dp(40)); tp.topMargin = dp(5); card.addView(timerButtons[i], tp);
                timerButtons[i].setOnClickListener(v -> editTimer(index + 1));
            } else {
                offButtons[i].setEnabled(false); offButtons[i].setAlpha(.45f);
            }
        }
    }

    private void editPhone() {
        EditText input = new EditText(this); input.setSingleLine(true); input.setInputType(InputType.TYPE_CLASS_PHONE); input.setText(phone);
        new AlertDialog.Builder(this).setTitle("شماره سیم‌کارت دستگاه").setView(input)
                .setPositiveButton("ذخیره", (d, w) -> {
                    phone = input.getText().toString().trim();
                    AppState.prefs(this).edit().putString("phone", phone).apply(); refreshAll();
                }).setNegativeButton("انصراف", null).show();
    }

    private void editNames() {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText[] fields = new EditText[6];
        for (int i = 0; i < 6; i++) {
            fields[i] = new EditText(this); fields[i].setSingleLine(true);
            fields[i].setHint(i < 4 ? "نام رله " + (i + 1) : "نام سنسور " + (i - 3));
            fields[i].setText(i < 4 ? relayNames[i] : tempNames[i - 4]); box.addView(fields[i]);
        }
        new AlertDialog.Builder(this).setTitle("نام‌گذاری").setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    SharedPreferences.Editor e = AppState.prefs(this).edit();
                    for (int i = 0; i < 6; i++) {
                        String value = fields[i].getText().toString().trim();
                        if (!value.isEmpty()) {
                            if (i < 4) { relayNames[i] = value; e.putString("relay_name_" + i, value); }
                            else { tempNames[i - 4] = value; e.putString("temp_name_" + (i - 4), value); }
                        }
                    }
                    e.apply(); rebuildNamesAndRefresh();
                }).setNegativeButton("انصراف", null).show();
    }

    private void rebuildNamesAndRefresh() {
        buildRelayCards(); refreshAll();
    }

    private void editTimer(int relay) {
        EditText hours = new EditText(this); hours.setInputType(InputType.TYPE_CLASS_NUMBER); hours.setHint("ساعت");
        EditText minutes = new EditText(this); minutes.setInputType(InputType.TYPE_CLASS_NUMBER); minutes.setHint("دقیقه");
        LinearLayout box = new LinearLayout(this); box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.setOrientation(LinearLayout.VERTICAL); box.addView(hours); box.addView(minutes);
        long old = AppState.prefs(this).getLong("timer_duration_" + relay, 0L);
        if (old > 0) { hours.setText(Long.toString(old / 3600000L)); minutes.setText(Long.toString((old / 60000L) % 60)); }
        new AlertDialog.Builder(this).setTitle("تایمر رله " + relay + " (۱۰ دقیقه تا ۴۸ ساعت)").setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    try {
                        long h = hours.getText().toString().isEmpty() ? 0 : Long.parseLong(hours.getText().toString());
                        long m = minutes.getText().toString().isEmpty() ? 0 : Long.parseLong(minutes.getText().toString());
                        long duration = h * 3600000L + m * 60000L;
                        if (duration < 600000L || duration > 172800000L) {
                            Toast.makeText(this, "زمان باید بین ۱۰ دقیقه تا ۴۸ ساعت باشد", Toast.LENGTH_LONG).show(); return;
                        }
                        AppState.prefs(this).edit().putLong("timer_duration_" + relay, duration).apply();
                        Toast.makeText(this, "تایمر ذخیره شد؛ با تأیید روشن‌شدن برد شروع می‌شود", Toast.LENGTH_LONG).show();
                    } catch (Exception ex) { Toast.makeText(this, "زمان واردشده معتبر نیست", Toast.LENGTH_SHORT).show(); }
                }).setNegativeButton("انصراف", null).show();
    }

    private void sendSms(String command) {
        if (command == null) return;
        long now = System.currentTimeMillis();
        long lockedUntil = AppState.prefs(this).getLong("lock_until", 0L);
        if (now < lockedUntil) {
            Toast.makeText(this, "تا پایان محدودیت ۳۰ ثانیه صبر کنید", Toast.LENGTH_SHORT).show(); return;
        }
        if (phone.trim().isEmpty()) { Toast.makeText(this, "ابتدا شماره دستگاه را تنظیم کنید", Toast.LENGTH_LONG).show(); editPhone(); return; }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestSmsPermissions(); Toast.makeText(this, "مجوز ارسال پیامک لازم است", Toast.LENGTH_LONG).show(); return;
        }
        try {
            SmsManager.getDefault().sendTextMessage(phone, null, command, null, null);
            AppState.prefs(this).edit().putLong("lock_until", now + AppState.COOLDOWN_MS).apply();
            refreshAll();
            Toast.makeText(this, "فرمان ارسال شد؛ منتظر تأیید برد باشید", Toast.LENGTH_SHORT).show();
        } catch (Exception ex) {
            Toast.makeText(this, "ارسال پیامک ناموفق بود: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void requestSmsPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        ArrayList<String> missing = new ArrayList<>();
        String[] permissions = {Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS};
        for (String p : permissions) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 100);
    }

    private void refreshAll() {
        if (phoneView == null) return;
        SharedPreferences p = AppState.prefs(this);
        phone = p.getString("phone", "");
        phoneView.setText("شماره دستگاه: " + (phone.isEmpty() ? "تنظیم نشده" : phone));
        long left = p.getLong("lock_until", 0L) - System.currentTimeMillis();
        cooldownView.setText(left > 0 ? "ارسال پیامک تا " + ((left + 999) / 1000) + " ثانیه دیگر غیرفعال است" : "آماده ارسال فرمان");
        cooldownView.setTextColor(left > 0 ? 0xffffcc80 : 0xff9ee6bd);
        for (int i = 0; i < 4; i++) {
            int state = p.getInt("relay_state_" + (i + 1), -1);
            stateViews[i].setText(state == 1 ? "وضعیت: روشن" : state == 0 ? "وضعیت: خاموش" : "وضعیت: نامشخص");
            onButtons[i].setBackground(rounded(state == 1 ? green : red));
            offButtons[i].setBackground(rounded(state == 0 ? green : red));
        }
        String v1 = p.getString("temp_1", "--"), v2 = p.getString("temp_2", "--");
        temp1View.setText(tempNames[0] + ": " + v1 + " °C");
        temp2View.setText(tempNames[1] + ": " + v2 + " °C");
        memoryView.setText("وضعیت حافظه: " + p.getString("memory_state", "نامشخص"));
        lastReplyView.setText(p.getString("last_sms", "هنوز پاسخی دریافت نشده است"));
    }

    @Override protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter("com.soheil.relaycontrol.SMS_UPDATED");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(replyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(replyReceiver, filter);
        loadSettings(); refreshAll();
    }
    @Override protected void onPause() {
        try { unregisterReceiver(replyReceiver); } catch (Exception ignored) {}
        super.onPause();
    }
    @Override protected void onDestroy() { handler.removeCallbacks(ticker); super.onDestroy(); }

    private class TemperatureChart extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sensor;
        TemperatureChart(Context context, int which) {
            super(context); sensor = which;
            setLayoutParams(new LinearLayout.LayoutParams(-1, dp(92)));
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setColor(0xff344862); paint.setStrokeWidth(dp(1));
            for (int i = 1; i < 4; i++) canvas.drawLine(0, h * i / 4f, w, h * i / 4f, paint);
            String history = AppState.prefs(getContext()).getString("history_" + sensor, "");
            String[] values = history.isEmpty() ? new String[0] : history.split(",");
            ArrayList<Float> nums = new ArrayList<>();
            for (String value : values) try { nums.add(Float.parseFloat(value)); } catch (Exception ignored) {}
            if (nums.size() < 2) {
                paint.setColor(0xff8192aa); paint.setTextSize(dp(11));
                canvas.drawText("پس از دریافت چند نمونه دما، نمودار نمایش داده می‌شود", dp(5), h / 2f, paint);
                return;
            }
            float min = nums.get(0), max = nums.get(0);
            for (float v : nums) { min = Math.min(min, v); max = Math.max(max, v); }
            if (max - min < 0.1f) { max += 1f; min -= 1f; }
            paint.setColor(sensor == 1 ? 0xff42c7a5 : 0xffffb45c); paint.setStrokeWidth(dp(2.5f));
            for (int i = 0; i < nums.size() - 1; i++) {
                float x1 = w * i / (nums.size() - 1f), x2 = w * (i + 1) / (nums.size() - 1f);
                float y1 = h - dp(8) - (nums.get(i) - min) / (max - min) * (h - dp(16));
                float y2 = h - dp(8) - (nums.get(i + 1) - min) / (max - min) * (h - dp(16));
                canvas.drawLine(x1, y1, x2, y2, paint);
            }
        }
    }
}

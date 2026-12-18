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
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

public class MainActivity extends Activity {
    private final Handler handler = new Handler();
    private LinearLayout root, relayContainer;
    private TextView phoneView, cooldownView, temp1View, temp2View, memoryView, lastReplyView;
    private TextView[] stateViews = new TextView[4];
    private Button[] onButtons = new Button[4];
    private Button[] offButtons = new Button[4];
    private Button[] timerButtons = new Button[2];
    private Button[] timerToggleButtons = new Button[2];
    private Button memoryOnButton, memoryOffButton, groupOnButton, groupOffButton, savePhoneToBoard;
    private TextView temp1Stats, temp2Stats;
    private final ArrayList<Button> smsButtons = new ArrayList<>();
    private TemperatureChart chart1, chart2;
    private String phone = "";
    private String[] relayNames = {"رله ۱", "رله ۲", "رله ۳ (لحظه‌ای)", "رله ۴ (لحظه‌ای)"};
    private String[] tempNames = {"دمای سنسور ۱", "دمای سنسور ۲"};

    private final int bg = Color.rgb(7, 14, 29);
    private final int cardTop = Color.rgb(23, 38, 61);
    private final int cardBottom = Color.rgb(14, 26, 45);
    private final int cyan = Color.rgb(56, 190, 224);
    private final int red = Color.rgb(180, 59, 76);
    private final int green = Color.rgb(20, 153, 111);
    private final int muted = 0xff9aacc5;

    private final Runnable ticker = new Runnable() {
        @Override public void run() { refreshAll(); handler.postDelayed(this, 500); }
    };
    private final BroadcastReceiver replyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshAll(); }
    };

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }

    private GradientDrawable shape(int top, int bottom, int stroke) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        d.setCornerRadius(dp(20));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }

    private Button button(String value, int color) {
        Button b = new Button(this); b.setText(value); b.setTextColor(Color.WHITE); b.setTextSize(13);
        b.setAllCaps(false); b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(shape(color, darker(color), 0xff40516a)); b.setPadding(dp(8), 0, dp(8), 0);
        b.setMinHeight(dp(44)); b.setStateListAnimator(null); b.setElevation(dp(3)); b.setLetterSpacing(.015f);
        return b;
    }

    private int darker(int color) {
        return Color.rgb((int)(Color.red(color)*.72f), (int)(Color.green(color)*.72f), (int)(Color.blue(color)*.72f));
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); return l;
    }

    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL); l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); return l;
    }

    private void addGap(LinearLayout parent, int height) {
        View v = new View(this); parent.addView(v, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private LinearLayout card() {
        LinearLayout c = vertical(); c.setPadding(dp(16), dp(15), dp(16), dp(15));
        c.setBackground(shape(cardTop, cardBottom, 0xff304763)); c.setElevation(dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(12);
        root.addView(c, lp); return c;
    }

    private void addSectionTitle(String title, String sub) {
        LinearLayout row = vertical();
        TextView h = text(title, 18, Color.WHITE); h.setTypeface(Typeface.DEFAULT, Typeface.BOLD); row.addView(h);
        if (sub != null) { TextView s = text(sub, 11, muted); s.setPadding(0, dp(3), 0, 0); row.addView(s); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); lp.bottomMargin = dp(9);
        root.addView(row, lp);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
        if (Build.VERSION.SDK_INT >= 29) getWindow().getDecorView().setSystemUiVisibility(0);
        loadSettings();
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        root = vertical(); root.setPadding(dp(16), dp(16), dp(16), dp(30));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xff081326, 0xff0b172b, 0xff07101f}));
        scroll.addView(root); setContentView(scroll);
        buildScreen(); requestSmsPermissions(); AppState.restoreTimers(this); handler.post(ticker);
    }

    private void loadSettings() {
        SharedPreferences p = AppState.prefs(this); phone = p.getString("phone", "");
        for (int i = 0; i < 4; i++) relayNames[i] = p.getString("relay_name_" + i, relayNames[i]);
        for (int i = 0; i < 2; i++) tempNames[i] = p.getString("temp_name_" + i, tempNames[i]);
    }

    private void buildScreen() {
        // Premium industrial dashboard: compact, image-led hierarchy matching the approved reference.
        LinearLayout hero = horizontal(); hero.setPadding(dp(13), dp(10), dp(13), dp(10));
        hero.setBackground(shape(0xff061b32, 0xff020914, 0xff087dbb));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, dp(88)); heroLp.bottomMargin=dp(10); root.addView(hero,heroLp);
        TextView mark=text("⌂\n⌁",25,0xff20cfff); mark.setGravity(Gravity.CENTER); mark.setTypeface(Typeface.DEFAULT_BOLD);
        mark.setBackground(shape(0xff123c61,0xff061426,0xff16a9e8)); hero.addView(mark,new LinearLayout.LayoutParams(dp(58),dp(58)));
        LinearLayout brand=vertical(); brand.setPadding(dp(10),0,0,0);
        TextView title=text("کنترل هوشمند رله",23,Color.WHITE); title.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL); title.setTypeface(Typeface.DEFAULT_BOLD); brand.addView(title);
        TextView sub=text("خانه هوشمند • کنترل رله",9,0xff7ddcf7); sub.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL); brand.addView(sub);
        hero.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView online=text("● متصل\n• برد آماده است",11,0xff59ef78); online.setGravity(Gravity.CENTER); online.setTypeface(Typeface.DEFAULT_BOLD); hero.addView(online);

        // Temperature instrument row
        LinearLayout tempRow=horizontal(); tempRow.setGravity(Gravity.CENTER); tempRow.setPadding(0,0,0,dp(9)); root.addView(tempRow);
        LinearLayout t1=instrumentCard("حسگر اول",0xff25cfff); temp1View=text("--.-° سانتی‌گراد",22,Color.WHITE); temp1View.setGravity(Gravity.CENTER); temp1View.setTypeface(Typeface.DEFAULT_BOLD); t1.addView(temp1View); temp1Stats=text("کمینه --  •  بیشینه --",9,muted); temp1Stats.setGravity(Gravity.CENTER); t1.addView(temp1Stats);
        tempRow.addView(t1,new LinearLayout.LayoutParams(0,dp(112),1));
        TextView gauge=text("◉\n℃",31,0xff31cfff); gauge.setGravity(Gravity.CENTER); gauge.setBackground(shape(0xff102e50,0xff020a16,0xff087fc7)); LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(100),dp(100)); gp.setMargins(dp(7),0,dp(7),0); tempRow.addView(gauge,gp);
        LinearLayout t2=instrumentCard("حسگر دوم",0xffffb44d); temp2View=text("--.-° سانتی‌گراد",22,Color.WHITE); temp2View.setGravity(Gravity.CENTER); temp2View.setTypeface(Typeface.DEFAULT_BOLD); t2.addView(temp2View); temp2Stats=text("کمینه --  •  بیشینه --",9,muted); temp2Stats.setGravity(Gravity.CENTER); t2.addView(temp2Stats);
        tempRow.addView(t2,new LinearLayout.LayoutParams(0,dp(112),1));

        LinearLayout trend=card(); TextView trendTitle=text("نمودار تغییرات دما",13,Color.WHITE); trendTitle.setGravity(Gravity.CENTER); trend.addView(trendTitle);
        TextView chart1Title=text("حسگر دمای اول",11,0xff35cfff); trend.addView(chart1Title);
        chart1=new TemperatureChart(this,1); LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-1,dp(125)); clp.topMargin=dp(5); trend.addView(chart1,clp);
        TextView chart2Title=text("حسگر دمای دوم",11,0xffffb44d); LinearLayout.LayoutParams c2t=new LinearLayout.LayoutParams(-1,-2); c2t.topMargin=dp(8); trend.addView(chart2Title,c2t);
        chart2=new TemperatureChart(this,2); LinearLayout.LayoutParams c2p=new LinearLayout.LayoutParams(-1,dp(125)); c2p.topMargin=dp(5); trend.addView(chart2,c2p);

        LinearLayout relays=card(); TextView relayTitle=text("کنترل رله‌ها",14,0xffd9f6ff); relayTitle.setTypeface(Typeface.DEFAULT_BOLD); relayTitle.setGravity(Gravity.LEFT); relays.addView(relayTitle);
        relayContainer=vertical(); relays.addView(relayContainer); buildRelayCards();

        LinearLayout memorySave=horizontal(); memorySave.setPadding(0,0,0,dp(10)); root.addView(memorySave);
        LinearLayout mem=instrumentCard("حافظه دستگاه",0xff16cfff); memoryView=text("وضعیت حافظه: نامشخص",12,0xff80eaff); memoryView.setGravity(Gravity.CENTER); mem.addView(memoryView); memorySave.addView(mem,new LinearLayout.LayoutParams(0,dp(88),1));
        savePhoneToBoard=button("▣  ذخیره شماره تلفن",0xff26364d); savePhoneToBoard.setTextSize(12); LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(88),1); sp.setMargins(dp(8),0,0,0); memorySave.addView(savePhoneToBoard,sp); registerSmsButton(savePhoneToBoard); savePhoneToBoard.setOnClickListener(v->sendSms("#RSFN"));
        LinearLayout memoryControls=horizontal(); memoryControls.setPadding(0,0,0,dp(10)); root.addView(memoryControls);
        memoryOnButton=button("فعال‌سازی حافظه",0xff26364d); memoryOffButton=button("غیرفعال‌سازی حافظه",0xff26364d);
        memoryControls.addView(memoryOnButton,new LinearLayout.LayoutParams(0,dp(44),1)); View mg=new View(this); memoryControls.addView(mg,new LinearLayout.LayoutParams(dp(7),1)); memoryControls.addView(memoryOffButton,new LinearLayout.LayoutParams(0,dp(44),1));
        registerSmsButton(memoryOnButton); registerSmsButton(memoryOffButton); memoryOnButton.setOnClickListener(v->sendSms("#RAMO")); memoryOffButton.setOnClickListener(v->sendSms("#RAMF"));



        LinearLayout groups=card(); TextView gh=text("کنترل هم‌زمان رله‌ها",12,0xff80dfff); groups.addView(gh); LinearLayout gr=horizontal(); groupOnButton=button("⏻ روشن کردن هر دو",0xff087b35); groupOffButton=button("◯ خاموش کردن هر دو",0xff26364d); gr.addView(groupOnButton,new LinearLayout.LayoutParams(0,dp(43),1)); View gg=new View(this); gr.addView(gg,new LinearLayout.LayoutParams(dp(7),1)); gr.addView(groupOffButton,new LinearLayout.LayoutParams(0,dp(43),1)); groups.addView(gr); registerSmsButton(groupOnButton);registerSmsButton(groupOffButton);groupOnButton.setOnClickListener(v->sendSms("#RAON"));groupOffButton.setOnClickListener(v->sendSms("#RAOF"));

        LinearLayout tools=card(); LinearLayout tr=horizontal(); Button refresh=button("↻  دریافت دستی دماها",0xff075c91); tr.addView(refresh,new LinearLayout.LayoutParams(0,dp(43),1)); registerSmsButton(refresh); refresh.setOnClickListener(v->sendSms("#RAVZ")); Button names=button("⚙ تنظیم نام‌ها",0xff183c5e); LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,dp(43),1);np.leftMargin=dp(7);tr.addView(names,np); names.setOnClickListener(v->editNames()); tools.addView(tr);
        phoneView=text("",16,Color.WHITE);
        phoneView.setGravity(Gravity.CENTER);
        phoneView.setTextDirection(View.TEXT_DIRECTION_RTL);
        phoneView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        phoneView.setLetterSpacing(0.04f);
        phoneView.setPadding(dp(10),dp(10),dp(10),dp(10));
        phoneView.setBackground(shape(0xff102a48,0xff030b18,0xff087fc7));
        LinearLayout.LayoutParams phoneViewParams = new LinearLayout.LayoutParams(-1,-2);
        phoneViewParams.topMargin = dp(8);
        tools.addView(phoneView, phoneViewParams);
        Button changePhone = button("تغییر شماره سیم‌کارت دستگاه", 0xff16466b);
        LinearLayout.LayoutParams phoneButtonParams = new LinearLayout.LayoutParams(-1, dp(42));
        phoneButtonParams.topMargin = dp(6);
        tools.addView(changePhone, phoneButtonParams);
        changePhone.setOnClickListener(v -> editPhone());
        cooldownView=text("",11,0xff79e6b2); tools.addView(cooldownView);
        lastReplyView=text("",10,muted); tools.addView(lastReplyView);
        TextView nav=text("⌂  خانه             ▥  تاریخچه             ⚙  تنظیمات             ⓘ  درباره",11,0xff80b8e4); nav.setGravity(Gravity.CENTER); nav.setPadding(0,dp(14),0,dp(8)); root.addView(nav);
    }

    private LinearLayout instrumentCard(String label,int accent){
        LinearLayout c=vertical(); c.setGravity(Gravity.CENTER); c.setPadding(dp(7),dp(7),dp(7),dp(7)); c.setBackground(shape(0xff102a48,0xff030b18,accent));
        TextView h=text(label,10,accent); h.setGravity(Gravity.CENTER); h.setTypeface(Typeface.DEFAULT_BOLD); c.addView(h); return c;
    }

    private void registerSmsButton(Button b) { smsButtons.add(b); }

    private void buildRelayCards() {
        relayContainer.removeAllViews();
        for(int row=0;row<2;row++){
            LinearLayout line=horizontal(); LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2); rp.bottomMargin=dp(7); relayContainer.addView(line,rp);
            for(int col=0;col<2;col++){
                final int i=row*2+col; LinearLayout c=vertical(); c.setGravity(Gravity.CENTER); c.setPadding(dp(6),dp(8),dp(6),dp(8)); c.setBackground(shape(0xff102c4b,0xff020a16,0xff12669a));
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(154),1); if(col==1)cp.leftMargin=dp(7); line.addView(c,cp);
                TextView name=text((i<2?"⚡  ":"ϟ  ")+relayNames[i],12,Color.WHITE); name.setGravity(Gravity.CENTER); name.setTypeface(Typeface.DEFAULT_BOLD); c.addView(name);
                stateViews[i]=text(i<2?"نامشخص":"لحظه‌ای ۱ ثانیه",9,muted);stateViews[i].setGravity(Gravity.CENTER);c.addView(stateViews[i]);
                LinearLayout controls=horizontal(); controls.setGravity(Gravity.CENTER); c.addView(controls);
                if(i<2){onButtons[i]=button("⏻ روشن",0xff26364d);offButtons[i]=button("◯ خاموش",0xff26364d);controls.addView(onButtons[i],new LinearLayout.LayoutParams(0,dp(49),1));View gap=new View(this);controls.addView(gap,new LinearLayout.LayoutParams(dp(4),1));controls.addView(offButtons[i],new LinearLayout.LayoutParams(0,dp(49),1));onButtons[i].setOnClickListener(v->sendSms(AppState.commandForRelay(i+1,true)));offButtons[i].setOnClickListener(v->sendSms(AppState.commandForRelay(i+1,false)));registerSmsButton(onButtons[i]);registerSmsButton(offButtons[i]);LinearLayout timerRow=horizontal(); LinearLayout.LayoutParams trp=new LinearLayout.LayoutParams(-1,dp(34)); trp.topMargin=dp(4); c.addView(timerRow,trp); timerButtons[i]=button("تنظیم زمان",0xff123e65); timerToggleButtons[i]=button("فعال‌سازی",0xff26364d); timerRow.addView(timerButtons[i],new LinearLayout.LayoutParams(0,-1,1)); View tg=new View(this); timerRow.addView(tg,new LinearLayout.LayoutParams(dp(4),1)); timerRow.addView(timerToggleButtons[i],new LinearLayout.LayoutParams(0,-1,1)); timerButtons[i].setOnClickListener(v->editTimer(i+1)); timerToggleButtons[i].setOnClickListener(v->toggleTimer(i+1));}
                else{onButtons[i]=button("▶ لحظه‌ای ۱ ثانیه",0xff123e65);controls.addView(onButtons[i],new LinearLayout.LayoutParams(-1,dp(49)));onButtons[i].setOnClickListener(v->sendSms(AppState.commandForRelay(i+1,true)));registerSmsButton(onButtons[i]);}
            }
        }
    }

    private void editPhone() {
        EditText input = new EditText(this); input.setSingleLine(true); input.setInputType(InputType.TYPE_CLASS_PHONE); input.setText(phone);
        new AlertDialog.Builder(this).setTitle("شماره سیم‌کارت دستگاه").setView(input)
                .setPositiveButton("ذخیره", (d, w) -> {
                    String updated = input.getText().toString().trim();
                    if (updated.isEmpty()) {
                        Toast.makeText(this, "شماره تلفن نمی‌تواند خالی باشد", Toast.LENGTH_LONG).show();
                        return;
                    }
                    phone = updated;
                    AppState.prefs(this).edit().putString("phone", phone).apply();
                    refreshAll();
                    Toast.makeText(this, "شماره دستگاه ذخیره شد", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("انصراف", null).show();
    }

    private void editNames() {
        LinearLayout box = vertical(); box.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText[] fields = new EditText[6];
        for (int i = 0; i < 6; i++) {
            fields[i] = new EditText(this); fields[i].setSingleLine(true); fields[i].setTextSize(14);
            fields[i].setHint(i < 4 ? "نام رله " + (i + 1) : "نام سنسور " + (i - 3));
            fields[i].setText(i < 4 ? relayNames[i] : tempNames[i - 4]); box.addView(fields[i]);
        }
        new AlertDialog.Builder(this).setTitle("نام‌گذاری خروجی‌ها و سنسورها").setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    SharedPreferences.Editor e = AppState.prefs(this).edit();
                    for (int i = 0; i < 6; i++) {
                        String value = fields[i].getText().toString().trim(); if (value.isEmpty()) continue;
                        if (i < 4) { relayNames[i] = value; e.putString("relay_name_" + i, value); }
                        else { tempNames[i - 4] = value; e.putString("temp_name_" + (i - 4), value); }
                    }
                    e.apply(); rebuildNamesAndRefresh();
                }).setNegativeButton("انصراف", null).show();
    }

    private void rebuildNamesAndRefresh() { buildRelayCards(); refreshAll(); }

    private void editTimer(int relay) {
        EditText hours = new EditText(this); hours.setInputType(InputType.TYPE_CLASS_NUMBER); hours.setHint("ساعت");
        EditText minutes = new EditText(this); minutes.setInputType(InputType.TYPE_CLASS_NUMBER); minutes.setHint("دقیقه");
        LinearLayout box = vertical(); box.setPadding(dp(16), dp(8), dp(16), dp(8)); box.addView(hours); box.addView(minutes);
        long old = AppState.prefs(this).getLong("timer_duration_" + relay, 0L);
        if (old > 0) { hours.setText(Long.toString(old / 3600000L)); minutes.setText(Long.toString((old / 60000L) % 60)); }
        new AlertDialog.Builder(this).setTitle("تایمر " + relayNames[relay - 1] + " • از ۱ دقیقه تا ۴۸ ساعت").setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    try {
                        long h = hours.getText().toString().isEmpty() ? 0 : Long.parseLong(hours.getText().toString());
                        long m = minutes.getText().toString().isEmpty() ? 0 : Long.parseLong(minutes.getText().toString());
                        long duration = h * 3600000L + m * 60000L;
                        if (duration < 60000L || duration > 172800000L) {
                            Toast.makeText(this, "زمان باید بین ۱ دقیقه تا ۴۸ ساعت باشد", Toast.LENGTH_LONG).show(); return;
                        }
                        SharedPreferences prefs=AppState.prefs(this); prefs.edit().putLong("timer_duration_" + relay, duration).putBoolean("timer_enabled_" + relay, true).apply();
                        if(prefs.getInt("relay_state_"+relay,-1)==1){long end=System.currentTimeMillis()+duration;prefs.edit().putLong("timer_end_"+relay,end).apply();AppState.scheduleAutoOff(this,relay,end);}
                        Toast.makeText(this, "زمان ذخیره شد؛ با تأیید روشن‌شدن رله آغاز می‌شود", Toast.LENGTH_LONG).show(); refreshAll();
                    } catch (Exception ex) { Toast.makeText(this, "زمان واردشده معتبر نیست", Toast.LENGTH_SHORT).show(); }
                }).setNegativeButton("انصراف", null).show();
    }

    private void toggleTimer(int relay) {
        SharedPreferences p=AppState.prefs(this); boolean enabled=p.getBoolean("timer_enabled_"+relay,false);
        if(enabled){ p.edit().putBoolean("timer_enabled_"+relay,false).putLong("timer_end_"+relay,0L).apply(); AppState.cancelAutoOff(this,relay); AppState.cancelTimerNotification(this,relay); Toast.makeText(this,"تایمر رله غیرفعال شد؛ رله روشن می‌ماند",Toast.LENGTH_LONG).show(); }
        else { long duration=p.getLong("timer_duration_"+relay,0L); if(duration<60000L){ editTimer(relay); return; } p.edit().putBoolean("timer_enabled_"+relay,true).apply(); int state=p.getInt("relay_state_"+relay,-1); if(state==1){long end=System.currentTimeMillis()+duration;p.edit().putLong("timer_end_"+relay,end).apply();AppState.scheduleAutoOff(this,relay,end);AppState.showTimerNotification(this,relay,end);} Toast.makeText(this,"تایمر رله فعال شد؛ شروع شمارش پس از تأیید روشن‌شدن",Toast.LENGTH_LONG).show(); }
        refreshAll();
    }

    private void sendSms(String command) {
        if (command == null) return;
        long now = System.currentTimeMillis(); SharedPreferences p = AppState.prefs(this);
        long lockedUntil = p.getLong("lock_until", 0L);
        if (now < lockedUntil) { Toast.makeText(this, "تا پایان محدودیت ۳۰ ثانیه صبر کنید", Toast.LENGTH_SHORT).show(); refreshAll(); return; }
        if (phone.trim().isEmpty()) { Toast.makeText(this, "ابتدا شماره دستگاه را تنظیم کنید", Toast.LENGTH_LONG).show(); editPhone(); return; }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestSmsPermissions(); Toast.makeText(this, "مجوز ارسال پیامک لازم است", Toast.LENGTH_LONG).show(); return;
        }
        try {
            SmsManager.getDefault().sendTextMessage(phone, null, command, null, null);
            SharedPreferences.Editor sentEdit = p.edit().putLong("lock_until", now + AppState.COOLDOWN_MS);
            if ("#RSFN".equalsIgnoreCase(command.trim())) sentEdit.putBoolean("phone_saved_on_board", false);
            sentEdit.apply(); refreshAll();
            Toast.makeText(this, "فرمان ارسال شد؛ منتظر تأیید برد باشید", Toast.LENGTH_SHORT).show();
        } catch (Exception ex) { Toast.makeText(this, "ارسال پیامک ناموفق بود: " + ex.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void requestSmsPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        ArrayList<String> missing = new ArrayList<>();
        String[] permissions = Build.VERSION.SDK_INT >= 33 ? new String[]{Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, "android.permission.POST_NOTIFICATIONS"} : new String[]{Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS};
        for (String p : permissions) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 100);
    }

    private void refreshAll() {
        if (phoneView == null) return;
        SharedPreferences p = AppState.prefs(this); phone = p.getString("phone", "");
        // Keep the Persian label RTL, but isolate the phone number as an LTR run.
        String displayedPhone = phone.isEmpty() ? "هنوز ثبت نشده" : "\u2066" + phone.trim() + "\u2069";
        phoneView.setText("شماره دستگاه:\n" + displayedPhone);
        long left = p.getLong("lock_until", 0L) - System.currentTimeMillis();
        boolean locked = left > 0;
        cooldownView.setText(locked ? "●  فرمان‌ها تا " + ((left + 999) / 1000) + " ثانیه دیگر قفل هستند" : "●  آماده دریافت فرمان جدید");
        cooldownView.setTextColor(locked ? 0xffffc477 : 0xff83e2b5);
        for (Button b : smsButtons) { b.setEnabled(!locked); b.setAlpha(locked ? .42f : 1f); }
        for (int i = 0; i < 2; i++) {
            int state = p.getInt("relay_state_" + (i + 1), -1);
            stateViews[i].setText(state == 1 ? "●  وضعیت تأییدشده: روشن" : state == 0 ? "●  وضعیت تأییدشده: خاموش" : "●  وضعیت: هنوز از برد دریافت نشده");
            stateViews[i].setTextColor(state == 1 ? 0xff83e2b5 : state == 0 ? 0xffff9ba7 : muted);
            applyStateStyle(onButtons[i], state == 1 ? green : 0xff26364d, state == 1);
            applyStateStyle(offButtons[i], state == 0 ? red : 0xff26364d, state == 0);
            long end = p.getBoolean("timer_enabled_"+(i+1),false) ? p.getLong("timer_end_" + (i + 1), 0L) : 0L;
            if (end > 0) {
                long remain = Math.max(0, end - System.currentTimeMillis());
                timerButtons[i].setText("◷  " + formatTime(remain));
            } else timerButtons[i].setText("تنظیم زمان");
            boolean timerEnabled=p.getBoolean("timer_enabled_"+(i+1),false); if(timerToggleButtons[i]!=null){timerToggleButtons[i].setText(timerEnabled?"غیرفعال‌سازی":"فعال‌سازی"); applyStateStyle(timerToggleButtons[i],timerEnabled?green:0xff26364d,timerEnabled);}
        }
        temp1View.setText(tempNames[0] + "     " + p.getString("temp_1", "--") + " ° سانتی‌گراد");
        temp2View.setText(tempNames[1] + "     " + p.getString("temp_2", "--") + " ° سانتی‌گراد");
        updateTemperatureStats(p, 1, temp1Stats);
        updateTemperatureStats(p, 2, temp2Stats);
        String memoryState = p.getString("memory_state", "نامشخص");
        boolean phoneSaved = p.getBoolean("phone_saved_on_board", false);
        if (savePhoneToBoard != null) applyStateStyle(savePhoneToBoard, phoneSaved ? green : 0xff26364d, phoneSaved);
        memoryView.setText("وضعیت حافظه: " + memoryState);
        applyStateStyle(memoryOnButton, "فعال".equals(memoryState) ? green : 0xff26364d, "فعال".equals(memoryState));
        applyStateStyle(memoryOffButton, "غیرفعال".equals(memoryState) ? red : 0xff26364d, "غیرفعال".equals(memoryState));
        int s1 = p.getInt("relay_state_1", -1), s2 = p.getInt("relay_state_2", -1);
        applyStateStyle(groupOnButton, s1 == 1 && s2 == 1 ? green : 0xff26364d, s1 == 1 && s2 == 1);
        applyStateStyle(groupOffButton, s1 == 0 && s2 == 0 ? red : 0xff26364d, s1 == 0 && s2 == 0);
        lastReplyView.setText(p.getString("last_sms", "").isEmpty() ? "هنوز پاسخی از برد دریافت نشده است" : "آخرین پاسخ برد دریافت شد");
        if (chart1 != null) chart1.invalidate(); if (chart2 != null) chart2.invalidate();
    }

    private void applyStateStyle(Button b, int color, boolean active) {
        // Some optional controls are not present in the reference dashboard layout.
        // Never style a view before it has been created.
        if (b == null) return;
        int edge = !active ? 0xff40516a : (Color.red(color) > Color.green(color) ? 0xffff8c98 : 0xff8adbc9);
        b.setBackground(shape(color, darker(color), edge));
        b.setTextColor(active ? Color.WHITE : 0xffaebbd0);
        b.setElevation(active ? dp(6) : dp(1));
    }

    private void updateTemperatureStats(SharedPreferences p, int sensor, TextView target) {
        if (target == null) return;
        String history = p.getString("history_" + sensor, "");
        String[] parts = history.isEmpty() ? new String[0] : history.split(",");
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (String part : parts) try { float v = Float.parseFloat(part.trim()); min = Math.min(min, v); max = Math.max(max, v); } catch (Exception ignored) {}
        String ts = p.getString("history_ts_" + sensor, "");
        String[] timeParts = ts.isEmpty() ? new String[0] : ts.split(",");
        String lastTime = "زمان نامشخص";
        if (timeParts.length > 0) try {
            long stamp = Long.parseLong(timeParts[timeParts.length - 1].trim());
            if (stamp > 0) lastTime = new java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm", new java.util.Locale("fa")).format(new java.util.Date(stamp));
        } catch (Exception ignored) {}
        if (min == Float.MAX_VALUE) target.setText("کمینه --°  •  بیشینه --°  •  منتظر ثبت دما");
        else target.setText(String.format(java.util.Locale.getDefault(), "کمینه %.1f°  •  بیشینه %.1f°  •  %s", min, max, lastTime));
    }

    private String formatTime(long ms) {
        long total = (ms + 999) / 1000; long h = total / 3600, m = (total % 3600) / 60, s = total % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s) : String.format(java.util.Locale.US, "%02d:%02d", m, s);
    }

    @Override protected void onResume() {
        super.onResume(); IntentFilter filter = new IntentFilter("com.soheil.relaycontrol.SMS_UPDATED");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(replyReceiver, filter, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(replyReceiver, filter);
        loadSettings(); refreshAll();
    }
    @Override protected void onPause() { try { unregisterReceiver(replyReceiver); } catch (Exception ignored) {} super.onPause(); }
    @Override protected void onDestroy() { handler.removeCallbacks(ticker); super.onDestroy(); }

    private class TemperatureChart extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sensor;
        private final java.text.SimpleDateFormat timeFmt = new java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm", new java.util.Locale("fa"));
        TemperatureChart(Context context, int which) { super(context); sensor = which; setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float left = dp(42), right = dp(10), top = dp(12), bottom = dp(34);
            float cw = Math.max(1, w - left - right), ch = Math.max(1, h - top - bottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff111f34); canvas.drawRoundRect(left, top, w-right, h-bottom, dp(9), dp(9), paint);

            SharedPreferences prefs = AppState.prefs(getContext());
            String raw = prefs.getString("history_" + sensor, "");
            String[] vals = raw.isEmpty() ? new String[0] : raw.split(",");
            String tsRaw = prefs.getString("history_ts_" + sensor, "");
            String[] times = tsRaw.isEmpty() ? new String[0] : tsRaw.split(",");
            ArrayList<Float> nums = new ArrayList<>(); ArrayList<Long> stamps = new ArrayList<>();
            for (int i=0;i<vals.length;i++) try {
                nums.add(Float.parseFloat(vals[i].trim()));
                long stamp = i < times.length ? Long.parseLong(times[i].trim()) : 0L; stamps.add(stamp);
            } catch (Exception ignored) {}

            if (nums.isEmpty()) {
                paint.setColor(0xff8295ae); paint.setTextSize(dp(11)); paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("پس از دریافت دستی دما، نمودار این حسگر نمایش داده می‌شود", w/2f, h/2f, paint); return;
            }
            float min=nums.get(0), max=nums.get(0);
            for(float v:nums){min=Math.min(min,v);max=Math.max(max,v);}
            if(max-min<0.5f){max+=1f;min-=1f;} else {float pad=(max-min)*.12f;max+=pad;min-=pad;}

            paint.setStrokeWidth(dp(1)); paint.setColor(0xff2b3d56);
            for(int i=0;i<=4;i++){
                float y=top+ch*i/4f; canvas.drawLine(left,y,w-right,y,paint);
            }
            paint.setTextSize(dp(9)); paint.setTextAlign(Paint.Align.RIGHT); paint.setColor(0xff91a4bd);
            for(int i=0;i<=4;i++){
                float v=max-(max-min)*i/4f; float y=top+ch*i/4f+dp(3);
                canvas.drawText(String.format(java.util.Locale.getDefault(),"%.1f°",v),left-dp(6),y,paint);
            }
            float[] xs=new float[nums.size()], ys=new float[nums.size()];
            for(int i=0;i<nums.size();i++){
                xs[i]=left+(nums.size()==1?cw/2f:cw*i/(nums.size()-1f));
                ys[i]=top+ch-(nums.get(i)-min)/(max-min)*ch;
            }
            android.graphics.Path area=new android.graphics.Path(); area.moveTo(xs[0],top+ch); area.lineTo(xs[0],ys[0]);
            for(int i=1;i<xs.length;i++) area.lineTo(xs[i],ys[i]); area.lineTo(xs[xs.length-1],top+ch); area.close();
            paint.setShader(new android.graphics.LinearGradient(0,top,0,top+ch,sensor==1?0x5548d2bb:0x55ffbd68,0x00111f34,android.graphics.Shader.TileMode.CLAMP));
            canvas.drawPath(area,paint); paint.setShader(null);
            paint.setColor(sensor==1?0xff48d2bb:0xffffbd68); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(2.8f)); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            android.graphics.Path line=new android.graphics.Path(); line.moveTo(xs[0],ys[0]); for(int i=1;i<xs.length;i++) line.lineTo(xs[i],ys[i]); canvas.drawPath(line,paint);
            paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<xs.length;i++){ if(i==0||i==xs.length-1||i%Math.max(1,xs.length/5)==0){paint.setColor(0xffeaf6ff);canvas.drawCircle(xs[i],ys[i],dp(3.2f),paint);paint.setColor(sensor==1?0xff48d2bb:0xffffbd68);canvas.drawCircle(xs[i],ys[i],dp(1.8f),paint);} }

            paint.setTextSize(dp(8)); paint.setColor(0xff91a4bd); paint.setTextAlign(Paint.Align.CENTER);
            int[] indexes = nums.size()==1 ? new int[]{0} : new int[]{0,nums.size()/2,nums.size()-1};
            for(int idx:indexes){
                String label = stamps.get(idx)>0 ? timeFmt.format(new java.util.Date(stamps.get(idx))) : "قدیمی";
                canvas.drawText(label,xs[idx],h-dp(10),paint);
            }
        }
    }

}

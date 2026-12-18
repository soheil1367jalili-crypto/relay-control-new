package com.soheil.relaycontrol

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.CountDownTimer
import android.telephony.SmsManager
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
 companion object { const val REPLY_ACTION = "com.soheil.relaycontrol.REPLY" }
 private val p by lazy { getSharedPreferences("relay", MODE_PRIVATE) }
 private lateinit var number: EditText
 private lateinit var info: TextView
 private lateinit var cooldown: TextView
 private val timerInputs = arrayOfNulls<EditText>(2)
 private var count: CountDownTimer? = null
 private val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { parseReply() } }

 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  requestPermissions(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS), 1)
  val scroll = ScrollView(this)
  val root = LinearLayout(this).apply { orientation = 1; setPadding(24,24,24,24); setBackgroundColor(0xFF08111F.toInt()) }
  scroll.addView(root); setContentView(scroll)
  root.addView(label("کنترل هوشمند رله", 25f, 0xFF20D6C7.toInt()))
  root.addView(label("ارتباط پیامکی با SIM800L", 14f))
  number = EditText(this).apply { hint = "شماره سیم‌کارت داخل برد"; inputType = InputType.TYPE_CLASS_PHONE; setText(p.getString("number","")); setTextColor(-1) }
  root.addView(number)
  button(root, "ذخیره شماره") { p.edit().putString("number", number.text.toString().trim()).apply(); toast("شماره ذخیره شد") }
  info = label("وضعیت هنوز از برد دریافت نشده", 13f, 0xFFFFC857.toInt()); root.addView(info)
  cooldown = label("آماده ارسال پیامک", 14f, 0xFF20D6C7.toInt()); root.addView(cooldown)
  for (i in 1..4) {
   root.addView(label(p.getString("name$i", "رله $i") ?: "رله $i", 18f))
   val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
   if (i <= 2) {
    small(row, "روشن", 0xFFB8323C.toInt()) { send("#R${i}ON") }
    small(row, "خاموش", 0xFFB8323C.toInt()) { send("#R${i}OF") }
    root.addView(row)
    val t = EditText(this).apply { hint = "تایمر خاموشی به دقیقه"; inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(-1) }
    timerInputs[i-1] = t; root.addView(t)
    button(root, "ثبت تایمر رله $i") { p.edit().putLong("minutes$i", t.text.toString().toLongOrNull() ?: 0L).apply(); toast("تایمر ذخیره شد") }
   } else { small(row, "پالس یک‌ثانیه‌ای", 0xFF176B70.toInt()) { send("#R${i}ON") }; root.addView(row) }
  }
  val all = LinearLayout(this).apply { gravity = Gravity.CENTER }
  small(all, "روشن هر دو", 0xFF176B70.toInt()) { send("#RAON") }
  small(all, "خاموش هر دو", 0xFFB8323C.toInt()) { send("#RAOF") }; root.addView(all)
  button(root, "دریافت دستی وضعیت و دما") { send("#RAVZ") }
  button(root, "فعال‌کردن حافظه") { send("#RAMO") }
  button(root, "غیرفعال‌کردن حافظه") { send("#RAMF") }
  root.addView(label("دمای سنسور ۱", 17f, 0xFF20D6C7.toInt())); root.addView(Graph("temp1"))
  root.addView(label("دمای سنسور ۲", 17f, 0xFF20D6C7.toInt())); root.addView(Graph("temp2"))
  button(root, "تنظیم نام چهار رله و دو سنسور") { editNames() }
  button(root, "نمایش آخرین پیام برد") { toast(p.getString("reply","پیامی دریافت نشده").orEmpty()) }
  root.addView(label("برای شناسایی وضعیت و دما، قالب پاسخ واقعی #RAVZ باید با parser برنامه تطبیق داده شود.", 12f, 0xFFFFC857.toInt()))
  refreshCooldown(); parseReply()
 }
 override fun onResume() { super.onResume(); registerReceiver(receiver, IntentFilter(REPLY_ACTION)); parseReply() }
 override fun onPause() { super.onPause(); try { unregisterReceiver(receiver) } catch (_: Exception) {} }

 private fun label(s:String, size:Float=16f, color:Int= -1) = TextView(this).apply { text=s; textSize=size; setTextColor(color); gravity=Gravity.CENTER; setPadding(4,10,4,10) }
 private fun button(parent:LinearLayout, s:String, action:()->Unit) { parent.addView(Button(this).apply { text=s; setOnClickListener { action() } }) }
 private fun small(parent:LinearLayout, s:String, color:Int, action:()->Unit) { parent.addView(Button(this).apply { text=s; setTextColor(-1); setBackgroundColor(color); setOnClickListener { action() } }, LinearLayout.LayoutParams(0, -2, 1f)) }
 private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()

 private fun send(command:String) {
  if (System.currentTimeMillis() < p.getLong("lock_until",0L)) { refreshCooldown(); toast("۳۰ ثانیه محدودیت ارسال فعال است"); return }
  if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { toast("مجوز پیامک را فعال کن"); return }
  val n = p.getString("number","").orEmpty()
  if (n.isBlank()) { toast("اول شماره برد را ذخیره کن"); return }
  try {
   SmsManager.getDefault().sendTextMessage(n,null,command,null,null)
   p.edit().putLong("lock_until",System.currentTimeMillis()+30000L).putString("pending",command).apply()
   refreshCooldown(); toast("فرمان ارسال شد؛ منتظر تأیید برد بمان")
  } catch (e:Exception) { toast("خطای ارسال: ${e.message}") }
 }
 private fun refreshCooldown() {
  count?.cancel()
  val left = p.getLong("lock_until",0L)-System.currentTimeMillis()
  if (left<=0) { cooldown.text="آماده ارسال پیامک"; return }
  count = object:CountDownTimer(left,1000) {
   override fun onTick(ms:Long) { cooldown.text="ارسال پیامک بعدی تا ${ms/1000} ثانیه غیرفعال است" }
   override fun onFinish() { cooldown.text="آماده ارسال پیامک" }
  }.start()
 }
 private fun parseReply() {
  val s = p.getString("reply","").orEmpty()
  if (s.isBlank()) return
  fun state(n:Int):Boolean? {
   val u=s.uppercase()
   return when {
    listOf("R$n=ON","R$n:ON","RELAY$n=ON","R${n}ON").any { u.contains(it) } -> true
    listOf("R$n=OFF","R$n:OFF","RELAY$n=OFF","R${n}OF").any { u.contains(it) } -> false
    else -> null
   }
  }
  val a=state(1); val b=state(2)
  val t1=temperature(s,"TEMP1"); val t2=temperature(s,"TEMP2")
  info.text = "پاسخ برد دریافت شد | رله۱: ${a?.let { if(it) "روشن" else "خاموش" } ?: "نامشخص"} | رله۲: ${b?.let { if(it) "روشن" else "خاموش" } ?: "نامشخص"}" +
   (t1?.let { " | دما۱: $it°C" } ?: "") + (t2?.let { " | دما۲: $it°C" } ?: "")
  if (t1!=null) append("temp1",t1); if (t2!=null) append("temp2",t2)
  if (a==true) autoOff(1); if (b==true) autoOff(2)
 }
 private fun temperature(s:String,k:String):Float? = Regex("$k\\s*[:=]\\s*(-?\\d+(?:\\.\\d+)?)",RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toFloatOrNull()
 private fun append(k:String,v:Float) { val old=p.getString(k,"").orEmpty().split(",").filter{it.isNotBlank()}; p.edit().putString(k,(old+v.toString()).takeLast(25).joinToString(",")).apply() }
 private fun autoOff(n:Int) {
  val mins=p.getLong("minutes$n",0L); if(mins<=0) return
  val req=OneTimeWorkRequestBuilder<AutoOffWorker>().setInitialDelay(mins,TimeUnit.MINUTES).setInputData(workDataOf("relay" to n)).addTag("auto$n").build()
  WorkManager.getInstance(this).cancelAllWorkByTag("auto$n"); WorkManager.getInstance(this).enqueue(req)
  toast("تایمر رله $n پس از تأیید روشن‌شدن شروع شد")
 }
 private fun editNames() {
  val defaults=listOf("رله ۱","رله ۲","رله ۳","رله ۴","دمای سنسور ۱","دمای سنسور ۲")
  val box=LinearLayout(this).apply { orientation=1; setPadding(20,8,20,8) }
  val edits=defaults.mapIndexed { i,d -> EditText(this).apply { hint=d; setText(p.getString("name${i+1}",d)); box.addView(this) } }
  android.app.AlertDialog.Builder(this).setTitle("نام‌گذاری").setView(box).setPositiveButton("ذخیره") { _,_ ->
   edits.forEachIndexed { i,e -> p.edit().putString("name${i+1}",e.text.toString().ifBlank { defaults[i] }).apply() }; toast("نام‌ها ذخیره شدند؛ برنامه را دوباره باز کن")
  }.setNegativeButton("لغو",null).show()
 }
 private inner class Graph(private val key:String):View(this) {
  private val paint=Paint(3)
  override fun onDraw(c:Canvas) {
   val w=width.toFloat(); val h=height.toFloat(); paint.color=0xFF263C57.toInt()
   for(i in 1..3) c.drawLine(0f,h*i/4,w,h*i/4,paint)
   val v=p.getString(key,"").orEmpty().split(",").mapNotNull{it.toFloatOrNull()}
   if(v.size<2) return
   val lo=(v.minOrNull()?:0f)-1; val hi=(v.maxOrNull()?:1f)+1
   paint.color=0xFF20D6C7.toInt(); paint.strokeWidth=4f
   for(i in 0 until v.size-1) c.drawLine(w*i/(v.size-1),h-(v[i]-lo)/(hi-lo)*h,w*(i+1)/(v.size-1),h-(v[i+1]-lo)/(hi-lo)*h,paint)
  }
  override fun onMeasure(w:Int,h:Int) { setMeasuredDimension(MeasureSpec.getSize(w),120) }
 }
}

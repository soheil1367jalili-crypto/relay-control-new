package com.soheil.relaycontrol
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

class AutoOffWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
 override fun doWork(): Result {
  val prefs = applicationContext.getSharedPreferences("relay", Context.MODE_PRIVATE)
  val number = prefs.getString("number", "").orEmpty()
  val relay = inputData.getInt("relay", 0)
  if (number.isBlank() || relay !in 1..2) return Result.failure()
  if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return Result.failure()
  return try {
   val wait = prefs.getLong("lock_until", 0L) - System.currentTimeMillis()
   if (wait > 0) Thread.sleep(wait.coerceAtMost(30000L))
   SmsManager.getDefault().sendTextMessage(number, null, "#R${relay}OF", null, null)
   prefs.edit().putLong("lock_until", System.currentTimeMillis() + 30000L).apply()
   Result.success()
  } catch (_: Exception) { Result.retry() }
 }
}

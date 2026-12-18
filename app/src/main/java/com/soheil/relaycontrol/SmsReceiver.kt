package com.soheil.relaycontrol
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
 override fun onReceive(context: Context, intent: Intent) {
  if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
  val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
  if (parts.isEmpty()) return
  val body = parts.joinToString("") { it.messageBody.orEmpty() }
  val sender = parts.firstOrNull()?.originatingAddress.orEmpty()
  val p = context.getSharedPreferences("relay", Context.MODE_PRIVATE)
  val expected = p.getString("number", "").orEmpty()
  if (expected.isNotBlank() && sender.filter(Char::isDigit).takeLast(10) != expected.filter(Char::isDigit).takeLast(10)) return
  p.edit().putString("reply", body).putLong("reply_time", System.currentTimeMillis()).apply()
  context.sendBroadcast(Intent(MainActivity.REPLY_ACTION).setPackage(context.packageName))
 }
}

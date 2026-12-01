package com.soheil.relaycontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telephony.SmsMessage;

public class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(intent.getAction())) return;
        Bundle bundle = intent.getExtras();
        if (bundle == null) return;
        Object[] pdus = (Object[]) bundle.get("pdus");
        if (pdus == null) return;
        StringBuilder body = new StringBuilder();
        for (Object pdu : pdus) {
            SmsMessage message;
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                String format = bundle.getString("format");
                message = SmsMessage.createFromPdu((byte[]) pdu, format);
            } else {
                message = SmsMessage.createFromPdu((byte[]) pdu);
            }
            if (message != null) body.append(message.getMessageBody()).append('\n');
        }
        if (body.length() > 0) {
            AppState.handleReply(context, body.toString());
            Intent update = new Intent("com.soheil.relaycontrol.SMS_UPDATED");
            update.setPackage(context.getPackageName());
            context.sendBroadcast(update);
        }
    }
}

package com.buildpro.crm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Posts the due-time notification. Started by AlarmManager, not by the WebView. */
public class DueAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        DueAlarms.deliver(context, intent);
    }
}

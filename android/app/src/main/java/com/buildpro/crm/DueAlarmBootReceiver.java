package com.buildpro.crm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores due-time alarms after reboot. AlarmManager drops them on boot. */
public class DueAlarmBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
            && !"android.intent.action.QUICKBOOT_POWERON".equals(action)
            && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        DueAlarms.restore(context);
    }
}

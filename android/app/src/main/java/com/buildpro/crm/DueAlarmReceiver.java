package com.buildpro.crm;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Posts the due-time notification. Started by AlarmManager, not by the WebView. */
public class DueAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !DueAlarms.ACTION.equals(intent.getAction())) return;
        int id = intent.getIntExtra(DueAlarms.EXTRA_ID, 0);
        String title = intent.getStringExtra(DueAlarms.EXTRA_TITLE);
        String body = intent.getStringExtra(DueAlarms.EXTRA_BODY);
        if (title == null || title.isEmpty()) title = "Task due";
        if (body == null) body = "";
        Context app = context.getApplicationContext();
        DueAlarms.ensureChannel(app);
        NotificationManager notifications = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications == null) return;
        notifications.notify(id, DueAlarms.build(app, id, title, body));
    }
}

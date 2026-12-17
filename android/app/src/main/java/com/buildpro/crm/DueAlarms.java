package com.buildpro.crm;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** AlarmManager reminders that fire after the WebView process is gone. */
public final class DueAlarms {
    public static final String ACTION = "com.buildpro.crm.DUE_ALARM";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_BODY = "body";
    static final String CHANNEL_ID = "bp-task-due";
    private static final String PREFS = "bp-due-alarms";
    private static final String PREF_ALARMS = "alarms";

    private DueAlarms() {}

    public static final class Alarm {
        public final int id;
        public final long at;
        public final String title;
        public final String body;

        public Alarm(int id, long at, String title, String body) {
            this.id = id;
            this.at = at;
            this.title = title == null || title.isEmpty() ? "Task due" : title;
            this.body = body == null ? "" : body;
        }
    }

    public static void sync(Context context, Alarm[] alarms) {
        Context app = context.getApplicationContext();
        JSONArray previous = read(app);
        Set<Integer> keep = new HashSet<>();
        JSONArray saved = new JSONArray();
        long now = System.currentTimeMillis();
        if (alarms != null) {
            for (Alarm alarm : alarms) {
                if (alarm == null || alarm.at <= now) {
                    if (alarm != null) cancel(app, alarm.id);
                    continue;
                }
                schedule(app, alarm);
                keep.add(alarm.id);
                JSONObject row = new JSONObject();
                try {
                    row.put("id", alarm.id);
                    row.put("at", alarm.at);
                    row.put("title", alarm.title);
                    row.put("body", alarm.body);
                    saved.put(row);
                } catch (Exception ignored) {}
            }
        }
        for (int i = 0; i < previous.length(); i++) {
            JSONObject row = previous.optJSONObject(i);
            if (row == null) continue;
            int id = row.optInt("id", 0);
            if (!keep.contains(id)) cancel(app, id);
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_ALARMS, saved.toString()).apply();
    }

    public static void cancel(Context context, int id) {
        Context app = context.getApplicationContext();
        AlarmManager alarmManager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = pending(app, id);
        if (alarmManager != null) alarmManager.cancel(pi);
        pi.cancel();
        NotificationManager notifications = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications != null) notifications.cancel(id);
    }

    public static void restore(Context context) {
        Context app = context.getApplicationContext();
        JSONArray saved = read(app);
        long now = System.currentTimeMillis();
        JSONArray still = new JSONArray();
        for (int i = 0; i < saved.length(); i++) {
            JSONObject row = saved.optJSONObject(i);
            if (row == null) continue;
            Alarm alarm = new Alarm(row.optInt("id", 0), row.optLong("at", 0), row.optString("title", ""), row.optString("body", ""));
            if (alarm.at <= now) continue;
            schedule(app, alarm);
            still.put(row);
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_ALARMS, still.toString()).apply();
    }

    public static void notifyNow(Context context, int id, String title, String body) {
        Context app = context.getApplicationContext();
        ensureChannel(app);
        NotificationManager notifications = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications == null) return;
        notifications.notify(id, build(app, id, title == null || title.isEmpty() ? "Task due" : title, body == null ? "" : body));
    }

    public static PendingIntent pending(Context context, int id) {
        Intent intent = new Intent(context, DueAlarmReceiver.class);
        intent.setAction(ACTION);
        intent.putExtra(EXTRA_ID, id);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }

    private static void schedule(Context context, Alarm alarm) {
        ensureChannel(context);
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        Intent intent = new Intent(context, DueAlarmReceiver.class);
        intent.setAction(ACTION);
        intent.putExtra(EXTRA_ID, alarm.id);
        intent.putExtra(EXTRA_TITLE, alarm.title);
        intent.putExtra(EXTRA_BODY, alarm.body);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, alarm.id, intent, flags);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canExact(alarmManager)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
        }
    }

    private static boolean canExact(AlarmManager alarmManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        try {
            return alarmManager.canScheduleExactAlarms();
        } catch (Exception e) {
            return false;
        }
    }

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager notifications = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications == null || notifications.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Task due times", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Reminders at a task due time");
        channel.enableVibration(true);
        channel.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        notifications.createNotificationChannel(channel);
    }

    static android.app.Notification build(Context context, int id, String title, String body) {
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent content = null;
        if (launch != null) {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            content = PendingIntent.getActivity(context, id, launch, flags);
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_due)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL);
        if (content != null) builder.setContentIntent(content);
        return builder.build();
    }

    private static JSONArray read(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            return new JSONArray(prefs.getString(PREF_ALARMS, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}

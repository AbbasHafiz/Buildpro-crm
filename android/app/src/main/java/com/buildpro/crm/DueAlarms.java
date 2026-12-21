package com.buildpro.crm;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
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
    public static final String EXTRA_TASK = "taskId";
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_BP = "bp";
    public static final String CHANNEL_ID = "bp-task-due-alert";
    private static final String PREFS = "bp-due-alarms";
    private static final String PREF_ALARMS = "alarms";
    private static final String DATA_AUTHORITY = "com.buildpro.crm.due";

    private DueAlarms() {}

    public static final class Alarm {
        public final int id;
        public final long at;
        public final String title;
        public final String body;
        public final String taskId;
        public final String kind;

        public Alarm(int id, long at, String title, String body) {
            this(id, at, title, body, "", "");
        }

        public Alarm(int id, long at, String title, String body, String taskId, String kind) {
            this.id = id;
            this.at = at;
            this.title = title == null || title.isEmpty() ? "Task due" : title;
            this.body = body == null ? "" : body;
            this.taskId = taskId == null ? "" : taskId;
            this.kind = kind == null ? "" : kind;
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
                if (alarm == null || alarm.id == 0 || alarm.at <= now) {
                    // Drop the alarm only. A notification that already posted must stay in the shade.
                    if (alarm != null && alarm.id != 0) cancelAlarm(app, alarm.id);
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
                    row.put("taskId", alarm.taskId);
                    row.put("kind", alarm.kind);
                    saved.put(row);
                } catch (Exception ignored) {}
            }
        }
        for (int i = 0; i < previous.length(); i++) {
            JSONObject row = previous.optJSONObject(i);
            if (row == null) continue;
            int id = row.optInt("id", 0);
            if (id != 0 && !keep.contains(id)) cancelAlarm(app, id);
        }
        // commit() so a killed process still has the payload for the receiver and for reboot.
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_ALARMS, saved.toString()).commit();
    }

    public static void cancel(Context context, int id) {
        cancelAlarm(context, id);
        NotificationManager notifications = (NotificationManager) context.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications != null) notifications.cancel(id);
    }

    /** Cancels a pending alarm and leaves any notification already in the shade. */
    public static void cancelAlarm(Context context, int id) {
        Context app = context.getApplicationContext();
        AlarmManager alarmManager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = broadcast(app, id, null, null, "", "");
        if (alarmManager != null) alarmManager.cancel(pi);
        pi.cancel();
    }

    public static void restore(Context context) {
        Context app = context.getApplicationContext();
        JSONArray saved = read(app);
        long now = System.currentTimeMillis();
        JSONArray still = new JSONArray();
        for (int i = 0; i < saved.length(); i++) {
            JSONObject row = saved.optJSONObject(i);
            if (row == null) continue;
            Alarm alarm = new Alarm(row.optInt("id", 0), row.optLong("at", 0), row.optString("title", ""), row.optString("body", ""), row.optString("taskId", ""), row.optString("kind", ""));
            if (alarm.id == 0 || alarm.at <= now) continue;
            schedule(app, alarm);
            still.put(row);
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_ALARMS, still.toString()).commit();
    }

    /** Posts the status-bar notification for an alarm the system delivered. Does not start the WebView. */
    public static void deliver(Context context, Intent intent) {
        if (context == null || intent == null) return;
        int id = intent.getIntExtra(EXTRA_ID, 0);
        if (id == 0 && intent.getData() != null) {
            try {
                id = Integer.parseInt(intent.getData().getLastPathSegment());
            } catch (Exception ignored) {}
        }
        boolean ours = ACTION.equals(intent.getAction())
            || (intent.getData() != null && DATA_AUTHORITY.equals(intent.getData().getAuthority()));
        if (!ours && id == 0) return;
        String title = intent.getStringExtra(EXTRA_TITLE);
        String body = intent.getStringExtra(EXTRA_BODY);
        String taskId = intent.getStringExtra(EXTRA_TASK);
        String kind = intent.getStringExtra(EXTRA_KIND);
        Alarm saved = find(context, id);
        if ((title == null || title.isEmpty()) && saved != null) title = saved.title;
        if ((body == null || body.isEmpty()) && saved != null) body = saved.body;
        if ((taskId == null || taskId.isEmpty()) && saved != null) taskId = saved.taskId;
        if ((kind == null || kind.isEmpty()) && saved != null) kind = saved.kind;
        if (title == null || title.isEmpty()) title = "Task due";
        if (body == null) body = "";
        notifyNow(context, id, title, body, taskId, kind);
    }

    public static Alarm find(Context context, int id) {
        if (context == null || id == 0) return null;
        JSONArray saved = read(context.getApplicationContext());
        for (int i = 0; i < saved.length(); i++) {
            JSONObject row = saved.optJSONObject(i);
            if (row == null || row.optInt("id", 0) != id) continue;
            return new Alarm(id, row.optLong("at", 0), row.optString("title", ""), row.optString("body", ""), row.optString("taskId", ""), row.optString("kind", ""));
        }
        return null;
    }

    public static void notifyNow(Context context, int id, String title, String body) {
        notifyNow(context, id, title, body, "", "");
    }

    public static void notifyNow(Context context, int id, String title, String body, String taskId, String kind) {
        Context app = context.getApplicationContext();
        PowerManager.WakeLock lock = null;
        try {
            PowerManager power = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buildpro:due");
                lock.acquire(10_000);
            }
        } catch (Exception ignored) {}
        try {
            ensureChannel(app);
            NotificationManager notifications = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (notifications == null) return;
            String safeTitle = title == null || title.isEmpty() ? "Task due" : title;
            String safeBody = body == null ? "" : body;
            try {
                notifications.notify(id, build(app, id, safeTitle, safeBody, R.drawable.ic_stat_due, taskId, kind));
            } catch (Exception first) {
                notifications.notify(id, build(app, id, safeTitle, safeBody, android.R.drawable.ic_lock_idle_alarm, taskId, kind));
            }
        } catch (Exception ignored) {
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
    }

    public static boolean canExact(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getApplicationContext().getSystemService(Context.ALARM_SERVICE);
        return alarmManager != null && canExact(alarmManager);
    }

    static PendingIntent broadcast(Context context, int id, String title, String body, String taskId, String kind) {
        Intent intent = alarmIntent(context, id);
        if (title != null) intent.putExtra(EXTRA_TITLE, title);
        if (body != null) intent.putExtra(EXTRA_BODY, body);
        if (taskId != null) intent.putExtra(EXTRA_TASK, taskId);
        if (kind != null) intent.putExtra(EXTRA_KIND, kind);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }

    private static Intent alarmIntent(Context context, int id) {
        Intent intent = new Intent(context, DueAlarmReceiver.class);
        intent.setAction(ACTION);
        intent.setData(Uri.parse("content://" + DATA_AUTHORITY + "/" + id));
        intent.putExtra(EXTRA_ID, id);
        return intent;
    }

    private static void schedule(Context context, Alarm alarm) {
        ensureChannel(context);
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        PendingIntent previous = existing(context, alarm.id);
        if (previous != null) {
            alarmManager.cancel(previous);
            previous.cancel();
        }
        PendingIntent pendingIntent = broadcast(context, alarm.id, alarm.title, alarm.body, alarm.taskId, alarm.kind);
        if (canExact(alarmManager)) {
            try {
                PendingIntent show = showIntent(context, alarm.id);
                alarmManager.setAlarmClock(new AlarmManager.AlarmClockInfo(alarm.at, show), pendingIntent);
                return;
            } catch (SecurityException ignored) {
                // Exact alarms were refused. An inexact alarm still has to be registered.
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
            }
        } catch (Exception ignored) {
            try {
                alarmManager.set(AlarmManager.RTC_WAKEUP, alarm.at, pendingIntent);
            } catch (Exception ignored2) {}
        }
    }

    private static PendingIntent existing(Context context, int id) {
        Intent intent = alarmIntent(context, id);
        int flags = PendingIntent.FLAG_NO_CREATE;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }

    private static PendingIntent showIntent(Context context, int id) {
        Intent launch = null;
        try {
            launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        } catch (Exception ignored) {}
        if (launch == null) launch = new Intent(context, MainActivity.class);
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(context, id, launch, flags);
    }

    private static boolean canExact(AlarmManager alarmManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        try {
            return alarmManager.canScheduleExactAlarms();
        } catch (Exception e) {
            return false;
        }
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager notifications = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications == null) return;
        NotificationChannel existing = notifications.getNotificationChannel(CHANNEL_ID);
        if (existing != null && existing.getImportance() < NotificationManager.IMPORTANCE_HIGH) notifications.deleteNotificationChannel(CHANNEL_ID);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Task due times", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("8:00 task reminders and reminders at a task due time");
        channel.enableVibration(true);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notifications.createNotificationChannel(channel);
    }

    static Notification build(Context context, int id, String title, String body, int icon) {
        return build(context, id, title, body, icon, "", "");
    }

    static Notification build(Context context, int id, String title, String body, int icon, String taskId, String kind) {
        Intent launch = null;
        try {
            launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        } catch (Exception ignored) {}
        PendingIntent content = null;
        if (launch != null) {
            launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            launch.putExtra(EXTRA_BP, "task");
            launch.putExtra(EXTRA_TASK, taskId == null ? "" : taskId);
            launch.putExtra(EXTRA_KIND, kind == null ? "" : kind);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            content = PendingIntent.getActivity(context, id + 1, launch, flags);
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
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

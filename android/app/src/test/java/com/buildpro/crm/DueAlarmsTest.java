package com.buildpro.crm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Bundle;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNotificationManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = BuildProApp.class)
public class DueAlarmsTest {
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("bp-due-alarms", Context.MODE_PRIVATE).edit().clear().commit();
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
    }

    @Test
    public void startupCreatesAChannelSoAndroidListsTheApp() {
        assertTrue(context.getApplicationContext() instanceof BuildProApp);
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = manager.getNotificationChannel(DueAlarms.CHANNEL_ID);
        assertNotNull("no channel means Android says the app does not send notifications", channel);
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.getImportance());
        assertEquals("Task due times", String.valueOf(channel.getName()));
        assertTrue(manager.getNotificationChannels().size() >= 1);
    }

    @Test
    public void schedulesAlarmClockThatSurvivesTheStoredIntent() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });

        ShadowAlarmManager.ScheduledAlarm scheduled = alarmAt(at);
        assertNotNull(scheduled);
        assertNotNull(scheduled.getAlarmClockInfo());
        assertEquals(at, scheduled.getAlarmClockInfo().getTriggerTime());
        Intent saved = Shadows.shadowOf(scheduled.operation).getSavedIntent();
        assertEquals(DueAlarmReceiver.class.getName(), saved.getComponent().getClassName());
        assertEquals(DueAlarms.ACTION, saved.getAction());
        assertEquals("Pour slab", saved.getStringExtra(DueAlarms.EXTRA_TITLE));
        assertEquals("Site A · 2026-12-17 · 16:27", saved.getStringExtra(DueAlarms.EXTRA_BODY));
    }

    @Test
    public void firingStoredAlarmPostsStatusBarNotification() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });
        ShadowAlarmManager.ScheduledAlarm scheduled = alarmAt(at);
        assertNotNull(scheduled);

        Intent stored = Shadows.shadowOf(scheduled.operation).getSavedIntent();
        context.sendBroadcast(stored);
        ShadowLooper.shadowMainLooper().idle();

        Notification posted = notifications().getNotification(42);
        assertNotNull("manifest receiver did not post a status-bar notification", posted);
        assertEquals("Pour slab", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertEquals("Site A · 2026-12-17 · 16:27", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TEXT)));
        NotificationChannel channel = ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE))
            .getNotificationChannel(DueAlarms.CHANNEL_ID);
        assertNotNull(channel);
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.getImportance());
    }

    @Test
    public void exactDeniedStillSchedulesAndStillPosts() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });
        ShadowAlarmManager.ScheduledAlarm scheduled = alarmAt(at);
        assertNotNull("inexact alarm was not registered", scheduled);
        assertNull(scheduled.getAlarmClockInfo());
        assertTrue(scheduled.isAllowWhileIdle());

        Intent stored = Shadows.shadowOf(scheduled.operation).getSavedIntent();
        new DueAlarmReceiver().onReceive(context, stored);
        Notification posted = notifications().getNotification(42);
        assertNotNull(posted);
        assertEquals("Pour slab", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TITLE)));
    }

    @Test
    public void strippedExtrasStillPostFromSavedPayload() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });
        Intent stored = Shadows.shadowOf(alarmAt(at).operation).getSavedIntent();
        Intent stripped = new Intent(stored);
        stripped.replaceExtras((Bundle) null);
        stripped.setAction(null);
        new DueAlarmReceiver().onReceive(context, stripped);
        Notification posted = notifications().getNotification(42);
        assertNotNull(posted);
        assertEquals("Pour slab", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertEquals("Site A · 2026-12-17 · 16:27", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TEXT)));
    }

    @Test
    public void receiverIsInTheManifest() throws Exception {
        ActivityInfo info = context.getPackageManager().getReceiverInfo(new ComponentName(context, DueAlarmReceiver.class), 0);
        assertNotNull(info);
        assertEquals(DueAlarmReceiver.class.getName(), info.name);
        assertTrue(info.exported);
    }

    @Test
    public void rebootRestoresTheAlarm() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });
        DueAlarms.cancel(context, 42);
        assertNull(alarmAt(at));

        new DueAlarmBootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        ShadowAlarmManager.ScheduledAlarm restored = alarmAt(at);
        assertNotNull(restored);
        Intent stored = Shadows.shadowOf(restored.operation).getSavedIntent();
        new DueAlarmReceiver().onReceive(context, stored);
        assertEquals("Pour slab", String.valueOf(notifications().getNotification(42).extras.getCharSequence(Notification.EXTRA_TITLE)));
    }

    @Test
    public void changingTimeReplacesAlarmAndClearCancelsIt() {
        long first = System.currentTimeMillis() + 60_000;
        long second = first + 120_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(7, first, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(8, second, "Pour slab", "Site A · 2026-12-17 · 16:29")
        });

        assertNull(alarmAt(first));
        assertNotNull(alarmAt(second));
        assertNotNull(existing(8));
        assertNull(existing(7));

        DueAlarms.sync(context, new DueAlarms.Alarm[0]);
        assertNull(alarmAt(second));
        assertNull(existing(8));
    }

    @Test
    public void droppingAFiredAlarmLeavesTheNotification() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · due 2026-12-21 · Do you want to enter records?", "task1", "due")
        });
        Intent stored = Shadows.shadowOf(alarmAt(at).operation).getSavedIntent();
        new DueAlarmReceiver().onReceive(context, stored);
        assertNotNull(notifications().getNotification(42));

        DueAlarms.sync(context, new DueAlarms.Alarm[0]);
        assertNull(alarmAt(at));
        assertNotNull("resync must not clear a notification that already arrived", notifications().getNotification(42));
        assertEquals("Pour slab", String.valueOf(notifications().getNotification(42).extras.getCharSequence(Notification.EXTRA_TITLE)));
    }

    private ShadowAlarmManager shadow() {
        return Shadows.shadowOf((AlarmManager) context.getSystemService(Context.ALARM_SERVICE));
    }

    private ShadowAlarmManager.ScheduledAlarm alarmAt(long at) {
        for (ShadowAlarmManager.ScheduledAlarm alarm : shadow().getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == at) return alarm;
        }
        return null;
    }

    private ShadowNotificationManager notifications() {
        return Shadows.shadowOf((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE));
    }

    private PendingIntent existing(int id) {
        Intent intent = new Intent(context, DueAlarmReceiver.class);
        intent.setAction(DueAlarms.ACTION);
        intent.setData(Uri.parse("content://com.buildpro.crm.due/" + id));
        int flags = PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }
}

package com.buildpro.crm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowNotificationManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DueAlarmsTest {
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("bp-due-alarms", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void schedulesAlarmManagerOutsideTheWebView() {
        long at = System.currentTimeMillis() + 60_000;
        DueAlarms.sync(context, new DueAlarms.Alarm[] {
            new DueAlarms.Alarm(42, at, "Pour slab", "Site A · 2026-12-17 · 16:27")
        });

        ShadowAlarmManager shadow = Shadows.shadowOf((AlarmManager) context.getSystemService(Context.ALARM_SERVICE));
        ShadowAlarmManager.ScheduledAlarm scheduled = null;
        for (ShadowAlarmManager.ScheduledAlarm alarm : shadow.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == at) scheduled = alarm;
        }
        assertNotNull(scheduled);
        assertEquals(AlarmManager.RTC_WAKEUP, scheduled.getType());
        assertTrue(scheduled.isAllowWhileIdle());
        Intent saved = Shadows.shadowOf(scheduled.operation).getSavedIntent();
        assertEquals(DueAlarmReceiver.class.getName(), saved.getComponent().getClassName());
        assertEquals(DueAlarms.ACTION, saved.getAction());
        assertEquals("Pour slab", saved.getStringExtra(DueAlarms.EXTRA_TITLE));
        assertEquals("Site A · 2026-12-17 · 16:27", saved.getStringExtra(DueAlarms.EXTRA_BODY));
    }

    @Test
    public void receiverPostsStatusBarNotificationWithoutWebView() {
        Intent fire = new Intent(context, DueAlarmReceiver.class);
        fire.setAction(DueAlarms.ACTION);
        fire.putExtra(DueAlarms.EXTRA_ID, 42);
        fire.putExtra(DueAlarms.EXTRA_TITLE, "Pour slab");
        fire.putExtra(DueAlarms.EXTRA_BODY, "Site A · 2026-12-17 · 16:27");
        new DueAlarmReceiver().onReceive(context, fire);

        ShadowNotificationManager notifications = Shadows.shadowOf(
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)
        );
        Notification posted = notifications.getNotification(42);
        assertNotNull(posted);
        assertEquals("Pour slab", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TITLE)));
        assertEquals("Site A · 2026-12-17 · 16:27", String.valueOf(posted.extras.getCharSequence(Notification.EXTRA_TEXT)));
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

        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        ShadowAlarmManager shadow = Shadows.shadowOf(alarmManager);
        boolean sawSecond = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : shadow.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == first) throw new AssertionError("old alarm still scheduled");
            if (alarm.getTriggerAtMs() == second) sawSecond = true;
        }
        assertTrue(sawSecond);
        assertNotNull(existing(8));
        assertNull(existing(7));

        DueAlarms.sync(context, new DueAlarms.Alarm[0]);
        for (ShadowAlarmManager.ScheduledAlarm alarm : shadow.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == second) throw new AssertionError("cleared alarm still scheduled");
        }
        assertNull(existing(8));
    }

    private PendingIntent existing(int id) {
        Intent intent = new Intent(context, DueAlarmReceiver.class);
        intent.setAction(DueAlarms.ACTION);
        int flags = PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }
}

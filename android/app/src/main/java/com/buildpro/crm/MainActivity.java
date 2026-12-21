package com.buildpro.crm;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {
    private static final int NOTIFICATION_PERMISSION = 4101;
    private boolean askedNotification;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(DueAlarmPlugin.class);
        super.onCreate(savedInstanceState);
        DueAlarms.ensureChannel(this);
        captureReminderTap(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureReminderTap(intent);
    }

    private void captureReminderTap(Intent intent) {
        if (intent == null || !"task".equals(intent.getStringExtra(DueAlarms.EXTRA_BP))) return;
        try {
            JSONObject row = new JSONObject();
            row.put("taskId", intent.getStringExtra(DueAlarms.EXTRA_TASK) == null ? "" : intent.getStringExtra(DueAlarms.EXTRA_TASK));
            row.put("kind", intent.getStringExtra(DueAlarms.EXTRA_KIND) == null ? "" : intent.getStringExtra(DueAlarms.EXTRA_KIND));
            getSharedPreferences("bp-due-alarms", MODE_PRIVATE).edit().putString("tap", row.toString()).commit();
        } catch (Exception ignored) {}
        intent.removeExtra(DueAlarms.EXTRA_BP);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (askedNotification) return;
        askedNotification = true;
        if (Build.VERSION.SDK_INT < 33) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        ActivityCompat.requestPermissions(this, new String[] { Manifest.permission.POST_NOTIFICATIONS }, NOTIFICATION_PERMISSION);
    }
}

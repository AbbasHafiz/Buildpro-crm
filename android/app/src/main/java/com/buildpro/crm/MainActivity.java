package com.buildpro.crm;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private static final int NOTIFICATION_PERMISSION = 4101;
    private boolean askedNotification;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(DueAlarmPlugin.class);
        super.onCreate(savedInstanceState);
        DueAlarms.ensureChannel(this);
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

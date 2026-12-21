package com.buildpro.crm;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.ArrayList;
import org.json.JSONObject;

@CapacitorPlugin(name = "DueAlarm")
public class DueAlarmPlugin extends Plugin {
    private static final String PREFS = "bp-due-alarms";

    @PluginMethod
    public void prepare(PluginCall call) {
        Context ctx = getContext();
        boolean notifications = NotificationManagerCompat.from(ctx).areNotificationsEnabled();
        boolean exact = DueAlarms.canExact(ctx);
        boolean battery = ignoringBattery(ctx);
        if (getActivity() != null) askNextMissing(ctx, notifications, exact, battery);
        JSObject result = new JSObject();
        result.put("notifications", notifications);
        result.put("exact", exact);
        result.put("battery", battery);
        call.resolve(result);
    }

    @PluginMethod
    public void sync(PluginCall call) {
        JSArray rows = call.getArray("alarms");
        ArrayList<DueAlarms.Alarm> alarms = new ArrayList<>();
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                try {
                    JSONObject row = rows.getJSONObject(i);
                    int id = row.optInt("id", 0);
                    long at = row.optLong("at", 0);
                    if (id == 0 || at == 0) continue;
                    alarms.add(new DueAlarms.Alarm(id, at, row.optString("title", ""), row.optString("body", ""), row.optString("taskId", ""), row.optString("kind", "")));
                } catch (Exception ignored) {}
            }
        }
        DueAlarms.sync(getContext(), alarms.toArray(new DueAlarms.Alarm[0]));
        JSObject result = new JSObject();
        result.put("scheduled", alarms.size());
        call.resolve(result);
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        Integer id = call.getInt("id");
        if (id != null) DueAlarms.cancel(getContext(), id);
        call.resolve();
    }

    @PluginMethod
    public void notifyNow(PluginCall call) {
        Integer id = call.getInt("id");
        if (id != null) DueAlarms.notifyNow(getContext(), id, call.getString("title", "Task due"), call.getString("body", ""), call.getString("taskId", ""), call.getString("kind", ""));
        call.resolve();
    }

    @PluginMethod
    public void consumeTap(PluginCall call) {
        android.content.SharedPreferences prefs = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString("tap", "");
        prefs.edit().remove("tap").commit();
        JSObject result = new JSObject();
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONObject row = new JSONObject(raw);
                result.put("taskId", row.optString("taskId", ""));
                result.put("kind", row.optString("kind", ""));
            } catch (Exception ignored) {}
        }
        call.resolve(result);
    }

    private void askNextMissing(Context ctx, boolean notifications, boolean exact, boolean battery) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean runtimeMissing = Build.VERSION.SDK_INT >= 33
            && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
        if (!notifications && runtimeMissing && !prefs.getBoolean("notif-asked", false)) {
            prefs.edit().putBoolean("notif-asked", true).commit();
            ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 4101);
            return;
        }
        if (!exact && !prefs.getBoolean("exact-asked", false)) {
            prefs.edit().putBoolean("exact-asked", true).commit();
            Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
            intent.setData(Uri.parse("package:" + ctx.getPackageName()));
            startSettings(intent);
            return;
        }
        if (!notifications && !prefs.getBoolean("notif-settings", false)) {
            prefs.edit().putBoolean("notif-settings", true).commit();
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.getPackageName());
            startSettings(intent);
            return;
        }
        if (!battery && !prefs.getBoolean("battery-asked", false)) {
            prefs.edit().putBoolean("battery-asked", true).commit();
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + ctx.getPackageName()));
            startSettings(intent);
        }
    }

    private void startSettings(Intent intent) {
        try {
            getActivity().startActivity(intent);
        } catch (Exception ignored) {}
    }

    private static boolean ignoringBattery(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager power = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        return power != null && power.isIgnoringBatteryOptimizations(ctx.getPackageName());
    }
}

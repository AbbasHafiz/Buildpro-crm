package com.buildpro.crm;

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
                    alarms.add(new DueAlarms.Alarm(id, at, row.optString("title", ""), row.optString("body", "")));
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
        if (id != null) DueAlarms.notifyNow(getContext(), id, call.getString("title", "Task due"), call.getString("body", ""));
        call.resolve();
    }
}

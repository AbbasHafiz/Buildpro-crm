package com.buildpro.crm;

import android.app.Application;

/** Creates the notification channel as soon as the process starts, before the WebView loads. */
public class BuildProApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        DueAlarms.ensureChannel(this);
    }
}

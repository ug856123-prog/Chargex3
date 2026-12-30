package com.chargex.battery;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class BatteryWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { update(c, m, ids); }

    static void update(Context c, AppWidgetManager m, int[] ids) {
        MainActivity.Info b = MainActivity.read(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_battery);
        v.setTextViewText(R.id.widget_percent, b.pct + "%");
        v.setTextViewText(R.id.widget_status, b.state() + " · " + (b.temp / 10) + "°C");
        v.setProgressBar(R.id.widget_bar, 100, b.pct, false);
        v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        for (int id : ids) m.updateAppWidget(id, v);
    }
}

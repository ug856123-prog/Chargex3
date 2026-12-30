package com.chargex.battery;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int GREEN = 0xFF00E58A, GREY = 0xFF91A79B;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ring ring;
    private TextView status, times, details;

    static class Info {
        int pct, plug, status, mv, temp, health, ma, mah;
        String tech;
        double watts() { return ma / 1000.0 * mv / 1000.0; }
        String state() {
            if (status == BatteryManager.BATTERY_STATUS_FULL) return "Fully charged";
            if (status == BatteryManager.BATTERY_STATUS_CHARGING) return "Charging";
            return plug != 0 ? "Plugged in" : "On battery";
        }
    }

    static Info read(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        Info b = new Info();
        if (i == null) return b;
        b.pct = i.getIntExtra("level", 0) * 100 / Math.max(1, i.getIntExtra("scale", 100));
        b.plug = i.getIntExtra("plugged", 0);
        b.status = i.getIntExtra("status", 1);
        b.mv = i.getIntExtra("voltage", 0);
        b.temp = i.getIntExtra("temperature", 0);
        b.health = i.getIntExtra("health", 1);
        b.tech = i.getStringExtra("technology");
        BatteryManager m = (BatteryManager) c.getSystemService(BATTERY_SERVICE);
        int raw = m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        long a = raw == Integer.MIN_VALUE ? 0 : Math.abs((long) raw);
        b.ma = (int) (a < 10000 ? a : a / 1000);
        int charge = m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        b.mah = charge > 0 ? charge / 1000 : 0;
        return b;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cx", 0); }

    static String duration(long ms) {
        long m = ms / 60000;
        return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min";
    }

    // Remembers when this charging session was first seen; returns its text
    static String session(Context c, Info b) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis(), start = p.getLong("start", 0);
        if (b.plug == 0) {
            p.edit().remove("start").remove("alerted").apply();
            return "Not charging";
        }
        if (start == 0 || now - p.getLong("seen", 0) > 120000) start = now;
        p.edit().putLong("start", start).putLong("seen", now).apply();
        return "Plugged in for " + duration(now - start);
    }

    static String remaining(Context c, Info b) {
        if (b.plug == 0 || Build.VERSION.SDK_INT < 28) return "Time to full: --";
        long ms = ((BatteryManager) c.getSystemService(BATTERY_SERVICE)).computeChargeTimeRemaining();
        if (ms < 0) return "Time to full: calculating";
        return "Full in " + duration(ms);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView text(LinearLayout to, String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(4), 1);
        to.addView(t);
        return t;
    }

    private LinearLayout card(LinearLayout root) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF101713); bg.setCornerRadius(dp(22));
        c.setBackground(bg);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        root.addView(c, p);
        return c;
    }

    private void button(LinearLayout to, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setOnClickListener(l);
        to.addView(b);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(0xFF050807);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(root);
        text(root, "ChargeX", 28, GREEN);
        text(root, "Version 3.0 · " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE, 12, GREY);

        LinearLayout hero = card(root);
        ring = new Ring(this);
        hero.addView(ring, new LinearLayout.LayoutParams(-1, dp(210)));
        status = text(hero, "", 18, Color.WHITE);
        status.setGravity(Gravity.CENTER);
        times = text(hero, "", 14, GREY);
        times.setGravity(Gravity.CENTER);

        details = text(card(root), "", 15, Color.WHITE);

        LinearLayout set = card(root);
        final TextView label = text(set, "", 15, Color.WHITE);
        SeekBar bar = new SeekBar(this);
        bar.setMax(50);
        bar.setProgress(prefs(this).getInt("target", 85) - 50);
        label.setText("Alert at " + (bar.getProgress() + 50) + "%");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                label.setText("Alert at " + (v + 50) + "%");
                prefs(MainActivity.this).edit().putInt("target", v + 50).remove("alerted").apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        set.addView(bar);
        Switch monitor = new Switch(this);
        monitor.setText("Background monitor and alert");
        monitor.setTextColor(Color.WHITE);
        monitor.setChecked(prefs(this).getBoolean("monitor", true));
        monitor.setOnCheckedChangeListener((v, on) -> {
            prefs(this).edit().putBoolean("monitor", on).apply();
            service(on);
        });
        set.addView(monitor);

        LinearLayout tools = card(root);
        button(tools, "Open AOD screen", v -> startActivity(new Intent(this, Aod.class)));
        button(tools, "Add home-screen widget", v -> {
            android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
            if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported())
                m.requestPinAppWidget(new ComponentName(this, BatteryWidget.class), null, null);
            else Toast.makeText(this, "Long-press home screen, then Widgets", Toast.LENGTH_LONG).show();
        });
        button(tools, "Notification permission", v -> startActivity(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))));
        button(tools, "Battery optimisation settings", v -> startActivity(
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    }

    private void service(boolean on) {
        Intent i = new Intent(this, Monitor.class);
        if (!on) stopService(i);
        else if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            Context c = MainActivity.this;
            Info b = read(c);
            ring.set(b.pct);
            status.setText(b.state());
            times.setText(session(c, b) + "\n" + remaining(c, b));
            String[] health = {"Unknown", "Unknown", "Good", "Overheating", "Dead", "Over voltage", "Failure", "Cold"};
            details.setText(String.format(Locale.US,
                    "Power  %.1f W\nCurrent  %d mA\nVoltage  %.2f V\nTemperature  %.1f °C\nHealth  %s\nType  %s\nCharge now  %s",
                    b.watts(), b.ma, b.mv / 1000.0, b.temp / 10.0,
                    health[Math.max(0, Math.min(7, b.health))], b.tech, b.mah > 0 ? b.mah + " mAh" : "--"));
            handler.postDelayed(this, 2000);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        if (prefs(this).getBoolean("monitor", true)) service(true);
        handler.post(tick);
    }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    static class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pct;
        Ring(Context c) { super(c); }
        void set(int v) { pct = v; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.85f;
            RectF box = new RectF(x - r, y - r, x + r, y + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.11f); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFF1D2A23); canvas.drawArc(box, 0, 360, false, p);
            p.setColor(GREEN); canvas.drawArc(box, -90, 3.6f * pct, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(r * 0.5f);
            canvas.drawText(pct + "%", x, y + r * 0.17f, p);
        }
    }

    public static class Aod extends Activity {
        private final Handler h = new Handler(Looper.getMainLooper());
        private TextView t;
        private final Runnable tick = new Runnable() {
            public void run() {
                Info b = read(Aod.this);
                t.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date())
                        + "\n" + b.pct + "%  " + b.state() + "\n" + remaining(Aod.this, b));
                // shift slowly to reduce burn-in
                long m = System.currentTimeMillis() / 60000;
                t.setTranslationX((m % 7 - 3) * 8);
                t.setTranslationY((m % 11 - 5) * 14);
                h.postDelayed(this, 5000);
            }
        };
        @Override public void onCreate(Bundle b) {
            super.onCreate(b);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = 0.05f;
            getWindow().setAttributes(lp);
            t = new TextView(this);
            t.setTextSize(30); t.setTextColor(GREEN); t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(Color.BLACK);
            t.setOnClickListener(v -> finish());
            FrameLayout f = new FrameLayout(this);
            f.setBackgroundColor(Color.BLACK);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
            setContentView(f);
        }
        @Override protected void onResume() { super.onResume(); h.post(tick); }
        @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    }

    public static class Monitor extends Service {
        private final Handler h = new Handler(Looper.getMainLooper());
        private NotificationManager nm;
        private final Runnable tick = new Runnable() {
            public void run() { refresh(); h.postDelayed(this, 30000); }
        };
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) { refresh(); }
        };

        private Notification note(String channel, String title, String body) {
            Notification.Builder n = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, channel) : new Notification.Builder(this);
            if (Build.VERSION.SDK_INT < 26 && channel.equals("alert")) n.setDefaults(Notification.DEFAULT_ALL);
            return n.setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                    .setContentTitle(title).setContentText(body)
                    .setContentIntent(PendingIntent.getActivity(this, 0,
                            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                    .build();
        }

        private void refresh() {
            Info b = read(this);
            String s = session(this, b);
            nm.notify(1, note("live", b.pct + "% · " + b.state(), s));
            int target = prefs(this).getInt("target", 85);
            if (b.plug != 0 && b.pct >= target && !prefs(this).getBoolean("alerted", false)) {
                prefs(this).edit().putBoolean("alerted", true).apply();
                nm.notify(2, note("alert", "Battery at " + b.pct + "%", "You can unplug your charger"));
            }
            android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
            BatteryWidget.update(this, m, m.getAppWidgetIds(new ComponentName(this, BatteryWidget.class)));
        }

        @Override public void onCreate() {
            nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("live", "Live battery", NotificationManager.IMPORTANCE_LOW));
                nm.createNotificationChannel(new NotificationChannel("alert", "Charge alert", NotificationManager.IMPORTANCE_HIGH));
            }
            startForeground(1, note("live", "ChargeX", "Monitoring battery"));
            registerReceiver(receiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            h.post(tick);
        }
        @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public void onDestroy() { h.removeCallbacks(tick); unregisterReceiver(receiver); }
    }
}

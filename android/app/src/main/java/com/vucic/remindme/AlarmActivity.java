package com.vucic.remindme;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Locale;

public class AlarmActivity extends Activity {

    private Bundle alert = new Bundle();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        alert = getIntent().getExtras() == null ? new Bundle() : new Bundle(getIntent().getExtras());
        show();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void show() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xff3f6b54);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left + dp(24), bars.top + dp(56), bars.right + dp(24), bars.bottom + dp(24));
            return insets;
        });

        root.addView(label("Remind me", 14, 0xffe3efe5, true));
        space(root, 36);
        boolean leave = "leave".equals(alert.getString(Alerts.X_EDGE));
        TextView title = label((leave ? "Leaving " : "You are near ") + alert.getString(Alerts.X_TITLE, "Place"),
                34, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        space(root, 10);
        TextView detail = label(alert.getString(Alerts.X_DETAIL, ""), 18, 0xffe3efe5, false);
        detail.setGravity(Gravity.CENTER);
        root.addView(detail);

        View filler = new View(this);
        root.addView(filler, new LinearLayout.LayoutParams(1, 0, 1f));

        root.addView(button("Open in Maps", 0xfff0c24b, 0xff3a2e05, v -> openMaps()));
        space(root, 10);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(54), 1f);
        half.setMargins(0, 0, dp(5), 0);
        row.addView(button("Snooze 10 min", 0x2effffff, Color.WHITE, v -> snooze()), half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(54), 1f);
        half2.setMargins(dp(5), 0, 0, 0);
        row.addView(button("Stop", Color.WHITE, 0xff2f5a43, v -> stopAlarm()), half2);
        root.addView(row);
        setContentView(root);
    }

    private TextView label(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void space(LinearLayout l, int h) {
        l.addView(new View(this), new LinearLayout.LayoutParams(1, dp(h)));
    }

    private Button button(String label, int bg, int fg, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setTextColor(fg);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(18));
        b.setBackground(d);
        b.setMinHeight(dp(54));
        b.setOnClickListener(click);
        return b;
    }

    private void stopAlarm() {
        Alerts.stop(this, alert.getInt(Alerts.X_ID));
        finish();
    }

    private void snooze() {
        int id = alert.getInt(Alerts.X_ID);
        Alerts.stop(this, id);
        Intent i = new Intent(this, SnoozeReceiver.class).putExtras(alert);
        PendingIntent pi = PendingIntent.getBroadcast(this, id + 4, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        long at = SystemClock.elapsedRealtime() + Alerts.SNOOZE_MS;
        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        finish();
    }

    private void openMaps() {
        double lat = alert.getDouble(Alerts.X_LAT, Double.NaN);
        double lon = alert.getDouble(Alerts.X_LON, Double.NaN);
        if (Double.isNaN(lat) || Double.isNaN(lon)) return;
        Uri geo = Uri.parse(String.format(Locale.ROOT, "geo:%f,%f?q=%f,%f(%s)", lat, lon, lat, lon,
                Uri.encode(alert.getString(Alerts.X_TITLE, "Place"))));
        startActivity(new Intent(Intent.ACTION_VIEW, geo));
    }
}

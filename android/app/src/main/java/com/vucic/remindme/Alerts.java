package com.vucic.remindme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

final class Alerts {

    static final String CH_STATUS = "remind_status";
    static final String CH_ALARM = "remind_alarm";
    static final String CH_NOTIFY = "remind_notify";

    static final int ID_ONGOING = 1;
    static final long RING_MS = 2 * 60 * 1000;
    static final long SNOOZE_MS = 10 * 60 * 1000;

    static final String X_ID = "id";
    static final String X_STYLE = "style";
    static final String X_TITLE = "title";
    static final String X_DETAIL = "detail";
    static final String X_ERRANDS = "errands";
    static final String X_LAT = "lat";
    static final String X_LON = "lon";
    static final String X_EDGE = "edge";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<Integer, Runnable> RINGING = new HashMap<>();

    private Alerts() {}

    static void channels(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        NotificationChannel status = new NotificationChannel(CH_STATUS, "Alarms on",
                NotificationManager.IMPORTANCE_LOW);
        status.setShowBadge(false);
        NotificationChannel alarm = new NotificationChannel(CH_ALARM, "Place alarm",
                NotificationManager.IMPORTANCE_HIGH);
        alarm.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        alarm.enableVibration(true);
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        NotificationChannel notify = new NotificationChannel(CH_NOTIFY, "Place notification",
                NotificationManager.IMPORTANCE_HIGH);
        nm.createNotificationChannels(java.util.Arrays.asList(status, alarm, notify));
    }

    static int idFor(String place) {
        return 1000 + (place.hashCode() & 0x7fff);
    }

    static String headline(Bundle a) {
        boolean leave = "leave".equals(a.getString(X_EDGE));
        return (leave ? "Leaving " : "") + a.getString(X_TITLE, "") + " · " + a.getString(X_DETAIL, "");
    }

    static String body(Bundle a) {
        ArrayList<String> errands = a.getStringArrayList(X_ERRANDS);
        if (errands == null || errands.isEmpty()) return "You are close to this place.";
        StringBuilder sb = new StringBuilder();
        for (String e : errands) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(e);
        }
        return sb.toString();
    }

    static void fire(Context ctx, Bundle a) {
        channels(ctx);
        String style = a.getString(X_STYLE, "alarm");
        int id = a.getInt(X_ID);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        Intent open = new Intent(ctx, AlarmActivity.class).putExtras(a)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent full = PendingIntent.getActivity(ctx, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        if ("notify".equals(style)) {
            Notification n = new NotificationCompat.Builder(ctx, CH_NOTIFY)
                    .setSmallIcon(android.R.drawable.ic_dialog_map)
                    .setContentTitle(headline(a))
                    .setContentText(body(a).replace('\n', ' '))
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(body(a)))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(full)
                    .build();
            nm.notify(id, n);
            return;
        }

        Intent snooze = new Intent(ctx, AlarmActivity.class).putExtras(a)
                .putExtra("snooze", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification n = new NotificationCompat.Builder(ctx, CH_ALARM)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle(headline(a))
                .setContentText(body(a).replace('\n', ' '))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .setTimeoutAfter(RING_MS + 5000)
                .addAction(0, "Snooze 10 min", PendingIntent.getActivity(ctx, id + 3, snooze,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build();
        n.flags |= Notification.FLAG_INSISTENT;
        if (Build.VERSION.SDK_INT < 26) {
            n.sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        }
        nm.notify(id, n);

        Runnable stop = () -> {
            synchronized (RINGING) {
                if (RINGING.remove(id) == null) return;
            }
            nm.cancel(id);
        };
        synchronized (RINGING) {
            RINGING.put(id, stop);
        }
        MAIN.postDelayed(stop, RING_MS);
    }

    static void stop(Context ctx, int id) {
        Runnable r;
        synchronized (RINGING) {
            r = RINGING.remove(id);
        }
        if (r != null) MAIN.removeCallbacks(r);
        ((NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(id);
    }

    static Notification ongoing(Context ctx, int places, String text) {
        channels(ctx);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 10, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(ctx, CH_STATUS)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("Alarms on · " + places + (places == 1 ? " place" : " places"))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pi)
                .build();
    }
}

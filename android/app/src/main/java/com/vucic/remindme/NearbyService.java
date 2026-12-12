package com.vucic.remindme;

import android.Manifest;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class NearbyService extends Service implements LocationListener {

    static final String ACTION_START = "com.vucic.remindme.START";
    static final String ACTION_STOP = "com.vucic.remindme.STOP";
    static final String PREFS = "remind";
    static final String KEY_PLACES = "places";
    static final long FIX_MS = 20_000;
    static final float FIX_M = 20;
    static final double MAX_ACCURACY = Engine.MAX_ACCURACY_M;

    static volatile boolean running = false;

    private LocationManager lm;
    private Engine.State state = new Engine.State();
    private String ongoingText = "";

    static void start(Context ctx) {
        Intent i = new Intent(ctx, NearbyService.class).setAction(ACTION_START);
        ContextCompat.startForegroundService(ctx, i);
    }

    static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, NearbyService.class));
    }

    static List<Engine.Place> loadPlaces(Context ctx) {
        List<Engine.Place> out = new ArrayList<>();
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_PLACES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Engine.Place p = new Engine.Place();
                p.name = o.getString("name");
                p.kind = "point";
                p.radius = o.optDouble("radius", 250);
                p.alert = o.optString("alert", "alarm");
                p.always = true;
                JSONObject pt = o.getJSONObject("point");
                p.addPoint(pt.getDouble("lat"), pt.getDouble("lon"), p.name);
                out.add(p);
            }
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return out;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Alerts.channels(this);
        List<Engine.Place> places = loadPlaces(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Alerts.ID_ONGOING, Alerts.ongoing(this, places.size(), "Waiting for a fix"),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(Alerts.ID_ONGOING, Alerts.ongoing(this, places.size(), "Waiting for a fix"));
            }
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        requestUpdates();
        running = true;
        return START_STICKY;
    }

    private void requestUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            stopSelf();
            return;
        }
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        try {
            lm.removeUpdates(this);
            for (String p : new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                if (!lm.getAllProviders().contains(p)) continue;
                lm.requestLocationUpdates(p, FIX_MS, FIX_M, this, Looper.getMainLooper());
            }
        } catch (SecurityException e) {
            stopSelf();
        }
    }

    @Override
    public void onLocationChanged(Location loc) {
        float acc = loc.hasAccuracy() ? loc.getAccuracy() : 0;
        if (acc > MAX_ACCURACY) return;
        long now = System.currentTimeMillis();
        List<Engine.Place> places = loadPlaces(this);
        List<Engine.Hit> hits = Engine.observe(places, loc.getLatitude(), loc.getLongitude(), acc, now,
                state, Engine.DEFAULT_HYSTERESIS_M);
        for (Engine.Hit h : hits) {
            android.os.Bundle b = new android.os.Bundle();
            b.putInt(Alerts.X_ID, Alerts.idFor(h.place.name));
            b.putString(Alerts.X_STYLE, h.style);
            b.putString(Alerts.X_TITLE, h.place.title());
            b.putString(Alerts.X_DETAIL, h.detail());
            b.putStringArrayList(Alerts.X_ERRANDS, new ArrayList<>(h.errands));
            b.putDouble(Alerts.X_LAT, h.near.lat);
            b.putDouble(Alerts.X_LON, h.near.lon);
            b.putString(Alerts.X_EDGE, h.edge);
            Alerts.fire(this, b);
        }
        Engine.Near near = null;
        for (Engine.Place p : places) {
            Engine.Near n = Engine.nearest(p, loc.getLatitude(), loc.getLongitude());
            if (n != null && (near == null || n.distance < near.distance)) near = n;
        }
        String text = near == null ? "No places yet"
                : String.format(Locale.ROOT, "Nearest %s · %d m", near.label, Math.round(near.distance));
        if (!text.equals(ongoingText)) {
            ongoingText = text;
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .notify(Alerts.ID_ONGOING, Alerts.ongoing(this, places.size(), text));
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (lm != null) lm.removeUpdates(this);
        } catch (Exception ignored) {
            // nothing to remove
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onStatusChanged(String provider, int status, android.os.Bundle extras) {}

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}
}

package com.vucic.remindme;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "Remind")
public class RemindPlugin extends Plugin {

    private LocationManager watcher;
    private final LocationListener listener = new LocationListener() {
        @Override
        public void onLocationChanged(Location loc) {
            JSObject o = new JSObject();
            o.put("lat", loc.getLatitude());
            o.put("lon", loc.getLongitude());
            o.put("acc", loc.hasAccuracy() ? loc.getAccuracy() : 0);
            notifyListeners("position", o);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {}

        @Override
        public void onProviderEnabled(String provider) {}

        @Override
        public void onProviderDisabled(String provider) {}
    };

    private boolean hasFine() {
        return ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @PluginMethod
    public void setPlaces(PluginCall call) {
        JSArray places = call.getArray("places");
        if (places == null) {
            call.reject("places missing");
            return;
        }
        SharedPreferences sp = getContext().getSharedPreferences(NearbyService.PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(NearbyService.KEY_PLACES, places.toString()).apply();
        call.resolve();
    }

    @PluginMethod
    public void start(PluginCall call) {
        NearbyService.start(getContext());
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        NearbyService.stop(getContext());
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject out = new JSObject();
        out.put("running", NearbyService.running);
        call.resolve(out);
    }

    @PluginMethod
    public void requestPermissions(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(getActivity(),
                    new String[] {Manifest.permission.POST_NOTIFICATIONS}, 4102);
        }
        ActivityCompat.requestPermissions(getActivity(),
                new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 4100);
        call.resolve();
    }

    @PluginMethod
    public void requestBackground(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 29 && hasFine()) {
            ActivityCompat.requestPermissions(getActivity(),
                    new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 4101);
        }
        call.resolve();
    }

    @PluginMethod
    public void position(PluginCall call) {
        if (!hasFine()) {
            call.reject("no location permission");
            return;
        }
        LocationManager lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
        Location best = null;
        try {
            for (String p : new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException e) {
            call.reject("no location permission");
            return;
        }
        if (best == null) {
            call.reject("no fix yet");
            return;
        }
        JSObject o = new JSObject();
        o.put("lat", best.getLatitude());
        o.put("lon", best.getLongitude());
        o.put("acc", best.hasAccuracy() ? best.getAccuracy() : 0);
        call.resolve(o);
    }

    @PluginMethod
    public void watchStart(PluginCall call) {
        if (!hasFine()) {
            call.reject("no location permission");
            return;
        }
        LocationManager lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
        try {
            lm.removeUpdates(listener);
            for (String p : new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                if (!lm.getAllProviders().contains(p)) continue;
                lm.requestLocationUpdates(p, 5000, 5, listener, Looper.getMainLooper());
            }
            watcher = lm;
        } catch (SecurityException e) {
            call.reject("no location permission");
            return;
        }
        call.resolve();
    }

    @PluginMethod
    public void expand(PluginCall call) {
        String start = call.getString("url", "");
        new Thread(() -> {
            try {
                String url = start;
                for (int hop = 0; hop < 5; hop++) {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    int code = c.getResponseCode();
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (code < 300 || code >= 400 || loc == null) break;
                    java.net.URL next = new java.net.URL(new java.net.URL(url), loc);
                    String host = next.getHost();
                    if (!(host.endsWith("google.com") || host.endsWith("goo.gl"))) break;
                    url = next.toString();
                }
                JSObject o = new JSObject();
                o.put("url", url);
                call.resolve(o);
            } catch (Exception e) {
                call.reject("could not open the link");
            }
        }).start();
    }

    @PluginMethod
    public void testAlarm(PluginCall call) {
        android.os.Bundle b = new android.os.Bundle();
        b.putInt(Alerts.X_ID, 4242);
        b.putString(Alerts.X_STYLE, call.getString("style", "alarm"));
        b.putString(Alerts.X_TITLE, "Corner Pharmacy");
        b.putString(Alerts.X_DETAIL, "180 m");
        java.util.ArrayList<String> errands = new java.util.ArrayList<>();
        b.putStringArrayList(Alerts.X_ERRANDS, errands);
        b.putDouble(Alerts.X_LAT, 44.8125);
        b.putDouble(Alerts.X_LON, 20.4612);
        b.putString(Alerts.X_EDGE, "enter");
        Alerts.fire(getContext(), b);
        call.resolve();
    }

    @PluginMethod
    public void watchStop(PluginCall call) {
        if (watcher != null) watcher.removeUpdates(listener);
        watcher = null;
        call.resolve();
    }
}

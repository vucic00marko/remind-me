package com.vucic.remindme;

import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(RemindPlugin.class);
        super.onCreate(savedInstanceState);
        // Back steps through the app's own screens (window.remindBack in
        // index.html). From the map it backgrounds the app instead of
        // closing it, so a half-filled place is never thrown away.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (bridge == null || bridge.getWebView() == null) { moveTaskToBack(true); return; }
                bridge.getWebView().evaluateJavascript(
                    "window.remindBack ? window.remindBack() : false",
                    (v) -> { if (!"true".equals(v)) moveTaskToBack(true); });
            }
        });
    }
}

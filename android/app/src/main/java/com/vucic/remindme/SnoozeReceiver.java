package com.vucic.remindme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public class SnoozeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent intent) {
        Bundle a = intent.getExtras();
        if (a == null) return;
        Alerts.fire(ctx.getApplicationContext(), new Bundle(a));
    }
}

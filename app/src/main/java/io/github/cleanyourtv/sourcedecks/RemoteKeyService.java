package io.github.cleanyourtv.sourcedecks;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional lightweight AccessibilityService so the phone remote can send Back, Recents,
 * Power menu, and Screen lock (standby) global actions, and automatically restart
 * RemoteServerService whenever the TV wakes from sleep. Does not read screen content.
 */
public final class RemoteKeyService extends AccessibilityService {
    private static volatile RemoteKeyService instance;

    private final BroadcastReceiver wakeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            ensureRemoteServerRunning(context);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(wakeReceiver, filter);
        ensureRemoteServerRunning(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not used
    }

    @Override
    public void onInterrupt() {
        // Not used
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(wakeReceiver); } catch (Throwable ignored) {}
        instance = null;
        super.onDestroy();
    }

    private static void ensureRemoteServerRunning(Context context) {
        if (!RemoteConfig.isEnabled(context)) return;
        try {
            Intent svc = new Intent(context, RemoteServerService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isConnected() {
        return instance != null;
    }

    public static boolean perform(String action) {
        RemoteKeyService svc = instance;
        if (svc == null) return false;
        switch (action) {
            case "back":
                return svc.performGlobalAction(GLOBAL_ACTION_BACK);
            case "home":
                return svc.performGlobalAction(GLOBAL_ACTION_HOME);
            case "recents":
                return svc.performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "power":
                return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
            case "sleep":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                }
                return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
            default:
                return false;
        }
    }
}

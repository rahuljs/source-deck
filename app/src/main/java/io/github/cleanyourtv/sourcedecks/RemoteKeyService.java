package io.github.cleanyourtv.sourcedecks;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional lightweight AccessibilityService so the phone remote can send Back, Recents,
 * Power menu, and Screen lock (standby) global actions. Does not read screen content.
 */
public final class RemoteKeyService extends AccessibilityService {
    private static volatile RemoteKeyService instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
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
        instance = null;
        super.onDestroy();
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

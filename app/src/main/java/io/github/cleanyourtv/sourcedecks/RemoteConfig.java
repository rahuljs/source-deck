package io.github.cleanyourtv.sourcedecks;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Enumeration;

/**
 * Manages the local remote server pairing PIN, enabled toggle, and LAN IP detection.
 */
public final class RemoteConfig {
    public static final int SERVER_PORT = 8088;
    private static final String PREFS = "source_deck_prefs";
    private static final String KEY_PIN = "remote_pin";
    private static final String KEY_ENABLED = "remote_enabled";

    private RemoteConfig() {}

    public static String getOrCreatePin(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pin = prefs.getString(KEY_PIN, "");
        if (pin.matches("\\d{4}")) {
            return pin;
        }
        return regeneratePin(context);
    }

    public static String regeneratePin(Context context) {
        int code = 1000 + new SecureRandom().nextInt(9000);
        String pin = String.valueOf(code);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PIN, pin)
                .apply();
        return pin;
    }

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static String getLocalIpv4() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                Enumeration<InetAddress> addrs = iface.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
            // Fall through
        }
        return "0.0.0.0";
    }
}

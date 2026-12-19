package io.github.cleanyourtv.sourcedecks;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Safe bridge for Android TV / Mi TV HDMI-CEC and audio output Settings.Global flags
 * plus native DroidLogic / TV Settings shortcuts.
 */
public final class SettingsBridge {
    public static final String KEY_CEC_ENABLED = "hdmi_control_enabled";
    public static final String KEY_CEC_AUTO_OFF = "hdmi_control_auto_device_off_enabled";
    public static final String KEY_CEC_AUTO_WAKE = "hdmi_control_auto_wakeup_enabled";
    public static final String KEY_CEC_SYSTEM_AUDIO = "hdmi_system_audio_status_enabled";

    public static final String KEY_SOUND_SPEAKER = "tv_sound_speaker_mode";
    public static final String KEY_SOUND_ARC = "tv_sound_device_arc_mode";
    public static final String KEY_SOUND_HDMI = "tv_sound_device_hdmi_mode";
    public static final String KEY_SOUND_BT = "tv_sound_device_bluetooth_mode";

    public static final String KEY_PIC_MODE = "original_device_tv_mode_pic";
    public static final String KEY_BACKLIGHT = "original_device_tv_mode_backlight";
    public static final String KEY_INPUTS_AUTO_PLAY = "original_device_tv_mode_inputs_auto_play";

    private SettingsBridge() {}

    public static boolean canWriteSecureSettings(Context context) {
        return context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static String adbGrantCommand(Context context) {
        return "pm grant " + context.getPackageName() + " android.permission.WRITE_SECURE_SETTINGS";
    }

    public static int readInt(Context context, String key, int fallback) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), key, fallback);
        } catch (Throwable t) {
            return fallback;
        }
    }

    public static String readString(Context context, String key, String fallback) {
        try {
            String value = Settings.Global.getString(context.getContentResolver(), key);
            return value == null ? fallback : value;
        } catch (Throwable t) {
            return fallback;
        }
    }

    public static boolean writeInt(Context context, String key, int value) {
        if (!canWriteSecureSettings(context)) {
            return false;
        }
        try {
            return Settings.Global.putInt(context.getContentResolver(), key, value);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Updates the Mi TV audio output mode flags cleanly so only the chosen output is enabled.
     */
    public static boolean setAudioOutputMode(Context context, String activeKey) {
        if (!canWriteSecureSettings(context)) {
            return false;
        }
        String[] keys = {KEY_SOUND_SPEAKER, KEY_SOUND_ARC, KEY_SOUND_HDMI, KEY_SOUND_BT};
        boolean ok = true;
        for (String key : keys) {
            ok &= writeInt(context, key, key.equals(activeKey) ? 1 : 0);
        }
        return ok;
    }

    public static Map<String, String> snapshot(Context context) {
        Map<String, String> map = new LinkedHashMap<>();
        String[] keys = {
                KEY_CEC_ENABLED,
                KEY_CEC_AUTO_OFF,
                KEY_CEC_AUTO_WAKE,
                KEY_CEC_SYSTEM_AUDIO,
                KEY_SOUND_SPEAKER,
                KEY_SOUND_ARC,
                KEY_SOUND_HDMI,
                KEY_SOUND_BT,
                KEY_PIC_MODE,
                KEY_BACKLIGHT,
                KEY_INPUTS_AUTO_PLAY
        };
        for (String key : keys) {
            map.put(key, readString(context, key, "(unset)"));
        }
        return map;
    }

    public static boolean openFirstAvailable(Context context, Intent... candidates) {
        PackageManager pm = context.getPackageManager();
        for (Intent intent : candidates) {
            if (intent == null) continue;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(pm) != null) {
                try {
                    context.startActivity(intent);
                    return true;
                } catch (Throwable ignored) {
                    // Try next fallback candidate
                }
            }
        }
        return false;
    }

    public static boolean openPictureSettings(Context context) {
        return openFirstAvailable(
                context,
                component("com.droidlogic.tv.settings", "com.droidlogic.tv.settings.display.DisplayActivity"),
                component("com.droidlogic.tv.settings", "com.droidlogic.tv.settings.MainSettings"),
                new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        );
    }

    public static boolean openSoundSettings(Context context) {
        return openFirstAvailable(
                context,
                component("com.droidlogic.tv.soundeffectsettings", "com.droidlogic.tv.soundeffectsettings.SoundEffectSettingsActivity"),
                component("com.droidlogic.tv.settings", "com.droidlogic.tv.settings.SoundActivity"),
                new Intent(Settings.ACTION_SOUND_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        );
    }

    public static boolean openTvSettings(Context context) {
        return openFirstAvailable(
                context,
                component("com.android.tv.settings", "com.android.tv.settings.MainSettings"),
                new Intent(Settings.ACTION_SETTINGS)
        );
    }

    public static boolean openRamBoost(Context context) {
        return openFirstAvailable(
                context,
                new Intent("com.xiaomi.mitv.tvmanager.action.ONE_KEY_SPEEDUP"),
                component("com.xiaomi.mitv.tvmanager", "com.xiaomi.mitv.tvmanager.boost.ProcessManagerActivity"),
                component("com.xiaomi.mitv.tvmanager", "com.xiaomi.mitv.tvmanager.MainTvManagerActivity")
        );
    }

    public static boolean openDiskCleanup(Context context) {
        return openFirstAvailable(
                context,
                new Intent("com.xiaomi.mitv.tvmanager.action.CLEAN_DISK"),
                component("com.xiaomi.mitv.tvmanager", "com.xiaomi.mitv.tvmanager.CleanDiskActivity"),
                component("com.xiaomi.mitv.tvmanager", "com.xiaomi.mitv.tvmanager.MainTvManagerActivity")
        );
    }

    public static boolean openTvManager(Context context) {
        return openFirstAvailable(
                context,
                component("com.xiaomi.mitv.tvmanager", "com.xiaomi.mitv.tvmanager.MainTvManagerActivity"),
                new Intent(Settings.ACTION_SETTINGS)
        );
    }

    private static Intent component(String pkg, String cls) {
        Intent i = new Intent();
        i.setComponent(new ComponentName(pkg, cls));
        return i;
    }
}

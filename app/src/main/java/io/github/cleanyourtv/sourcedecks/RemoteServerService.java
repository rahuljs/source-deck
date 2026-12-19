package io.github.cleanyourtv.sourcedecks;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.StatFs;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight foreground HTTP/JSON server on port 8088 for the Source Deck mobile companion app.
 * Works even while watching HDMI or another app. Protected by a 4-digit pairing PIN.
 */
public final class RemoteServerService extends Service {
    private static final String CHANNEL_ID = "source_deck_remote";
    private static final int NOTIF_ID = 1088;
    private static final int MAX_BODY = 16 * 1024;

    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private Thread serverThread;

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotification();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!RemoteConfig.isEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startServer();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Throwable ignored) {}
        if (serverThread != null) serverThread.interrupt();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Source Deck Mobile Remote", NotificationManager.IMPORTANCE_MIN);
            nm.createNotificationChannel(ch);
        }
        String text = "Listening on " + RemoteConfig.getLocalIpv4() + ":" + RemoteConfig.SERVER_PORT;
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setContentTitle("Source Deck Remote")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_app)
                .setOngoing(true);
        startForeground(NOTIF_ID, b.build());
    }

    private synchronized void startServer() {
        if (running) return;
        running = true;
        serverThread = new Thread(() -> {
            try (ServerSocket ss = new ServerSocket(RemoteConfig.SERVER_PORT)) {
                serverSocket = ss;
                while (running) {
                    Socket client = ss.accept();
                    new Thread(() -> handleClient(client), "sd-http").start();
                }
            } catch (Throwable ignored) {
                running = false;
            }
        }, "sd-server");
        serverThread.start();
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(5000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0].trim();
            String rawPath = parts[1].trim();
            String path = rawPath.contains("?") ? rawPath.substring(0, rawPath.indexOf('?')) : rawPath;
            String query = rawPath.contains("?") ? rawPath.substring(rawPath.indexOf('?') + 1) : "";

            Map<String, String> headers = new HashMap<>();
            int contentLength = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int idx = line.indexOf(':');
                if (idx > 0) {
                    String k = line.substring(0, idx).trim().toLowerCase();
                    String v = line.substring(idx + 1).trim();
                    headers.put(k, v);
                    if ("content-length".equals(k)) {
                        try {
                            contentLength = Math.min(Integer.parseInt(v), MAX_BODY);
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }

            byte[] bodyBytes = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                int n = in.read(bodyBytes, read, contentLength - read);
                if (n <= 0) break;
                read += n;
            }
            String body = new String(bodyBytes, 0, read, StandardCharsets.UTF_8);

            if ("OPTIONS".equals(method)) {
                writeJson(out, 200, new JSONObject().put("ok", true));
                return;
            }

            // Health / discovery endpoint needs no PIN
            if ("/api/ping".equals(path)) {
                writeJson(out, 200, new JSONObject()
                        .put("ok", true)
                        .put("app", "Source Deck")
                        .put("device", Build.MANUFACTURER + " " + Build.MODEL)
                        .put("version", "1.9"));
                return;
            }

            // Pairing helper: briefly show the 4-digit PIN on the TV screen
            if ("POST".equals(method) && "/api/show-pin".equals(path)) {
                final String pin = RemoteConfig.getOrCreatePin(this);
                new android.os.Handler(getMainLooper()).post(() -> {
                    android.widget.Toast.makeText(
                            getApplicationContext(),
                            "Source Deck Pairing PIN: " + pin,
                            android.widget.Toast.LENGTH_LONG).show();
                    Intent i = new Intent(this, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra("show_pin_card", true);
                    startActivity(i);
                });
                writeJson(out, 200, new JSONObject().put("ok", true));
                return;
            }

            String expectedPin = RemoteConfig.getOrCreatePin(this);
            String providedPin = headers.get("x-sourcedeck-pin");
            if (providedPin == null || providedPin.isEmpty()) {
                providedPin = headers.get("x-sourcedeck-token");
            }
            if ((providedPin == null || providedPin.isEmpty()) && query.contains("pin=")) {
                for (String kv : query.split("&")) {
                    if (kv.startsWith("pin=")) {
                        providedPin = kv.substring(4);
                        break;
                    }
                }
            }
            if (!expectedPin.equals(providedPin)) {
                writeJson(out, 401, new JSONObject().put("ok", false).put("error", "Invalid PIN"));
                return;
            }

            if ("GET".equals(method) && "/api/status".equals(path)) {
                writeJson(out, 200, buildStatusJson());
            } else if ("POST".equals(method) && "/api/switch".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                String id = req.optString("id", "");
                boolean ok = switchToInput(id);
                writeJson(out, ok ? 200 : 400, new JSONObject().put("ok", ok).put("id", id));
            } else if ("POST".equals(method) && "/api/swap".equals(path)) {
                PortStore store = new PortStore(new PrefsStore(getSharedPreferences("source_deck_prefs", MODE_PRIVATE)));
                List<String> ids = new ArrayList<>();
                for (PortItem p : loadPorts()) {
                    if (!p.hidden) ids.add(p.id);
                }
                String target = store.getQuickToggleTarget(ids);
                boolean ok = target != null && switchToInput(target);
                writeJson(out, ok ? 200 : 400, new JSONObject().put("ok", ok).put("id", target == null ? "" : target));
            } else if ("POST".equals(method) && "/api/cec".equals(path)) {
                JSONObject req = new JSONObject(body);
                String key = req.optString("key", "");
                int value = req.optInt("value", 0) == 1 ? 1 : 0;
                if (!isAllowedCecKey(key)) {
                    writeJson(out, 400, new JSONObject().put("ok", false).put("error", "Unsupported CEC key"));
                    return;
                }
                boolean ok = SettingsBridge.writeInt(this, key, value);
                writeJson(out, ok ? 200 : 403, new JSONObject()
                        .put("ok", ok)
                        .put("key", key)
                        .put("value", value)
                        .put("error", ok ? "" : "WRITE_SECURE_SETTINGS not granted"));
            } else if ("POST".equals(method) && "/api/audio".equals(path)) {
                JSONObject req = new JSONObject(body);
                String key = req.optString("key", "");
                if (!isAllowedAudioKey(key)) {
                    writeJson(out, 400, new JSONObject().put("ok", false).put("error", "Unsupported audio key"));
                    return;
                }
                boolean ok = SettingsBridge.setAudioOutputMode(this, key);
                writeJson(out, ok ? 200 : 403, new JSONObject()
                        .put("ok", ok)
                        .put("key", key)
                        .put("error", ok ? "" : "WRITE_SECURE_SETTINGS not granted"));
            } else if ("POST".equals(method) && "/api/settings".equals(path)) {
                JSONObject req = new JSONObject(body);
                String target = req.optString("target", "");
                boolean ok = false;
                if ("picture".equals(target)) ok = SettingsBridge.openPictureSettings(this);
                else if ("sound".equals(target)) ok = SettingsBridge.openSoundSettings(this);
                else if ("tv".equals(target)) ok = SettingsBridge.openTvSettings(this);
                else if ("ram_boost".equals(target)) ok = SettingsBridge.openRamBoost(this);
                else if ("clean_disk".equals(target)) ok = SettingsBridge.openDiskCleanup(this);
                else if ("tv_manager".equals(target)) ok = SettingsBridge.openTvManager(this);
                writeJson(out, ok ? 200 : 400, new JSONObject().put("ok", ok).put("target", target));
            } else if ("POST".equals(method) && "/api/volume".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                writeJson(out, 200, handleVolume(req));
            } else if ("POST".equals(method) && "/api/key".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                String action = req.optString("action", "");
                JSONObject res = handleKey(action);
                writeJson(out, res.optBoolean("ok", false) ? 200 : 400, res);
            } else {
                writeJson(out, 404, new JSONObject().put("ok", false).put("error", "Not found"));
            }
        } catch (Throwable ignored) {}
    }

    private JSONObject buildStatusJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("ok", true);
        root.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        root.put("android", Build.VERSION.RELEASE);
        root.put("ip", RemoteConfig.getLocalIpv4());
        root.put("port", RemoteConfig.SERVER_PORT);
        root.put("canWriteSettings", SettingsBridge.canWriteSecureSettings(this));
        root.put("remoteHelperEnabled", RemoteKeyService.isConnected());

        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            root.put("volume", am.getStreamVolume(AudioManager.STREAM_MUSIC));
            root.put("maxVolume", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            root.put("muted", am.isStreamMute(AudioManager.STREAM_MUSIC));
        }

        try {
            ActivityManager actMgr = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (actMgr != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                actMgr.getMemoryInfo(mi);
                root.put("ramAvailMb", mi.availMem / (1024L * 1024L));
                root.put("ramTotalMb", mi.totalMem / (1024L * 1024L));
            }
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            root.put("storageAvailMb", sf.getAvailableBytes() / (1024L * 1024L));
            root.put("storageTotalMb", sf.getTotalBytes() / (1024L * 1024L));
        } catch (Throwable ignored) {}

        JSONArray portsArr = new JSONArray();
        for (PortItem p : loadPorts()) {
            JSONObject obj = new JSONObject();
            obj.put("id", p.id);
            obj.put("label", p.displayLabel);
            obj.put("systemLabel", p.systemLabel);
            obj.put("state", p.state);
            obj.put("stateLabel", p.stateLabel());
            obj.put("badge", p.tagBadge());
            obj.put("hdmiPort", p.hdmiPort);
            obj.put("hidden", p.hidden);
            portsArr.put(obj);
        }
        root.put("ports", portsArr);

        JSONObject cec = new JSONObject();
        cec.put(SettingsBridge.KEY_CEC_ENABLED, SettingsBridge.readInt(this, SettingsBridge.KEY_CEC_ENABLED, 0));
        cec.put(SettingsBridge.KEY_CEC_AUTO_OFF, SettingsBridge.readInt(this, SettingsBridge.KEY_CEC_AUTO_OFF, 0));
        cec.put(SettingsBridge.KEY_CEC_AUTO_WAKE, SettingsBridge.readInt(this, SettingsBridge.KEY_CEC_AUTO_WAKE, 0));
        cec.put(SettingsBridge.KEY_CEC_SYSTEM_AUDIO, SettingsBridge.readInt(this, SettingsBridge.KEY_CEC_SYSTEM_AUDIO, 0));
        root.put("cec", cec);

        JSONObject audio = new JSONObject();
        audio.put(SettingsBridge.KEY_SOUND_SPEAKER, SettingsBridge.readInt(this, SettingsBridge.KEY_SOUND_SPEAKER, 0));
        audio.put(SettingsBridge.KEY_SOUND_ARC, SettingsBridge.readInt(this, SettingsBridge.KEY_SOUND_ARC, 0));
        audio.put(SettingsBridge.KEY_SOUND_HDMI, SettingsBridge.readInt(this, SettingsBridge.KEY_SOUND_HDMI, 0));
        audio.put(SettingsBridge.KEY_SOUND_BT, SettingsBridge.readInt(this, SettingsBridge.KEY_SOUND_BT, 0));
        root.put("audio", audio);

        return root;
    }

    private List<PortItem> loadPorts() {
        List<PortItem> items = new ArrayList<>();
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim == null) return items;
        PortStore store = new PortStore(new PrefsStore(getSharedPreferences("source_deck_prefs", MODE_PRIVATE)));
        List<TvInputInfo> infos;
        try {
            infos = tim.getTvInputList();
        } catch (Throwable t) {
            return items;
        }
        for (TvInputInfo info : infos) {
            if (info == null || info.getType() == TvInputInfo.TYPE_OTHER) continue;
            CharSequence cs = info.loadCustomLabel(this);
            if (cs == null || cs.length() == 0) cs = info.loadLabel(this);
            String sysLabel = cs == null ? info.getId() : cs.toString().trim();
            int state;
            try {
                state = tim.getInputState(info.getId());
            } catch (Throwable t) {
                state = -1;
            }
            int hdmiPort = MainActivity.extractHdmiPort(info.getId(), sysLabel);
            String defTag = hdmiPort > 0 || sysLabel.toUpperCase().contains("HDMI")
                    ? "hdmi"
                    : (info.getType() == TvInputInfo.TYPE_TUNER ? "tv" : "av");
            items.add(new PortItem(
                    info.getId(),
                    sysLabel,
                    store.getEffectiveLabel(info.getId(), sysLabel),
                    info.getType(),
                    state,
                    hdmiPort,
                    info.getParentId(),
                    store.getIconTag(info.getId(), defTag),
                    store.isHidden(info.getId()),
                    info.isPassthroughInput()));
        }
        Collections.sort(items, Comparator
                .comparingInt((PortItem p) -> p.isHdmi() ? 0 : (p.isPassthrough ? 1 : 2))
                .thenComparingInt(p -> p.hdmiPort > 0 ? p.hdmiPort : 99)
                .thenComparing(p -> p.displayLabel.toLowerCase()));
        return items;
    }

    private boolean switchToInput(String inputId) {
        if (inputId == null || inputId.trim().isEmpty()) return false;
        PortStore store = new PortStore(new PrefsStore(getSharedPreferences("source_deck_prefs", MODE_PRIVATE)));
        store.recordUsed(inputId);
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW, uri);
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (SettingsBridge.openFirstAvailable(this, view)) return true;
        Intent typed = new Intent(Intent.ACTION_VIEW);
        typed.setDataAndType(uri, TvContract.Channels.CONTENT_ITEM_TYPE);
        typed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return SettingsBridge.openFirstAvailable(this, typed);
    }

    private JSONObject handleVolume(JSONObject req) throws Exception {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) {
            return new JSONObject().put("ok", false).put("error", "AudioManager unavailable");
        }
        String action = req.optString("action", "");
        int flags = AudioManager.FLAG_SHOW_UI;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if ("up".equals(action)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, flags);
        } else if ("down".equals(action)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, flags);
        } else if ("mute".equals(action)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, flags);
        } else if ("set".equals(action)) {
            int target = Math.max(0, Math.min(max, req.optInt("value", 0)));
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, flags);
        } else {
            return new JSONObject().put("ok", false).put("error", "Unknown volume action");
        }
        return new JSONObject()
                .put("ok", true)
                .put("volume", am.getStreamVolume(AudioManager.STREAM_MUSIC))
                .put("maxVolume", max)
                .put("muted", am.isStreamMute(AudioManager.STREAM_MUSIC));
    }

    private JSONObject handleKey(String action) throws Exception {
        if ("home".equals(action)) {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(home);
                return new JSONObject().put("ok", true).put("action", action);
            } catch (Throwable t) {
                return new JSONObject().put("ok", RemoteKeyService.perform("home")).put("action", action);
            }
        }
        if ("media_play_pause".equals(action) || "media_prev".equals(action) || "media_next".equals(action)) {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) {
                return new JSONObject().put("ok", false).put("error", "AudioManager unavailable");
            }
            int code = "media_play_pause".equals(action)
                    ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    : ("media_prev".equals(action) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : KeyEvent.KEYCODE_MEDIA_NEXT);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
            return new JSONObject().put("ok", true).put("action", action);
        }
        if ("back".equals(action) || "recents".equals(action) || "power".equals(action) || "sleep".equals(action)) {
            boolean ok = RemoteKeyService.perform(action);
            return new JSONObject()
                    .put("ok", ok)
                    .put("action", action)
                    .put("error", ok ? "" : "Enable 'Source Deck' in TV Accessibility settings for " + action);
        }
        int keyCode = mapDpadKeyCode(action);
        if (keyCode != 0) {
            boolean ok = injectKeyBestEffort(keyCode);
            return new JSONObject()
                    .put("ok", ok)
                    .put("action", action)
                    .put("error", ok ? "" : "Android blocks D-pad injection from unprivileged apps on this TV");
        }
        return new JSONObject().put("ok", false).put("error", "Unknown key action");
    }

    private static int mapDpadKeyCode(String action) {
        switch (action) {
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok": return KeyEvent.KEYCODE_DPAD_CENTER;
            case "menu": return KeyEvent.KEYCODE_MENU;
            default: return 0;
        }
    }

    private static boolean injectKeyBestEffort(int keyCode) {
        try {
            new android.app.Instrumentation().sendKeyDownUpSync(keyCode);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isAllowedCecKey(String key) {
        return SettingsBridge.KEY_CEC_ENABLED.equals(key)
                || SettingsBridge.KEY_CEC_AUTO_OFF.equals(key)
                || SettingsBridge.KEY_CEC_AUTO_WAKE.equals(key)
                || SettingsBridge.KEY_CEC_SYSTEM_AUDIO.equals(key);
    }

    private static boolean isAllowedAudioKey(String key) {
        return SettingsBridge.KEY_SOUND_SPEAKER.equals(key)
                || SettingsBridge.KEY_SOUND_ARC.equals(key)
                || SettingsBridge.KEY_SOUND_HDMI.equals(key)
                || SettingsBridge.KEY_SOUND_BT.equals(key);
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\r') continue;
            if (c == '\n') break;
            buf.write(c);
            if (buf.size() > 4096) break;
        }
        if (c == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static void writeJson(OutputStream out, int code, JSONObject json) throws Exception {
        byte[] data = json.toString().getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "OK" : (code == 401 ? "Unauthorized" : "Error");
        String hdr = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(data);
        out.flush();
    }

    private static final class PrefsStore implements PortStore.KeyValueStore {
        private final SharedPreferences prefs;

        PrefsStore(SharedPreferences prefs) {
            this.prefs = prefs;
        }

        @Override public String getString(String key, String defValue) { return prefs.getString(key, defValue); }
        @Override public boolean getBoolean(String key, boolean defValue) { return prefs.getBoolean(key, defValue); }
        @Override public void putString(String key, String value) { prefs.edit().putString(key, value).apply(); }
        @Override public void putBoolean(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
        @Override public void remove(String key) { prefs.edit().remove(key).apply(); }
    }
}

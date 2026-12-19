package io.github.cleanyourtv.sourcedecks.mobile;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Source Deck Remote: mobile companion app for switching HDMI inputs, CEC toggles,
 * audio output, and TV settings over local Wi-Fi via the Source Deck TV server (port 8088).
 */
public final class MobileActivity extends Activity {
    private static final int BG = 0xFF0B0F17;
    private static final int CARD = 0xFF151C28;
    private static final int ACCENT = 0xFF3B82F6;
    private static final int ACCENT_ON = 0xFF1D4ED8;
    private static final int BORDER = 0xFF263244;
    private static final int TEXT_MAIN = 0xFFF1F5F9;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final String DEFAULT_PORT_STR = "8088";
    private static final String UPDATE_URL = "https://github.com/rahuljs/source-deck/releases/latest/download/source-deck-mobile-release.apk";
    private static final String RELEASES_URL = "https://github.com/rahuljs/source-deck/releases/latest";

    private static final String PREFS = "sd_mobile_prefs";
    private static final String KEY_HOST = "tv_host";
    private static final String KEY_PIN = "tv_pin";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;

    private EditText hostInput;
    private EditText pinInput;
    private TextView statusText;
    private LinearLayout bodyContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(24), dp(18), dp(32));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(makeText("Source Deck Remote", 24, TEXT_MAIN, true));
        statusText = makeText("Enter your TV IP and 4-digit PIN from Source Deck on TV.", 13, TEXT_SUB, false);
        statusText.setPadding(0, dp(4), 0, dp(14));
        root.addView(statusText);

        // Pairing row
        LinearLayout pairCard = new LinearLayout(this);
        pairCard.setOrientation(LinearLayout.VERTICAL);
        pairCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        pairCard.setBackground(makeCard(false));

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);

        hostInput = new EditText(this);
        hostInput.setHint("TV IP (e.g. 192.168.1.50)");
        hostInput.setHintTextColor(0xFF64748B);
        hostInput.setTextColor(TEXT_MAIN);
        hostInput.setSingleLine(true);
        hostInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        hostInput.setText(prefs.getString(KEY_HOST, ""));
        LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hostLp.rightMargin = dp(8);
        fields.addView(hostInput, hostLp);

        pinInput = new EditText(this);
        pinInput.setHint("PIN");
        pinInput.setHintTextColor(0xFF64748B);
        pinInput.setTextColor(TEXT_MAIN);
        pinInput.setSingleLine(true);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        pinInput.setText(prefs.getString(KEY_PIN, ""));
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT);
        fields.addView(pinInput, pinLp);
        pairCard.addView(fields);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(10);

        Button connectBtn = makeButton("Connect / Refresh", true);
        connectBtn.setOnClickListener(v -> {
            savePrefs();
            fetchStatus();
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        cLp.rightMargin = dp(8);
        btnRow.addView(connectBtn, cLp);

        Button swapBtn = makeButton("Swap Last 2", false);
        swapBtn.setOnClickListener(v -> postAction("/api/swap", new JSONObject(), "Swapped input"));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        btnRow.addView(swapBtn, sLp);
        pairCard.addView(btnRow, btnRowLp);
        root.addView(pairCard);

        bodyContainer = new LinearLayout(this);
        bodyContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(16);
        root.addView(bodyContainer, bodyLp);

        // In-app update / direct APK download links
        root.addView(makeSection("APP UPDATES  ·  v1.3"));
        LinearLayout updateRow = new LinearLayout(this);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        Button dlBtn = makeButton("Download Latest APK", true);
        dlBtn.setOnClickListener(v -> openUrl(UPDATE_URL));
        Button relBtn = makeButton("All Releases", false);
        relBtn.setOnClickListener(v -> openUrl(RELEASES_URL));
        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, dp(44), 1.3f);
        u1.rightMargin = dp(8);
        LinearLayout.LayoutParams u2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        updateRow.addView(dlBtn, u1);
        updateRow.addView(relBtn, u2);
        root.addView(updateRow);

        setContentView(scroll);

        if (!getHost().isEmpty() && getPin().length() == 4) {
            fetchStatus();
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void savePrefs() {
        prefs.edit()
                .putString(KEY_HOST, getHost())
                .putString(KEY_PIN, getPin())
                .apply();
    }

    private String getHost() {
        return hostInput.getText().toString().trim();
    }

    private String getPin() {
        return pinInput.getText().toString().trim();
    }

    private String baseUrl() {
        String host = getHost();
        if (host.startsWith("http://") || host.startsWith("https://")) {
            return host.endsWith("/") ? host.substring(0, host.length() - 1) : host;
        }
        return "http://" + host + (host.contains(":") ? "" : ":" + DEFAULT_PORT_STR);
    }

    private void fetchStatus() {
        String host = getHost();
        String pin = getPin();
        if (host.isEmpty() || pin.length() != 4) {
            statusText.setText("Enter a valid TV IP and 4-digit PIN.");
            return;
        }
        statusText.setText("Connecting to " + host + "...");
        String url = baseUrl() + "/api/status";
        executor.execute(() -> {
            try {
                JSONObject json = request("GET", url, pin, null);
                runOnUiThread(() -> renderStatus(json));
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    statusText.setText("Could not connect: " + t.getMessage());
                    bodyContainer.removeAllViews();
                });
            }
        });
    }

    private void postAction(String path, JSONObject payload, String okToast) {
        savePrefs();
        String host = getHost();
        String pin = getPin();
        if (host.isEmpty() || pin.length() != 4) {
            toast("Enter TV IP and 4-digit PIN first.");
            return;
        }
        String url = baseUrl() + path;
        executor.execute(() -> {
            try {
                JSONObject res = request("POST", url, pin, payload);
                boolean ok = res.optBoolean("ok", false);
                String err = res.optString("error", "");
                runOnUiThread(() -> {
                    if (ok) {
                        toast(okToast);
                        fetchStatus();
                    } else {
                        toast(err.isEmpty() ? "Action refused by TV" : err);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> toast("Error: " + t.getMessage()));
            }
        });
    }

    private void renderStatus(JSONObject root) {
        bodyContainer.removeAllViews();
        String device = root.optString("device", "TV");
        String androidVer = root.optString("android", "");
        boolean canWrite = root.optBoolean("canWriteSettings", false);
        statusText.setText("Connected: " + device + " (Android " + androidVer + ")"
                + (canWrite ? "  ·  CEC ready" : "  ·  Read-only CEC"));

        // Remote Controls (Volume, Media, Navigation, Power)
        int vol = root.optInt("volume", -1);
        int maxVol = root.optInt("maxVolume", 15);
        boolean muted = root.optBoolean("muted", false);
        String volTitle = vol >= 0
                ? "TV REMOTE  ·  Volume " + vol + "/" + maxVol + (muted ? " (MUTED)" : "")
                : "TV REMOTE";
        bodyContainer.addView(makeSection(volTitle));

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        Button volDown = makeButton("Vol −", false);
        volDown.setOnClickListener(v -> sendVolume("down", "Volume down"));
        Button muteBtn = makeButton(muted ? "Unmute" : "Mute", muted);
        muteBtn.setOnClickListener(v -> sendVolume("mute", muted ? "Unmuted" : "Muted"));
        Button volUp = makeButton("Vol +", false);
        volUp.setOnClickListener(v -> sendVolume("up", "Volume up"));
        LinearLayout.LayoutParams v1 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        v1.rightMargin = dp(8);
        LinearLayout.LayoutParams v2 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        v2.rightMargin = dp(8);
        LinearLayout.LayoutParams v3 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        volRow.addView(volDown, v1);
        volRow.addView(muteBtn, v2);
        volRow.addView(volUp, v3);
        LinearLayout.LayoutParams volRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        volRowLp.bottomMargin = dp(8);
        bodyContainer.addView(volRow, volRowLp);

        LinearLayout mediaRow = new LinearLayout(this);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        Button prevBtn = makeButton("⏮ Prev", false);
        prevBtn.setOnClickListener(v -> sendKey("media_prev", "Previous"));
        Button playBtn = makeButton("⏯ Play/Pause", true);
        playBtn.setOnClickListener(v -> sendKey("media_play_pause", "Play / Pause"));
        Button nextBtn = makeButton("Next ⏭", false);
        nextBtn.setOnClickListener(v -> sendKey("media_next", "Next"));
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        m1.rightMargin = dp(8);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, dp(46), 1.3f);
        m2.rightMargin = dp(8);
        LinearLayout.LayoutParams m3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        mediaRow.addView(prevBtn, m1);
        mediaRow.addView(playBtn, m2);
        mediaRow.addView(nextBtn, m3);
        LinearLayout.LayoutParams mediaRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mediaRowLp.bottomMargin = dp(8);
        bodyContainer.addView(mediaRow, mediaRowLp);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        Button backBtn = makeButton("← Back", false);
        backBtn.setOnClickListener(v -> sendKey("back", "Back"));
        Button homeBtn = makeButton("⌂ Home", false);
        homeBtn.setOnClickListener(v -> sendKey("home", "Home"));
        Button recBtn = makeButton("Recents", false);
        recBtn.setOnClickListener(v -> sendKey("recents", "Recents"));
        Button pwrBtn = makeButton("⏻ Power", false);
        pwrBtn.setOnClickListener(v -> sendKey("power", "Power menu"));
        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        n1.rightMargin = dp(6);
        LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        n2.rightMargin = dp(6);
        LinearLayout.LayoutParams n3 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        n3.rightMargin = dp(6);
        LinearLayout.LayoutParams n4 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        navRow.addView(backBtn, n1);
        navRow.addView(homeBtn, n2);
        navRow.addView(recBtn, n3);
        navRow.addView(pwrBtn, n4);
        LinearLayout.LayoutParams navRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        navRowLp.bottomMargin = dp(6);
        bodyContainer.addView(navRow, navRowLp);

        // Inputs
        bodyContainer.addView(makeSection("HDMI & INPUT SOURCES"));
        JSONArray ports = root.optJSONArray("ports");
        if (ports != null && ports.length() > 0) {
            for (int i = 0; i < ports.length(); i++) {
                JSONObject p = ports.optJSONObject(i);
                if (p == null) continue;
                String id = p.optString("id");
                String label = p.optString("label", id);
                String badge = p.optString("badge", "IN");
                int state = p.optInt("state", -1);
                String stateLabel = p.optString("stateLabel", "Ready");
                boolean hidden = p.optBoolean("hidden", false);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(14), dp(16), dp(14));
                row.setBackground(makeCard(false));
                row.setAlpha(hidden ? 0.55f : 1f);

                View dot = new View(this);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(state == 0 ? 0xFF22C55E : (state == 1 ? 0xFFF59E0B : 0xFF64748B));
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
                dotLp.rightMargin = dp(12);
                row.addView(dot, dotLp);

                LinearLayout textBox = new LinearLayout(this);
                textBox.setOrientation(LinearLayout.VERTICAL);
                textBox.addView(makeText(label, 17, TEXT_MAIN, true));
                textBox.addView(makeText(badge + "  ·  " + stateLabel + (hidden ? "  ·  Hidden" : ""), 12, TEXT_SUB, false));
                row.addView(textBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                row.addView(makeText("Switch ›", 13, 0xFF93C5FD, true));
                row.setOnClickListener(v -> {
                    try {
                        postAction("/api/switch", new JSONObject().put("id", id), "Switched to " + label);
                    } catch (Exception ignored) {}
                });

                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(10);
                bodyContainer.addView(row, rowLp);
            }
        } else {
            bodyContainer.addView(makeText("No inputs reported by TV.", 14, TEXT_SUB, false));
        }

        // CEC toggles
        JSONObject cec = root.optJSONObject("cec");
        if (cec != null) {
            bodyContainer.addView(makeSection("HDMI-CEC CONTROLS"));
            addTogglePair(
                    "CEC Master", "hdmi_control_enabled", cec.optInt("hdmi_control_enabled", 0) == 1,
                    "Auto Off", "hdmi_control_auto_device_off_enabled", cec.optInt("hdmi_control_auto_device_off_enabled", 0) == 1
            );
            addTogglePair(
                    "Auto Wake", "hdmi_control_auto_wakeup_enabled", cec.optInt("hdmi_control_auto_wakeup_enabled", 0) == 1,
                    "System Audio", "hdmi_system_audio_status_enabled", cec.optInt("hdmi_system_audio_status_enabled", 0) == 1
            );
        }

        // Audio Output
        JSONObject audio = root.optJSONObject("audio");
        if (audio != null) {
            bodyContainer.addView(makeSection("AUDIO OUTPUT"));
            addAudioPair(
                    "TV Speakers", "tv_sound_speaker_mode", audio.optInt("tv_sound_speaker_mode", 0) == 1,
                    "HDMI ARC", "tv_sound_device_arc_mode", audio.optInt("tv_sound_device_arc_mode", 0) == 1
            );
            addAudioPair(
                    "HDMI Out", "tv_sound_device_hdmi_mode", audio.optInt("tv_sound_device_hdmi_mode", 0) == 1,
                    "Bluetooth", "tv_sound_device_bluetooth_mode", audio.optInt("tv_sound_device_bluetooth_mode", 0) == 1
            );
        }

        // TV Settings shortcuts
        bodyContainer.addView(makeSection("TV MODES & SETTINGS"));
        LinearLayout settingsRow = new LinearLayout(this);
        settingsRow.setOrientation(LinearLayout.HORIZONTAL);
        Button picBtn = makeButton("Picture", false);
        picBtn.setOnClickListener(v -> sendSettings("picture", "Opened Picture settings"));
        Button sndBtn = makeButton("Sound", false);
        sndBtn.setOnClickListener(v -> sendSettings("sound", "Opened Sound settings"));
        Button tvBtn = makeButton("TV Settings", false);
        tvBtn.setOnClickListener(v -> sendSettings("tv", "Opened TV Settings"));

        LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        s1.rightMargin = dp(8);
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        s2.rightMargin = dp(8);
        LinearLayout.LayoutParams s3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        settingsRow.addView(picBtn, s1);
        settingsRow.addView(sndBtn, s2);
        settingsRow.addView(tvBtn, s3);
        bodyContainer.addView(settingsRow);
    }

    private void addTogglePair(String l1, String k1, boolean v1, String l2, String k2, boolean v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button b1 = makeButton(l1 + ": " + (v1 ? "ON" : "OFF"), v1);
        b1.setOnClickListener(v -> sendCec(k1, v1 ? 0 : 1, l1 + (v1 ? " OFF" : " ON")));
        Button b2 = makeButton(l2 + ": " + (v2 ? "ON" : "OFF"), v2);
        b2.setOnClickListener(v -> sendCec(k2, v2 ? 0 : 1, l2 + (v2 ? " OFF" : " ON")));

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        lp1.rightMargin = dp(8);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        row.addView(b1, lp1);
        row.addView(b2, lp2);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        bodyContainer.addView(row, rlp);
    }

    private void addAudioPair(String l1, String k1, boolean v1, String l2, String k2, boolean v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button b1 = makeButton(l1, v1);
        b1.setOnClickListener(v -> sendAudio(k1, "Audio: " + l1));
        Button b2 = makeButton(l2, v2);
        b2.setOnClickListener(v -> sendAudio(k2, "Audio: " + l2));

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        lp1.rightMargin = dp(8);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        row.addView(b1, lp1);
        row.addView(b2, lp2);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        bodyContainer.addView(row, rlp);
    }

    private void sendVolume(String action, String okMsg) {
        try {
            postAction("/api/volume", new JSONObject().put("action", action), okMsg);
        } catch (Exception ignored) {}
    }

    private void sendKey(String action, String okMsg) {
        try {
            postAction("/api/key", new JSONObject().put("action", action), okMsg);
        } catch (Exception ignored) {}
    }

    private void sendCec(String key, int value, String okMsg) {
        try {
            postAction("/api/cec", new JSONObject().put("key", key).put("value", value), okMsg);
        } catch (Exception ignored) {}
    }

    private void sendAudio(String key, String okMsg) {
        try {
            postAction("/api/audio", new JSONObject().put("key", key), okMsg);
        } catch (Exception ignored) {}
    }

    private void sendSettings(String target, String okMsg) {
        try {
            postAction("/api/settings", new JSONObject().put("target", target), okMsg);
        } catch (Exception ignored) {}
    }

    private JSONObject request(String method, String urlStr, String pin, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(5000);
        conn.setRequestProperty("X-SourceDeck-Pin", pin);
        if (body != null) {
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        conn.disconnect();
        if (code == 401) {
            throw new IllegalStateException("Invalid 4-digit PIN");
        }
        String text = sb.toString();
        return text.isEmpty() ? new JSONObject().put("ok", code < 400) : new JSONObject(text);
    }

    private Button makeButton(String text, boolean active) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(active ? 0xFFFFFFFF : TEXT_MAIN);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeCard(active));
        return b;
    }

    private TextView makeSection(String text) {
        TextView tv = makeText(text, 12, TEXT_SUB, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private GradientDrawable makeCard(boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(12));
        d.setColor(active ? ACCENT_ON : CARD);
        d.setStroke(dp(1), active ? ACCENT : BORDER);
        return d;
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
        } catch (Throwable t) {
            toast("No browser found to open link.");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}

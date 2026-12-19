package io.github.cleanyourtv.sourcedecks.mobile;

import android.app.Activity;
import android.app.AlertDialog;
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
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Source Deck Remote: mobile companion app with dedicated Sources and TV Remote (D-pad) views.
 */
public final class MobileActivity extends Activity {
    private static final int BG = 0xFF0B0F17;
    private static final int CARD = 0xFF151C28;
    private static final int CARD_ELEV = 0xFF1E293B;
    private static final int ACCENT = 0xFF3B82F6;
    private static final int ACCENT_ON = 0xFF1D4ED8;
    private static final int DANGER = 0xFF7F1D1D;
    private static final int DANGER_BORDER = 0xFFEF4444;
    private static final int BORDER = 0xFF263244;
    private static final int TEXT_MAIN = 0xFFF1F5F9;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final String DEFAULT_PORT_STR = "8088";
    private static final String GITHUB_LATEST_API = "https://api.github.com/repos/rahuljs/source-deck/releases/latest";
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
    private Button sourcesTabBtn;
    private Button remoteTabBtn;
    private LinearLayout bodyContainer;
    private TextView updateHeader;
    private Button downloadUpdateBtn;
    private String latestDownloadUrl = UPDATE_URL;
    private JSONObject lastStatus;
    private boolean showRemoteView = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Top header with title + quick Remote button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(makeText("Source Deck", 22, TEXT_MAIN, true));
        statusText = makeText("Enter your TV IP and 4-digit PIN.", 12, TEXT_SUB, false);
        titleCol.addView(statusText);
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(topBar);

        // Mode switcher tabs: Sources | Remote
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabRowLp.topMargin = dp(12);
        tabRowLp.bottomMargin = dp(12);

        sourcesTabBtn = makeButton("Sources & CEC", true);
        sourcesTabBtn.setOnClickListener(v -> switchTab(false));
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        t1.rightMargin = dp(8);
        remoteTabBtn = makeButton("Remote Control", false);
        remoteTabBtn.setOnClickListener(v -> switchTab(true));
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        tabRow.addView(sourcesTabBtn, t1);
        tabRow.addView(remoteTabBtn, t2);
        root.addView(tabRow, tabRowLp);

        // Compact pairing bar
        LinearLayout pairCard = new LinearLayout(this);
        pairCard.setOrientation(LinearLayout.VERTICAL);
        pairCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        pairCard.setBackground(makeRounded(CARD, BORDER, 12));

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);

        hostInput = new EditText(this);
        hostInput.setHint("TV IP (192.168.1.50)");
        hostInput.setHintTextColor(0xFF64748B);
        hostInput.setTextColor(TEXT_MAIN);
        hostInput.setSingleLine(true);
        hostInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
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
        pinInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        pinInput.setText(prefs.getString(KEY_PIN, ""));
        fields.addView(pinInput, new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
        pairCard.addView(fields);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(8);

        Button connectBtn = makeButton("Connect", true);
        connectBtn.setOnClickListener(v -> {
            savePrefs();
            fetchStatus();
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        cLp.rightMargin = dp(6);
        Button scanBtn = makeButton("Scan Wi-Fi", false);
        scanBtn.setOnClickListener(v -> scanNetworkForTvs());
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        scLp.rightMargin = dp(6);
        Button swapBtn = makeButton("Swap 2", false);
        swapBtn.setOnClickListener(v -> postAction("/api/swap", new JSONObject(), "Swapped input", false));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, dp(42), 0.9f);
        btnRow.addView(connectBtn, cLp);
        btnRow.addView(scanBtn, scLp);
        btnRow.addView(swapBtn, sLp);
        pairCard.addView(btnRow, btnRowLp);
        root.addView(pairCard);

        bodyContainer = new LinearLayout(this);
        bodyContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(12);
        root.addView(bodyContainer, bodyLp);

        // In-app live GitHub update checker
        updateHeader = makeSection("APP UPDATES  ·  Installed v" + installedVersionName() + "  ·  Checking...");
        root.addView(updateHeader);
        LinearLayout updateRow = new LinearLayout(this);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        downloadUpdateBtn = makeButton("Check for Update", false);
        downloadUpdateBtn.setOnClickListener(v -> {
            if (downloadUpdateBtn.getText().toString().startsWith("Download ")) {
                openUrl(latestDownloadUrl);
            } else {
                checkForUpdates();
            }
        });
        Button relBtn = makeButton("All Releases", false);
        relBtn.setOnClickListener(v -> openUrl(RELEASES_URL));
        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, dp(44), 1.4f);
        u1.rightMargin = dp(8);
        LinearLayout.LayoutParams u2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        updateRow.addView(downloadUpdateBtn, u1);
        updateRow.addView(relBtn, u2);
        root.addView(updateRow);

        setContentView(scroll);

        if (!getHost().isEmpty() && getPin().length() == 4) {
            fetchStatus();
        }
        checkForUpdates();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void switchTab(boolean remote) {
        showRemoteView = remote;
        updateTabButtons();
        if (remote) {
            renderRemote(lastStatus);
        } else {
            if (lastStatus != null) {
                renderSources(lastStatus);
            } else {
                bodyContainer.removeAllViews();
            }
        }
    }

    private void updateTabButtons() {
        sourcesTabBtn.setBackground(makeRounded(showRemoteView ? CARD : ACCENT_ON, showRemoteView ? BORDER : ACCENT, 12));
        sourcesTabBtn.setTextColor(showRemoteView ? TEXT_MAIN : 0xFFFFFFFF);
        remoteTabBtn.setBackground(makeRounded(showRemoteView ? ACCENT_ON : CARD, showRemoteView ? ACCENT : BORDER, 12));
        remoteTabBtn.setTextColor(showRemoteView ? 0xFFFFFFFF : TEXT_MAIN);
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
                runOnUiThread(() -> {
                    lastStatus = json;
                    String device = json.optString("device", "TV");
                    String androidVer = json.optString("android", "");
                    boolean canWrite = json.optBoolean("canWriteSettings", false);
                    statusText.setText("Connected: " + device + " (Android " + androidVer + ")"
                            + (canWrite ? "  ·  CEC ready" : "  ·  Read-only CEC"));
                    if (showRemoteView) {
                        renderRemote(json);
                    } else {
                        renderSources(json);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    statusText.setText("Could not connect: " + t.getMessage());
                    if (!showRemoteView) {
                        bodyContainer.removeAllViews();
                    }
                });
            }
        });
    }

    private void postAction(String path, JSONObject payload, String okToast, boolean quietOk) {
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
                        if (!quietOk) toast(okToast);
                        if ("/api/volume".equals(path)) {
                            updateCachedVolume(res);
                        } else if (!"/api/key".equals(path)) {
                            fetchStatus();
                        }
                    } else {
                        toast(err.isEmpty() ? "Action refused by TV" : err);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> toast("Error: " + t.getMessage()));
            }
        });
    }

    private void updateCachedVolume(JSONObject res) {
        if (lastStatus == null) lastStatus = new JSONObject();
        try {
            lastStatus.put("volume", res.optInt("volume", lastStatus.optInt("volume", 0)));
            lastStatus.put("maxVolume", res.optInt("maxVolume", lastStatus.optInt("maxVolume", 15)));
            lastStatus.put("muted", res.optBoolean("muted", lastStatus.optBoolean("muted", false)));
        } catch (Exception ignored) {}
        if (showRemoteView) {
            renderRemote(lastStatus);
        }
    }

    private void renderRemote(JSONObject root) {
        bodyContainer.removeAllViews();

        int vol = root == null ? -1 : root.optInt("volume", -1);
        int maxVol = root == null ? 15 : root.optInt("maxVolume", 15);
        boolean muted = root != null && root.optBoolean("muted", false);

        LinearLayout remoteCard = new LinearLayout(this);
        remoteCard.setOrientation(LinearLayout.VERTICAL);
        remoteCard.setGravity(Gravity.CENTER_HORIZONTAL);
        remoteCard.setPadding(dp(16), dp(18), dp(16), dp(18));
        remoteCard.setBackground(makeRounded(CARD, BORDER, 20));

        // Top utility row: Power | Mute | Inputs
        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pwrBtn = makeStyledButton("⏻ Power", DANGER, DANGER_BORDER, 0xFFFFFFFF);
        pwrBtn.setOnClickListener(v -> sendKey("power", "Power menu", true));
        Button muteBtn = makeButton(muted ? "Unmute" : "Mute", muted);
        muteBtn.setOnClickListener(v -> sendVolume("mute", muted ? "Unmuted" : "Muted"));
        Button srcBtn = makeButton("Sources", false);
        srcBtn.setOnClickListener(v -> switchTab(false));

        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        u1.rightMargin = dp(8);
        LinearLayout.LayoutParams u2 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        u2.rightMargin = dp(8);
        LinearLayout.LayoutParams u3 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        utilRow.addView(pwrBtn, u1);
        utilRow.addView(muteBtn, u2);
        utilRow.addView(srcBtn, u3);
        remoteCard.addView(utilRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Proper 3x3 D-Pad
        LinearLayout dpadWrap = new LinearLayout(this);
        dpadWrap.setOrientation(LinearLayout.VERTICAL);
        dpadWrap.setGravity(Gravity.CENTER);
        dpadWrap.setPadding(0, dp(22), 0, dp(22));

        // Row 1: UP
        Button upBtn = makeDpadButton("▲", false);
        upBtn.setOnClickListener(v -> sendKey("up", "Up", true));
        dpadWrap.addView(upBtn, new LinearLayout.LayoutParams(dp(82), dp(68)));

        // Row 2: LEFT | OK | RIGHT
        LinearLayout midRow = new LinearLayout(this);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        midLp.topMargin = dp(10);
        midLp.bottomMargin = dp(10);

        Button leftBtn = makeDpadButton("◀", false);
        leftBtn.setOnClickListener(v -> sendKey("left", "Left", true));
        Button okBtn = makeDpadButton("OK", true);
        okBtn.setOnClickListener(v -> sendKey("ok", "OK", true));
        Button rightBtn = makeDpadButton("▶", false);
        rightBtn.setOnClickListener(v -> sendKey("right", "Right", true));

        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(74), dp(74));
        dl.rightMargin = dp(10);
        LinearLayout.LayoutParams dok = new LinearLayout.LayoutParams(dp(88), dp(88));
        dok.rightMargin = dp(10);
        LinearLayout.LayoutParams dr = new LinearLayout.LayoutParams(dp(74), dp(74));
        midRow.addView(leftBtn, dl);
        midRow.addView(okBtn, dok);
        midRow.addView(rightBtn, dr);
        dpadWrap.addView(midRow, midLp);

        // Row 3: DOWN
        Button downBtn = makeDpadButton("▼", false);
        downBtn.setOnClickListener(v -> sendKey("down", "Down", true));
        dpadWrap.addView(downBtn, new LinearLayout.LayoutParams(dp(82), dp(68)));

        remoteCard.addView(dpadWrap);

        // Navigation row: Back | Home | Menu | Recents
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        Button backBtn = makeButton("← Back", false);
        backBtn.setOnClickListener(v -> sendKey("back", "Back", true));
        Button homeBtn = makeButton("⌂ Home", false);
        homeBtn.setOnClickListener(v -> sendKey("home", "Home", true));
        Button menuBtn = makeButton("☰ Menu", false);
        menuBtn.setOnClickListener(v -> sendKey("menu", "Menu", true));
        Button recBtn = makeButton("Recents", false);
        recBtn.setOnClickListener(v -> sendKey("recents", "Recents", true));

        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        n1.rightMargin = dp(6);
        LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        n2.rightMargin = dp(6);
        LinearLayout.LayoutParams n3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        n3.rightMargin = dp(6);
        LinearLayout.LayoutParams n4 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        navRow.addView(backBtn, n1);
        navRow.addView(homeBtn, n2);
        navRow.addView(menuBtn, n3);
        navRow.addView(recBtn, n4);
        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        navLp.bottomMargin = dp(14);
        remoteCard.addView(navRow, navLp);

        // Volume row: Vol - | readout | Vol +
        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        Button volDown = makeButton("Vol −", false);
        volDown.setOnClickListener(v -> sendVolume("down", "Volume down"));
        TextView volReadout = makeText(
                vol >= 0 ? (muted ? "MUTED" : "VOL " + vol + "/" + maxVol) : "VOL",
                14, TEXT_MAIN, true);
        volReadout.setGravity(Gravity.CENTER);
        Button volUp = makeButton("Vol +", false);
        volUp.setOnClickListener(v -> sendVolume("up", "Volume up"));

        LinearLayout.LayoutParams v1 = new LinearLayout.LayoutParams(0, dp(52), 1.2f);
        LinearLayout.LayoutParams v2 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        LinearLayout.LayoutParams v3 = new LinearLayout.LayoutParams(0, dp(52), 1.2f);
        volRow.addView(volDown, v1);
        volRow.addView(volReadout, v2);
        volRow.addView(volUp, v3);
        LinearLayout.LayoutParams volLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        volLp.bottomMargin = dp(12);
        remoteCard.addView(volRow, volLp);

        // Media row: Prev | Play/Pause | Next
        LinearLayout mediaRow = new LinearLayout(this);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        Button prevBtn = makeButton("⏮ Prev", false);
        prevBtn.setOnClickListener(v -> sendKey("media_prev", "Previous", true));
        Button playBtn = makeButton("⏯ Play/Pause", true);
        playBtn.setOnClickListener(v -> sendKey("media_play_pause", "Play/Pause", true));
        Button nextBtn = makeButton("Next ⏭", false);
        nextBtn.setOnClickListener(v -> sendKey("media_next", "Next", true));

        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        m1.rightMargin = dp(8);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, dp(48), 1.3f);
        m2.rightMargin = dp(8);
        LinearLayout.LayoutParams m3 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        mediaRow.addView(prevBtn, m1);
        mediaRow.addView(playBtn, m2);
        mediaRow.addView(nextBtn, m3);
        remoteCard.addView(mediaRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        bodyContainer.addView(remoteCard);
    }

    private void renderSources(JSONObject root) {
        bodyContainer.removeAllViews();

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
                row.setBackground(makeRounded(CARD, BORDER, 12));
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
                        postAction("/api/switch", new JSONObject().put("id", id), "Switched to " + label, false);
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

        // TV Cleanup & Health (Mi TV Manager)
        long ramAvail = root.optLong("ramAvailMb", -1);
        long ramTotal = root.optLong("ramTotalMb", -1);
        long stoAvail = root.optLong("storageAvailMb", -1);
        long stoTotal = root.optLong("storageTotalMb", -1);
        String healthHeader = "TV CLEANUP & HEALTH";
        if (ramAvail >= 0 && ramTotal > 0) {
            healthHeader += "  ·  RAM " + ramAvail + "/" + ramTotal + " MB";
        }
        if (stoAvail >= 0 && stoTotal > 0) {
            healthHeader += String.format("  ·  %.1f/%.1f GB free", stoAvail / 1024.0, stoTotal / 1024.0);
        }
        bodyContainer.addView(makeSection(healthHeader));
        LinearLayout cleanRow = new LinearLayout(this);
        cleanRow.setOrientation(LinearLayout.HORIZONTAL);
        Button boostBtn = makeButton("RAM Boost", true);
        boostBtn.setOnClickListener(v -> sendSettings("ram_boost", "Opened RAM Boost on TV"));
        Button cleanBtn = makeButton("Clean Storage", false);
        cleanBtn.setOnClickListener(v -> sendSettings("clean_disk", "Opened Disk Cleanup on TV"));
        Button mgrBtn = makeButton("TV Manager", false);
        mgrBtn.setOnClickListener(v -> sendSettings("tv_manager", "Opened TV Manager"));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        c1.rightMargin = dp(8);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        c2.rightMargin = dp(8);
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        cleanRow.addView(boostBtn, c1);
        cleanRow.addView(cleanBtn, c2);
        cleanRow.addView(mgrBtn, c3);
        bodyContainer.addView(cleanRow);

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
            postAction("/api/volume", new JSONObject().put("action", action), okMsg, true);
        } catch (Exception ignored) {}
    }

    private void sendKey(String action, String okMsg, boolean quietOk) {
        try {
            postAction("/api/key", new JSONObject().put("action", action), okMsg, quietOk);
        } catch (Exception ignored) {}
    }

    private void sendCec(String key, int value, String okMsg) {
        try {
            postAction("/api/cec", new JSONObject().put("key", key).put("value", value), okMsg, false);
        } catch (Exception ignored) {}
    }

    private void sendAudio(String key, String okMsg) {
        try {
            postAction("/api/audio", new JSONObject().put("key", key), okMsg, false);
        } catch (Exception ignored) {}
    }

    private void sendSettings(String target, String okMsg) {
        try {
            postAction("/api/settings", new JSONObject().put("target", target), okMsg, false);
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
        return makeStyledButton(text, active ? ACCENT_ON : CARD, active ? ACCENT : BORDER, active ? 0xFFFFFFFF : TEXT_MAIN);
    }

    private Button makeDpadButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 18 : 22);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeRounded(primary ? ACCENT_ON : CARD_ELEV, primary ? ACCENT : 0xFF334155, primary ? 44 : 18));
        return b;
    }

    private Button makeStyledButton(String text, int bg, int border, int fg) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeRounded(bg, border, 12));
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

    private GradientDrawable makeRounded(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radiusDp));
        d.setColor(fill);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private void scanNetworkForTvs() {
        String subnet = detectLocalSubnet();
        if (subnet == null) {
            toast("Connect to Wi-Fi first to scan for TVs.");
            return;
        }
        statusText.setText("Scanning " + subnet + "0/24 for Source Deck TVs...");
        executor.execute(() -> {
            List<String[]> found = Collections.synchronizedList(new ArrayList<>());
            ExecutorService pool = Executors.newFixedThreadPool(32);
            for (int i = 1; i <= 254; i++) {
                final String ip = subnet + i;
                pool.execute(() -> {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(ip, 8088), 320);
                        s.close();
                        HttpURLConnection conn = (HttpURLConnection) new URL("http://" + ip + ":8088/api/ping").openConnection();
                        conn.setConnectTimeout(600);
                        conn.setReadTimeout(800);
                        StringBuilder sb = new StringBuilder();
                        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = br.readLine()) != null) sb.append(line);
                        }
                        conn.disconnect();
                        JSONObject json = new JSONObject(sb.toString());
                        if (json.optBoolean("ok", false)) {
                            String dev = json.optString("device", json.optString("app", "Source Deck TV"));
                            found.add(new String[]{ip, dev});
                        }
                    } catch (Throwable ignored) {}
                });
            }
            pool.shutdown();
            try {
                pool.awaitTermination(8, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}

            runOnUiThread(() -> {
                if (found.isEmpty()) {
                    statusText.setText("No Source Deck TV found on " + subnet + "0/24.");
                    toast("No TV found. Make sure Source Deck is running on the TV.");
                    return;
                }
                statusText.setText("Found " + found.size() + " TV(s). Pick one to show its PIN.");
                String[] labels = new String[found.size()];
                for (int i = 0; i < found.size(); i++) {
                    labels[i] = found.get(i)[1] + "  —  " + found.get(i)[0];
                }
                new AlertDialog.Builder(this)
                        .setTitle("Select Your TV")
                        .setItems(labels, (d, which) -> {
                            String chosenIp = found.get(which)[0];
                            hostInput.setText(chosenIp);
                            savePrefs();
                            requestShowPin(chosenIp);
                        })
                        .show();
            });
        });
    }

    private void requestShowPin(String ip) {
        statusText.setText("Asking " + ip + " to show pairing PIN on TV screen...");
        executor.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://" + ip + ":8088/api/show-pin").openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(2500);
                conn.setDoOutput(true);
                conn.getOutputStream().close();
                int code = conn.getResponseCode();
                conn.disconnect();
                runOnUiThread(() -> {
                    if (code < 400) {
                        statusText.setText("Check your TV screen for the 4-digit PIN, enter it, and tap Connect.");
                        pinInput.requestFocus();
                    } else {
                        statusText.setText("TV did not support show-pin; check PIN in Source Deck on TV.");
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> toast("Could not ask TV to show PIN: " + t.getMessage()));
            }
        });
    }

    private static String detectLocalSubnet() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                Enumeration<InetAddress> addrs = iface.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String host = addr.getHostAddress();
                        if (host != null && host.contains(".")) {
                            return host.substring(0, host.lastIndexOf('.') + 1);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private String installedVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null || v.isEmpty() ? "1.5" : v;
        } catch (Throwable t) {
            return "1.5";
        }
    }

    private void checkForUpdates() {
        final String current = installedVersionName();
        updateHeader.setText("APP UPDATES  ·  Installed v" + current + "  ·  Checking...");
        executor.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(GITHUB_LATEST_API).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "SourceDeckMobile");
                InputStream is = conn.getInputStream();
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
                conn.disconnect();

                JSONObject rel = new JSONObject(sb.toString());
                String tag = rel.optString("tag_name", "").trim();
                String latestClean = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                String apkUrl = UPDATE_URL;
                JSONArray assets = rel.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a != null && "source-deck-mobile-release.apk".equals(a.optString("name"))) {
                            apkUrl = a.optString("browser_download_url", UPDATE_URL);
                            break;
                        }
                    }
                }
                final boolean hasUpdate = !latestClean.isEmpty() && compareVersions(latestClean, current) > 0;
                final String finalUrl = apkUrl;
                final String finalTag = tag.isEmpty() ? ("v" + latestClean) : tag;
                runOnUiThread(() -> {
                    latestDownloadUrl = finalUrl;
                    if (hasUpdate) {
                        updateHeader.setText("UPDATE AVAILABLE  ·  " + finalTag + " (installed v" + current + ")");
                        updateHeader.setTextColor(0xFF60A5FA);
                        downloadUpdateBtn.setText("Download " + finalTag);
                        downloadUpdateBtn.setBackground(makeRounded(ACCENT_ON, ACCENT, 12));
                        downloadUpdateBtn.setTextColor(0xFFFFFFFF);
                    } else {
                        updateHeader.setText("APP UPDATES  ·  Up to date (v" + current + ")");
                        updateHeader.setTextColor(TEXT_SUB);
                        downloadUpdateBtn.setText("Check for Update");
                        downloadUpdateBtn.setBackground(makeRounded(CARD, BORDER, 12));
                        downloadUpdateBtn.setTextColor(TEXT_MAIN);
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    updateHeader.setText("APP UPDATES  ·  v" + current + " (check failed)");
                    downloadUpdateBtn.setText("Check for Update");
                });
            }
        });
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Throwable t) {
            return 0;
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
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

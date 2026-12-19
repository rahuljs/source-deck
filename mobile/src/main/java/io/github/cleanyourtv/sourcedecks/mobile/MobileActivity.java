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
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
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
 * Source Deck Remote v1.8:
 * Collapsible connection pill, pinned 3-tab bottom bar (Sources / Remote / TV),
 * tactile haptic D-pad, live volume slider, RAM/storage usage bars, multi-TV chips,
 * Wi-Fi scanner + on-screen PIN trigger, and live GitHub update checker.
 */
public final class MobileActivity extends Activity {
    private static final int BG = 0xFF0B0F17;
    private static final int SURFACE = 0xFF101622;
    private static final int CARD = 0xFF151C28;
    private static final int CARD_ELEV = 0xFF1E293B;
    private static final int ACCENT = 0xFF3B82F6;
    private static final int ACCENT_ON = 0xFF1D4ED8;
    private static final int OK_GREEN = 0xFF22C55E;
    private static final int WARN_AMBER = 0xFFF59E0B;
    private static final int DANGER = 0xFF7F1D1D;
    private static final int DANGER_BORDER = 0xFFEF4444;
    private static final int BORDER = 0xFF263244;
    private static final int TEXT_MAIN = 0xFFF1F5F9;
    private static final int TEXT_SUB = 0xFF94A3B8;

    private static final int TAB_SOURCES = 0;
    private static final int TAB_REMOTE = 1;
    private static final int TAB_TV = 2;

    private static final String DEFAULT_PORT_STR = "8088";
    private static final String GITHUB_LATEST_API = "https://api.github.com/repos/rahuljs/source-deck/releases/latest";
    private static final String UPDATE_URL = "https://github.com/rahuljs/source-deck/releases/latest/download/source-deck-mobile-release.apk";
    private static final String RELEASES_URL = "https://github.com/rahuljs/source-deck/releases/latest";

    private static final String PREFS = "sd_mobile_prefs";
    private static final String KEY_HOST = "tv_host";
    private static final String KEY_PIN = "tv_pin";
    private static final String KEY_DEVICES = "saved_devices_json";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private AtvRemoteClient atvClient;

    private TextView connPillText;
    private View connDot;
    private LinearLayout pairDrawer;
    private LinearLayout savedChipsRow;
    private EditText hostInput;
    private EditText pinInput;
    private Button updateBannerBtn;
    private LinearLayout bodyContainer;
    private Button tabSourcesBtn;
    private Button tabRemoteBtn;
    private Button tabTvBtn;

    private JSONObject lastStatus;
    private int activeTab = TAB_SOURCES;
    private boolean pairExpanded = true;
    private boolean isConnected = false;
    private String latestTag = "";
    private String latestDownloadUrl = UPDATE_URL;
    private boolean hasUpdateAvailable = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        atvClient = new AtvRemoteClient(this);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG);

        // Top compact header with collapsible connection pill
        LinearLayout topArea = new LinearLayout(this);
        topArea.setOrientation(LinearLayout.VERTICAL);
        topArea.setBackgroundColor(SURFACE);
        topArea.setPadding(dp(16), dp(14), dp(16), dp(12));

        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.setPadding(dp(14), dp(10), dp(14), dp(10));
        pillRow.setBackground(makeRounded(CARD, BORDER, 24));
        pillRow.setOnClickListener(v -> {
            haptic(v);
            pairExpanded = !pairExpanded;
            pairDrawer.setVisibility(pairExpanded ? View.VISIBLE : View.GONE);
            updateConnPill();
        });

        connDot = new View(this);
        connDot.setBackground(makeOval(0xFF64748B));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(9), dp(9));
        dLp.rightMargin = dp(10);
        pillRow.addView(connDot, dLp);

        connPillText = makeText("Source Deck  ·  Tap to connect", 13, TEXT_MAIN, true);
        pillRow.addView(connPillText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topArea.addView(pillRow);

        // Floating update banner (hidden until a newer GitHub release is found)
        updateBannerBtn = makeStyledButton("", ACCENT_ON, ACCENT, 0xFFFFFFFF);
        updateBannerBtn.setVisibility(View.GONE);
        updateBannerBtn.setOnClickListener(v -> openUrl(latestDownloadUrl));
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        ubLp.topMargin = dp(8);
        topArea.addView(updateBannerBtn, ubLp);

        // Expandable pairing drawer
        pairDrawer = new LinearLayout(this);
        pairDrawer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = dp(10);

        savedChipsRow = new LinearLayout(this);
        savedChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        pairDrawer.addView(savedChipsRow);

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = dp(6);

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
        pairDrawer.addView(fields, fLp);

        LinearLayout pBtns = new LinearLayout(this);
        pBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.topMargin = dp(8);

        Button connectBtn = makeButton("Connect", true);
        connectBtn.setOnClickListener(v -> {
            haptic(v);
            savePrefs();
            fetchStatus(true);
        });
        Button scanBtn = makeButton("Scan Wi-Fi", false);
        scanBtn.setOnClickListener(v -> {
            haptic(v);
            scanNetworkForTvs();
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        c1.rightMargin = dp(8);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        pBtns.addView(connectBtn, c1);
        pBtns.addView(scanBtn, c2);
        pairDrawer.addView(pBtns, pbLp);

        topArea.addView(pairDrawer, pdLp);
        shell.addView(topArea);

        // Main scrolling content area
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        bodyContainer = new LinearLayout(this);
        bodyContainer.setOrientation(LinearLayout.VERTICAL);
        bodyContainer.setPadding(dp(16), dp(14), dp(16), dp(22));
        scroll.addView(bodyContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Pinned 3-tab bottom navigation bar
        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(SURFACE);
        navBar.setPadding(dp(12), dp(8), dp(12), dp(10));

        tabSourcesBtn = makeButton("Sources", true);
        tabSourcesBtn.setOnClickListener(v -> selectTab(TAB_SOURCES, v));
        tabRemoteBtn = makeButton("Remote", false);
        tabRemoteBtn.setOnClickListener(v -> selectTab(TAB_REMOTE, v));
        tabTvBtn = makeButton("TV", false);
        tabTvBtn.setOnClickListener(v -> selectTab(TAB_TV, v));

        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        n1.rightMargin = dp(8);
        LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        n2.rightMargin = dp(8);
        LinearLayout.LayoutParams n3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        navBar.addView(tabSourcesBtn, n1);
        navBar.addView(tabRemoteBtn, n2);
        navBar.addView(tabTvBtn, n3);
        shell.addView(navBar);

        setContentView(shell);
        renderSavedChips();
        updateTabButtons();
        checkForUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!getHost().isEmpty() && getPin().length() == 4) {
            fetchStatus(false);
        } else {
            renderActiveTab();
        }
    }

    @Override
    protected void onDestroy() {
        if (atvClient != null) atvClient.shutdown();
        executor.shutdownNow();
        super.onDestroy();
    }

    private void selectTab(int tab, View source) {
        haptic(source);
        activeTab = tab;
        updateTabButtons();
        renderActiveTab();
    }

    private void updateTabButtons() {
        styleTab(tabSourcesBtn, activeTab == TAB_SOURCES);
        styleTab(tabRemoteBtn, activeTab == TAB_REMOTE);
        styleTab(tabTvBtn, activeTab == TAB_TV);
    }

    private void styleTab(Button b, boolean active) {
        b.setBackground(makeRounded(active ? ACCENT_ON : CARD, active ? ACCENT : BORDER, 12));
        b.setTextColor(active ? 0xFFFFFFFF : TEXT_SUB);
    }

    private void updateConnPill() {
        String arrow = pairExpanded ? "  ▴" : "  ▾";
        if (isConnected && lastStatus != null) {
            String dev = lastStatus.optString("device", "TV");
            connDot.setBackground(makeOval(OK_GREEN));
            connPillText.setText(dev + "  ·  " + getHost() + arrow);
        } else {
            connDot.setBackground(makeOval(getHost().isEmpty() ? 0xFF64748B : DANGER_BORDER));
            connPillText.setText((getHost().isEmpty() ? "Tap to pair TV" : "Offline  ·  " + getHost()) + arrow);
        }
    }

    private void savePrefs() {
        prefs.edit()
                .putString(KEY_HOST, getHost())
                .putString(KEY_PIN, getPin())
                .apply();
    }

    private void rememberDevice(String ip, String name, String pin) {
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_DEVICES, "[]"));
            JSONArray next = new JSONArray();
            JSONObject self = new JSONObject().put("ip", ip).put("name", name).put("pin", pin);
            next.put(self);
            for (int i = 0; i < arr.length() && next.length() < 4; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && !ip.equals(o.optString("ip"))) {
                    next.put(o);
                }
            }
            prefs.edit().putString(KEY_DEVICES, next.toString()).apply();
            renderSavedChips();
        } catch (Throwable ignored) {}
    }

    private void renderSavedChips() {
        savedChipsRow.removeAllViews();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_DEVICES, "[]"));
            if (arr.length() == 0) {
                savedChipsRow.setVisibility(View.GONE);
                return;
            }
            savedChipsRow.setVisibility(View.VISIBLE);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String ip = o.optString("ip");
                String name = o.optString("name", ip);
                String pin = o.optString("pin", "");
                boolean current = ip.equals(getHost());
                TextView chip = makeText(name, 12, current ? 0xFFFFFFFF : TEXT_MAIN, true);
                chip.setPadding(dp(12), dp(6), dp(12), dp(6));
                chip.setBackground(makeRounded(current ? ACCENT_ON : CARD_ELEV, current ? ACCENT : BORDER, 16));
                chip.setOnClickListener(v -> {
                    haptic(v);
                    hostInput.setText(ip);
                    if (pin.length() == 4) pinInput.setText(pin);
                    savePrefs();
                    renderSavedChips();
                    fetchStatus(true);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(6);
                lp.bottomMargin = dp(4);
                savedChipsRow.addView(chip, lp);
            }
        } catch (Throwable ignored) {
            savedChipsRow.setVisibility(View.GONE);
        }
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

    private void fetchStatus(boolean collapseOnSuccess) {
        String host = getHost();
        String pin = getPin();
        if (host.isEmpty() || pin.length() != 4) {
            isConnected = false;
            pairExpanded = true;
            pairDrawer.setVisibility(View.VISIBLE);
            updateConnPill();
            return;
        }
        String url = baseUrl() + "/api/status";
        executor.execute(() -> {
            try {
                JSONObject json = request("GET", url, pin, null);
                runOnUiThread(() -> {
                    lastStatus = json;
                    isConnected = true;
                    rememberDevice(host, json.optString("device", host), pin);
                    if (collapseOnSuccess || pairExpanded) {
                        pairExpanded = false;
                        pairDrawer.setVisibility(View.GONE);
                    }
                    if (atvClient.isPairedFor(host) && !atvClient.isConnectedTo(host)) {
                        atvClient.connectRemote(host, (ok, msg) -> runOnUiThread(() -> {
                            if (activeTab == TAB_REMOTE) renderRemoteTab(lastStatus);
                        }));
                    }
                    updateConnPill();
                    renderActiveTab();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    isConnected = false;
                    updateConnPill();
                    if (collapseOnSuccess) toast("Could not connect: " + t.getMessage());
                    renderActiveTab();
                });
            }
        });
    }

    private void renderActiveTab() {
        if (activeTab == TAB_SOURCES) {
            renderSourcesTab(lastStatus);
        } else if (activeTab == TAB_REMOTE) {
            renderRemoteTab(lastStatus);
        } else {
            renderTvTab(lastStatus);
        }
    }

    private void renderSourcesTab(JSONObject root) {
        bodyContainer.removeAllViews();

        // Quick hero action: Swap Last 2
        Button swapHero = makeButton("⇄  Swap Last 2 Inputs", true);
        swapHero.setOnClickListener(v -> {
            haptic(v);
            postAction("/api/swap", new JSONObject(), "Swapped input", false);
        });
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        shLp.bottomMargin = dp(12);
        bodyContainer.addView(swapHero, shLp);

        if (root == null) {
            bodyContainer.addView(makeText("Tap the top pill to connect or Scan Wi-Fi.", 14, TEXT_SUB, false));
            return;
        }

        JSONArray rawPorts = root.optJSONArray("ports");
        if (rawPorts == null || rawPorts.length() == 0) {
            bodyContainer.addView(makeText("No inputs reported by TV.", 14, TEXT_SUB, false));
            return;
        }

        // Connected-first sort
        List<JSONObject> connected = new ArrayList<>();
        List<JSONObject> others = new ArrayList<>();
        for (int i = 0; i < rawPorts.length(); i++) {
            JSONObject p = rawPorts.optJSONObject(i);
            if (p == null) continue;
            if (p.optInt("state", -1) == 0 && !p.optBoolean("hidden", false)) {
                connected.add(p);
            } else {
                others.add(p);
            }
        }

        if (!connected.isEmpty()) {
            bodyContainer.addView(makeSection("ACTIVE & CONNECTED"));
            for (JSONObject p : connected) {
                bodyContainer.addView(buildSourceCard(p, true));
            }
        }
        if (!others.isEmpty()) {
            bodyContainer.addView(makeSection("STANDBY & OTHER INPUTS"));
            for (JSONObject p : others) {
                bodyContainer.addView(buildSourceCard(p, false));
            }
        }
    }

    private View buildSourceCard(JSONObject p, boolean active) {
        String id = p.optString("id");
        String label = p.optString("label", id);
        String badge = p.optString("badge", "IN");
        int state = p.optInt("state", -1);
        String stateLabel = p.optString("stateLabel", "Ready");
        boolean hidden = p.optBoolean("hidden", false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(active ? 16 : 13), dp(16), dp(active ? 16 : 13));
        row.setBackground(makeRounded(CARD, active ? 0xFF1F4D34 : BORDER, 14));
        row.setAlpha(hidden ? 0.5f : (active ? 1f : 0.85f));

        View dot = new View(this);
        dot.setBackground(makeOval(state == 0 ? OK_GREEN : (state == 1 ? WARN_AMBER : 0xFF64748B)));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(12);
        row.addView(dot, dotLp);

        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.addView(makeText(label, active ? 18 : 16, TEXT_MAIN, true));
        textBox.addView(makeText(badge + "  ·  " + stateLabel + (hidden ? "  ·  Hidden" : ""), 12, TEXT_SUB, false));
        row.addView(textBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(makeText("Switch ›", 13, active ? 0xFF86EFAC : 0xFF93C5FD, true));
        row.setOnClickListener(v -> {
            haptic(v);
            try {
                postAction("/api/switch", new JSONObject().put("id", id), "Switched to " + label, false);
            } catch (Exception ignored) {}
        });

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(10);
        row.setLayoutParams(rowLp);
        return row;
    }

    private void renderRemoteTab(JSONObject root) {
        bodyContainer.removeAllViews();

        int vol = root == null ? 0 : Math.max(0, root.optInt("volume", 0));
        int maxVol = root == null ? 15 : Math.max(1, root.optInt("maxVolume", 15));
        boolean muted = root != null && root.optBoolean("muted", false);
        boolean helperOn = root != null && root.optBoolean("remoteHelperEnabled", false);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(18));
        card.setBackground(makeRounded(CARD, BORDER, 20));

        // Top utility row: Power | Sleep | Mute (with confirm guard so TV doesn't shut off accidentally)
        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pwrBtn = makeStyledButton("⏻ Power", DANGER, DANGER_BORDER, 0xFFFFFFFF);
        pwrBtn.setOnClickListener(v -> confirmKey("Power menu", "Open TV power menu?", "power", v));
        Button sleepBtn = makeButton("Sleep", false);
        sleepBtn.setOnClickListener(v -> confirmKey("Sleep TV", "Put TV to standby? You'll need the physical remote to turn it back on.", "sleep", v));
        Button muteBtn = makeButton(muted ? "Unmute" : "Mute", muted);
        muteBtn.setOnClickListener(v -> sendVolume("mute", v));

        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        u1.rightMargin = dp(8);
        LinearLayout.LayoutParams u2 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        u2.rightMargin = dp(8);
        LinearLayout.LayoutParams u3 = new LinearLayout.LayoutParams(0, dp(48), 1f);
        utilRow.addView(pwrBtn, u1);
        utilRow.addView(sleepBtn, u2);
        utilRow.addView(muteBtn, u3);
        card.addView(utilRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Android TV Remote v2 status / pairing button for system-wide D-pad
        String host = getHost();
        boolean atvReady = atvClient != null && atvClient.isConnectedTo(host);
        boolean atvPaired = atvClient != null && atvClient.isPairedFor(host);
        Button atvBtn = makeStyledButton(
                atvReady ? "● System-wide D-Pad Ready"
                        : (atvPaired ? "Reconnect System D-Pad" : "Pair D-Pad (Works in All Apps)"),
                atvReady ? 0xFF14532D : CARD_ELEV,
                atvReady ? OK_GREEN : ACCENT,
                atvReady ? 0xFFDCFCE7 : 0xFF93C5FD);
        atvBtn.setOnClickListener(v -> {
            haptic(v);
            if (host.isEmpty()) {
                toast("Connect to your TV first.");
                return;
            }
            if (atvPaired && !atvReady) {
                atvClient.connectRemote(host, (ok, msg) -> runOnUiThread(() -> {
                    toast(ok ? "System-wide D-Pad connected!" : msg);
                    if (activeTab == TAB_REMOTE) renderRemoteTab(lastStatus);
                }));
            } else {
                startAtvPairingFlow(host);
            }
        });
        LinearLayout.LayoutParams atvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        atvLp.topMargin = dp(10);
        card.addView(atvBtn, atvLp);

        // Circular tactile D-pad
        LinearLayout dpadRing = new LinearLayout(this);
        dpadRing.setOrientation(LinearLayout.VERTICAL);
        dpadRing.setGravity(Gravity.CENTER);
        dpadRing.setPadding(dp(18), dp(18), dp(18), dp(18));
        dpadRing.setBackground(makeRounded(0xFF0F172A, BORDER, 130));
        LinearLayout.LayoutParams ringLp = new LinearLayout.LayoutParams(dp(250), dp(250));
        ringLp.topMargin = dp(18);
        ringLp.bottomMargin = dp(18);

        Button upBtn = makeDpadButton("▲", false);
        upBtn.setOnClickListener(v -> sendKey("up", "Up", v));
        dpadRing.addView(upBtn, new LinearLayout.LayoutParams(dp(70), dp(58)));

        LinearLayout midRow = new LinearLayout(this);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        midLp.topMargin = dp(8);
        midLp.bottomMargin = dp(8);

        Button leftBtn = makeDpadButton("◀", false);
        leftBtn.setOnClickListener(v -> sendKey("left", "Left", v));
        Button okBtn = makeDpadButton("OK", true);
        okBtn.setOnClickListener(v -> sendKey("ok", "OK", v));
        Button rightBtn = makeDpadButton("▶", false);
        rightBtn.setOnClickListener(v -> sendKey("right", "Right", v));

        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(60), dp(64));
        dl.rightMargin = dp(8);
        LinearLayout.LayoutParams dok = new LinearLayout.LayoutParams(dp(78), dp(78));
        dok.rightMargin = dp(8);
        LinearLayout.LayoutParams dr = new LinearLayout.LayoutParams(dp(60), dp(64));
        midRow.addView(leftBtn, dl);
        midRow.addView(okBtn, dok);
        midRow.addView(rightBtn, dr);
        dpadRing.addView(midRow, midLp);

        Button downBtn = makeDpadButton("▼", false);
        downBtn.setOnClickListener(v -> sendKey("down", "Down", v));
        dpadRing.addView(downBtn, new LinearLayout.LayoutParams(dp(70), dp(58)));

        card.addView(dpadRing, ringLp);

        // Nav row: Back | Home | Menu | Recents
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        Button backBtn = makeButton("← Back", false);
        backBtn.setOnClickListener(v -> sendKey("back", "Back", v));
        Button homeBtn = makeButton("⌂ Home", false);
        homeBtn.setOnClickListener(v -> sendKey("home", "Home", v));
        Button menuBtn = makeButton("☰ Menu", false);
        menuBtn.setOnClickListener(v -> sendKey("menu", "Menu", v));
        Button recBtn = makeButton("Recents", false);
        recBtn.setOnClickListener(v -> sendKey("recents", "Recents", v));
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
        card.addView(navRow, navLp);

        // Volume row + live SeekBar slider
        TextView volLabel = makeText(muted ? "VOLUME  ·  MUTED" : "VOLUME  ·  " + vol + " / " + maxVol, 12, TEXT_SUB, true);
        LinearLayout.LayoutParams vlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlLp.bottomMargin = dp(4);
        card.addView(volLabel, vlLp);

        SeekBar slider = new SeekBar(this);
        slider.setMax(maxVol);
        slider.setProgress(vol);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) volLabel.setText("VOLUME  ·  " + progress + " / " + maxVol);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                try {
                    postAction("/api/volume",
                            new JSONObject().put("action", "set").put("value", seekBar.getProgress()),
                            "Volume set", true);
                } catch (Exception ignored) {}
            }
        });
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slLp.bottomMargin = dp(8);
        card.addView(slider, slLp);

        LinearLayout volBtns = new LinearLayout(this);
        volBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button vDown = makeButton("Vol −", false);
        vDown.setOnClickListener(v -> sendVolume("down", v));
        Button vUp = makeButton("Vol +", false);
        vUp.setOnClickListener(v -> sendVolume("up", v));
        LinearLayout.LayoutParams vb1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        vb1.rightMargin = dp(8);
        LinearLayout.LayoutParams vb2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        volBtns.addView(vDown, vb1);
        volBtns.addView(vUp, vb2);
        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vbLp.bottomMargin = dp(12);
        card.addView(volBtns, vbLp);

        // Media row
        LinearLayout mediaRow = new LinearLayout(this);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        Button prevBtn = makeButton("⏮ Prev", false);
        prevBtn.setOnClickListener(v -> sendKey("media_prev", "Previous", v));
        Button playBtn = makeButton("⏯ Play/Pause", true);
        playBtn.setOnClickListener(v -> sendKey("media_play_pause", "Play/Pause", v));
        Button nextBtn = makeButton("Next ⏭", false);
        nextBtn.setOnClickListener(v -> sendKey("media_next", "Next", v));
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        m1.rightMargin = dp(8);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, dp(46), 1.3f);
        m2.rightMargin = dp(8);
        LinearLayout.LayoutParams m3 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        mediaRow.addView(prevBtn, m1);
        mediaRow.addView(playBtn, m2);
        mediaRow.addView(nextBtn, m3);
        card.addView(mediaRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!helperOn && root != null) {
            TextView hint = makeText("Tip: Enable Source Deck in TV Accessibility settings for Back, Recents & Power.", 11, WARN_AMBER, false);
            hint.setPadding(0, dp(10), 0, 0);
            hint.setGravity(Gravity.CENTER);
            card.addView(hint);
        }

        bodyContainer.addView(card);
    }

    private void renderTvTab(JSONObject root) {
        bodyContainer.removeAllViews();

        if (root != null) {
            // TV Health bars
            long ramAvail = root.optLong("ramAvailMb", -1);
            long ramTotal = root.optLong("ramTotalMb", -1);
            long stoAvail = root.optLong("storageAvailMb", -1);
            long stoTotal = root.optLong("storageTotalMb", -1);

            bodyContainer.addView(makeSection("TV CLEANUP & HEALTH"));
            LinearLayout healthCard = new LinearLayout(this);
            healthCard.setOrientation(LinearLayout.VERTICAL);
            healthCard.setPadding(dp(14), dp(14), dp(14), dp(14));
            healthCard.setBackground(makeRounded(CARD, BORDER, 14));

            if (ramAvail >= 0 && ramTotal > 0) {
                long ramUsed = Math.max(0, ramTotal - ramAvail);
                healthCard.addView(makeUsageBar("RAM", ramUsed + " / " + ramTotal + " MB used", (int) (ramUsed * 100 / ramTotal)));
            }
            if (stoAvail >= 0 && stoTotal > 0) {
                long stoUsed = Math.max(0, stoTotal - stoAvail);
                String stoLabel = String.format("%.1f / %.1f GB used", stoUsed / 1024.0, stoTotal / 1024.0);
                healthCard.addView(makeUsageBar("Storage", stoLabel, (int) (stoUsed * 100 / stoTotal)));
            }

            LinearLayout cleanBtns = new LinearLayout(this);
            cleanBtns.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cbLp.topMargin = dp(8);
            Button boostBtn = makeButton("RAM Boost", true);
            boostBtn.setOnClickListener(v -> {
                haptic(v);
                sendSettings("ram_boost", "Opened RAM Boost");
            });
            Button cleanBtn = makeButton("Clean Storage", false);
            cleanBtn.setOnClickListener(v -> {
                haptic(v);
                sendSettings("clean_disk", "Opened Disk Cleanup");
            });
            Button mgrBtn = makeButton("Manager", false);
            mgrBtn.setOnClickListener(v -> {
                haptic(v);
                sendSettings("tv_manager", "Opened TV Manager");
            });
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            b1.rightMargin = dp(6);
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            b2.rightMargin = dp(6);
            LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, dp(44), 0.9f);
            cleanBtns.addView(boostBtn, b1);
            cleanBtns.addView(cleanBtn, b2);
            cleanBtns.addView(mgrBtn, b3);
            healthCard.addView(cleanBtns, cbLp);
            bodyContainer.addView(healthCard);

            // HDMI-CEC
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

            // TV Modes & Settings
            bodyContainer.addView(makeSection("NATIVE TV SETTINGS"));
            LinearLayout sRow = new LinearLayout(this);
            sRow.setOrientation(LinearLayout.HORIZONTAL);
            Button pic = makeButton("Picture", false);
            pic.setOnClickListener(v -> sendSettings("picture", "Opened Picture settings"));
            Button snd = makeButton("Sound", false);
            snd.setOnClickListener(v -> sendSettings("sound", "Opened Sound settings"));
            Button tv = makeButton("TV Settings", false);
            tv.setOnClickListener(v -> sendSettings("tv", "Opened TV Settings"));
            LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            s1.rightMargin = dp(8);
            LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            s2.rightMargin = dp(8);
            LinearLayout.LayoutParams s3 = new LinearLayout.LayoutParams(0, dp(44), 1f);
            sRow.addView(pic, s1);
            sRow.addView(snd, s2);
            sRow.addView(tv, s3);
            bodyContainer.addView(sRow);
        } else {
            bodyContainer.addView(makeText("Connect to a TV to view health, CEC, and audio settings.", 14, TEXT_SUB, false));
        }

        // App Updates
        String cur = installedVersionName();
        bodyContainer.addView(makeSection(hasUpdateAvailable
                ? "APP UPDATES  ·  " + latestTag + " AVAILABLE (installed v" + cur + ")"
                : "APP UPDATES  ·  v" + cur));
        LinearLayout uRow = new LinearLayout(this);
        uRow.setOrientation(LinearLayout.HORIZONTAL);
        Button uBtn = makeButton(hasUpdateAvailable ? "Download " + latestTag : "Check for Update", hasUpdateAvailable);
        uBtn.setOnClickListener(v -> {
            haptic(v);
            if (hasUpdateAvailable) openUrl(latestDownloadUrl);
            else checkForUpdates();
        });
        Button rBtn = makeButton("All Releases", false);
        rBtn.setOnClickListener(v -> openUrl(RELEASES_URL));
        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, dp(44), 1.3f);
        u1.rightMargin = dp(8);
        LinearLayout.LayoutParams u2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        uRow.addView(uBtn, u1);
        uRow.addView(rBtn, u2);
        bodyContainer.addView(uRow);
    }

    private View makeUsageBar(String name, String valueText, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        int color = clamped >= 90 ? DANGER_BORDER : (clamped >= 75 ? WARN_AMBER : ACCENT);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        wrap.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(makeText(name, 13, TEXT_MAIN, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(makeText(valueText + " (" + clamped + "%)", 12, TEXT_SUB, false));
        wrap.addView(top);

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(makeRounded(0xFF0F172A, BORDER, 4));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        tLp.topMargin = dp(5);

        View fill = new View(this);
        fill.setBackground(makeRounded(color, color, 4));
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, clamped)));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, 100 - clamped)));
        wrap.addView(track, tLp);
        return wrap;
    }

    private void addTogglePair(String l1, String k1, boolean v1, String l2, String k2, boolean v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button b1 = makeButton(l1 + ": " + (v1 ? "ON" : "OFF"), v1);
        b1.setOnClickListener(v -> {
            haptic(v);
            sendCec(k1, v1 ? 0 : 1, l1 + (v1 ? " OFF" : " ON"));
        });
        Button b2 = makeButton(l2 + ": " + (v2 ? "ON" : "OFF"), v2);
        b2.setOnClickListener(v -> {
            haptic(v);
            sendCec(k2, v2 ? 0 : 1, l2 + (v2 ? " OFF" : " ON"));
        });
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
        b1.setOnClickListener(v -> {
            haptic(v);
            sendAudio(k1, "Audio: " + l1);
        });
        Button b2 = makeButton(l2, v2);
        b2.setOnClickListener(v -> {
            haptic(v);
            sendAudio(k2, "Audio: " + l2);
        });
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

    private void sendVolume(String action, View v) {
        haptic(v);
        try {
            postAction("/api/volume", new JSONObject().put("action", action), action, true);
        } catch (Exception ignored) {}
    }

    private void confirmKey(String title, String message, String action, View v) {
        haptic(v);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Yes", (d, w) -> sendKey(action, title, v))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startAtvPairingFlow(String host) {
        toast("Requesting pairing code on TV...");
        atvClient.startPairing(host, (ok, msg) -> runOnUiThread(() -> {
            if (!ok) {
                new AlertDialog.Builder(this)
                        .setTitle("Pairing Error")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }
            final EditText codeInput = new EditText(this);
            codeInput.setHint("6-character code (e.g. A1B2C3)");
            codeInput.setSingleLine(true);
            codeInput.setAllCaps(true);
            codeInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
            new AlertDialog.Builder(this)
                    .setTitle("Enter TV Pairing Code")
                    .setMessage("Look at your TV screen and enter the 6-character code shown by Android TV Remote:")
                    .setView(codeInput)
                    .setPositiveButton("Pair", (d, w) -> {
                        String code = codeInput.getText().toString().trim();
                        atvClient.submitPairingCode(host, code, (ok2, msg2) -> runOnUiThread(() -> {
                            toast(msg2);
                            if (activeTab == TAB_REMOTE) renderRemoteTab(lastStatus);
                        }));
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }));
    }

    private void sendKey(String action, String okMsg, View v) {
        haptic(v);
        String host = getHost();
        int atvKeyCode = mapAtvKeyCode(action);
        if (atvKeyCode != 0 && atvClient != null && atvClient.isConnectedTo(host)) {
            atvClient.sendKey(host, atvKeyCode, (ok, err) -> {
                if (!ok) runOnUiThread(() -> toast(err));
            });
            return;
        }
        try {
            postAction("/api/key", new JSONObject().put("action", action), okMsg, true);
        } catch (Exception ignored) {}
    }

    private static int mapAtvKeyCode(String action) {
        switch (action) {
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok": return KeyEvent.KEYCODE_DPAD_CENTER;
            case "back": return KeyEvent.KEYCODE_BACK;
            case "home": return KeyEvent.KEYCODE_HOME;
            case "menu": return KeyEvent.KEYCODE_MENU;
            case "recents": return KeyEvent.KEYCODE_APP_SWITCH;
            case "media_play_pause": return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            case "media_prev": return KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            case "media_next": return KeyEvent.KEYCODE_MEDIA_NEXT;
            case "power": return KeyEvent.KEYCODE_POWER;
            case "sleep": return KeyEvent.KEYCODE_SLEEP;
            default: return 0;
        }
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
                            fetchStatus(false);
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
        if (activeTab == TAB_REMOTE) {
            renderRemoteTab(lastStatus);
        }
    }

    private void scanNetworkForTvs() {
        String subnet = detectLocalSubnet();
        if (subnet == null) {
            toast("Connect to Wi-Fi first.");
            return;
        }
        connPillText.setText("Scanning " + subnet + "0/24...");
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
                            found.add(new String[]{ip, json.optString("device", "Source Deck TV")});
                        }
                    } catch (Throwable ignored) {}
                });
            }
            pool.shutdown();
            try {
                pool.awaitTermination(8, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}

            runOnUiThread(() -> {
                updateConnPill();
                if (found.isEmpty()) {
                    toast("No Source Deck TV found on Wi-Fi.");
                    return;
                }
                String[] labels = new String[found.size()];
                for (int i = 0; i < found.size(); i++) {
                    labels[i] = found.get(i)[1] + "  —  " + found.get(i)[0];
                }
                new AlertDialog.Builder(this)
                        .setTitle("Select Your TV")
                        .setItems(labels, (d, which) -> {
                            String ip = found.get(which)[0];
                            hostInput.setText(ip);
                            savePrefs();
                            requestShowPin(ip);
                        })
                        .show();
            });
        });
    }

    private void requestShowPin(String ip) {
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
                        toast("Enter the 4-digit PIN shown on your TV screen.");
                        pinInput.requestFocus();
                    }
                });
            } catch (Throwable ignored) {}
        });
    }

    private void checkForUpdates() {
        final String current = installedVersionName();
        executor.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(GITHUB_LATEST_API).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "SourceDeckMobile");
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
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
                final boolean update = !latestClean.isEmpty() && compareVersions(latestClean, current) > 0;
                final String finalUrl = apkUrl;
                final String finalTag = tag.isEmpty() ? ("v" + latestClean) : tag;
                runOnUiThread(() -> {
                    hasUpdateAvailable = update;
                    latestTag = finalTag;
                    latestDownloadUrl = finalUrl;
                    if (update) {
                        updateBannerBtn.setText("Update " + finalTag + " available  ·  Tap to download");
                        updateBannerBtn.setVisibility(View.VISIBLE);
                    } else {
                        updateBannerBtn.setVisibility(View.GONE);
                    }
                    if (activeTab == TAB_TV) renderTvTab(lastStatus);
                });
            } catch (Throwable ignored) {}
        });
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
        if (code == 401) throw new IllegalStateException("Invalid 4-digit PIN");
        String text = sb.toString();
        return text.isEmpty() ? new JSONObject().put("ok", code < 400) : new JSONObject(text);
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
            return v == null || v.isEmpty() ? "1.8" : v;
        } catch (Throwable t) {
            return "1.8";
        }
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

    private void haptic(View v) {
        if (v != null) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private Button makeButton(String text, boolean active) {
        return makeStyledButton(text, active ? ACCENT_ON : CARD, active ? ACCENT : BORDER, active ? 0xFFFFFFFF : TEXT_MAIN);
    }

    private Button makeDpadButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 17 : 20);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeRounded(primary ? ACCENT_ON : CARD_ELEV, primary ? ACCENT : 0xFF334155, primary ? 40 : 18));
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
        TextView tv = makeText(text, 11, TEXT_SUB, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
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

    private GradientDrawable makeOval(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            toast("No browser found.");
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

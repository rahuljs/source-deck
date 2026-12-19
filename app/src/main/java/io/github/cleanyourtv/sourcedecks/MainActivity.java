package io.github.cleanyourtv.sourcedecks;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Source Deck: clean D-pad HDMI input switcher, CEC/ARC control panel, audio output selector,
 * DroidLogic picture/sound shortcuts, and diagnostics drawer for Mi TV & Android TV.
 */
public final class MainActivity extends Activity {
    private static final int BG = 0xFF0B0F17;
    private static final int CARD = 0xFF151C28;
    private static final int CARD_FOCUSED = 0xFF1E293B;
    private static final int ACCENT = 0xFF3B82F6;
    private static final int ACCENT_ON = 0xFF1D4ED8;
    private static final int BORDER = 0xFF263244;
    private static final int TEXT_MAIN = 0xFFF1F5F9;
    private static final int TEXT_SUB = 0xFF94A3B8;

    private TvInputManager tvInputManager;
    private PortStore portStore;
    private LinearLayout contentRoot;
    private boolean showHidden = false;
    private boolean showAppInputs = false;
    private boolean showDiagnostics = false;
    private String lastFocusedId = null;

    private final TvInputManager.TvInputCallback inputCallback = new TvInputManager.TvInputCallback() {
        @Override
        public void onInputStateChanged(String inputId, int state) {
            runOnUiThread(MainActivity.this::render);
        }

        @Override
        public void onInputAdded(String inputId) {
            runOnUiThread(MainActivity.this::render);
        }

        @Override
        public void onInputRemoved(String inputId) {
            runOnUiThread(MainActivity.this::render);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tvInputManager = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        SharedPreferences prefs = getSharedPreferences("source_deck_prefs", MODE_PRIVATE);
        portStore = new PortStore(new PrefsStore(prefs));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        contentRoot = new LinearLayout(this);
        contentRoot.setOrientation(LinearLayout.VERTICAL);
        contentRoot.setPadding(dp(40), dp(24), dp(40), dp(32));
        scroll.addView(contentRoot, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        maybeShowPinDialog(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        maybeShowPinDialog(intent);
    }

    private void maybeShowPinDialog(Intent intent) {
        if (intent == null || !intent.getBooleanExtra("show_pin_card", false)) return;
        intent.removeExtra("show_pin_card");
        String pin = RemoteConfig.getOrCreatePin(this);
        String ip = RemoteConfig.getLocalIpv4();
        TextView big = makeText(pin, 44, 0xFF60A5FA, true);
        big.setGravity(Gravity.CENTER);
        big.setPadding(0, dp(16), 0, dp(8));
        new AlertDialog.Builder(this)
                .setTitle("Pair Phone  ·  " + ip + ":" + RemoteConfig.SERVER_PORT)
                .setView(big)
                .setPositiveButton("Done", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (RemoteConfig.isEnabled(this)) {
            startRemoteService();
        }
        if (tvInputManager != null) {
            tvInputManager.registerCallback(inputCallback, new android.os.Handler(getMainLooper()));
        }
        render();
    }

    private void startRemoteService() {
        Intent service = new Intent(this, RemoteServerService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(service);
        } else {
            startService(service);
        }
    }

    @Override
    protected void onPause() {
        if (tvInputManager != null) {
            tvInputManager.unregisterCallback(inputCallback);
        }
        super.onPause();
    }

    private List<PortItem> loadPorts() {
        List<PortItem> items = new ArrayList<>();
        if (tvInputManager == null) {
            return items;
        }
        List<TvInputInfo> infos;
        try {
            infos = tvInputManager.getTvInputList();
        } catch (Throwable t) {
            return items;
        }
        for (TvInputInfo info : infos) {
            if (info == null) continue;
            if (info.getType() == TvInputInfo.TYPE_OTHER) continue;

            CharSequence cs = info.loadCustomLabel(this);
            if (cs == null || cs.length() == 0) {
                cs = info.loadLabel(this);
            }
            String sysLabel = cs == null ? info.getId() : cs.toString().trim();
            int state;
            try {
                state = tvInputManager.getInputState(info.getId());
            } catch (Throwable t) {
                state = -1;
            }
            int hdmiPort = extractHdmiPort(info.getId(), sysLabel);
            boolean passthrough = info.isPassthroughInput();
            String defaultTag = inferDefaultTag(info, sysLabel, hdmiPort);
            String customLabel = portStore.getEffectiveLabel(info.getId(), sysLabel);
            String iconTag = portStore.getIconTag(info.getId(), defaultTag);
            boolean hidden = portStore.isHidden(info.getId());

            items.add(new PortItem(
                    info.getId(),
                    sysLabel,
                    customLabel,
                    info.getType(),
                    state,
                    hdmiPort,
                    info.getParentId(),
                    iconTag,
                    hidden,
                    passthrough));
        }

        Collections.sort(items, Comparator
                .comparingInt((PortItem p) -> p.isHdmi() ? 0 : (p.isPassthrough ? 1 : 2))
                .thenComparingInt(p -> p.hdmiPort > 0 ? p.hdmiPort : 99)
                .thenComparing(p -> p.displayLabel.toLowerCase()));
        return items;
    }

    private void render() {
        contentRoot.removeAllViews();
        List<PortItem> allPorts = loadPorts();
        List<PortItem> visiblePorts = new ArrayList<>();
        List<String> visibleIds = new ArrayList<>();
        int hiddenCount = 0;
        int appInputCount = 0;
        int connectedCount = 0;

        for (PortItem p : allPorts) {
            if (p.state == TvInputManager.INPUT_STATE_CONNECTED) {
                connectedCount++;
            }
            if (p.hidden) {
                hiddenCount++;
                if (!showHidden) continue;
            }
            if (!p.isPassthrough) {
                appInputCount++;
                if (!showAppInputs) continue;
            }
            visiblePorts.add(p);
            visibleIds.add(p.id);
        }

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = makeText("Source Deck", 28, TEXT_MAIN, true);
        TextView subtitle = makeText(
                allPorts.size() + " inputs  ·  " + connectedCount + " connected"
                        + (SettingsBridge.canWriteSecureSettings(this) ? "  ·  CEC ready" : "  ·  Read-only CEC"),
                13, TEXT_SUB, false);
        titleBox.addView(title);
        titleBox.addView(subtitle);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Quick header actions
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        String toggleTargetId = portStore.getQuickToggleTarget(visibleIds);
        if (toggleTargetId != null) {
            String targetName = findLabel(allPorts, toggleTargetId);
            actions.addView(makePill("Swap: " + targetName, false, v -> switchToPort(toggleTargetId, targetName)));
        }
        if (appInputCount > 0) {
            actions.addView(makePill(showAppInputs ? "Hide Apps" : "App Inputs (" + appInputCount + ")",
                    showAppInputs, v -> {
                        showAppInputs = !showAppInputs;
                        render();
                    }));
        }
        if (hiddenCount > 0) {
            actions.addView(makePill(showHidden ? "Hide hidden" : "Show hidden (" + hiddenCount + ")",
                    showHidden, v -> {
                        showHidden = !showHidden;
                        render();
                    }));
        }
        actions.addView(makePill("Diagnostics", showDiagnostics, v -> {
            showDiagnostics = !showDiagnostics;
            render();
        }));
        header.addView(actions);
        contentRoot.addView(header);

        // Section: Inputs
        contentRoot.addView(makeSectionHeader("HDMI & Input Sources   ·   Hold OK or press Menu to rename / hide"));
        if (visiblePorts.isEmpty()) {
            TextView empty = makeText("No TV inputs reported by TvInputManager.", 15, TEXT_SUB, false);
            empty.setPadding(0, dp(10), 0, dp(16));
            contentRoot.addView(empty);
        } else {
            renderPortRows(visiblePorts);
        }

        // Section: HDMI-CEC
        contentRoot.addView(makeSectionHeader("HDMI-CEC Controls"));
        boolean canWrite = SettingsBridge.canWriteSecureSettings(this);
        LinearLayout cecRow = makeFlowRow();
        addTogglePill(cecRow, "CEC Master", SettingsBridge.KEY_CEC_ENABLED, canWrite);
        addTogglePill(cecRow, "Auto Power Off", SettingsBridge.KEY_CEC_AUTO_OFF, canWrite);
        addTogglePill(cecRow, "Auto Wakeup", SettingsBridge.KEY_CEC_AUTO_WAKE, canWrite);
        addTogglePill(cecRow, "System Audio", SettingsBridge.KEY_CEC_SYSTEM_AUDIO, canWrite);
        contentRoot.addView(cecRow);

        // Section: Audio Output
        contentRoot.addView(makeSectionHeader("Audio Output"));
        LinearLayout audioRow = makeFlowRow();
        addAudioPill(audioRow, "TV Speakers", SettingsBridge.KEY_SOUND_SPEAKER, canWrite);
        addAudioPill(audioRow, "HDMI ARC", SettingsBridge.KEY_SOUND_ARC, canWrite);
        addAudioPill(audioRow, "HDMI Out", SettingsBridge.KEY_SOUND_HDMI, canWrite);
        addAudioPill(audioRow, "Bluetooth", SettingsBridge.KEY_SOUND_BT, canWrite);
        contentRoot.addView(audioRow);

        // Section: TV Health & Cleanup
        contentRoot.addView(makeSectionHeader("TV Health & Native Settings"));
        LinearLayout settingsRow = makeFlowRow();
        settingsRow.addView(makePill("RAM Boost", false, v -> {
            if (!SettingsBridge.openRamBoost(this)) {
                toast("TV Manager RAM Boost not found.");
            }
        }));
        settingsRow.addView(makePill("Clean Storage", false, v -> {
            if (!SettingsBridge.openDiskCleanup(this)) {
                toast("TV Manager Disk Cleanup not found.");
            }
        }));
        settingsRow.addView(makePill("TV Manager", false, v -> {
            if (!SettingsBridge.openTvManager(this)) {
                toast("TV Manager not found.");
            }
        }));
        settingsRow.addView(makePill("Picture / HDMI", false, v -> {
            if (!SettingsBridge.openPictureSettings(this)) {
                toast("Picture settings screen not found on this TV.");
            }
        }));
        settingsRow.addView(makePill("Sound Effects", false, v -> {
            if (!SettingsBridge.openSoundSettings(this)) {
                toast("Sound settings screen not found on this TV.");
            }
        }));
        settingsRow.addView(makePill("TV Settings", false, v -> {
            if (!SettingsBridge.openTvSettings(this)) {
                toast("TV Settings not found.");
            }
        }));
        if (!canWrite) {
            settingsRow.addView(makePill("Enable CEC Writes", false, v -> showPermissionDialog()));
        }
        contentRoot.addView(settingsRow);

        // Section: Phone Remote Server
        boolean remoteOn = RemoteConfig.isEnabled(this);
        String ip = RemoteConfig.getLocalIpv4();
        String pin = RemoteConfig.getOrCreatePin(this);
        contentRoot.addView(makeSectionHeader("Phone Remote Server"));
        LinearLayout remoteRow = makeFlowRow();
        remoteRow.addView(makePill(remoteOn ? "Server: ON" : "Server: OFF", remoteOn, v -> {
            boolean next = !remoteOn;
            RemoteConfig.setEnabled(this, next);
            if (next) {
                startRemoteService();
            } else {
                stopService(new Intent(this, RemoteServerService.class));
            }
            render();
        }));
        if (remoteOn) {
            remoteRow.addView(makePill(ip + ":" + RemoteConfig.SERVER_PORT + "  ·  PIN " + pin, false, v ->
                    toast("Open Source Deck Mobile and enter " + ip + " + PIN " + pin)));
            remoteRow.addView(makePill("New PIN", false, v -> {
                RemoteConfig.regeneratePin(this);
                render();
            }));
        }
        contentRoot.addView(remoteRow);

        // Diagnostics drawer
        if (showDiagnostics) {
            renderDiagnostics(allPorts);
        }
    }

    private void renderPortRows(List<PortItem> ports) {
        final int perRow = 4;
        for (int i = 0; i < ports.size(); i += perRow) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(12);
            contentRoot.addView(row, rowLp);

            for (int j = 0; j < perRow; j++) {
                int idx = i + j;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(104), 1f);
                if (j < perRow - 1) lp.rightMargin = dp(12);

                if (idx < ports.size()) {
                    PortItem item = ports.get(idx);
                    View card = buildPortCard(item);
                    row.addView(card, lp);
                    if (item.id.equals(lastFocusedId)) {
                        card.requestFocus();
                    }
                } else {
                    View spacer = new View(this);
                    row.addView(spacer, lp);
                }
            }
        }
    }

    private View buildPortCard(PortItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        card.setFocusable(true);
        card.setClickable(true);
        card.setAlpha(item.hidden ? 0.55f : 1f);
        card.setBackground(makeCardDrawable(false, false));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(item.stateColor());
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(9), dp(9));
        dotLp.rightMargin = dp(8);
        top.addView(dot, dotLp);

        TextView badge = makeText(item.tagBadge(), 11, 0xFF93C5FD, true);
        top.addView(badge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView state = makeText(item.stateLabel(), 11, TEXT_SUB, false);
        top.addView(state);
        card.addView(top);

        TextView label = makeText(item.displayLabel, 19, TEXT_MAIN, true);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(10);
        card.addView(label, labelLp);

        String subText = item.hidden ? "Hidden  ·  " + item.systemLabel : item.systemLabel;
        TextView sub = makeText(subText, 12, TEXT_SUB, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(sub);

        card.setOnFocusChangeListener((v, hasFocus) -> {
            v.setBackground(makeCardDrawable(hasFocus, false));
            v.animate().scaleX(hasFocus ? 1.03f : 1f).scaleY(hasFocus ? 1.03f : 1f).setDuration(110).start();
            if (hasFocus) lastFocusedId = item.id;
        });
        card.setOnClickListener(v -> switchToPort(item.id, item.displayLabel));
        card.setOnLongClickListener(v -> {
            showEditPortDialog(item);
            return true;
        });
        card.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_MENU) {
                showEditPortDialog(item);
                return true;
            }
            return false;
        });
        return card;
    }

    private void addTogglePill(LinearLayout row, String title, String key, boolean canWrite) {
        boolean on = SettingsBridge.readInt(this, key, 0) == 1;
        String label = title + ": " + (on ? "ON" : "OFF");
        row.addView(makePill(label, on, v -> {
            if (!canWrite) {
                showPermissionDialog();
                return;
            }
            boolean ok = SettingsBridge.writeInt(this, key, on ? 0 : 1);
            if (!ok) {
                toast("TV refused to update " + key);
            }
            render();
        }));
    }

    private void addAudioPill(LinearLayout row, String title, String key, boolean canWrite) {
        boolean active = SettingsBridge.readInt(this, key, 0) == 1;
        row.addView(makePill(title, active, v -> {
            if (!canWrite) {
                showPermissionDialog();
                return;
            }
            boolean ok = SettingsBridge.setAudioOutputMode(this, key);
            if (!ok) {
                toast("TV refused to update audio mode.");
            }
            render();
        }));
    }

    private void renderDiagnostics(List<PortItem> ports) {
        contentRoot.addView(makeSectionHeader("Diagnostics"));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(14));
        box.setBackground(makeCardDrawable(false, false));

        StringBuilder sb = new StringBuilder();
        sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append("  |  Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("WRITE_SECURE_SETTINGS: ")
                .append(SettingsBridge.canWriteSecureSettings(this) ? "GRANTED" : "NOT GRANTED").append("\n\n");
        sb.append("TvInputInfo:\n");
        for (PortItem p : ports) {
            sb.append("  • ").append(p.displayLabel)
                    .append(" [").append(p.stateLabel()).append("]")
                    .append("  id=").append(p.id)
                    .append("  type=").append(p.type)
                    .append(p.hdmiPort > 0 ? "  hdmi=" + p.hdmiPort : "")
                    .append("\n");
        }
        sb.append("\nSettings.Global:\n");
        for (Map.Entry<String, String> e : SettingsBridge.snapshot(this).entrySet()) {
            sb.append("  • ").append(e.getKey()).append(" = ").append(e.getValue()).append("\n");
        }

        TextView tv = makeText(sb.toString().trim(), 12, TEXT_MAIN, false);
        tv.setTypeface(Typeface.MONOSPACE);
        box.addView(tv);
        contentRoot.addView(box);
    }

    private void switchToPort(String inputId, String displayLabel) {
        portStore.recordUsed(inputId);
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW, uri);
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (SettingsBridge.openFirstAvailable(this, view)) {
            return;
        }
        Intent typed = new Intent(Intent.ACTION_VIEW);
        typed.setDataAndType(uri, TvContract.Channels.CONTENT_ITEM_TYPE);
        typed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (SettingsBridge.openFirstAvailable(this, typed)) {
            return;
        }
        toast("Could not switch to " + displayLabel + ".");
    }

    private void showEditPortDialog(PortItem item) {
        String[] options = {
                "Rename port",
                "Cycle icon tag (" + item.tagBadge() + ")",
                item.hidden ? "Show port" : "Hide port",
                "Reset custom name"
        };
        new AlertDialog.Builder(this)
                .setTitle(item.displayLabel)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        showRenameDialog(item);
                    } else if (which == 1) {
                        portStore.cycleIconTag(item.id, item.iconTag);
                        render();
                    } else if (which == 2) {
                        portStore.setHidden(item.id, !item.hidden);
                        render();
                    } else if (which == 3) {
                        portStore.setCustomLabel(item.id, "");
                        render();
                    }
                })
                .show();
    }

    private void showRenameDialog(PortItem item) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(item.displayLabel);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this)
                .setTitle("Rename " + item.systemLabel)
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    portStore.setCustomLabel(item.id, input.getText().toString());
                    render();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPermissionDialog() {
        String cmd = SettingsBridge.adbGrantCommand(this);
        new AlertDialog.Builder(this)
                .setTitle("Enable HDMI-CEC & Audio Writes")
                .setMessage("HDMI input switching needs no extra permissions.\n\n"
                        + "To toggle HDMI-CEC and audio output flags directly, run this once over ADB:\n\n"
                        + cmd)
                .setPositiveButton("OK", null)
                .show();
    }

    private View makePill(String text, boolean active, View.OnClickListener onClick) {
        TextView pill = makeText(text, 13, active ? 0xFFFFFFFF : TEXT_MAIN, true);
        pill.setPadding(dp(16), dp(9), dp(16), dp(9));
        pill.setFocusable(true);
        pill.setClickable(true);
        pill.setBackground(makeCardDrawable(false, active));
        pill.setOnFocusChangeListener((v, hasFocus) -> v.setBackground(makeCardDrawable(hasFocus, active)));
        pill.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(10);
        pill.setLayoutParams(lp);
        return pill;
    }

    private LinearLayout makeFlowRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView makeSectionHeader(String text) {
        TextView tv = makeText(text, 12, TEXT_SUB, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(10);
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

    private GradientDrawable makeCardDrawable(boolean focused, boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(12));
        if (focused) {
            d.setColor(active ? ACCENT : CARD_FOCUSED);
            d.setStroke(dp(3), 0xFF93C5FD);
        } else {
            d.setColor(active ? ACCENT_ON : CARD);
            d.setStroke(dp(1), active ? ACCENT : BORDER);
        }
        return d;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    static int extractHdmiPort(String id, String label) {
        String s = (label == null ? "" : label.toUpperCase()) + " " + (id == null ? "" : id.toUpperCase());
        for (int port = 1; port <= 4; port++) {
            if (s.contains("HDMI " + port) || s.contains("HDMI" + port) || s.contains("HW" + (port + 4))) {
                return port;
            }
        }
        return -1;
    }

    private static String inferDefaultTag(TvInputInfo info, String sysLabel, int hdmiPort) {
        if (hdmiPort > 0 || (sysLabel != null && sysLabel.toUpperCase().contains("HDMI"))) return "hdmi";
        if (info.getType() == TvInputInfo.TYPE_TUNER) return "tv";
        if (info.getType() == TvInputInfo.TYPE_COMPOSITE || info.getType() == TvInputInfo.TYPE_COMPONENT) return "av";
        return "hdmi";
    }

    private static String findLabel(List<PortItem> ports, String id) {
        for (PortItem p : ports) {
            if (p.id.equals(id)) return p.displayLabel;
        }
        return "Port";
    }

    private static final class PrefsStore implements PortStore.KeyValueStore {
        private final SharedPreferences prefs;

        PrefsStore(SharedPreferences prefs) {
            this.prefs = prefs;
        }

        @Override
        public String getString(String key, String defValue) {
            return prefs.getString(key, defValue);
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            return prefs.getBoolean(key, defValue);
        }

        @Override
        public void putString(String key, String value) {
            prefs.edit().putString(key, value).apply();
        }

        @Override
        public void putBoolean(String key, boolean value) {
            prefs.edit().putBoolean(key, value).apply();
        }

        @Override
        public void remove(String key) {
            prefs.edit().remove(key).apply();
        }
    }
}

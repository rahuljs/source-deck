package io.github.cleanyourtv.sourcedecks;

/**
 * Immutable snapshot of one TV input discovered from TvInputManager merged with user prefs.
 */
public final class PortItem {
    public final String id;
    public final String systemLabel;
    public final String displayLabel;
    public final int type;
    public final int state;
    public final int hdmiPort;
    public final String parentId;
    public final String iconTag;
    public final boolean hidden;
    public final boolean isPassthrough;

    public PortItem(
            String id,
            String systemLabel,
            String displayLabel,
            int type,
            int state,
            int hdmiPort,
            String parentId,
            String iconTag,
            boolean hidden,
            boolean isPassthrough) {
        this.id = id;
        this.systemLabel = systemLabel;
        this.displayLabel = displayLabel;
        this.type = type;
        this.state = state;
        this.hdmiPort = hdmiPort;
        this.parentId = parentId;
        this.iconTag = iconTag;
        this.hidden = hidden;
        this.isPassthrough = isPassthrough;
    }

    public boolean isHdmi() {
        return hdmiPort > 0 || (systemLabel != null && systemLabel.toUpperCase().contains("HDMI"));
    }

    public String stateLabel() {
        switch (state) {
            case 0: // TvInputManager.INPUT_STATE_CONNECTED
                return "Connected";
            case 1: // TvInputManager.INPUT_STATE_CONNECTED_STANDBY
                return "Standby";
            case 2: // TvInputManager.INPUT_STATE_DISCONNECTED
                return "No signal";
            default:
                return "Ready";
        }
    }

    public int stateColor() {
        switch (state) {
            case 0:
                return 0xFF22C55E;
            case 1:
                return 0xFFF59E0B;
            case 2:
                return 0xFF64748B;
            default:
                return 0xFF38BDF8;
        }
    }

    public String tagBadge() {
        if ("console".equals(iconTag)) return "GAME";
        if ("box".equals(iconTag)) return "STB";
        if ("pc".equals(iconTag)) return "PC";
        if ("av".equals(iconTag)) return "AV";
        if ("tv".equals(iconTag)) return "TV";
        return isHdmi() ? "HDMI" : "IN";
    }
}

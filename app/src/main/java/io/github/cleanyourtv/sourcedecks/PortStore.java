package io.github.cleanyourtv.sourcedecks;

import java.util.List;

/**
 * Pure-Java store for custom port names, icon tags, hidden flags, and last-two quick toggle history.
 */
public final class PortStore {
    public interface KeyValueStore {
        String getString(String key, String defValue);
        boolean getBoolean(String key, boolean defValue);
        void putString(String key, String value);
        void putBoolean(String key, boolean value);
        void remove(String key);
    }

    public static final int MAX_LABEL_LEN = 24;
    public static final String[] ICON_TAGS = {"hdmi", "console", "box", "pc", "av", "tv"};

    private static final String KEY_LABEL_PREFIX = "label_";
    private static final String KEY_TAG_PREFIX = "tag_";
    private static final String KEY_HIDDEN_PREFIX = "hidden_";
    private static final String KEY_LAST_PRIMARY = "last_primary_id";
    private static final String KEY_LAST_SECONDARY = "last_secondary_id";

    private final KeyValueStore kv;

    public PortStore(KeyValueStore kv) {
        this.kv = kv;
    }

    public String getCustomLabel(String inputId) {
        return kv.getString(KEY_LABEL_PREFIX + inputId, "");
    }

    public String getEffectiveLabel(String inputId, String systemLabel) {
        String custom = getCustomLabel(inputId);
        if (custom != null && !custom.trim().isEmpty()) {
            return custom.trim();
        }
        return (systemLabel == null || systemLabel.trim().isEmpty()) ? inputId : systemLabel.trim();
    }

    public void setCustomLabel(String inputId, String label) {
        if (label == null) {
            kv.remove(KEY_LABEL_PREFIX + inputId);
            return;
        }
        String trimmed = label.trim().replaceAll("[\\r\\n\\t]+", " ");
        if (trimmed.isEmpty()) {
            kv.remove(KEY_LABEL_PREFIX + inputId);
            return;
        }
        if (trimmed.length() > MAX_LABEL_LEN) {
            trimmed = trimmed.substring(0, MAX_LABEL_LEN).trim();
        }
        kv.putString(KEY_LABEL_PREFIX + inputId, trimmed);
    }

    public String getIconTag(String inputId, String defaultTag) {
        String tag = kv.getString(KEY_TAG_PREFIX + inputId, "");
        if (isValidTag(tag)) {
            return tag;
        }
        return isValidTag(defaultTag) ? defaultTag : "hdmi";
    }

    public String cycleIconTag(String inputId, String currentTag) {
        int idx = 0;
        for (int i = 0; i < ICON_TAGS.length; i++) {
            if (ICON_TAGS[i].equals(currentTag)) {
                idx = (i + 1) % ICON_TAGS.length;
                break;
            }
        }
        String next = ICON_TAGS[idx];
        kv.putString(KEY_TAG_PREFIX + inputId, next);
        return next;
    }

    public boolean isHidden(String inputId) {
        return kv.getBoolean(KEY_HIDDEN_PREFIX + inputId, false);
    }

    public void setHidden(String inputId, boolean hidden) {
        if (hidden) {
            kv.putBoolean(KEY_HIDDEN_PREFIX + inputId, true);
        } else {
            kv.remove(KEY_HIDDEN_PREFIX + inputId);
        }
    }

    public void recordUsed(String inputId) {
        if (inputId == null || inputId.trim().isEmpty()) {
            return;
        }
        String primary = kv.getString(KEY_LAST_PRIMARY, "");
        if (inputId.equals(primary)) {
            return;
        }
        if (!primary.isEmpty()) {
            kv.putString(KEY_LAST_SECONDARY, primary);
        }
        kv.putString(KEY_LAST_PRIMARY, inputId);
    }

    public String getPrimaryId() {
        return kv.getString(KEY_LAST_PRIMARY, "");
    }

    public String getSecondaryId() {
        return kv.getString(KEY_LAST_SECONDARY, "");
    }

    /**
     * Picks the best alternate port from the last-used pair that exists in the visible list.
     */
    public String getQuickToggleTarget(List<String> availableIds) {
        if (availableIds == null || availableIds.isEmpty()) {
            return null;
        }
        String secondary = getSecondaryId();
        if (!secondary.isEmpty() && availableIds.contains(secondary)) {
            return secondary;
        }
        String primary = getPrimaryId();
        if (!primary.isEmpty() && availableIds.contains(primary)) {
            for (String id : availableIds) {
                if (!id.equals(primary)) {
                    return id;
                }
            }
            return primary;
        }
        return availableIds.get(0);
    }

    private static boolean isValidTag(String tag) {
        if (tag == null) return false;
        for (String known : ICON_TAGS) {
            if (known.equals(tag)) return true;
        }
        return false;
    }
}

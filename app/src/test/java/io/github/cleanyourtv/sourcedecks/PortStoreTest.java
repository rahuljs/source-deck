package io.github.cleanyourtv.sourcedecks;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class PortStoreTest {
    private static final class MemoryStore implements PortStore.KeyValueStore {
        private final Map<String, Object> map = new HashMap<>();

        @Override
        public String getString(String key, String defValue) {
            Object v = map.get(key);
            return v instanceof String ? (String) v : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object v = map.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }

        @Override
        public void putString(String key, String value) {
            map.put(key, value);
        }

        @Override
        public void putBoolean(String key, boolean value) {
            map.put(key, value);
        }

        @Override
        public void remove(String key) {
            map.remove(key);
        }
    }

    @Test
    public void customLabelRenameTrimCapAndReset() {
        PortStore store = new PortStore(new MemoryStore());
        assertEquals("HDMI 1", store.getEffectiveLabel("hw5", "HDMI 1"));

        store.setCustomLabel("hw5", "  PS5  ");
        assertEquals("PS5", store.getEffectiveLabel("hw5", "HDMI 1"));

        store.setCustomLabel("hw5", "Very Long Custom Input Name Exceeding Limit");
        assertEquals(PortStore.MAX_LABEL_LEN, store.getCustomLabel("hw5").length());

        store.setCustomLabel("hw5", "   ");
        assertEquals("HDMI 1", store.getEffectiveLabel("hw5", "HDMI 1"));
    }

    @Test
    public void cycleIconTagWrapsAround() {
        PortStore store = new PortStore(new MemoryStore());
        assertEquals("hdmi", store.getIconTag("hw5", "hdmi"));
        assertEquals("console", store.cycleIconTag("hw5", "hdmi"));
        assertEquals("box", store.cycleIconTag("hw5", "console"));
        assertEquals("hdmi", store.cycleIconTag("hw5", "tv"));
    }

    @Test
    public void hideAndShowPort() {
        PortStore store = new PortStore(new MemoryStore());
        assertFalse(store.isHidden("hw8"));
        store.setHidden("hw8", true);
        assertTrue(store.isHidden("hw8"));
        store.setHidden("hw8", false);
        assertFalse(store.isHidden("hw8"));
    }

    @Test
    public void quickToggleTracksLastTwoPorts() {
        PortStore store = new PortStore(new MemoryStore());
        assertNull(store.getQuickToggleTarget(Arrays.asList()));
        assertEquals("hw5", store.getQuickToggleTarget(Arrays.asList("hw5", "hw6")));

        store.recordUsed("hw5");
        assertEquals("hw6", store.getQuickToggleTarget(Arrays.asList("hw5", "hw6", "hw7")));

        store.recordUsed("hw6");
        assertEquals("hw5", store.getQuickToggleTarget(Arrays.asList("hw5", "hw6", "hw7")));

        // Repeating same port must not erase secondary
        store.recordUsed("hw6");
        assertEquals("hw5", store.getPrimaryId().equals("hw6") ? store.getSecondaryId() : null);
    }
}

package com.group_finity.mascot.editor;

import javax.swing.JSplitPane;
import java.awt.Component;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Per-user editor layout, independent of whichever mascot pack is open. */
final class EditorLayout {
    private final Map<String, Integer> values = new HashMap<>();

    int get(String key, int fallback) {
        return values.computeIfAbsent(key, ignored -> {
            try {
                return Preferences.userNodeForPackage(EditorLayout.class).getInt(key, fallback);
            } catch (SecurityException error) {
                return fallback;
            }
        });
    }

    void put(String key, int value) {
        values.put(key, value);
    }

    void remember(JSplitPane split, String key, int fallback) {
        split.setDividerLocation(get(key, fallback));
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, event -> {
            int location = split.getDividerLocation();
            if (split.isShowing() && location > 0)
                put(key, location);
        });
    }

    JSplitPane trailingSplit(int orientation, Component leading, Component trailing, String key, int fallback) {
        return new JSplitPane(orientation, leading, trailing) {
            private int laidOutSize = -1;
            private boolean layingOut;

            {
                setResizeWeight(1);
                addPropertyChangeListener(DIVIDER_LOCATION_PROPERTY, event -> {
                    int distance = available(this) - getDividerLocation();
                    if (!layingOut && isShowing() && getDividerLocation() > 0 && distance > 0)
                        put(key, distance);
                });
            }

            @Override public void doLayout() {
                int size = available(this);
                layingOut = true;
                try {
                    if (size > 0 && (size != laidOutSize || getDividerLocation() < 0)) {
                        laidOutSize = size;
                        boolean horizontal = orientation == HORIZONTAL_SPLIT;
                        int minLeading = horizontal ? leading.getMinimumSize().width : leading.getMinimumSize().height;
                        int minTrailing = horizontal ? trailing.getMinimumSize().width : trailing.getMinimumSize().height;
                        int low = Math.min(size, minLeading);
                        int high = Math.max(low, size - minTrailing);
                        setDividerLocation(Math.max(low, Math.min(high, size - get(key, fallback))));
                    }
                    super.doLayout();
                } finally {
                    layingOut = false;
                }
            }
        };
    }

    private static int available(JSplitPane split) {
        int size = split.getOrientation() == JSplitPane.HORIZONTAL_SPLIT ? split.getWidth() : split.getHeight();
        return size - split.getDividerSize();
    }

    void save() {
        try {
            Preferences preferences = Preferences.userNodeForPackage(EditorLayout.class);
            values.forEach(preferences::putInt);
            preferences.flush();
        } catch (SecurityException | BackingStoreException error) {
            System.getLogger(EditorLayout.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not save the editor layout", error);
        }
    }
}

package com.group_finity.mascot.editor;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Local workspace state. Mascot XML and pending edits stay in the document's save flow. */
record EditorSession(Path folder, String pack, boolean behaviorsTab,
                     Selection actions, Selection behaviors, Preview preview) {
    record Selection(String filter, String name, int section) {
        static final Selection EMPTY = new Selection("", "", 0);
    }

    record Preview(int clip, int frame, boolean playing, double scale, double panX, double panY,
                   boolean right, boolean halfSpeed, boolean onionSkin) {
        static final Preview DEFAULT = new Preview(-1, 0, true, 0, 0, 0, false, false, false);
    }

    static EditorSession load() {
        try {
            Preferences prefs = Preferences.userNodeForPackage(EditorSession.class).node("session");
            return new EditorSession(readFolder(prefs.get("folder", "")), prefs.get("pack", ""),
                    prefs.getBoolean("behaviorsTab", false),
                    readSelection(prefs, "actions"), readSelection(prefs, "behaviors"),
                    new Preview(prefs.getInt("clip", -1), prefs.getInt("frame", 0),
                            prefs.getBoolean("playing", true), readNumber(prefs, "scale"),
                            readNumber(prefs, "panX"), readNumber(prefs, "panY"),
                            prefs.getBoolean("right", false), prefs.getBoolean("halfSpeed", false),
                            prefs.getBoolean("onionSkin", false)));
        } catch (SecurityException error) {
            return new EditorSession(null, "", false, Selection.EMPTY, Selection.EMPTY, Preview.DEFAULT);
        }
    }

    void save() {
        try {
            Preferences prefs = Preferences.userNodeForPackage(EditorSession.class).node("session");
            putText(prefs, "folder", folder == null ? "" : folder.toString());
            putText(prefs, "pack", pack);
            prefs.putBoolean("behaviorsTab", behaviorsTab);
            saveSelection(prefs, "actions", actions);
            saveSelection(prefs, "behaviors", behaviors);
            prefs.putInt("clip", preview.clip());
            prefs.putInt("frame", preview.frame());
            prefs.putBoolean("playing", preview.playing());
            prefs.putDouble("scale", preview.scale());
            prefs.putDouble("panX", preview.panX());
            prefs.putDouble("panY", preview.panY());
            prefs.putBoolean("right", preview.right());
            prefs.putBoolean("halfSpeed", preview.halfSpeed());
            prefs.putBoolean("onionSkin", preview.onionSkin());
            prefs.flush();
        } catch (SecurityException | BackingStoreException error) {
            System.getLogger(EditorSession.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not save the editor session", error);
        }
    }

    private static Path readFolder(String value) {
        try {
            return value.isEmpty() ? null : Path.of(value).toAbsolutePath().normalize();
        } catch (InvalidPathException error) {
            return null;
        }
    }

    private static double readNumber(Preferences prefs, String key) {
        double value = prefs.getDouble(key, 0);
        return Double.isFinite(value) ? value : 0;
    }

    private static Selection readSelection(Preferences prefs, String prefix) {
        return new Selection(prefs.get(prefix + "Filter", ""), prefs.get(prefix + "Name", ""),
                prefs.getInt(prefix + "Section", 0));
    }

    private static void saveSelection(Preferences prefs, String prefix, Selection selection) {
        putText(prefs, prefix + "Filter", selection.filter());
        putText(prefs, prefix + "Name", selection.name());
        prefs.putInt(prefix + "Section", selection.section());
    }

    private static void putText(Preferences prefs, String key, String value) {
        if (value.length() <= Preferences.MAX_VALUE_LENGTH)
            prefs.put(key, value);
        else
            prefs.remove(key);
    }
}

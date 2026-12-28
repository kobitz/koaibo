package com.group_finity.mascot.editor;

import java.awt.Color;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Local workspace state. Mascot XML and pending edits stay in the document's save flow. */
record EditorSession(Path folder, String pack, boolean behaviorsTab,
                     Selection actions, Selection behaviors, Preview preview) {
    record Selection(String filter, String name, int section) {
        static final Selection EMPTY = new Selection("", "", 0);
    }

    record AnimationTab(String action, int clip, int frame, boolean right) {}

    enum OnionPalette {
        BLUE_GREEN("Blue > Green", new Color(59, 170, 255), new Color(56, 211, 108)),
        RED_GREEN("Red > Green", new Color(248, 73, 78), new Color(56, 211, 108)),
        ORANGE_BLUE("Orange > Blue", new Color(255, 147, 48), new Color(59, 170, 255));

        private final String label;
        final Color before;
        final Color after;

        OnionPalette(String label, Color before, Color after) {
            this.label = label;
            this.before = before;
            this.after = after;
        }

        @Override public String toString() { return label; }

        static OnionPalette read(String name) {
            try {
                return valueOf(name);
            } catch (IllegalArgumentException error) {
                return RED_GREEN;
            }
        }
    }

    record OnionSkin(boolean enabled, boolean colored, OnionPalette palette, int ghostOpacity, int workingOpacity) {
        static final OnionSkin DEFAULT = new OnionSkin(false, false, OnionPalette.RED_GREEN, 25, 100);

        OnionSkin {
            ghostOpacity = Math.max(0, Math.min(100, ghostOpacity));
            workingOpacity = Math.max(0, Math.min(100, workingOpacity));
        }
    }

    record Preview(int clip, int frame, boolean playing, double scale, double panX, double panY,
                   boolean right, boolean halfSpeed, OnionSkin onionSkin, List<AnimationTab> tabs, int activeTab) {
        static final Preview DEFAULT = new Preview(-1, 0, true, 0, 0, 0, false, false, OnionSkin.DEFAULT, List.of(), 0);

        Preview {
            tabs = List.copyOf(tabs);
        }
    }

    record Workspace(String name, EditorSession session) {}

    record Workspaces(List<Workspace> entries, int active) {
        Workspaces {
            entries = List.copyOf(entries);
        }

        static Workspaces load() {
            try {
                Preferences root = Preferences.userNodeForPackage(EditorSession.class);
                Preferences prefs = root.node("workspaces");
                int count = prefs.getInt("count", 0);
                var entries = new ArrayList<Workspace>();
                for (int i = 0; i < count && prefs.nodeExists(Integer.toString(i)); i++) {
                    Preferences child = prefs.node(Integer.toString(i));
                    entries.add(new Workspace(child.get("name", "Workspace " + (i + 1)), read(child)));
                }
                if (!entries.isEmpty())
                    return new Workspaces(entries, Math.max(0, Math.min(entries.size() - 1, prefs.getInt("active", 0))));
                return new Workspaces(List.of(new Workspace("Workspace 1", read(root.node("session")))), 0);
            } catch (SecurityException | BackingStoreException error) {
                return new Workspaces(List.of(new Workspace("Workspace 1", blank(null, ""))), 0);
            }
        }

        void save() {
            try {
                Preferences prefs = Preferences.userNodeForPackage(EditorSession.class).node("workspaces");
                for (int i = 0; i < entries.size(); i++) {
                    Workspace workspace = entries.get(i);
                    Preferences child = prefs.node(Integer.toString(i));
                    putText(child, "name", workspace.name());
                    workspace.session().write(child);
                }
                for (String child : prefs.childrenNames()) {
                    if (Integer.parseInt(child) >= entries.size())
                        prefs.node(child).removeNode();
                }
                prefs.putInt("count", entries.size());
                prefs.putInt("active", active);
                prefs.flush();
            } catch (SecurityException | BackingStoreException error) {
                System.getLogger(EditorSession.class.getName()).log(System.Logger.Level.WARNING,
                        "Could not save the editor workspaces", error);
            }
        }
    }

    static EditorSession blank(Path folder, String pack) {
        return new EditorSession(folder, pack, false, Selection.EMPTY, Selection.EMPTY, Preview.DEFAULT);
    }

    private static EditorSession read(Preferences prefs) throws BackingStoreException {
        boolean right = prefs.getBoolean("right", false);
        return new EditorSession(readFolder(prefs.get("folder", "")), prefs.get("pack", ""),
                prefs.getBoolean("behaviorsTab", false),
                readSelection(prefs, "actions"), readSelection(prefs, "behaviors"),
                new Preview(prefs.getInt("clip", -1), prefs.getInt("frame", 0),
                        prefs.getBoolean("playing", true), readNumber(prefs, "scale"),
                        readNumber(prefs, "panX"), readNumber(prefs, "panY"),
                        right, prefs.getBoolean("halfSpeed", false),
                        new OnionSkin(prefs.getBoolean("onionSkin", false), prefs.getBoolean("onionColored", false),
                                OnionPalette.read(prefs.get("onionPalette", OnionSkin.DEFAULT.palette().name())),
                                prefs.getInt("onionGhostOpacity", OnionSkin.DEFAULT.ghostOpacity()),
                                prefs.getInt("onionWorkingOpacity", OnionSkin.DEFAULT.workingOpacity())), readTabs(prefs, right),
                        prefs.getInt("activeAnimationTab", 0)));
    }

    private void write(Preferences prefs) throws BackingStoreException {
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
        OnionSkin onion = preview.onionSkin();
        prefs.putBoolean("onionSkin", onion.enabled());
        prefs.putBoolean("onionColored", onion.colored());
        prefs.put("onionPalette", onion.palette().name());
        prefs.putInt("onionGhostOpacity", onion.ghostOpacity());
        prefs.putInt("onionWorkingOpacity", onion.workingOpacity());
        saveTabs(prefs, preview);
    }

    private static List<AnimationTab> readTabs(Preferences prefs, boolean legacyFacingRight) throws BackingStoreException {
        if (!prefs.nodeExists("animationTabs"))
            return List.of();
        Preferences folder = prefs.node("animationTabs");
        int count = folder.childrenNames().length;
        List<AnimationTab> tabs = new ArrayList<>(count);
        for (int i = 0; i < count && folder.nodeExists(Integer.toString(i)); i++) {
            Preferences tab = folder.node(Integer.toString(i));
            tabs.add(new AnimationTab(tab.get("action", ""), tab.getInt("clip", -1), tab.getInt("frame", 0),
                    tab.getBoolean("right", legacyFacingRight)));
        }
        return tabs;
    }

    private static void saveTabs(Preferences prefs, Preview preview) throws BackingStoreException {
        Preferences folder = prefs.node("animationTabs");
        int oldCount = folder.childrenNames().length;
        for (int i = 0; i < preview.tabs().size(); i++) {
            AnimationTab state = preview.tabs().get(i);
            Preferences tab = folder.node(Integer.toString(i));
            putText(tab, "action", state.action());
            tab.putInt("clip", state.clip());
            tab.putInt("frame", state.frame());
            tab.putBoolean("right", state.right());
        }
        for (int i = preview.tabs().size(); i < oldCount; i++) {
            String child = Integer.toString(i);
            if (folder.nodeExists(child))
                folder.node(child).removeNode();
        }
        prefs.putInt("activeAnimationTab", preview.activeTab());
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

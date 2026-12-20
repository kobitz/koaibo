package com.group_finity.mascot.editor;

import com.group_finity.mascot.AppLookAndFeel;
import com.group_finity.mascot.KoaiboButtonUI;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.border.Border;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

final class EditorAppearance {
    private static final String LIGHT_MODE = "lightMode";

    private EditorAppearance() {}

    static boolean lightMode() {
        try {
            return Preferences.userNodeForPackage(EditorAppearance.class).getBoolean(LIGHT_MODE, false);
        } catch (SecurityException error) {
            return false;
        }
    }

    static void saveLightMode(boolean light) {
        try {
            Preferences preferences = Preferences.userNodeForPackage(EditorAppearance.class);
            preferences.putBoolean(LIGHT_MODE, light);
            preferences.flush();
        } catch (SecurityException | BackingStoreException error) {
            System.getLogger(EditorAppearance.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not save the editor appearance", error);
        }
    }

    static void install(boolean light) {
        try {
            AppLookAndFeel.install(font());
        } catch (UnsupportedLookAndFeelException error) {
            throw new IllegalStateException("Could not load the editor appearance", error);
        }
        apply(light);
    }

    static void apply(boolean light) {
        AppLookAndFeel.applyStandardPalette(light);
        var root = UIManager.getColor("Panel.background");
        var rail = UIManager.getColor("Button.background");
        var outline = UIManager.getColor("Separator.foreground");
        UIManager.put("SplitPaneUI", "javax.swing.plaf.basic.BasicSplitPaneUI");
        UIManager.put("SplitPane.background", root);
        UIManager.put("SplitPane.dividerSize", 8);
        UIManager.put("SplitPane.border", border(BorderFactory.createEmptyBorder()));
        UIManager.put("SplitPaneDivider.border", border(BorderFactory.createEmptyBorder()));
        UIManager.put("ScrollPane.border", border(BorderFactory.createLineBorder(outline)));
        UIManager.put("Slider.foreground", UIManager.getColor("focus"));
        UIManager.put("Table.gridColor", outline);
        UIManager.put("TableHeader.background", rail);
        UIManager.put("TableHeader.foreground", UIManager.getColor("Label.foreground"));
        UIManager.put("TableHeader.cellBorder", border(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 1, outline),
                BorderFactory.createEmptyBorder(5, 7, 5, 7))));
        UIManager.put("ToggleButtonUI", KoaiboButtonUI.class.getName());
        Color caret = light ? UIManager.getColor("TextField.foreground") : new ColorUIResource(Color.WHITE);
        for (String type : new String[]{"TextField", "FormattedTextField", "PasswordField",
                "TextArea", "TextPane", "EditorPane"})
            UIManager.put(type + ".caretForeground", caret);
    }

    private static Border border(Border border) {
        return new BorderUIResource(border);
    }

    private static Font font() {
        try (var stream = EditorAppearance.class.getResourceAsStream("/Ubuntu-R.ttf")) {
            if (stream != null)
                return Font.createFont(Font.TRUETYPE_FONT, stream).deriveFont(13f);
        } catch (IOException | FontFormatException ignored) {
            // Keep controls usable if the optional font cannot load.
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    }
}

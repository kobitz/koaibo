package com.group_finity.mascot;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuItem;

import com.group_finity.mascot.dice.DiceThemes;
import com.group_finity.mascot.dice.Polyhedron;

/** The theme entries of a die's right-click Dice menu. Choices are saved in settings; see {@link DiceThemes}. */
final class DiceThemeMenu {
    private static final Logger LOG = Logger.getLogger(DiceThemeMenu.class.getName());

    private DiceThemeMenu() { }

    static void addTo(JMenu dice, Mascot mascot) {
        String set = mascot.getImageSet();
        int sides = sides(set);
        dice.addSeparator();
        dice.add(choices("All Dice: Theme", DiceThemes.key(null, null), "Default"));
        dice.add(choices("All Dice: On Highest Roll", DiceThemes.key(null, "max"), "Same as Theme"));
        dice.add(choices("All Dice: On a 1", DiceThemes.key(null, "1"), "Same as Theme"));
        JMenu own = new JMenu(sides == 0 ? "This Die Only" : "d" + sides + " Only");
        own.add(choices("Theme", DiceThemes.key(set, null), "Same as All Dice"));
        for (int n = 1; n <= sides; n++)
            own.add(choices("On a " + n, DiceThemes.key(set, Integer.toString(n)), "No Override"));
        dice.add(own);
        JMenuItem edit = new JMenuItem("Edit Custom Themes...");
        edit.addActionListener(e -> edit());
        dice.add(edit);
    }

    /** The bundled sets are named dice-dN; another pack gets no per-number entries. */
    private static int sides(String imageSet) {
        var match = java.util.regex.Pattern.compile("(?i)d(\\d{1,2})$").matcher(imageSet);
        if (!match.find()) return 0;
        int sides = Integer.parseInt(match.group(1));
        return Polyhedron.supports(sides) ? sides : 0;
    }

    private static JMenu choices(String title, String key, String inherit) {
        JMenu menu = new JMenu(title);
        var settings = Main.getInstance().getProperties();
        String current = settings.getProperty(key, "");
        add(menu, inherit, key, "", current);
        // With nothing to inherit, "Default" already is the classic look.
        if (!key.equals(DiceThemes.key(null, null))) add(menu, "Classic", key, DiceThemes.CLASSIC, current);
        DiceThemes.all().forEach((id, theme) -> add(menu, theme.name(), key, id, current));
        return menu;
    }

    private static void add(JMenu menu, String label, String key, String id, String current) {
        JCheckBoxMenuItem item = new JCheckBoxMenuItem(label, current.equals(id));
        item.addActionListener(e -> {
            var main = Main.getInstance();
            if (id.isEmpty()) main.getProperties().remove(key);
            else main.getProperties().setProperty(key, id);
            main.updateConfigFile();
        });
        menu.add(item);
    }

    private static void edit() {
        try {
            if (!Files.exists(DiceThemes.FILE)) {
                Files.createDirectories(DiceThemes.FILE.getParent());
                Files.writeString(DiceThemes.FILE, "# name.color=#RRGGBB  (see docs/DICE_THEMES.md)\n",
                    StandardCharsets.UTF_8);
            }
            var desktop = Desktop.getDesktop();
            try { desktop.edit(DiceThemes.FILE.toFile()); }
            catch (UnsupportedOperationException | IOException e) { desktop.open(DiceThemes.FILE.toFile()); }
        } catch (IOException | UnsupportedOperationException e) {
            LOG.log(Level.WARNING, "Could not open " + DiceThemes.FILE, e);
        }
    }
}

package com.group_finity.mascot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The battle rule files in {@code img/moves/conf}: {@code types.txt}, {@code abilities.txt} and
 * {@code roster.txt}. Read once on first use, so edits apply after a restart. A missing file leaves that
 * rule set empty, which means every type matchup is neutral and no ability has an effect.
 */
public final class BattleData
{
    private static final Logger log = Logger.getLogger(BattleData.class.getName());
    private static final Path DIRECTORY = Path.of("img", "moves", "conf");
    private static volatile TypeChart chart;
    private static volatile AbilityBook abilities;
    private static volatile BattleRoster roster;
    private static volatile FieldBook field;
    private static volatile ItemBook items;
    private static volatile StatusBook status;

    private BattleData() { }

    public static TypeChart chart()
    {
        TypeChart loaded = chart;
        if (loaded == null) loaded = chart = TypeChart.parse(read("types.txt"));
        return loaded;
    }

    public static AbilityBook abilities()
    {
        AbilityBook loaded = abilities;
        if (loaded == null) loaded = abilities = AbilityBook.parse(read("abilities.txt"));
        return loaded;
    }

    public static StatusBook status()
    {
        StatusBook loaded = status;
        if (loaded == null) loaded = status = StatusBook.parse(read("status.txt"));
        return loaded;
    }

    public static ItemBook items()
    {
        ItemBook loaded = items;
        if (loaded == null) loaded = items = ItemBook.parse(read("items.txt"));
        return loaded;
    }

    public static FieldBook field()
    {
        FieldBook loaded = field;
        if (loaded == null) loaded = field = FieldBook.parse(read("field.txt"));
        return loaded;
    }

    public static BattleRoster roster()
    {
        BattleRoster loaded = roster;
        if (loaded == null) loaded = roster = BattleRoster.parse(read("roster.txt"));
        return loaded;
    }

    /** Forget what was read so the next use reads the files again. */
    public static void reload()
    {
        chart = null;
        abilities = null;
        roster = null;
        field = null;
        items = null;
        status = null;
        BattleProfile.reload();
    }

    private static final java.util.Map<String, java.awt.image.BufferedImage> ICONS = new java.util.concurrent.ConcurrentHashMap<>();

    /** An image from {@code img/moves} (a status icon), or null when it is not there. Cached. */
    public static java.awt.image.BufferedImage icon(String file)
    {
        if (file == null || file.isBlank()) return null;
        return ICONS.computeIfAbsent(file, name ->
        {
            try
            {
                return javax.imageio.ImageIO.read(DIRECTORY.resolveSibling(name).toFile());
            }
            catch (IOException | RuntimeException missing)
            {
                return null;
            }
        });
    }

    static String read(String file)
    {
        try
        {
            return Files.readString(DIRECTORY.resolve(file), StandardCharsets.UTF_8);
        }
        catch (IOException missing)
        {
            log.log(Level.WARNING, "Battle data file {0} could not be read: {1}", new Object[] { DIRECTORY.resolve(file), missing.toString() });
            return "";
        }
    }
}

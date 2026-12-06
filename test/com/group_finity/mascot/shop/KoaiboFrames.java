package com.group_finity.mascot.shop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Historical pose numbers identify the original regression cases across sprite renames. */
public final class KoaiboFrames {
    private static final Map<?, ?> NAMES = load();

    private static Map<?, ?> load() {
        try {
            var path = Path.of("img/koaibo/sprite_renumber_map.json");
            var maps = (Map<?, ?>) MiniJson.parse(Files.readString(path));
            return (Map<?, ?>) maps.get("previous_runtime_to_named");
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    public static String name(int number) {
        var previous = "shime" + number + ".png";
        var current = NAMES.get(previous);
        if (!(current instanceof String name)) throw new AssertionError("Missing pose mapping for " + previous);
        return name;
    }
}

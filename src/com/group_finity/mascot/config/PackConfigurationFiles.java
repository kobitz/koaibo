package com.group_finity.mascot.config;

import java.nio.file.Files;
import java.nio.file.Path;

/** Resolves the same pack overrides for the runtime and the editor. */
public final class PackConfigurationFiles {
    public enum Kind {
        ACTIONS("actions.xml", "\u52D5\u4F5C.xml", "actions.xml", "\u52D5\u4F5C.xml",
                "\u00D5\u00EF\u00F2\u00F5\u00A2\u00A3.xml", "\u00A6-\u00BA@.xml",
                "\u00F4\u00AB\u00EC\u00FD.xml", "one.xml", "1.xml"),
        BEHAVIORS("behaviors.xml", "\u884C\u52D5.xml", "behaviors.xml", "behavior.xml",
                "\u884C\u52D5.xml", "\u00DE\u00ED\u00EE\u00D5\u00EF\u00F2.xml",
                "\u00AA\u00B5\u00A6-.xml", "\u00ECs\u00F4\u00AB.xml", "two.xml", "2.xml");

        public final String filename;
        private final String globalAlias;
        private final String[] overrides;

        Kind(String filename, String globalAlias, String... overrides) {
            this.filename = filename;
            this.globalAlias = globalAlias;
            this.overrides = overrides;
        }
    }

    private PackConfigurationFiles() {}

    public static Path resolve(Path img, String imageSet, Kind kind) {
        Path conf = img.resolveSibling("conf");
        Path shared = conf.resolve(kind.globalAlias);
        if (!Files.exists(shared))
            shared = conf.resolve(kind.filename);
        return firstExisting(img.resolve(imageSet).resolve("conf"), kind,
                firstExisting(conf.resolve(imageSet), kind, shared));
    }

    private static Path firstExisting(Path directory, Kind kind, Path fallback) {
        for (String name : kind.overrides) {
            Path candidate = directory.resolve(name);
            if (Files.exists(candidate))
                return candidate;
        }
        return fallback;
    }
}

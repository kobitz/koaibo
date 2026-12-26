package com.group_finity.mascot.assistant;

import com.group_finity.mascot.Main;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Secrets stay outside the installation, editor, installer and portable exports. */
final class IntegrationConfig {
    private static final Path FILE = Path.of(System.getProperty("user.home"), ".koaibo", "integrations.properties");

    static Properties settings() {
        Main main = Main.getInstance();
        return main == null ? new Properties() : main.getProperties();
    }

    static Properties keys() throws IOException {
        Properties p = new Properties();
        if (Files.exists(FILE)) try (InputStream in = Files.newInputStream(FILE)) { p.load(in); }
        return p;
    }

    static void save(Properties p) throws IOException {
        Files.createDirectories(FILE.getParent());
        Path tmp = Files.createTempFile(FILE.getParent(), "keys", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) { p.store(out, "Local credentials - do not share"); }
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    static String key(String name, Properties stored) {
        String env = System.getenv(name);
        return (env == null || env.isBlank() ? stored.getProperty(name, "") : env).strip();
    }

    static String quote(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(String.format("\\u%04x", (int)c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static void async(String name, Runnable job) {
        Thread thread = new Thread(job, name);
        thread.setDaemon(true);
        thread.start();
    }
}

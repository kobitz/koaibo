package com.group_finity.mascot.assistant;

import com.group_finity.mascot.LinuxSecrets;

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

    private static Properties cached;
    static synchronized Properties keys() throws IOException {
        if (com.sun.jna.Platform.isLinux() && LinuxSecrets.exists("integrations")) {
            if (cached == null) {
                byte[] bytes = java.util.Base64.getDecoder().decode(LinuxSecrets.read("integrations"));
                Properties loaded = new Properties();
                loaded.load(new ByteArrayInputStream(bytes));
                cached = loaded;
            }
            return (Properties)cached.clone();
        }
        Properties p = new Properties();
        if (Files.exists(FILE)) try (InputStream in = Files.newInputStream(FILE)) { p.load(in); }
        return p;
    }

    static synchronized void save(Properties p) throws IOException {
        if (com.sun.jna.Platform.isLinux()) {
            var bytes = new ByteArrayOutputStream();
            p.store(bytes, null);
            LinuxSecrets.save("integrations", java.util.Base64.getEncoder().encodeToString(bytes.toByteArray()));
            cached = (Properties)p.clone();
            return;
        }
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

package com.group_finity.mascot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Secret Service via libsecret. Only non-secret presence markers are stored locally. */
public final class LinuxSecrets {
    private LinuxSecrets() {}
    private static final Path ROOT = Path.of(System.getProperty("user.home"), ".local", "share", "koaibo", "keyring");
    public static final String API = "api-" + id(Path.of("").toAbsolutePath().normalize().toString());
    private static String id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }
    private static Path marker(String name) { return ROOT.resolve(id(name)); }
    public static boolean exists(String name) { return Files.isRegularFile(marker(name)); }

    private static String invoke(String action, String name, String input) throws IOException {
        var args = new ArrayList<>(List.of("/usr/bin/secret-tool", action));
        if (action.equals("store")) args.add("--label=Koaibo " + name.split("-", 2)[0]);
        args.addAll(List.of("application", "io.github.kobitz.Koaibo", "account", id(name)));
        var command = new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD);
        Process child = command.start();
        try {
            try (var stream = child.getOutputStream()) {
                if (input != null) stream.write(input.getBytes(StandardCharsets.UTF_8));
            }
            var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return child.getInputStream().readNBytes(65537); }
                catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            });
            if (!child.waitFor(12, TimeUnit.SECONDS) || child.exitValue() != 0)
                throw new IOException("Desktop keyring unavailable or locked.");
            byte[] data = output.get(1, TimeUnit.SECONDS);
            if (data.length > 65536) throw new IOException("Credential too large.");
            return new String(data, StandardCharsets.UTF_8).stripTrailing();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Keyring request interrupted.", e);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IOException("Cannot read desktop keyring.", e);
        } finally { if (child.isAlive()) child.destroyForcibly(); }
    }

    public static String read(String name) throws IOException {
        return exists(name) ? invoke("lookup", name, null) : "";
    }
    public static synchronized void save(String name, String value) throws IOException {
        if (value.isEmpty()) {
            if (exists(name)) {
                invoke("clear", name, null);
                Files.deleteIfExists(marker(name));
            }
            return;
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > 65536) throw new IOException("Credential too large.");
        Files.createDirectories(ROOT);
        invoke("store", name, value);
        if (!exists(name)) Files.createFile(marker(name));
    }
}

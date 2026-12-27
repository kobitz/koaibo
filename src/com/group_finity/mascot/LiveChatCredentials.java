package com.group_finity.mascot;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.logging.Logger;

/** Keeps provider refresh tokens outside the installation, protected by DPAPI or Secret Service. */
final class LiveChatCredentials {
    private static final Logger LOG = Logger.getLogger(LiveChatCredentials.class.getName());
    private static final int UI_FORBIDDEN = 1;
    private final Path file;
    private String linuxKey;
    private boolean forgotten;

    LiveChatCredentials(String key) {
        if (Platform.isLinux() && !key.isBlank()) linuxKey = "chat-" + key;
        String localAppData = System.getenv("LOCALAPPDATA");
        file = Platform.isWindows() && localAppData != null && !localAppData.isBlank()
            && key.matches("[a-zA-Z0-9._-]+")
            ? Path.of(localAppData, "Koaibo", "LiveChat", key + ".dpapi") : null;
    }

    LiveChatCredentials(Path file) { this.file = file; }

    boolean exists() { return linuxKey != null ? LinuxSecrets.exists(linuxKey) : file != null && Files.isRegularFile(file); }

    synchronized String read() throws IOException {
        if (forgotten || !exists()) throw new IOException("No saved chat sign-in was found.");
        if (linuxKey != null) return LinuxSecrets.read(linuxKey);
        byte[] plain = protect(Files.readAllBytes(file), false);
        try {
            return new String(plain, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }

    synchronized void save(String token) {
        if (forgotten || token.isBlank()) return;
        if (linuxKey != null) {
            try { LinuxSecrets.save(linuxKey, token); }
            catch (IOException e) { LOG.warning("Chat sign-in could not be saved to the desktop keyring."); }
            return;
        }
        if (file == null) return;
        byte[] plain = token.getBytes(StandardCharsets.UTF_8);
        Path temporary = null;
        try {
            byte[] encrypted = protect(plain, true);
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), "credential-", ".tmp");
            Files.write(temporary, encrypted);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warning("Koaibo could not save the protected chat sign-in.");
        } finally {
            Arrays.fill(plain, (byte) 0);
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); }
                catch (IOException e) { LOG.warning("Koaibo could not clean up a protected chat credential file."); }
            }
        }
    }

    synchronized void forget() throws IOException {
        forgotten = true;
        if (linuxKey != null) LinuxSecrets.save(linuxKey, "");
        if (file != null) Files.deleteIfExists(file);
    }

    private static byte[] protect(byte[] data, boolean encrypt) throws IOException {
        if (data.length == 0) throw new IOException("The saved chat sign-in is empty.");
        try {
            // The bundled JNA 3.2.7 Memory is not AutoCloseable; it frees itself when collected.
            Memory buffer = new Memory(data.length);
            buffer.write(0, data, 0, data.length);
            var input = new Blob();
            input.length = data.length;
            input.data = buffer;
            var output = new Blob();
            try {
                var dpapi = NativeLibrary.getInstance("Crypt32");
                String operation = encrypt ? "CryptProtectData" : "CryptUnprotectData";
                int success = dpapi.getFunction(operation, Function.ALT_CONVENTION)
                    .invokeInt(new Object[]{input, null, null, null, null, UI_FORBIDDEN, output});
                if (success == 0) throw new IOException("Windows could not access the protected chat sign-in.");
                return output.data.getByteArray(0, output.length);
            } finally {
                buffer.clear();
                if (output.data != null) {
                    if (!encrypt) output.data.clear(output.length);
                    NativeLibrary.getInstance("Kernel32").getFunction("LocalFree", Function.ALT_CONVENTION)
                        .invokePointer(new Object[]{output.data});
                }
            }
        } catch (LinkageError | RuntimeException e) {
            throw new IOException("Windows credential protection is unavailable.", e);
        }
    }

    public static final class Blob extends Structure {
        public int length;
        public Pointer data;

        protected java.util.List<String> getFieldOrder() {
            return java.util.List.of("length", "data");
        }
    }
}

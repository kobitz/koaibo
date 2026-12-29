package com.group_finity.mascot.assistant;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** In-process llama.cpp access. All native calls and model lifetime changes are serialized. */
public final class EmbeddedLlm {
    public interface Bridge extends Library {
        void koa_init(byte[] directory);
        Pointer koa_open(byte[] path, byte[] projector, int layers, int threads, int context, int desktopPacing);
        void koa_close(Pointer model);
        int koa_vision(Pointer model, byte[] projector);
        Pointer koa_embed_open(byte[] path, int threads);
        int koa_embed(Pointer model, byte[] text, float[] output, int capacity);
        int koa_generate(Pointer model, byte[] system, byte[] user, byte[] image, int imageLength,
                         int maxTokens, byte[] output, int capacity);
    }

    private static Bridge bridge;
    private static Pointer model;
    private static String loadedKey;
    private static String loadedProjector;
    private static Pointer embeddingModel;
    private static String embeddingKey;

    private EmbeddedLlm() {}
    private static byte[] utf8(String value) {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        return java.util.Arrays.copyOf(bytes, bytes.length + 1);
    }

    private static String sha256(InputStream in) throws IOException {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            new java.security.DigestInputStream(in, digest).transferTo(java.io.OutputStream.nullOutputStream());
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }

    private static synchronized Bridge bridge() throws IOException {
        if (bridge != null) return bridge;
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        String arch = System.getProperty("os.arch", "");
        if (!(arch.equals("amd64") || arch.equals("x86_64")))
            throw new IOException("Embedded inference requires x86-64.");
        if (os.contains("linux")) {
            try {
                Path dir = Path.of(EmbeddedLlm.class.getProtectionDomain().getCodeSource()
                        .getLocation().toURI()).resolveSibling("llm").toRealPath();
                for (String name : new String[]{"libggml-base.so.1", "libggml.so.1", "libllama.so.1", "libmtmd.so.1"})
                    System.load(dir.resolve(name).toString());
                Bridge loaded = (Bridge) Native.loadLibrary(dir.resolve("libkoaibo_llm.so").toString(), Bridge.class);
                loaded.koa_init(utf8(dir.toString()));
                bridge = loaded;
                return loaded;
            } catch (LinkageError | RuntimeException | java.net.URISyntaxException failure) {
                throw new IOException("Cannot load the Linux llama.cpp runtime: " + failure.getMessage(), failure);
            }
        }
        if (!os.contains("windows")) throw new IOException("Unsupported inference platform.");
        String root = "/native/llm/";
        byte[] manifest;
        try (InputStream in = EmbeddedLlm.class.getResourceAsStream(root + "manifest.txt")) {
            if (in == null) throw new IOException("Embedded inference runtime is missing.");
            manifest = in.readAllBytes();
        }
        String version = sha256(new java.io.ByteArrayInputStream(manifest));
        Path dir = Path.of(System.getProperty("java.io.tmpdir"), "koaibo-llm-cache", version);
        Files.createDirectories(dir);
        // Multiple Koaibo instances can start together. Publish only complete, verified DLLs.
        try (var channel = java.nio.channels.FileChannel.open(dir.resolve("extract.lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            for (String line : new String(manifest, StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank()) continue;
                String[] entry = line.split(" ");
                if (entry.length != 2 || !entry[0].matches("[a-zA-Z0-9_.-]+") || !entry[1].matches("[0-9a-f]{64}"))
                    throw new IOException("Invalid native runtime manifest.");
                Path dest = dir.resolve(entry[0]);
                if (Files.isRegularFile(dest)) {
                    try (InputStream in = Files.newInputStream(dest)) {
                        if (sha256(in).equals(entry[1])) continue;
                    }
                }
                Path part = Files.createTempFile(dir, "extract-", ".part");
                try {
                    try (InputStream in = EmbeddedLlm.class.getResourceAsStream(root + entry[0])) {
                        if (in == null) throw new IOException("Missing native runtime file: " + entry[0]);
                        Files.copy(in, part, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    try (InputStream in = Files.newInputStream(part)) {
                        if (!sha256(in).equals(entry[1])) throw new IOException("Native runtime checksum failed: " + entry[0]);
                    }
                    Files.move(part, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(part); }
            }
        }
        try {
            // Load dependencies by absolute path before loading the bridge.
            for (String name : new String[]{"libomp.dll", "ggml-base.dll", "ggml.dll", "llama.dll", "mtmd.dll"})
                System.load(dir.resolve(name).toString());
            Bridge loaded = (Bridge) Native.loadLibrary(dir.resolve("koaibo_llm.dll").toString(), Bridge.class);
            loaded.koa_init(utf8(dir.toString()));
            bridge = loaded;
            return loaded;
        } catch (LinkageError | RuntimeException e) {
            throw new IOException("Cannot load embedded inference runtime: " + e.getMessage(), e);
        }
    }

    public static String generate(String path, String projector, int layers, int threads,
            int context, String system, String user, String imageBase64, int maxTokens) throws IOException {
        return generate(path, projector, layers, threads, context, system, user, imageBase64, maxTokens,
                AiSettings.embeddedDesktopPacing());
    }

    public static synchronized String generate(String path, String projector, int layers, int threads,
            int context, String system, String user, String imageBase64, int maxTokens,
            boolean desktopPacing) throws IOException {
        if (path == null || path.isBlank() || !Files.isRegularFile(Path.of(path)))
            throw new IOException("Embedded GGUF model is missing. Open Settings > Chat & AI > Provider & Models and choose Download Gemma 4 E2B IT QAT, or select a GGUF.");
        if (imageBase64 != null && (projector == null || projector.isBlank() || !Files.isRegularFile(Path.of(projector))))
            throw new IOException("Screen analysis requires a vision projector. Open Settings > Chat & AI > Provider & Models to download the default Gemma model and projector or select a matching GGUF.");
        Bridge api = bridge();
        String key = path + "\n" + layers + "\n" + threads + "\n" + context + "\n" + desktopPacing;
        if (!key.equals(loadedKey)) {
            close();
            model = api.koa_open(utf8(Path.of(path).toAbsolutePath().toString()), utf8(""), layers, threads, context, desktopPacing ? 1 : 0);
            if (model == null) throw new IOException("Could not load the GGUF model or projector. Check their compatibility and available memory.");
            loadedKey = key;
        }
        if (imageBase64 != null && !projector.equals(loadedProjector)) {
            if (api.koa_vision(model, utf8(Path.of(projector).toAbsolutePath().toString())) == 0) {
                loadedProjector = null;
                throw new IOException("Could not load the matching vision projector.");
            }
            loadedProjector = projector;
        }
        byte[] image;
        try { image = imageBase64 == null ? new byte[0] : Base64.getDecoder().decode(imageBase64); }
        catch (IllegalArgumentException e) { throw new IOException("Invalid image data.", e); }
        byte[] output = new byte[Math.max(4096, Math.min(65536, maxTokens * 32))];
        int count = api.koa_generate(model, utf8(system), utf8(user), image, image.length,
                Math.max(1, Math.min(maxTokens, context / 2)), output, output.length);
        if (count < 0) throw new IOException(switch (count) {
            case -2 -> "This model has no vision projector loaded.";
            case -3 -> "The GGUF chat template is unsupported.";
            case -4 -> "Inference failed or the prompt exceeds the configured context size.";
            case -5 -> "The generated response exceeded the output buffer.";
            default -> "Embedded inference failed.";
        });
        String reply = cleanChannels(new String(output, 0, count, StandardCharsets.UTF_8));
        if (reply.isEmpty()) throw new IOException("The local model did not produce a visible reply.");
        return reply;
    }

    static String cleanChannels(String text) {
        String start = "<|channel>";
        String end = "<channel|>";
        StringBuilder reply = new StringBuilder();
        int offset = 0;
        while (offset < text.length()) {
            int open = text.indexOf(start, offset);
            int close = text.indexOf(end, offset);
            if (close >= 0 && (open < 0 || close < open)) {
                // The backend may already have supplied the opener in the prompt.
                offset = close + end.length();
                continue;
            }
            if (open < 0) {
                reply.append(text, offset, text.length());
                break;
            }
            reply.append(text, offset, open);
            close = text.indexOf(end, open + start.length());
            if (close < 0) break;
            offset = close + end.length();
        }
        return reply.toString().trim();
    }

    public static synchronized float[] embed(String path, int threads, String text) throws IOException {
        if (path == null || path.isBlank() || !Files.isRegularFile(Path.of(path)))
            throw new IOException("Embedded embedding GGUF is missing.");
        Bridge api = bridge();
        String key = path + ":" + threads;
        if (!key.equals(embeddingKey)) {
            if (embeddingModel != null) api.koa_close(embeddingModel);
            embeddingModel = null;
            embeddingKey = null;
            embeddingModel = api.koa_embed_open(utf8(Path.of(path).toAbsolutePath().toString()), threads);
            if (embeddingModel == null) throw new IOException("Could not load the embedding model.");
            embeddingKey = key;
        }
        float[] buffer = new float[8192];
        int count = api.koa_embed(embeddingModel, utf8(text), buffer, buffer.length);
        if (count <= 0) throw new IOException("Embedding failed. Use a compatible pooled embedding GGUF.");
        return java.util.Arrays.copyOf(buffer, count);
    }

    /** Call off the UI thread if inference may be active. */
    public static synchronized void close() {
        if (model != null && bridge != null) bridge.koa_close(model);
        if (embeddingModel != null && bridge != null) bridge.koa_close(embeddingModel);
        embeddingModel = null;
        embeddingKey = null;
        model = null;
        loadedKey = null;
        loadedProjector = null;
    }
}

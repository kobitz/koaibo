package com.group_finity.mascot.assistant;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/** One PCM stream from PulseAudio or PipeWire's PulseAudio service. */
final class LinuxMicrophone implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(LinuxMicrophone.class.getName());
    private static final String CONTROL = "/usr/bin/pactl";
    private static final String RECORDER = "/usr/bin/parec";
    private volatile boolean closed;
    private volatile Process recorder;

    static boolean installed() {
        return Files.isExecutable(Path.of(CONTROL)) && Files.isExecutable(Path.of(RECORDER));
    }

    private String source() throws IOException, InterruptedException {
        Process query = new ProcessBuilder(CONTROL, "get-default-source")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!query.waitFor(3, TimeUnit.SECONDS) || query.exitValue() != 0)
                throw new IOException("Audio server unavailable");
            String name = new String(query.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (name.isEmpty() || name.startsWith("@") || name.endsWith(".monitor"))
                throw new IOException("Select a default sound device in Ubuntu Sound settings");
            return name;
        } finally {
            query.destroyForcibly();
        }
    }

    void capture(BiConsumer<byte[], Integer> accept) {
        byte[] chunk = new byte[3200]; // 100 ms, 16 kHz, signed 16-bit mono
        boolean warned = false;
        while (!closed) {
            try {
                String device = source();
                if (closed) return;
                Process process = new ProcessBuilder(RECORDER, "--raw", "--format=s16le", "--rate=16000",
                        "--channels=1", "--latency-msec=50", "--client-name=Koaibo", "--device=" + device)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                recorder = process;
                boolean switching = false;
                try (var input = process.getInputStream()) {
                    int chunks = 0;
                    while (!closed && input.readNBytes(chunk, 0, chunk.length) == chunk.length) {
                        if (closed) return;
                        // Follow input changes without ever substituting an output monitor.
                        if (++chunks % 30 == 0 && !source().equals(device)) { switching = true; break; }
                        accept.accept(chunk, chunk.length);
                        warned = false;
                    }
                } finally {
                    process.destroy();
                    recorder = null;
                }
                if (!closed && !switching) throw new IOException("Audio stream disconnected");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException unavailable) {
                if (closed) return;
                if (!warned) LOG.warning("Microphone"
                        + " unavailable. Retrying. " + unavailable.getMessage());
                warned = true;
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    @Override public void close() {
        closed = true;
        Process process = recorder;
        if (process != null) process.toHandle().destroy();
    }
}

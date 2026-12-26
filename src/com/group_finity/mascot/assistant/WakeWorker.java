package com.group_finity.mascot.assistant;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import javax.swing.SwingUtilities;
import static com.group_finity.mascot.assistant.IntegrationConfig.*;

/** Bounded handoff so model loading and recognition never block the microphone. */
final class WakeWorker implements AutoCloseable {
    static final Map<Integer,AssistantHost> hosts = new ConcurrentSkipListMap<>();
    static volatile String status = "Inactive";
    static String currentStatus() {
        if (testing!=0 && System.nanoTime() >= testing) {
            testing=0;
            status="No wake word detected";
        }
        return status;
    }
    private static volatile long testing;
    private static final byte[] RESET = new byte[0];
    private final BlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(12);
    private final Function<byte[],String> transcribe;
    private volatile Process process;
    private volatile boolean closed, busy;
    private boolean suppressed, test;
    private AssistantHost target;

    static boolean enabled() { return Boolean.parseBoolean(settings().getProperty("OpenWakeWord")); }

    static void test() {
        if (!enabled() || !VoiceCommandListener.getInstance().isRunning()) {
            status = "Save wake mode and enable a mascot’s Assistant Mode first";
            return;
        }
        testing = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        status = "Test · say your wake word within 15 seconds";
    }

    WakeWorker(Function<byte[],String> transcribe) {
        this.transcribe = transcribe;
        async("wake-detector", this::run);
    }

    void feed(byte[] pcm, int len) {
        boolean mute = CloudSpeech.muted() || busy;
        if (mute && !suppressed) { frames.clear(); frames.offer(RESET); }
        suppressed = mute;
        if (!mute && !closed && !frames.offer(Arrays.copyOf(pcm, len))) {
            frames.clear();
            frames.offer(RESET);
        }
    }

    private void run() {
        status = "Loading openWakeWord…";
        try {
            File python = WhisperProcess.findPython();
            File script = new File("wakeword_server.py").getAbsoluteFile();
            if (python == null || !script.isFile()) throw new IOException();
            Properties p = settings();
            Process proc = new ProcessBuilder(python.getAbsolutePath(), script.getAbsolutePath(),
                p.getProperty("WakeModel",""), p.getProperty("WakeThreshold","0.5"),
                p.getProperty("WakeTimeout","5")).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            process = proc;
            if (closed) { proc.destroy(); return; }
            try (var in = proc.inputReader()) {
                if (!"READY".equals(in.readLine())) throw new IOException();
                frames.clear();
                status = "Ready";
                async("wake-audio", () -> write(proc));
                String event;
                while (!closed && (event = in.readLine()) != null) receive(event);
            }
        } catch (Exception ignored) {
            // No fallback to continuous microphone transcription.
        } finally {
            if (!closed) status = "Wake detector unavailable · check voice setup and model";
            close();
        }
    }

    private void write(Process proc) {
        try (var out = new DataOutputStream(proc.getOutputStream())) {
            while (!closed) {
                byte[] b = frames.poll(1, TimeUnit.SECONDS);
                if (b == null) continue;
                out.writeInt(b.length);
                out.write(b);
                out.flush();
            }
        } catch (Exception ignored) { proc.destroy(); }
    }

    private void receive(String event) {
        if (closed || CloudSpeech.muted()) return;
        if (event.equals("WAKE")) {
            test = testing != 0 && System.nanoTime() < testing;
            testing = 0;
            target = null;
            if (test) { status = "Wake word detected"; return; }
            String name = settings().getProperty("WakeTarget","").trim();
            for (AssistantHost host : hosts.values()) {
                if (!host.isDisposed() && (name.isBlank() || name.equalsIgnoreCase(host.getImageSet()))) {
                    target = host;
                    break;
                }
            }
            AssistantHost h = target;
            status = h == null ? "Target mascot unavailable" : "Listening…";
            if (h != null) SwingUtilities.invokeLater(() -> {
                if (closed || h.isDisposed()) return;
                new AssistantSupport(h).ensureFreshBubble();
                h.assistantBubble().showListening(h.getBounds());
            });
            return;
        }
        AssistantHost h = target;
        target = null;
        if (h == null || test || h.isDisposed()) return;
        String command = "";
        if (event.startsWith("AUDIO ")) {
            busy = true;
            try {
                status = "Transcribing…";
                String text = transcribe.apply(Base64.getDecoder().decode(event.substring(6)));
                if (text != null) command = text.strip();
                if (settings().getProperty("WakeModel","").isBlank()) command = command.replaceFirst("(?i)^(?:hey[, ]+)?jarvis\\b[ ,.!?]*", "");
            } finally { busy = false; }
        }
        if (closed || h.isDisposed() || !hosts.containsKey(h.getId())) return;
        status = "Ready";
        if (!command.isBlank()) new AssistantInput(h).handleTextInput(command, h.getImageSet(), h.getConfiguration());
        else SwingUtilities.invokeLater(() -> {
            if (h.assistantBubble()!=null) h.assistantBubble().dismiss();
        });
    }

    public void close() {
        closed = true;
        frames.clear();
        if (process != null) process.destroy();
    }
}

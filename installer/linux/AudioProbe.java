package com.group_finity.mascot.assistant;

import com.group_finity.mascot.Main;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.concurrent.*;

/** Packaged app, private PulseAudio daemon, deterministic transcript and loopback AI responses. */
public class AudioProbe {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void play(String sink) throws Exception {
        Process player = new ProcessBuilder("/usr/bin/pacat", "--playback", "--device=" + sink,
                "--rate=16000", "--channels=1", "--format=s16le", "--latency-msec=50").start();
        byte[] samples = new byte[64000];
        for (int i = 1; i < samples.length; i += 2)
            samples[i] = (byte) ((i / 40 % 2 == 0) ? 15 : -15);
        try (var out = player.getOutputStream()) { out.write(samples); }
        check(player.waitFor() == 0, "playback");
    }

    static void request(OllamaClient client) throws Exception {
        var reply = new CompletableFuture<String>();
        client.generate("Fixture", "test", new OllamaClient.Callback() {
            public void onResponse(String text) { reply.complete(text); }
            public void onError(String error) { reply.completeExceptionally(new AssertionError(error)); }
        });
        check("probe reply".equals(reply.get(10, TimeUnit.SECONDS)), "response");
    }

    public static void main(String[] args) throws Exception {
        if (!System.getenv("PULSE_SERVER").endsWith("/runtime/sock")) throw new AssertionError("Private server required");
        var system = SystemControl.get();
        check(system.volume(98) && system.press(SystemControl.Key.VOLUME_UP)
                && system.press(SystemControl.Key.MUTE) && system.press(SystemControl.Key.MUTE), "virtual sink controls");
        var props = Main.getInstance().getProperties();
        try (var in = Files.newInputStream(Path.of("conf/settings.properties"))) { props.load(in); }
        check(!AssistantShared.aiEnabled() && !AssistantShared.whisperVoiceEnabled()
                && "ollama".equals(AiSettings.provider()), "fresh defaults");
        props.setProperty("WhisperVoiceEnabled", "true");
        props.setProperty("VoicePollMs", "1000");
        var heard = new CompletableFuture<String>();
        var listener = VoiceCommandListener.getInstance();
        listener.register("Koaibo", heard::complete);
        Thread.sleep(2500);
        play("output");
        Thread.sleep(1500);
        check(!heard.isDone(), "output leaked into mic");
        check(new ProcessBuilder("/usr/bin/pactl", "set-default-source", "testmic").start().waitFor() == 0,
                "virtual microphone switch");
        Thread.sleep(3600);
        play("micfeed");
        check(heard.get(15, TimeUnit.SECONDS).contains("jump"), "voice dispatch");
        listener.unregister("Koaibo");
        props.setProperty("WhisperVoiceEnabled", "false");
        props.setProperty("AiEnabled", "true");
        AssistantShared.setMascotActive(1, true);
        check(AssistantShared.ensureAudioBuffer() == null, "output opt-in");
        props.setProperty("LinuxSystemAudio", "true");
        check(AssistantShared.ensureAudioBuffer() != null, "output capture");
        play("micfeed");
        check(AudioTranscriptBuffer.currentSysRms < 100, "mic leaked into output");
        play("output");
        check(AudioTranscriptBuffer.currentSysRms > 100, "output signal");
        check(new ProcessBuilder("/usr/bin/pactl", "set-default-sink", "initialfeed").start().waitFor() == 0,
                "switch output");
        Thread.sleep(3400);
        play("output");
        check(AudioTranscriptBuffer.currentSysRms < 100, "old output retained");
        play("initialfeed");
        check(AudioTranscriptBuffer.currentSysRms > 100, "new output unavailable");
        AssistantShared.setMascotActive(1, false);
        check(new ProcessBuilder("/usr/bin/pactl", "set-default-sink", "output").start().waitFor() == 0,
                "reset output");

        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String path = exchange.getRequestURI().getPath();
            byte[] body = (path.equals("/api/generate") ? "{\"response\":\"probe reply\",\"done\":true}"
                    : "{\"choices\":[{\"message\":{\"content\":\"probe reply\"}}]}").getBytes();
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            props.setProperty("OllamaEndpoint", url + "/api/generate");
            request(OllamaClient.fromSettings());
            request(new OllamaClient(AiSettings.PROVIDER_OPENAI, url + "/v1/chat/completions", "fixture", "test"));
        } finally { server.stop(0); }
        System.out.println("PASS private microphone, voice dispatch, output capture and AI clients");
        System.exit(0);
    }
}

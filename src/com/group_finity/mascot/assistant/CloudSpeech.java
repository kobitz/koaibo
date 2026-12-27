package com.group_finity.mascot.assistant;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Properties;
import java.util.function.Consumer;
import javax.sound.sampled.*;
import static com.group_finity.mascot.assistant.IntegrationConfig.*;

/** One interruptible playback channel. Never send prompts, screenshots or tool events. */
final class CloudSpeech {
    static final String LOCAL = "Local eSpeak NG";
    static final String FISH = "Fish Audio", ELEVEN = "ElevenLabs";
    private static volatile Thread current;
    private static volatile long mutedUntil = System.nanoTime();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();

    static synchronized void stop() {
        if (current != null) current.interrupt();
        current = null;
    }

    static boolean muted() { return System.nanoTime() - mutedUntil < 0; }

    static byte[] audioResponse(int status, String contentType, byte[] body) throws IOException {
        if (status/100 != 2) throw new IOException("Speech HTTP " + status);
        if (body.length < 2 || contentType.contains("json")) throw new IOException("Invalid audio");
        return body;
    }

    static void speak(String character, String text, boolean voice) {
        Properties p = settings();
        if ("Off".equals(p.getProperty("SpeechProvider","Off")) ||
            (!voice && !Boolean.parseBoolean(p.getProperty("SpeakTyped")))) return;
        try { play(p, LOCAL.equals(p.getProperty("SpeechProvider")) ? new Properties() : keys(), character, text, s -> { if (!s.equals("Playback finished")) java.util.logging.Logger.getLogger("CloudSpeech").warning(s); }); }
        catch (IOException e) { java.util.logging.Logger.getLogger("CloudSpeech").warning("Cannot read credentials"); }
    }

    static HttpRequest request(Properties p, Properties secrets, String character, String text) throws IOException {
        String provider = p.getProperty("SpeechProvider", "Off");
        boolean fish = FISH.equals(provider);
        if (!fish && !ELEVEN.equals(provider)) throw new IOException("Select a speech provider");
        String token = key(fish ? "FISH_API_KEY" : "ELEVENLABS_API_KEY", secrets);
        String prefix = fish ? "Fish" : "Eleven";
        String id = p.getProperty(prefix + "Voice." + character, p.getProperty(prefix + "Voice", "")).strip();
        if (token.isEmpty() || !id.matches("[A-Za-z0-9_-]{1,150}")) throw new IOException("Check API key and voice ID");
        String model = p.getProperty(prefix + "Model", fish ? "s3-pro" : "eleven_flash_v2_5");
        String url = fish ? "https://api.fish.audio/v1/tts" :
            "https://api.elevenlabs.io/v1/text-to-speech/" + id + "?output_format=pcm_24000";
        var b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/json");
        if (fish) b.header("Authorization", "Bearer " + token).header("model", model);
        else b.header("xi-api-key", token);
        String body = "{\"text\":" + quote(text) + (fish ? ",\"reference_id\":" + quote(id) +
            ",\"format\":\"wav\"" : ",\"model_id\":" + quote(model)) + "}";
        return b.POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    static byte[] localSpeech(String text) throws IOException, InterruptedException {
        if (!com.sun.jna.Platform.isLinux()) throw new IOException("Local voice requires Linux");
        Process p = new ProcessBuilder("/usr/bin/espeak-ng", "--stdin", "--stdout", "-b", "1")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            var audio = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { return p.getInputStream().readNBytes(16 * 1024 * 1024); }
                catch (IOException error) { throw new UncheckedIOException(error); }
            });
            try (var input = p.getOutputStream()) {
                input.write(text.substring(0, Math.min(2000, text.length())).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (!p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0)
                throw new IOException("Local speech synthesis failed");
            return audio.join();
        } finally { if (p.isAlive()) p.destroyForcibly(); }
    }

    static synchronized void play(Properties p, Properties secrets, String character, String text, Consumer<String> status) {
        stop();
        current = new Thread(() -> {
            try {
                boolean local = LOCAL.equals(p.getProperty("SpeechProvider"));
                byte[] audio;
                if (local) audio = localSpeech(text);
                else {
                    var r = HTTP.send(request(p, secrets, character, text), HttpResponse.BodyHandlers.ofByteArray());
                    audio = audioResponse(r.statusCode(),r.headers().firstValue("Content-Type").orElse(""),r.body());
                }
                if (current != Thread.currentThread()) return;
                playAudio(audio, local || FISH.equals(p.getProperty("SpeechProvider")),
                          Integer.parseInt(p.getProperty("SpeechVolume","80")));
                if (current == Thread.currentThread()) status.accept("Playback finished");
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                if (current == Thread.currentThread()) status.accept("Voice unavailable · " +
                    (e instanceof IOException && e.getMessage()!=null ? e.getMessage() : "Check sound device and settings"));
            }
        }, "cloud-speech");
        current.setDaemon(true);
        current.start();
    }

    static AudioInputStream decode(byte[] bytes, boolean wav) throws Exception {
        var raw = new ByteArrayInputStream(bytes);
        return wav ? AudioSystem.getAudioInputStream(raw) :
            new AudioInputStream(raw,new AudioFormat(24000,16,1,true,false),bytes.length/2);
    }

    static void playAudio(byte[] bytes, boolean wav, int volume) throws Exception {
        try (AudioInputStream audio = decode(bytes,wav)) {
            AudioFormat f = audio.getFormat();
            if (f.getSampleSizeInBits()!=16 || f.isBigEndian() || !AudioFormat.Encoding.PCM_SIGNED.equals(f.getEncoding()))
                throw new IOException("Expected 16-bit PCM");
            try (SourceDataLine out = AudioSystem.getSourceDataLine(f)) {
                out.open(f, Math.round(f.getSampleRate()/10)*f.getFrameSize());
                out.start();
                byte[] b = new byte[2048];
                int n;
                while ((n = audio.read(b)) > 0) {
                    if (current != Thread.currentThread() || Thread.currentThread().isInterrupted()) { out.flush(); return; }
                    for (int i=0; i+1<n; i+=2) {
                        int s = ((b[i]&255) | (b[i+1]<<8)) * Math.max(0,Math.min(100,volume))/100;
                        b[i]=(byte)s;
                        b[i+1]=(byte)(s>>8);
                    }
                    mutedUntil = System.nanoTime() + 900_000_000L;
                    out.write(b,0,n);
                }
                out.drain();
            }
        }
    }
}

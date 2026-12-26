package com.group_finity.mascot.assistant;

import com.group_finity.mascot.shop.MiniJson;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class IntegrationTest {
    public static void main(String[] args) throws Exception {
        String session = HermesAgent.session("A");
        assert session.equals(HermesAgent.session("A"));
        assert !session.equals(HermesAgent.session("B"));
        HermesAgent.reset();
        assert !session.equals(HermesAgent.session("A"));
        try { new HermesClient("http://example.org",""); throw new AssertionError("remote HTTP"); }
        catch (IllegalArgumentException ok) {}
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var requests = new CopyOnWriteArrayList<String>();
        var turns = new AtomicInteger();
        var stopped = new AtomicBoolean();
        server.createContext("/v1/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
            requests.add(path + " " + body);
            String result = "{}";
            if (path.endsWith("/runs")) result = "{\"run_id\":\"run_a\",\"status\":\"started\"}";
            if (path.endsWith("/run_a")) result = switch(turns.getAndIncrement()) {
                case 0 -> """
                    {"status":"waiting_for_approval","pending_controls":[{"kind":"approval","command":"test",
                     "prompt_id":"p1","execution_generation":4,"choices":["once","deny"]}]}
                    """;
                case 1 -> """
                    {"status":"running","pending_controls":[{"kind":"clarify","question":"Which?",
                     "prompt_id":"p2","execution_generation":4}]}
                    """;
                default -> "{\"status\":\"completed\",\"output\":\"Done\"}";
            };
            if (path.endsWith("/stop")) stopped.set(true);
            if (path.endsWith("/capabilities")) result="{\"features\":{\"runs\":true}}";
            byte[] bytes = result.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders("Bearer test".equals(exchange.getRequestHeaders().getFirst("Authorization")) ? 200 : 401,bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:"+server.getAddress().getPort();
            var client = new HermesClient(base+"/v1","test");
            client.check();
            String result = client.run("text \"quoted\"\n",session,()->false,()->{},
                (approval,message) -> approval ? "once" : "A");
            assert result.equals("Done");
            assert requests.stream().anyMatch(s -> s.contains("/approval") && s.contains("\"choice\":\"once\"") && s.contains("\"request_id\":\"p1\""));
            assert requests.stream().anyMatch(s -> s.contains("/clarify") && s.contains("\"answer\":\"A\""));
            assert !stopped.get();
            var cancel = new AtomicBoolean();
            try {
                client.run("stop",session,cancel::get,()->cancel.set(true),(approval,message)->"once");
                throw new AssertionError("cancellation ignored");
            } catch (CancellationException expected) { assert stopped.get(); }
            try { new HermesClient(base,"wrong").check(); throw new AssertionError("authentication ignored"); }
            catch (java.io.IOException expected) { assert expected.getMessage().contains("401"); }
            turns.set(0);
            client.run("deny",session,()->false,()->{},(approval,message)->approval ? "deny" : "A");
            assert requests.stream().anyMatch(s -> s.contains("/approval") && s.contains("\"choice\":\"deny\""));
        } finally { server.stop(0); }

        assert MiniJson.parse(IntegrationConfig.quote("x\n\"\\")).equals("x\n\"\\");
        var p = new Properties();
        var keys = new Properties();
        keys.setProperty("FISH_API_KEY","test");
        keys.setProperty("ELEVENLABS_API_KEY","test");
        p.setProperty("SpeechProvider",CloudSpeech.FISH);
        p.setProperty("FishVoice","voice1");
        var fish = CloudSpeech.request(p,keys,"A","Hello");
        assert fish.uri().getHost().equals("api.fish.audio");
        assert fish.headers().firstValue("model").isPresent();
        p.setProperty("SpeechProvider",CloudSpeech.ELEVEN);
        p.setProperty("ElevenVoice","voice1");
        p.setProperty("ElevenVoice.B","voice2");
        var eleven = CloudSpeech.request(p,keys,"B","Hello");
        assert eleven.uri().getPath().endsWith("/voice2");
        assert eleven.uri().getQuery().equals("output_format=pcm_24000");
        assert eleven.headers().firstValue("xi-api-key").isPresent();
        assert !eleven.headers().firstValue("Authorization").isPresent();
        assert CloudSpeech.request(p,keys,"A","Hello").uri().getPath().endsWith("/voice1");
        byte[] samples = new byte[4800];
        var buffer = new java.io.ByteArrayOutputStream();
        try (var pcm = CloudSpeech.decode(samples,false)) {
            assert pcm.getFormat().getSampleRate()==24000 && pcm.getFrameLength()==2400;
            javax.sound.sampled.AudioSystem.write(pcm,javax.sound.sampled.AudioFileFormat.Type.WAVE,buffer);
        }
        try (var wav = CloudSpeech.decode(buffer.toByteArray(),true)) {
            assert wav.getFrameLength()==2400 && wav.getFormat().getChannels()==1;
        }
        for (int code : new int[]{401,429,500,200}) {
            try { CloudSpeech.audioResponse(code,"application/json",new byte[10]); throw new AssertionError(); }
            catch (java.io.IOException ok) {}
        }
        CloudSpeech.stop();
        assert !CloudSpeech.muted();
    }
}

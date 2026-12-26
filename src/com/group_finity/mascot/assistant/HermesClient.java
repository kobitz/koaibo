package com.group_finity.mascot.assistant;

import com.group_finity.mascot.shop.MiniJson;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import static com.group_finity.mascot.assistant.IntegrationConfig.quote;

/** One turn per client. The gateway owns tool execution and transcript history. */
final class HermesClient {
    static final String DEFAULT = "http://127.0.0.1:8642";
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5)).build();
    private final String base, key;

    HermesClient(String url, String key) {
        URI uri = URI.create(url.strip());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null ||
            uri.getFragment() != null || !("https".equalsIgnoreCase(uri.getScheme()) ||
            ("http".equalsIgnoreCase(uri.getScheme()) &&
            Set.of("localhost","127.0.0.1","[::1]").contains(uri.getHost().toLowerCase(Locale.ROOT)))))
            throw new IllegalArgumentException("Use a loopback address or HTTPS");
        base = uri.toString().replaceFirst("/+$", "").replaceFirst("/v1$", "");
        this.key = key;
    }

    private Map<?,?> call(String path, String json) throws IOException, InterruptedException {
        var b = HttpRequest.newBuilder(URI.create(base + "/v1/" + path)).timeout(Duration.ofSeconds(15));
        if (!key.isBlank()) b.header("Authorization", "Bearer " + key);
        if (json != null) b.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json));
        if ("runs".equals(path)) b.header("Idempotency-Key", UUID.randomUUID().toString());
        var r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode()/100 != 2) throw new IOException("Gateway HTTP " + r.statusCode());
        if (r.body().isBlank()) return Map.of();
        if (MiniJson.parse(r.body()) instanceof Map<?,?> m) return m;
        throw new IOException("Unexpected gateway response");
    }

    void check() throws Exception {
        if (!call("capabilities", null).containsKey("features")) throw new IOException("Check Hermes API version");
        call("models", null);
    }

    interface Prompt {
        String answer(boolean approval, String message) throws Exception;
    }

    private void respond(String path, Map<?,?> prompt, Prompt ui, BooleanSupplier stopped) throws Exception {
        boolean approval = "approval".equals(prompt.get("kind"));
        if (!approval && !"clarify".equals(prompt.get("kind"))) throw new IOException("Unsupported prompt");
        if (!(prompt.get("prompt_id") instanceof String id) ||
            !(prompt.get("execution_generation") instanceof Number gen)) throw new IOException("Missing prompt identity");
        StringBuilder message = new StringBuilder();
        for (String field : List.of("description","command","question","choices")) {
            Object value = prompt.get(field);
            if (value != null && !value.toString().isBlank()) message.append(value).append('\n');
        }
        if (message.isEmpty() || (approval && !prompt.containsKey("command") && !prompt.containsKey("description"))) throw new IOException("Empty prompt");
        String reply = ui.answer(approval, message.toString());
        if (stopped.getAsBoolean() || reply == null) throw new CancellationException();
        if (approval && !reply.equals("once")) reply = "deny";
        call(path + (approval ? "/approval" : "/clarify"),
             "{\"request_id\":" + quote(id) + ",\"execution_generation\":" + gen.longValue() +
             (approval ? ",\"choice\":" : ",\"answer\":") + quote(reply) + "}");
    }

    String run(String input, String session, BooleanSupplier stopped, Runnable working, Prompt ui) throws Exception {
        if (stopped.getAsBoolean()) throw new CancellationException();
        var start = call("runs", "{\"input\":" + quote(input) + ",\"session_id\":" + quote(session) + "}");
        if (!(start.get("run_id") instanceof String id) || !id.matches("[A-Za-z0-9_-]+"))
            throw new IOException("Missing run ID");
        String path = "runs/" + id;
        boolean terminal = false;
        String state = String.valueOf(start.get("status"));
        try {
            working.run();
            long deadline = System.nanoTime() + Duration.ofMinutes(15).toNanos();
            Set<String> handled = new HashSet<>();
            while (!stopped.getAsBoolean()) {
                if (System.nanoTime() > deadline) throw new IOException("Run timed out");
                var status = call(path, null);
                state = String.valueOf(status.get("status"));
                if (stopped.getAsBoolean()) break;
                switch (state) {
                    case "completed" -> {
                        terminal = true;
                        if (status.get("output") instanceof String output && !output.isBlank()) return output;
                        throw new IOException("No response");
                    }
                    case "cancelled", "failed", "interrupted" -> {
                        terminal = true;
                        throw new IOException("Run " + state);
                    }
                    case "queued","started","running","stopping","waiting_for_approval","waiting_for_clarification" -> {}
                    default -> throw new IOException("Unknown run state. Check Hermes before retrying");
                }
                if (status.get("pending_controls") instanceof List<?> list && !list.isEmpty()) {
                    if (!(list.get(0) instanceof Map<?,?> control)) throw new IOException("Invalid control");
                    String token = control.get("execution_generation") + "/" + control.get("prompt_id");
                    if (handled.add(token)) respond(path, control, ui, stopped);
                } else if (state.startsWith("waiting_for_")) {
                    throw new IOException("Gateway cannot expose this prompt safely");
                }
                Thread.sleep(400);
            }
            throw new CancellationException();
        } finally {
            if (!terminal) {
                try {
                    if ("queued".equals(state)) {
                        try { call(path + "/cancel", "{}"); }
                        catch (IOException race) { call(path + "/stop", "{}"); }
                    }
                    else call(path + "/stop", "{}");
                } catch (Exception e) {
                    throw new IOException("Could not confirm stop. Check the gateway before retrying");
                }
            }
        }
    }
}

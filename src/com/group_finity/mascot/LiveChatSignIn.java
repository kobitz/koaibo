package com.group_finity.mascot;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Browser authorization with an ephemeral, state-checked loopback callback. */
final class LiveChatSignIn {
    record Grant(String code, String verifier, String redirect) {}

    static Grant authorize(String endpoint, String clientId, String scopes, String host, int port, String path,
                           String extraQuery, Consumer<URI> openBrowser) throws Exception {
        var address = new InetSocketAddress(host, port);
        String verifier = randomCode();
        String state = randomCode();
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        var result = new CompletableFuture<String>();
        var callback = HttpServer.create(address, 0);
        String redirect = "http://" + host + ":" + callback.getAddress().getPort() + path;
        try {
            callback.createContext(path, exchange -> {
                try (exchange) {
                    var query = callbackParameters(exchange.getRequestURI().getRawQuery());
                    boolean expected = "GET".equals(exchange.getRequestMethod())
                        && path.equals(exchange.getRequestURI().getPath())
                        && state.equals(query.get("state"));
                    String code = query.get("code");
                    boolean authorized = expected && code != null && !code.isBlank();
                    byte[] response = (authorized ? "Sign-in returned to Koaibo. You can close this tab."
                        : "Sign-in did not complete. Return to Koaibo to try again.")
                        .getBytes(StandardCharsets.UTF_8);
                    try {
                        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                        exchange.getResponseHeaders().set("Cache-Control", "no-store");
                        exchange.sendResponseHeaders(authorized ? 200 : 400, response.length);
                        exchange.getResponseBody().write(response);
                    } finally {
                        if (authorized) result.complete(code);
                        else if (expected && query.containsKey("error"))
                            result.completeExceptionally(new IOException("Authorization was declined."));
                    }
                }
            });
            callback.start();
            openBrowser.accept(URI.create(endpoint + "?response_type=code&client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirect) + "&scope=" + encode(scopes) + "&state=" + encode(state)
                + "&code_challenge=" + encode(challenge) + "&code_challenge_method=S256" + extraQuery));
            String code;
            try { code = result.get(5, TimeUnit.MINUTES); }
            catch (java.util.concurrent.TimeoutException e) { throw new IOException("Sign-in timed out."); }
            catch (java.util.concurrent.ExecutionException e) { throw new IOException("Sign-in was declined."); }
            return new Grant(code, verifier, redirect);
        } finally {
            callback.stop(0);
        }
    }

    private static String randomCode() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static Map<String, String> callbackParameters(String raw) {
        var values = new HashMap<String, String>();
        if (raw == null) return values;
        try {
            for (String field : raw.split("&")) {
                int equals = field.indexOf('=');
                if (equals <= 0) continue;
                String key = URLDecoder.decode(field.substring(0, equals), StandardCharsets.UTF_8);
                String value = URLDecoder.decode(field.substring(equals + 1), StandardCharsets.UTF_8);
                if (values.putIfAbsent(key, value) != null) return Map.of();
            }
            return values;
        } catch (IllegalArgumentException e) {
            return Map.of();
        }
    }

    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}

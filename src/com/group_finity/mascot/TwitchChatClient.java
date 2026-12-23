package com.group_finity.mascot;

import com.group_finity.mascot.shop.MiniJson;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** A desktop Twitch user session. Network work runs on this session's worker. */
final class TwitchChatClient implements LiveChatClient {
    static final String PUBLIC_CLIENT_ID = "e56v2qe1uyar1bka1ihhe4osvijuk7";
    private static final String SCOPES = "user:read:chat user:write:chat";
    private static final String AUTH = "https://id.twitch.tv/oauth2/";
    private static final String HELIX = "https://api.twitch.tv/helix/";
    private static final URI EVENTSUB = URI.create("wss://eventsub.wss.twitch.tv/ws");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();


    private final String clientId;
    private String channel;
    private final Runnable signedIn;
    static final String REDIRECT = "http://localhost:18274/twitch/callback";
    private final Consumer<URI> openBrowser;
    private final Consumer<String> status;
    private final Consumer<ChatMessage> receive;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "TwitchChat");
        thread.setDaemon(true);
        return thread;
    });
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private volatile boolean closed;
    private volatile boolean connected;
    private volatile WebSocket socket;
    private final Authorization authorization;
    private String broadcaster;

    private static final class Authorization {
        private final LiveChatCredentials credentials;
        private volatile String token;
        private String refreshToken = "";

        Authorization(LiveChatCredentials credentials) { this.credentials = credentials; }
        private volatile String sender;
        private volatile String login;
    }

    TwitchChatClient(String clientId, LiveChatCredentials credentials, Consumer<URI> openBrowser, Runnable signedIn,
                     Consumer<String> status, Consumer<ChatMessage> receive) {
        this(clientId, new Authorization(credentials), openBrowser, signedIn, status, receive);
    }

    private TwitchChatClient(String clientId, Authorization authorization, Consumer<URI> openBrowser,
                             Runnable signedIn, Consumer<String> status, Consumer<ChatMessage> receive) {
        this.clientId = clientId;
        this.authorization = authorization;
        this.openBrowser = openBrowser;
        this.signedIn = signedIn;
        this.status = status;
        this.receive = receive;
    }

    @Override public boolean isConnected() { return connected && !closed; }
    @Override public boolean isClosed() { return closed; }

    @Override public void start(boolean restore) {
        submit(() -> {
            if (restore) {
                authorization.refreshToken = authorization.credentials.read();
                refreshAccess();
            } else {
                var grant = LiveChatSignIn.authorize(AUTH + "authorize", clientId, SCOPES, "localhost", 18274,
                    "/twitch/callback", "", openBrowser);
                setTokens(checked(form("token", "client_id=" + encode(clientId)
                    + "&grant_type=authorization_code&code=" + encode(grant.code())
                    + "&redirect_uri=" + encode(grant.redirect()) + "&code_verifier=" + encode(grant.verifier()))));
            }
            validate();
            worker.scheduleWithFixedDelay(() -> submit(this::validate), 1, 1, TimeUnit.HOURS);
            signedIn.run();
        });
    }

    @Override public void join(String channelLogin, Runnable accepted, Consumer<String> rejected) {
        submit(() -> {
            var data = checked(request("GET", HELIX + "users?login=" + encode(channelLogin), null));
            if (!(data.get("data") instanceof List<?> users) || users.isEmpty()) {
                rejected.accept("Twitch channel not found.");
                return;
            }
            disconnectSocket();
            channel = channelLogin;
            broadcaster = text(object(users.get(0)), "id");
            seen.clear();
            accepted.run();
            openSocket(EVENTSUB, null);
        });
    }

    @Override public LiveChatClient forRoom(Consumer<String> status, Consumer<ChatMessage> receive) {
        return new TwitchChatClient(clientId, authorization, null, null, status, receive);
    }

    private void disconnectSocket() {
        connected = false;
        var oldSocket = socket;
        socket = null;
        if (oldSocket != null) oldSocket.abort();
    }

    private void setTokens(Map<?, ?> data) throws IOException {
        authorization.token = text(data, "access_token");
        if (authorization.token.isEmpty()) throw new IOException("Twitch did not return an access token.");
        String replacement = text(data, "refresh_token");
        if (!replacement.isEmpty()) {
            authorization.refreshToken = replacement;
            authorization.credentials.save(replacement);
        }
    }

    private void refreshAccess() throws Exception {
        setTokens(checked(form("token", "client_id=" + encode(clientId)
            + "&grant_type=refresh_token&refresh_token=" + encode(authorization.refreshToken))));
    }

    private void validate() throws Exception {
        synchronized (authorization) {
            var response = request("GET", AUTH + "validate", null);
            if (response.statusCode() == 401 && !authorization.refreshToken.isEmpty()) {
                refreshAccess();
                response = request("GET", AUTH + "validate", null);
            }
            var user = checked(response);
            if (!clientId.equals(text(user, "client_id")) || !(user.get("scopes") instanceof List<?> scopes)
                    || !scopes.contains("user:read:chat") || !scopes.contains("user:write:chat"))
                throw new IOException("Twitch chat read and write permissions are required.");
            authorization.sender = text(user, "user_id");
            authorization.login = text(user, "login");
            if (authorization.sender.isEmpty()) throw new IOException("Twitch did not return an account ID.");
        }
    }

    @Override public void send(String target, String message, Consumer<String> result) {
        if (!isConnected()) { result.accept("Twitch chat is disconnected."); return; }
        submit(() -> {
            try {
                if (!isConnected() || !target.equals(channel)) {
                    result.accept("Twitch is no longer connected to that channel.");
                    return;
                }
                var response = request("POST", HELIX + "chat/messages",
                    "{\"broadcaster_id\":" + quote(broadcaster) + ",\"sender_id\":" + quote(authorization.sender)
                    + ",\"message\":" + quote(message) + "}");
                if (response.statusCode() == 401) {
                    validate();
                    result.accept("Twitch session refreshed. Press Send again to post.");
                    return;
                }
                var sent = checked(response);
                boolean accepted = sent.get("data") instanceof List<?> list && !list.isEmpty()
                    && Boolean.TRUE.equals(object(list.get(0)).get("is_sent"));
                result.accept(accepted ? null : "Twitch did not accept the message. Check the channel's chat restrictions.");
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                if (!closed) result.accept("Could not send the Twitch message. Check the connection and try again.");
            }
        });
    }

    private void openSocket(URI uri, WebSocket previous) throws Exception {
        if (!"wss".equals(uri.getScheme()) || !EVENTSUB.getHost().equals(uri.getHost())
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getUserInfo() != null)
            throw new IOException("Twitch returned an invalid reconnect address.");
        var opening = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
            .buildAsync(uri, new Listener(previous));
        WebSocket next;
        try { next = opening.get(12, TimeUnit.SECONDS); }
        catch (Exception e) { opening.cancel(true); throw e; }
        if (closed) next.abort();
        else socket = next;
    }

    private final class Listener implements WebSocket.Listener {
        private final WebSocket previous;
        private final StringBuilder buffer = new StringBuilder();
        Listener(WebSocket previous) { this.previous = previous; }

        @Override public void onOpen(WebSocket ws) { ws.request(1); }

        @Override public java.util.concurrent.CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            if (buffer.length() + data.length() > 131072) {
                ws.abort();
                reconnect(ws);
                return null;
            }
            buffer.append(data);
            if (last) {
                String json = buffer.toString();
                buffer.setLength(0);
                submit(() -> event(ws, previous, object(MiniJson.parse(json))));
            }
            ws.request(1);
            return null;
        }

        @Override public java.util.concurrent.CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            reconnect(ws);
            return null;
        }

        @Override public void onError(WebSocket ws, Throwable error) { reconnect(ws); }
    }

    private void event(WebSocket ws, WebSocket previous, Map<?, ?> event) throws Exception {
        if (ws != socket) return;
        var metadata = object(event.get("metadata"));
        var payload = object(event.get("payload"));
        var session = object(payload.get("session"));
        switch (text(metadata, "message_type")) {
            case "session_welcome" -> {
                if (previous == null) {
                    checked(request("POST", HELIX + "eventsub/subscriptions",
                        "{\"type\":\"channel.chat.message\",\"version\":\"1\",\"condition\":{\"broadcaster_user_id\":"
                        + quote(broadcaster) + ",\"user_id\":" + quote(authorization.sender)
                        + "},\"transport\":{\"method\":\"websocket\",\"session_id\":" + quote(text(session, "id")) + "}}"));
                } else previous.abort();
                connected = true;
                status.accept("Connected to #" + channel + " as " + authorization.login + ".");
            }
            case "session_reconnect" -> openSocket(URI.create(text(session, "reconnect_url")), ws);
            case "notification" -> {
                if (!"channel.chat.message".equals(text(metadata, "subscription_type"))) return;
                var message = object(payload.get("event"));
                String id = text(message, "message_id");
                if (!id.isEmpty() && !seen.add(id)) return;
                if (seen.size() > 512) seen.remove(seen.iterator().next());
                var chat = chatMessage(message);
                if (chat != null) receive.accept(chat);
            }
            case "revocation" -> throw new IOException("Twitch revoked access to this chat.");
            default -> { }
        }
    }

    static ChatMessage chatMessage(Map<?, ?> message) {
        String body = text(object(message.get("message")), "text");
        if (body.isBlank()) return null;
        String author = text(message, "chatter_user_name");
        String login = text(message, "chatter_user_login");
        return new ChatMessage(text(message, "chatter_user_id"), author, login.isBlank() ? author : login, body);
    }

    private void reconnect(WebSocket ws) {
        submit(() -> {
            if (ws != socket) return;
            connected = false;
            status.accept("Reconnecting to #" + channel + "…");
            Thread.sleep(2000);
            if (!closed) openSocket(EVENTSUB, null);
        });
    }

    private interface Task { void run() throws Exception; }

    private void submit(Task task) {
        if (closed) return;
        try {
            worker.execute(() -> {
                if (closed) return;
                try { task.run(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (Exception e) {
                    if (!closed) {
                        close();
                        status.accept(e instanceof IOException ? e.getMessage() : "Twitch chat connection failed.");
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Disconnect can race with a WebSocket callback.
        }
    }

    private HttpResponse<String> form(String endpoint, String data) throws IOException, InterruptedException {
        return HTTP.send(HttpRequest.newBuilder(URI.create(AUTH + endpoint)).timeout(Duration.ofSeconds(12))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(data)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> request(String method, String uri, String data) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(12))
            .header("Authorization", (uri.endsWith("/validate") ? "OAuth " : "Bearer ") + authorization.token)
            .header("Client-Id", clientId);
        if (data != null) request.header("Content-Type", "application/json");
        return HTTP.send(request.method(method, data == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(data)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<?, ?> checked(HttpResponse<String> response) throws IOException {
        if (response.statusCode() / 100 != 2)
            throw new IOException("Twitch returned HTTP " + response.statusCode() + ".");
        return object(MiniJson.parse(response.body()));
    }

    private static Map<?, ?> object(Object value) { return value instanceof Map<?, ?> map ? map : Map.of(); }
    private static String text(Map<?, ?> object, String key) { return object.get(key) instanceof String s ? s : ""; }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    static String quote(String value) {
        var result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' || c == '"') result.append('\\').append(c);
            else if (c < 32) result.append(String.format("\\u%04x", (int)c));
            else result.append(c);
        }
        return result.append('"').toString();
    }

    @Override public void close() {
        closed = true;
        connected = false;
        var ws = socket;
        if (ws != null) ws.abort();
        worker.shutdownNow();
    }
}

package com.group_finity.mascot;

import com.group_finity.mascot.shop.MiniJson;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class YouTubeChatClient implements LiveChatClient {
    static final String PUBLIC_CLIENT_ID = "509096356663-17g62c6i7kobkno494c8c6irqo4d657a.apps.googleusercontent.com";
    private static final String SCOPE = "https://www.googleapis.com/auth/youtube.force-ssl";
    private static final String AUTH = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final URI TOKEN = URI.create("https://oauth2.googleapis.com/token");
    private static final String API = "https://www.googleapis.com/youtube/v3/";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private final String clientId;
    private final Consumer<URI> browser;
    private final Runnable signedIn;
    private final Consumer<String> status;
    private final Consumer<ChatMessage> receive;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "YouTubeChat");
        thread.setDaemon(true);
        return thread;
    });
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private volatile boolean closed;
    private volatile boolean connected;
    private final Authorization authorization;

    private static final class Authorization {
        private final LiveChatCredentials credentials;
        private volatile String token = "";
        private volatile String refresh = "";

        Authorization(LiveChatCredentials credentials) { this.credentials = credentials; }
    }
    private String video = "";
    private String chat = "";
    private String page = "";
    private int delay = 5000;

    YouTubeChatClient(String clientId, LiveChatCredentials credentials, Consumer<URI> browser, Runnable signedIn,
                      Consumer<String> status, Consumer<ChatMessage> receive) {
        this(clientId, new Authorization(credentials), browser, signedIn, status, receive);
    }

    private YouTubeChatClient(String clientId, Authorization authorization, Consumer<URI> browser,
                              Runnable signedIn, Consumer<String> status, Consumer<ChatMessage> receive) {
        this.clientId = clientId;
        this.authorization = authorization;
        this.browser = browser;
        this.signedIn = signedIn;
        this.status = status;
        this.receive = receive;
    }

    @Override public boolean isConnected() { return connected && !closed; }
    @Override public boolean isClosed() { return closed; }

    @Override public void start(boolean restore) {
        schedule(() -> {
            if (restore) {
                authorization.refresh = authorization.credentials.read();
                refreshAccess();
            } else {
                var grant = LiveChatSignIn.authorize(AUTH, clientId, SCOPE, "127.0.0.1", 0,
                    "/youtube/callback", "&access_type=offline&prompt=select_account%20consent", browser);
                exchange("grant_type=authorization_code&code=" + encode(grant.code())
                    + "&code_verifier=" + encode(grant.verifier()) + "&redirect_uri=" + encode(grant.redirect()));
            }
            signedIn.run();
        }, 0);
    }

    @Override public void join(String video, Runnable accepted, Consumer<String> rejected) {
        schedule(() -> {
            var response = get("videos?part=liveStreamingDetails,snippet&id=" + encode(video));
            var data = one(response);
            String nextChat = text(object(data.get("liveStreamingDetails")), "activeLiveChatId");
            if (nextChat.isEmpty()) {
                rejected.accept("This video does not have an active live chat.");
                return;
            }
            connected = false;
            this.video = video;
            chat = nextChat;
            page = "";
            delay = 5000;
            seen.clear();
            accepted.run();
            poll(true, text(object(data.get("snippet")), "title"));
        }, 0);
    }

    @Override public LiveChatClient forRoom(Consumer<String> status, Consumer<ChatMessage> receive) {
        return new YouTubeChatClient(clientId, authorization, null, null, status, receive);
    }

    private void poll(boolean first, String title) throws Exception {
        HttpResponse<String> response;
        try {
            response = request("GET", "liveChat/messages?part=id,snippet,authorDetails&maxResults=200&liveChatId="
                + encode(chat) + (page.isEmpty() ? "" : "&pageToken=" + encode(page)), null);
        } catch (IOException e) {
            retryPoll(first, title);
            return;
        }
        if (response.statusCode() == 401 && !authorization.refresh.isEmpty()) {
            refreshAccess(response);
            schedule(() -> poll(first, title), delay);
            return;
        }
        if (response.statusCode() == 429 || response.statusCode() >= 500) {
            retryPoll(first, title);
            return;
        }
        var data = checked(response);
        page = text(data, "nextPageToken");
        if (!text(data, "offlineAt").isEmpty() && page.isEmpty()) {
            connected = false;
            status.accept("The YouTube live chat has ended.");
            return;
        }
        if (!connected) {
            connected = true;
            status.accept(title.isBlank() ? "Connected to YouTube live chat." : "Connected to " + title + ".");
        }
        if (data.get("items") instanceof List<?> items) {
            for (Object entry : items) {
                var item = object(entry);
                String id = text(item, "id");
                if (!id.isEmpty() && !seen.add(id)) continue;
                if (seen.size() > 2048) seen.remove(seen.iterator().next());
                var message = chatMessage(item);
                if (!first && message != null) receive.accept(message);
            }
        }
        if (page.isEmpty()) {
            connected = false;
            status.accept("The YouTube chat stopped returning live messages.");
            return;
        }
        delay = data.get("pollingIntervalMillis") instanceof Number interval
            ? Math.max(1000, interval.intValue()) : 5000;
        schedule(() -> poll(false, title), delay);
    }

    private void retryPoll(boolean first, String title) {
        if (connected) status.accept("Reconnecting to YouTube live chat…");
        connected = false;
        delay = Math.min(60000, delay * 2);
        schedule(() -> poll(first, title), delay);
    }

    static ChatMessage chatMessage(Map<?, ?> item) {
        var snippet = object(item.get("snippet"));
        if (!"textMessageEvent".equals(text(snippet, "type"))) return null;
        String body = text(object(snippet.get("textMessageDetails")), "messageText");
        var author = object(item.get("authorDetails"));
        if (body.isBlank()) return null;
        String name = text(author, "displayName");
        return new ChatMessage(text(author, "channelId"), name,
            mentionName(text(author, "channelUrl"), name), body);
    }

    private static String mentionName(String channelUrl, String displayName) {
        try {
            String path = URI.create(channelUrl).getPath();
            if (path != null && path.matches("/@[^/\\s]+/?")) {
                return path.endsWith("/") ? path.substring(1, path.length() - 1) : path.substring(1);
            }
        } catch (IllegalArgumentException ignored) {
            // Some events have no usable channel URL.
        }
        return displayName;
    }

    @Override public void send(String target, String message, Consumer<String> result) {
        if (!isConnected()) { result.accept("YouTube chat is disconnected."); return; }
        schedule(() -> {
            if (!isConnected() || !target.equals(video)) {
                result.accept("YouTube is no longer connected to that live chat.");
                return;
            }
            try {
                var response = request("POST", "liveChat/messages?part=snippet",
                    "{\"snippet\":{\"liveChatId\":" + TwitchChatClient.quote(chat)
                    + ",\"type\":\"textMessageEvent\",\"textMessageDetails\":{\"messageText\":"
                    + TwitchChatClient.quote(message) + "}}}");
                if (response.statusCode() == 401 && !authorization.refresh.isEmpty()) {
                    refreshAccess(response);
                    result.accept("YouTube sign-in was refreshed. Press Send again to post.");
                } else if (response.statusCode() / 100 == 2) {
                    result.accept(null);
                } else {
                    result.accept("YouTube did not accept the message (HTTP " + response.statusCode() + ").");
                }
            } catch (IOException e) {
                result.accept("Could not send the YouTube message. Check your connection and try again.");
            }
        }, 0);
    }

    private void refreshAccess(HttpResponse<?> response) throws IOException, InterruptedException {
        synchronized (authorization) {
            String rejected = response.request().headers().firstValue("Authorization").orElse("");
            if (rejected.equals("Bearer " + authorization.token)) {
                refreshAccess();
            }
        }
    }

    private void refreshAccess() throws IOException, InterruptedException {
        exchange("grant_type=refresh_token&refresh_token=" + encode(authorization.refresh));
    }

    private void exchange(String form) throws IOException, InterruptedException {
        var response = HTTP.send(HttpRequest.newBuilder(TOKEN).timeout(Duration.ofSeconds(12))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("client_id=" + encode(clientId) + "&" + form)).build(),
            HttpResponse.BodyHandlers.ofString());
        var data = checked(response);
        authorization.token = text(data, "access_token");
        if (authorization.token.isEmpty()) throw new IOException("Google did not return a YouTube access token.");
        String replacement = text(data, "refresh_token");
        if (!replacement.isEmpty()) {
            authorization.refresh = replacement;
            authorization.credentials.save(replacement);
        }
    }

    private Map<?, ?> get(String path) throws IOException, InterruptedException {
        var response = request("GET", path, null);
        if (response.statusCode() == 401 && !authorization.refresh.isEmpty()) {
            refreshAccess(response);
            response = request("GET", path, null);
        }
        return checked(response);
    }

    private HttpResponse<String> request(String method, String path, String body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(API + path)).timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer " + authorization.token);
        if (body != null) request.header("Content-Type", "application/json");
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<?, ?> checked(HttpResponse<String> response) throws IOException {
        if (response.statusCode() / 100 != 2) {
            var data = object(MiniJson.parse(response.body()));
            var error = object(data.get("error"));
            String reason = error.get("errors") instanceof List<?> errors && !errors.isEmpty()
                ? text(object(errors.get(0)), "reason") : "";
            throw new IOException(switch (reason) {
                case "liveChatEnded", "liveChatNotFound" -> "The YouTube live chat has ended or is unavailable.";
                case "quotaExceeded", "dailyLimitExceeded" -> "Koaibo reached its YouTube API quota.";
                default -> "YouTube returned HTTP " + response.statusCode() + ".";
            });
        }
        return object(MiniJson.parse(response.body()));
    }

    private static Map<?, ?> object(Object value) { return value instanceof Map<?, ?> map ? map : Map.of(); }
    private static String text(Map<?, ?> value, String key) { return value.get(key) instanceof String s ? s : ""; }
    private static Map<?, ?> one(Map<?, ?> response) {
        return response.get("items") instanceof List<?> items && !items.isEmpty() ? object(items.get(0)) : Map.of();
    }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private interface Task { void run() throws Exception; }

    private void schedule(Task task, int milliseconds) {
        if (closed) return;
        try {
            worker.schedule(() -> {
                if (closed) return;
                try { task.run(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (Exception e) {
                    if (!closed) {
                        close();
                        status.accept(e instanceof IOException ? e.getMessage() : "YouTube chat connection failed.");
                    }
                }
            }, milliseconds, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
            // Disconnect can race with an incoming send or poll.
        }
    }

    @Override public void close() {
        closed = true;
        connected = false;
        worker.shutdownNow();
    }
}

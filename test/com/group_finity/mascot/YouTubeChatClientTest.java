package com.group_finity.mascot;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

public final class YouTubeChatClientTest {
    public static void main(String[] args) throws Exception {
        String video = "AbCdE123_xY";
        for (String link : new String[] {video, "https://www.youtube.com/watch?v=" + video + "&feature=share",
                "https://youtube.com/live/" + video, "https://youtu.be/" + video + "?si=abc"}) {
            if (!video.equals(LiveChat.youtubeVideo(link)))
                throw new AssertionError("An expected stream link was not recognized.");
        }
        for (String link : new String[] {"https://youtube.com/@creator", "https://youtube.com.example.test/watch?v=" + video,
                "https://youtu.be@example.test/" + video, "https://youtube.com/watch?v=" + video + "&v=duplicate"}) {
            if (!LiveChat.youtubeVideo(link).isEmpty()) throw new AssertionError("An invalid stream link was accepted.");
        }
        var msg = YouTubeChatClient.chatMessage(Map.of("authorDetails", Map.of("displayName", "Viewer", "channelId", "UCViewer"),
            "snippet", Map.of("type", "textMessageEvent", "textMessageDetails", Map.of("messageText", "Hello!"))));
        if (!new LiveChatClient.ChatMessage("UCViewer", "Viewer", "Viewer", "Hello!").equals(msg))
            throw new AssertionError("The live chat text was altered.");
        var handleMessage = YouTubeChatClient.chatMessage(Map.of("authorDetails",
            Map.of("displayName", "Viewer", "channelId", "UCViewer", "channelUrl", "https://www.youtube.com/@viewer"),
            "snippet", Map.of("type", "textMessageEvent", "textMessageDetails", Map.of("messageText", "Hello!"))));
        if (!"@viewer".equals(handleMessage.mentionName()))
            throw new AssertionError("The handle in the author's channel URL should take precedence.");
        if (YouTubeChatClient.chatMessage(Map.of("snippet", Map.of("type", "pollEvent"))) != null)
            throw new AssertionError("A poll must not appear as a text message.");

        var grant = LiveChatSignIn.authorize("https://example.invalid/authorize", "test-client", "test-scope",
            "127.0.0.1", 0, "/test/callback", "", uri -> {
                var params = LiveChatSignIn.callbackParameters(uri.getRawQuery());
                String callback = params.get("redirect_uri");
                if (!callback.startsWith("http://127.0.0.1:") || !"S256".equals(params.get("code_challenge_method")))
                    throw new AssertionError("The authorization request did not use local PKCE.");
                send(callback + "?code=incorrect&state=wrong", 400);
                send(callback + "?code=test-code&state=" + params.get("state"), 200);
            });
        if (!"test-code".equals(grant.code()) || grant.verifier().length() != 43)
            throw new AssertionError("The loopback did not return the accepted authorization code.");
        System.out.println("YouTubeChatClientTest passed.");
    }

    private static void send(String url, int expectedStatus) {
        try {
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(3)).build();
            int status = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status != expectedStatus) throw new AssertionError("Expected status " + expectedStatus + ", got " + status);
        } catch (Exception e) {
            throw new AssertionError("Local browser callback failed.", e);
        }
    }
}

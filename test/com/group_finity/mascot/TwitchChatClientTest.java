package com.group_finity.mascot;

import com.group_finity.mascot.shop.MiniJson;
import java.util.Map;

public final class TwitchChatClientTest {
    public static void main(String[] args) {
        var text = "Hello, \"chat\"! \\ 🌱\nNext line";
        var parsed = MiniJson.parse("{\"chatter_user_id\":\"42\",\"chatter_user_login\":\"viewer\",\"chatter_user_name\":\"Viewer\",\"message\":{\"text\":"
            + TwitchChatClient.quote(text) + "}}");
        var message = TwitchChatClient.chatMessage((Map<?, ?>) parsed);
        if (!"42".equals(message.authorId()) || !"Viewer".equals(message.author()) || !"viewer".equals(message.mentionName()) || !text.equals(message.text()))
            throw new AssertionError("Twitch sender or message was changed.");
        if (TwitchChatClient.chatMessage(Map.of("message", Map.of("text", " "))) != null)
            throw new AssertionError("A blank event should not make a chat bubble.");
        if (!text.equals(MiniJson.parse(TwitchChatClient.quote(text))))
            throw new AssertionError("The outgoing JSON did not preserve the message.");
        for (String channel : new String[] {"Example_1", "#example_1", "https://www.twitch.tv/example_1/?ref=test", "twitch.tv/example_1"}) {
            if (!"example_1".equals(LiveChat.channelLogin(channel)))
                throw new AssertionError("Channel name or URL was not accepted.");
        }
        for (String channel : new String[] {"https://twitch.tv.example.com/example_1", "https://twitch.tv/videos/123", "https://twitch.tv@other.test/example_1"}) {
            if (!LiveChat.channelLogin(channel).isEmpty())
                throw new AssertionError("An invalid Twitch channel URL was accepted.");
        }
        var callback = LiveChatSignIn.callbackParameters("state=expected&code=some%2Bcode");
        if (!"expected".equals(callback.get("state")) || !"some+code".equals(callback.get("code")))
            throw new AssertionError("The OAuth redirect was not decoded correctly.");
        if (!LiveChatSignIn.callbackParameters("state=first&state=second&code=value").isEmpty()
                || !LiveChatSignIn.callbackParameters("state=%ZZ&code=value").isEmpty())
            throw new AssertionError("Invalid OAuth callback parameters were accepted.");
        System.out.println("TwitchChatClientTest passed.");
    }
}

package com.group_finity.mascot;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class LiveChatVoicesTest {
    public static void main(String[] args) {
        var clock = new AtomicLong();
        var voices = new LiveChatVoices(clock::get);
        var first = new Session();
        var duplicate = new Session();
        var second = new Session();
        var room = new LiveChatVoices.Room(LiveChat.Service.TWITCH, "first");
        var otherRoom = new LiveChatVoices.Room(LiveChat.Service.TWITCH, "second");
        voices.join(first, room);
        voices.join(duplicate, room);
        voices.join(second, otherRoom);

        var creep = new LiveChatVoices.Voice();
        var fly = new LiveChatVoices.Voice();
        var otherMascot = new LiveChatVoices.Voice();
        voices.listen(creep, first);
        require(room.equals(voices.trackingRoom(creep, first)) && voices.name(creep) == null,
            "The connection should be visible even while waiting for a voice.");
        require(otherRoom.equals(voices.sharedRoom(LiveChat.Service.TWITCH)),
            "Other mascots should see the latest connected room without signing in.");
        voices.receive(first, message("1", "Viewer", "first"));
        require("Viewer".equals(voices.name(creep)), "A waiting mascot should adopt the incoming chatter.");
        require(message("1", "Viewer", "first").equals(voices.poll(creep)), "The triggering message should appear.");

        voices.listen(fly, first);
        voices.listen(otherMascot, second);
        voices.receive(second, message("1", "Viewer", "other room"));
        require(voices.name(fly) == null && voices.name(otherMascot) == null,
            "A Twitch account must be exclusive across rooms and mascot types.");
        require(voices.poll(creep) == null, "An assigned voice should receive only its room's messages.");

        voices.receive(first, message("2", "Viewer", "different account"));
        require(voices.poll(creep) == null, "A matching display name must not route another account's messages.");
        require(message("2", "Viewer", "different account").equals(voices.poll(fly)),
            "A different account can be adopted even when the display names match.");
        voices.receive(duplicate, message("1", "Renamed", "duplicate"));
        require(voices.poll(creep) == null, "A second connection in the same room must not duplicate messages.");
        voices.receive(first, message("1", "Renamed", "renamed"));
        require("Renamed".equals(voices.name(creep)) && "renamed".equals(voices.poll(creep).text()),
            "The same account should stay assigned after a name change.");

        voices.pause(creep);
        voices.receive(first, message("1", "Renamed", "paused"));
        require(voices.poll(creep) == null && voices.name(otherMascot) == null,
            "Pausing must mute the voice while retaining its reservation.");
        voices.listen(creep, first);
        voices.leave(first);
        require(voices.writer(voices.trackingRoom(creep, first)) == duplicate, "A connected replacement should serve the same room.");
        voices.receive(duplicate, message("1", "Renamed", "reconnected"));
        require("reconnected".equals(voices.poll(creep).text()), "A replacement connection should resume the voice.");

        voices.release(creep);
        require(voices.name(creep) == null && "Viewer".equals(voices.name(otherMascot)),
            "Releasing a voice should let an unassigned mascot adopt the recent chatter.");
        clock.addAndGet(TimeUnit.MINUTES.toNanos(5));
        voices.release(fly);
        var newcomer = new LiveChatVoices.Voice();
        voices.listen(newcomer, null);
        require(voices.name(newcomer) == null, "Inactivity should expire candidates for new mascots.");
        require("Viewer".equals(voices.name(otherMascot)), "Inactivity must not expire an existing voice.");
        voices.receive(second, message("", "Unknown", "no account"));
        require(voices.name(newcomer) == null, "Messages without stable account IDs cannot reserve a voice.");
        voices.receive(second, message("3", "New chatter", "new"));
        require("New chatter".equals(voices.name(newcomer)) && voices.writer(voices.trackingRoom(newcomer, null)) == second,
            "A mascot without its own connection should adopt from the latest connected room.");

        var youtube = new Session();
        var youtubeRoom = new LiveChatVoices.Room(LiveChat.Service.YOUTUBE, "video");
        voices.join(youtube, youtubeRoom);
        var youtubeMascot = new LiveChatVoices.Voice();
        voices.listen(youtubeMascot, youtube);
        voices.receive(youtube, message("3", "YouTube viewer", "youtube"));
        require("YouTube viewer".equals(voices.name(youtubeMascot)), "Account IDs are scoped to the provider.");
        require(youtubeRoom.equals(voices.sharedRoom(LiveChat.Service.YOUTUBE))
            && otherRoom.equals(voices.sharedRoom(LiveChat.Service.TWITCH)),
            "Twitch and YouTube menus should each show their own shared room.");
        var waiting = new LiveChatVoices.Voice();
        voices.listen(waiting, null);
        require(youtubeRoom.equals(voices.trackingRoom(waiting, null)) && voices.name(waiting) == null,
            "An unassigned mascot should use the most recently connected room.");
        voices.receive(duplicate, message("4", "Available elsewhere", "old room"));
        voices.leave(youtube);
        voices.leave(second);
        voices.listen(waiting, null);
        require("Available elsewhere".equals(voices.name(waiting)),
            "A waiting mascot should claim from a fallback room without waiting for another message.");
        require(youtubeRoom.equals(voices.trackingRoom(youtubeMascot, null)),
            "An assigned mascot should keep its room when the connection ends.");
        voices.followRoom(otherRoom);
        voices.join(second, otherRoom);
        require(otherRoom.equals(voices.trackingRoom(waiting, null)),
            "Switching the shared room should move an assigned voice to the new room on the same provider.");
        require(youtubeRoom.equals(voices.trackingRoom(youtubeMascot, null)),
            "Switching providers must not change the assigned account.");
        voices.receive(duplicate, message("4", "Available elsewhere", "old feed"));
        voices.receive(second, message("4", "Available elsewhere", "shared feed"));
        require("shared feed".equals(voices.poll(waiting).text()) && voices.poll(waiting) == null,
            "The voice should receive its chatter only from the newly selected shared room.");
        System.out.println("LiveChatVoicesTest passed.");
    }

    private static LiveChatClient.ChatMessage message(String id, String author, String text) {
        return new LiveChatClient.ChatMessage(id, author, author, text);
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    private static final class Session implements LiveChatClient {
        @Override public void start(boolean restore) {}
        @Override public boolean isConnected() { return true; }
        @Override public boolean isClosed() { return false; }
        @Override public void join(String target, Runnable accepted, Consumer<String> rejected) {}
        @Override public void send(String target, String message, Consumer<String> result) {}
        @Override public LiveChatClient forRoom(Consumer<String> status, Consumer<ChatMessage> receive) { return new Session(); }
        @Override public void close() {}
    }
}

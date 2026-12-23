package com.group_finity.mascot;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Shares chat feeds and reserves each provider account for at most one mascot. */
final class LiveChatVoices {
    private static final int MAX_RECENT = 128;
    private static final int MAX_PENDING = 80;
    private static final long RECENT_NANOS = TimeUnit.MINUTES.toNanos(5);

    record Room(LiveChat.Service service, String channel) {}
    private record Chatter(LiveChat.Service service, String id) {}
    private record Seen(String name, long time) {}

    static final class Voice {
        private Chatter chatter;
        private Room room;
        private Room lastCandidateRoom;
        private String name;
        private final ArrayDeque<LiveChatClient.ChatMessage> messages = new ArrayDeque<>();
    }

    private final LongSupplier clock;
    private final Map<LiveChatClient, Room> sources = new LinkedHashMap<>();
    private final Map<Room, LinkedHashMap<Chatter, Seen>> histories = new LinkedHashMap<>();
    private final Map<Voice, LiveChatClient> listening = new LinkedHashMap<>();
    private final Map<Chatter, Voice> claims = new LinkedHashMap<>();

    LiveChatVoices(LongSupplier clock) { this.clock = clock; }

    synchronized void join(LiveChatClient source, Room room) {
        leave(source);
        sources.put(source, room);
        histories.computeIfAbsent(room, ignored -> new LinkedHashMap<>());
    }

    synchronized void leave(LiveChatClient source) {
        Room room = sources.remove(source);
        if (room != null && !sources.containsValue(room)) histories.remove(room);
    }

    synchronized void followRoom(Room room) {
        for (var claim : claims.entrySet()) {
            Voice voice = claim.getValue();
            if (claim.getKey().service() == room.service() && !room.equals(voice.room)) {
                voice.room = room;
                voice.messages.clear();
            }
        }
    }

    synchronized void listen(Voice voice, LiveChatClient preferred) {
        boolean alreadyListening = listening.containsKey(voice);
        listening.put(voice, preferred);
        if (voice.chatter != null) return;
        Room candidate = roomFor(preferred);
        if (!alreadyListening || !Objects.equals(candidate, voice.lastCandidateRoom)) {
            voice.lastCandidateRoom = candidate;
            assign(voice, candidate, clock.getAsLong());
        }
    }

    synchronized void pause(Voice voice) {
        listening.remove(voice);
        voice.messages.clear();
    }

    synchronized void release(Voice voice) {
        pause(voice);
        if (voice.chatter == null) return;
        claims.remove(voice.chatter, voice);
        voice.chatter = null;
        voice.room = null;
        voice.name = null;
        assignWaiting(clock.getAsLong());
    }

    synchronized LiveChatClient.ChatMessage poll(Voice voice) {
        return voice.messages.pollFirst();
    }

    synchronized String name(Voice voice) { return voice.name; }

    synchronized LiveChatClient writer(Room room) { return sourceFor(room); }

    synchronized Room trackingRoom(Voice voice, LiveChatClient preferred) {
        return voice.room != null ? voice.room : roomFor(preferred);
    }

    synchronized Room sharedRoom(LiveChat.Service platform) { return latestRoom(platform); }

    synchronized void receive(LiveChatClient source, LiveChatClient.ChatMessage message) {
        Room room = sources.get(source);
        // A room can have multiple signed-in views, but followers receive each feed once.
        if (room == null || sourceFor(room) != source || message.authorId().isBlank()) return;
        Chatter chatter = new Chatter(room.service(), message.authorId());
        var recent = histories.get(room);
        long now = clock.getAsLong();
        recent.remove(chatter);
        recent.put(chatter, new Seen(message.author(), now));
        if (recent.size() > MAX_RECENT) recent.remove(recent.keySet().iterator().next());
        if (!claims.containsKey(chatter)) assignWaiting(now);
        Voice voice = claims.get(chatter);
        if (voice == null || !room.equals(voice.room)) return;
        voice.name = message.author();
        if (!listening.containsKey(voice)) return;
        if (voice.messages.size() == MAX_PENDING) voice.messages.removeFirst();
        voice.messages.addLast(message);
    }

    private void assignWaiting(long now) {
        for (var watcher : listening.entrySet()) {
            if (watcher.getKey().chatter == null) assign(watcher.getKey(), roomFor(watcher.getValue()), now);
        }
    }

    private void assign(Voice voice, Room room, long now) {
        var recent = histories.get(room);
        if (recent == null) return;
        Chatter selected = null;
        int available = 0;
        for (var entry : recent.entrySet()) {
            if (now - entry.getValue().time() >= RECENT_NANOS || claims.containsKey(entry.getKey())) continue;
            if (ThreadLocalRandom.current().nextInt(++available) == 0) selected = entry.getKey();
        }
        if (selected == null) return;
        voice.chatter = selected;
        voice.room = room;
        voice.name = recent.get(selected).name();
        claims.put(selected, voice);
    }

    private Room roomFor(LiveChatClient preferred) {
        Room room = sources.get(preferred);
        if (room != null && preferred.isConnected()) return room;
        return latestRoom(null);
    }

    private Room latestRoom(LiveChat.Service platform) {
        Room latest = null;
        for (var source : sources.entrySet()) {
            Room room = source.getValue();
            if ((platform == null || room.service() == platform) && source.getKey().isConnected()) latest = room;
        }
        return latest;
    }

    private LiveChatClient sourceFor(Room room) {
        for (var source : sources.entrySet()) {
            if (Objects.equals(room, source.getValue()) && source.getKey().isConnected()) return source.getKey();
        }
        return null;
    }
}

package com.group_finity.mascot;

import java.util.function.Consumer;

interface LiveChatClient extends AutoCloseable {
    record ChatMessage(String authorId, String author, String mentionName, String text) {}

    void start(boolean restore);
    boolean isConnected();
    boolean isClosed();
    void join(String target, Runnable accepted, Consumer<String> rejected);
    LiveChatClient forRoom(Consumer<String> status, Consumer<ChatMessage> receive);
    void send(String target, String message, Consumer<String> result);
    @Override void close();
}

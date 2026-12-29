package com.group_finity.mascot;

public class ChatKeyProbe {
    public static void main(String[] args) throws Exception {
        if (!"isolated".equals(System.getenv("KOAIBO_PROBE"))) throw new AssertionError();
        String token = java.util.UUID.randomUUID().toString();
        var credentials = new LiveChatCredentials("test-chat");
        credentials.save(token);
        var next = new LiveChatCredentials("test-chat");
        if (!next.exists() || !token.equals(next.read())) throw new AssertionError("Chat reload");
        next.forget();
        if (credentials.exists()) throw new AssertionError("Chat token retained");
        System.out.println("PASS saved chat reload and sign-out");
    }
}

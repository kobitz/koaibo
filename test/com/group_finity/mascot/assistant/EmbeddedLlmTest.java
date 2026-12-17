package com.group_finity.mascot.assistant;

import java.io.IOException;

/** Offline checks for the embedded provider that do not require model weights. */
public final class EmbeddedLlmTest {
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    public static void main(String[] args) throws Exception {
        check(EmbeddedLlm.cleanChannels("Thought text<channel|>Hello!").equals("Hello!"), "Gemma channel");
        check(EmbeddedLlm.cleanChannels("<|channel>thought\nunfinished").isEmpty(), "unfinished thought");
        check(EmbeddedLlm.cleanChannels("<|channel>thought\n1. Analyze the User Input").isEmpty(), "token limit within thought");
        check(EmbeddedLlm.cleanChannels("<|channel>thought\nnotes<channel|>Answer [happy]").equals("Answer [happy]"), "closed thought");
        check(EmbeddedLlm.cleanChannels("Visible<|channel>thought\nunfinished").equals("Visible"), "visible prefix");
        check(EmbeddedLlm.cleanChannels("Hi! [happy]").equals("Hi! [happy]"), "action tags preserved");
        try {
            EmbeddedLlm.generate("", "", 0, 1, 1024, "", "hello", null, 10);
            throw new AssertionError("Missing model should fail");
        } catch (IOException expected) { }
        try {
            EmbeddedLlm.embed("", 1, "hello");
            throw new AssertionError("Missing embedding model should fail");
        } catch (IOException expected) { }
        check(OllamaClient.busy(75, 0, 75, 75), "busy CPU defers embedded requests");
        check(OllamaClient.busy(10, 79, 75, 75), "busy GPU defers embedded requests");
        check(!OllamaClient.busy(30, -1, 75, 75), "unknown GPU load does not defer");
        check(!OllamaClient.busy(51, 100, 60, 100), "disabled legacy GPU gate");
        checkStartupRequests();
        System.out.println("EmbeddedLlmTest: passed");
    }

    private static void checkStartupRequests() throws Exception {
        long quietPeriod = java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        check(AssistantShared.withinStartupQuietPeriod(quietPeriod - 1), "startup interval applies");
        check(!AssistantShared.withinStartupQuietPeriod(quietPeriod), "startup interval expires");
        AssistantShared.beginStartup();
        var client = new OllamaClient(AiSettings.PROVIDER_EMBEDDED, "", "", "");
        var background = new java.util.concurrent.CompletableFuture<String>();
        var direct = new java.util.concurrent.CompletableFuture<String>();
        try {
            client.generateDeferrable("", "background reaction", captureResult(background));
            check(background.get(2, java.util.concurrent.TimeUnit.SECONDS).contains("paused during startup"),
                  "automatic request suppressed");
            client.generate("", "direct question", captureResult(direct));
            check(direct.get(2, java.util.concurrent.TimeUnit.SECONDS).contains("model is missing"),
                  "direct request reached embedded backend");
        } finally {
            AssistantShared.finishStartup();
        }
        check(AssistantShared.embeddedBackgroundDeferred(), "grace period continues after startup");
    }

    private static OllamaClient.Callback captureResult(java.util.concurrent.CompletableFuture<String> result) {
        return new OllamaClient.Callback() {
            @Override public void onResponse(String text) {
                result.completeExceptionally(new AssertionError("Unexpected model reply"));
            }
            @Override public void onError(String message) {
                result.complete(message);
            }
        };
    }
}

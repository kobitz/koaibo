package com.group_finity.mascot.assistant;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Checks clone-aware activation and wakeups without starting native capture. */
public final class AssistantLifecycleTest
{
    private static int checks = 0;

    private static final class TestAudioBuffer extends AudioTranscriptBuffer
    {
        boolean stopped = false;
        @Override public void stop() { stopped = true; }
    }

    private static void check( final boolean value, final String message )
    {
        checks++;
        if( !value ) throw new AssertionError( message );
    }

    public static void main( final String[] args ) throws Exception
    {
        // This fixture supplies a fake audio buffer and explicitly opts in on Linux.
        if (com.sun.jna.Platform.isLinux())
            com.group_finity.mascot.Main.getInstance().getProperties().setProperty("LinuxSystemAudio", "true");
        final int first = 101;
        final int clone = 102;

        check( !AssistantShared.hasActiveMascots(), "starts idle" );
        final long initial = AssistantShared.activityGeneration();
        AssistantShared.setMascotActive( first, true );
        check( AssistantShared.hasActiveMascots(), "first assistant activates" );
        check( AssistantShared.activityGeneration() > initial, "first activation wakes services" );

        final TestAudioBuffer sharedCapture = new TestAudioBuffer();
        AssistantShared.audioBuffer = sharedCapture;
        check( AssistantShared.ensureAudioBuffer() == sharedCapture, "active assistants share one buffer" );

        final long activeGen = AssistantShared.activityGeneration();
        AssistantShared.setMascotActive( first, true );
        AssistantShared.setMascotActive( clone, true );
        check( AssistantShared.activityGeneration() == activeGen, "clones do not restart services" );
        AssistantShared.setMascotActive( first, false );
        check( AssistantShared.hasActiveMascots(), "remaining clone keeps services alive" );
        check( !sharedCapture.stopped, "shared audio survives while a clone is enabled" );

        AssistantShared.setMascotActive( clone, false );
        check( !AssistantShared.hasActiveMascots(), "last assistant shuts services down" );
        check( sharedCapture.stopped && AssistantShared.audioBuffer == null,
            "last assistant releases shared audio" );
        AssistantShared.setMascotActive( clone, false );
        check( !AssistantShared.hasActiveMascots(), "duplicate disposal is harmless" );
        check( AssistantShared.ensureAudioBuffer() == null && AssistantShared.audioBuffer == null,
            "a late caller cannot restart capture while idle" );

        final CountDownLatch waiting = new CountDownLatch( 1 );
        final CountDownLatch awoken = new CountDownLatch( 1 );
        final Thread t = new Thread( () ->
        {
            try
            {
                waiting.countDown();
                AssistantShared.awaitActiveMascot();
                awoken.countDown();
            }
            catch( InterruptedException e ) { Thread.currentThread().interrupt(); }
        }, "lifecycle-test-waiter" );
        t.setDaemon( true );
        t.start();
        check( waiting.await( 1, TimeUnit.SECONDS ), "waiter started" );
        AssistantShared.setMascotActive( first, true );
        check( awoken.await( 1, TimeUnit.SECONDS ), "assistant reactivation wakes services" );
        AssistantShared.setMascotActive( first, false );
        final java.util.Properties voiceSettings = new java.util.Properties();
        check( AssistantShared.whisperVoiceEnabled( voiceSettings, true ), "legacy AI on keeps voice enabled" );
        check( !AssistantShared.whisperVoiceEnabled( voiceSettings, false ), "legacy AI off keeps voice disabled" );
        voiceSettings.setProperty( "WhisperVoiceEnabled", "true" );
        check( AssistantShared.whisperVoiceEnabled( voiceSettings, false ), "voice can run without AI" );
        voiceSettings.setProperty( "WhisperVoiceEnabled", "false" );
        check( !AssistantShared.whisperVoiceEnabled( voiceSettings, true ), "voice can be off while AI is on" );

        // Master AI switch: off stops AI work and system audio capture.
        final int ai = 201;
        AssistantShared.setMascotActive( ai, true );
        final TestAudioBuffer aiCapture = new TestAudioBuffer();
        AssistantShared.audioBuffer = aiCapture;
        final long beforeOff = AssistantShared.activityGeneration();
        AssistantShared.setAiEnabled( false );
        check( !AssistantShared.aiEnabled(), "AI reports off" );
        check( !AssistantShared.hasActiveMascots(), "AI off: no active mascots" );
        check( AssistantShared.activityGeneration() > beforeOff, "AI off wakes services so they can sleep" );
        check( aiCapture.stopped && AssistantShared.audioBuffer == null, "AI off stops audio capture" );
        check( AssistantShared.ensureAudioBuffer() == null, "AI off blocks new capture" );
        check( !WhisperProcess.getInstance().ensureStarted(), "AI off blocks queued speech work" );
        final boolean[] replied = new boolean[ 1 ];
        new OllamaClient( "http://localhost:1/api/generate", "m" ).generate( "s", "u", new OllamaClient.Callback()
        {
            @Override public void onResponse( final String text ) { }
            @Override public void onError( final String error ) { replied[ 0 ] = true; }
        } );
        check( replied[ 0 ], "AI off: requests fail immediately" );
        AssistantShared.setAiEnabled( true );
        check( AssistantShared.hasActiveMascots(), "AI on again: mascot active" );
        AssistantShared.setMascotActive( ai, false );

        check( !WhisperProcess.getInstance().ensureStarted(), "No assistant blocks queued speech work" );
        System.out.println( "AssistantLifecycleTest: " + checks + "/" + checks + " passed" );
    }
}

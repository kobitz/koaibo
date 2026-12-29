package com.group_finity.mascot.assistant;

import com.group_finity.mascot.Main;

/**
 * State and tiny helpers shared by every mascot's assistant code: the one Ollama client,
 * the one system-audio capture buffer (and its lock), the last transcript seen, the
 * default vision model name, the common reaction style rules. Extracted from
 * {@code Mascot} unchanged; these are process-wide singletons by design (cooldowns live
 * in {@link ReactionCooldowns}). Keep them single — do not copy per mascot.
 */
public final class AssistantShared
{
    private AssistantShared( ) {}

    // Lifecycle is tracked by unique runtime mascot ID, not image set: clones
    // share these services. IDs avoid retaining GUI objects after disposal and
    // make repeated disposal/menu events harmless.
    private static final Object ACTIVITY_LOCK = new Object();
    private static final java.util.Set<Integer> activeMascots = new java.util.HashSet<>();
    private static long activityGeneration = 0L;

    public static void setMascotActive( final int mascotId, final boolean active )
    {
        boolean becameIdle = false;
        synchronized( ACTIVITY_LOCK )
        {
            final boolean wasIdle = activeMascots.isEmpty();
            final boolean changed = active ? activeMascots.add( mascotId ) : activeMascots.remove( mascotId );
            if( !changed ) return;
            becameIdle = !wasIdle && activeMascots.isEmpty();
            if( wasIdle != activeMascots.isEmpty() )
            {
                activityGeneration++;
                ACTIVITY_LOCK.notifyAll();
            }
        }
        if( becameIdle )
        {
            WhisperProcess.releaseIfIdle();
            // Release the audio device and conversion thread once the last
            // assistant is off; do not hold the activity lock during close().
            synchronized( AUDIO_LOCK )
            {
                if( !hasActiveMascots() && audioBuffer != null )
                {
                    final AudioTranscriptBuffer old = audioBuffer;
                    audioBuffer = null;
                    old.stop();
                }
            }
        }
    }

    /** True while AI is on and at least one mascot is in Assistant Mode. */
    public static boolean hasActiveMascots()
    {
        synchronized( ACTIVITY_LOCK ) { return aiEnabled() && !activeMascots.isEmpty(); }
    }

    private static volatile Boolean aiOverride = null;
    private static final long EMBEDDED_STARTUP_QUIET_NANOS =
        java.util.concurrent.TimeUnit.SECONDS.toNanos( 15 );
    private static volatile boolean starting;
    private static volatile long startupCompletedNanos;

    /** Suppress unsolicited embedded inference while saved mascots are restoring. */
    public static void beginStartup()
    {
        starting = true;
    }

    public static void finishStartup()
    {
        startupCompletedNanos = System.nanoTime();
        starting = false;
    }

    public static boolean embeddedBackgroundDeferred()
    {
        if( starting ) return true;
        final long completed = startupCompletedNanos;
        return completed != 0 && withinStartupQuietPeriod( System.nanoTime() - completed );
    }

    static boolean withinStartupQuietPeriod( final long elapsedNanos )
    {
        return elapsedNanos < EMBEDDED_STARTUP_QUIET_NANOS;
    }

    /** Master switch for model calls and AI background services. */
    public static boolean aiEnabled()
    {
        final Boolean live = aiOverride;
        if( live != null ) return live;
        final com.group_finity.mascot.Main main = com.group_finity.mascot.Main.getInstance();
        return main == null || Boolean.parseBoolean( main.getProperties().getProperty( "AiEnabled", "true" ).trim() );
    }

    /** Older installations inherit their previous microphone setting until an explicit choice is saved. */
    public static boolean whisperVoiceEnabled()
    {
        final Main main = Main.getInstance();
        return main == null ? aiEnabled() : whisperVoiceEnabled( main.getProperties(), aiEnabled() );
    }

    public static boolean whisperVoiceEnabled( final java.util.Properties properties, final boolean aiEnabled )
    {
        return Boolean.parseBoolean( properties.getProperty( "WhisperVoiceEnabled", String.valueOf( aiEnabled ) ).trim() );
    }

    private static void refreshVoiceRecognition()
    {
        if (!systemAudioEnabled()) {
            synchronized (AUDIO_LOCK) {
                if (audioBuffer != null) {
                    audioBuffer.stop();
                    audioBuffer = null;
                }
            }
        }
        final VoiceCommandListener listener = VoiceCommandListener.getInstance();
        if( whisperVoiceEnabled() )
            listener.resumeIfRegistered();
        else
            listener.suspend();
        WhisperProcess.releaseIfIdle();
    }

    /** Apply AI settings and refresh the independent voice recognition setting. */
    public static void setAiEnabled( final boolean enabled )
    {
        if( aiEnabled() == enabled && aiOverride != null )
        {
            refreshVoiceRecognition();
            return;
        }
        synchronized( ACTIVITY_LOCK )
        {
            aiOverride = enabled;
            activityGeneration++;
            ACTIVITY_LOCK.notifyAll();
        }
        refreshVoiceRecognition();
        if( enabled ) return;
        synchronized( AUDIO_LOCK )
        {
            if( audioBuffer != null ) { final AudioTranscriptBuffer old = audioBuffer; audioBuffer = null; old.stop(); }
        }
        final Thread releaseEmbedded = new Thread( EmbeddedLlm::close, "embedded-llm-release" );
        releaseEmbedded.setDaemon( true );
        releaseEmbedded.start( );
    }

    /** Wait without polling while every mascot has Assistant Mode off. */
    public static void awaitActiveMascot() throws InterruptedException
    {
        synchronized( ACTIVITY_LOCK )
        {
            while( !aiEnabled() || activeMascots.isEmpty() ) ACTIVITY_LOCK.wait();
        }
    }

    /** Token for a background service to detect a disable/re-enable transition. */
    public static long activityGeneration()
    {
        synchronized( ACTIVITY_LOCK ) { return activityGeneration; }
    }

    /** Sleep until a change to the active/idle state, or a regular maintenance deadline. */
    public static void awaitActivityChange( final long generation, final long timeoutMs )
        throws InterruptedException
    {
        synchronized( ACTIVITY_LOCK )
        {
            if( generation == activityGeneration ) ACTIVITY_LOCK.wait( timeoutMs );
        }
    }

    public static com.group_finity.mascot.assistant.OllamaClient ollamaClient = null; // shared across all mascots

    /** Shared across all mascots — only one capture thread needed. */
    public static com.group_finity.mascot.assistant.AudioTranscriptBuffer audioBuffer = null;
    public static final Object AUDIO_LOCK = new Object();

    private static boolean systemAudioEnabled() {
        return !com.sun.jna.Platform.isLinux() || Boolean.parseBoolean(
                Main.getInstance().getProperties().getProperty("LinuxSystemAudio", "false"));
    }

    /**
     * The shared capture buffer, started if needed, or null when no assistant is
     * active or capture cannot start. This is the only place that creates it: the
     * activity check happens under AUDIO_LOCK, so a late tick or voice callback
     * cannot restart capture after the last assistant was turned off. Keep the
     * returned reference; {@link #audioBuffer} can be cleared at any moment.
     */
    public static AudioTranscriptBuffer ensureAudioBuffer()
    {
        synchronized( AUDIO_LOCK )
        {
            if( !hasActiveMascots() || !systemAudioEnabled() ) return null;
            if( audioBuffer == null )
            {
                final AudioTranscriptBuffer fresh = new AudioTranscriptBuffer();
                if( !fresh.start() )
                {
                    java.util.logging.Logger.getLogger( AssistantShared.class.getName() )
                        .warning( "[Audio] Failed to start capture." );
                    return null;
                }
                audioBuffer = fresh;
            }
            return audioBuffer;
        }
    }
    /** Last system audio transcript; used to skip near-duplicate reactions across fires. */
    public static volatile String lastAudioTranscriptText = "";

    /** Fallback when the VisionModel property is absent — matches the documented
     *  default (shared multimodal model), NOT a separate vision-only model. */
    public static final String DEFAULT_VISION_MODEL = "gemma4:e2b-it-qat";

    /**
     * Style rules shared by all unprompted reactions (peer, spontaneous, audio, vision).
     * Targets the failure modes every mascot converged on: grading the quality of
     * statements instead of reacting to their content, and hedging with appears/seems.
     */
    public static final String QUICK_REACTION_STYLE_RULES =
          "\n- REACT — do not report. Never merely describe what is on screen or what was said; the user already knows. Your sentence must carry YOUR take: an opinion, feeling, judgment, quip, or pointed question about ONE specific thing."
        + "\nWRONG: \"You are viewing a Nintendo Direct featuring Kingdom Hearts right now.\" (a caption, not a reaction)"
        + "\nWRONG: \"They mention Unreal Engine while the screen shows a Treehouse broadcast.\" (stitches context pieces together)"
        + "\nWRONG: \"Your focus appears misaligned with operational parameters.\" (grades the speaker instead of reacting)"
        + "\nRIGHT: pick the single most interesting detail and say what YOU think or feel about it, in your own voice."
        + "\n- Never join two facts with \"while\" or \"as\". One thing, one opinion."
        + "\n- NEVER comment on the quality of anyone's statement or attention (\"your assessment/analysis/focus [is/lacks/appears]...\")."
        + "\n- State things directly. Do not hedge with \"appears\", \"seems\", \"suggests\", \"indicates\", \"implies\", \"perhaps\", or \"remarkably\" — say what something IS, not what it hints at."
        + "\n- Memory entries and quoted mascot lines are background only — never mention them unless directly relevant to the thing you are reacting to, and never imitate their style.";

    public static String situationContext( )
    {
        if( !com.group_finity.mascot.assistant.SituationModel.isActive( ) ) return "";
        try
        {
            return com.group_finity.mascot.assistant.SituationModel.getInstance( ).current( ).asContextBlock( );
        }
        catch( Exception e ) { return ""; }
    }

    public static boolean isKnownImageSet( final String name )
    {
        if( name == null || name.isBlank() ) return false;
        try
        {
            for( final String set : Main.getInstance().getImageSets() )
                if( set.equalsIgnoreCase( name.trim() ) ) return true;
        }
        catch( final Exception ignored ) {}
        return false;
    }
}

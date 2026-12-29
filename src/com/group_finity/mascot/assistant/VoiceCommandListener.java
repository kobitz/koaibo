package com.group_finity.mascot.assistant;

import javax.sound.sampled.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Continuously captures microphone input and watches for mascot name triggers.
 * When the mascot's name is detected in a transcription, the registered Runnable
 * is fired â€” it is responsible for pulling context from AudioTranscriptBuffer.
 *
 * Shared singleton â€” all mascots register their name + callback here.
 * Uses a short rolling buffer (BUFFER_SECS) transcribed every POLL_MS.
 */
public class VoiceCommandListener
{
    private static final Logger log = Logger.getLogger( VoiceCommandListener.class.getName() );

    // â”€â”€ Audio format â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    private static final float SAMPLE_RATE  = 16_000f;
    private static final int   SAMPLE_BITS  = 16;
    private static final int   CHANNELS     = 1;
    private static final int   BUFFER_SECS  = 6;   // rolling window to transcribe
    private static final int   POLL_MS      = 6_000; // how often to run Whisper

    private static final AudioFormat FORMAT = new AudioFormat(
        SAMPLE_RATE, SAMPLE_BITS, CHANNELS, true, false );

    private static final int BUFFER_BYTES =
        (int)( SAMPLE_RATE * ( SAMPLE_BITS / 8 ) * CHANNELS * BUFFER_SECS );

    // Native mic formats to try when the device won't open at 16 kHz
    private static final AudioFormat[] FALLBACK_MIC_FORMATS = {
        new AudioFormat( 44100f, 16, 1, true, false ),
        new AudioFormat( 48000f, 16, 1, true, false ),
        new AudioFormat( 44100f, 16, 2, true, false ),
        new AudioFormat( 48000f, 16, 2, true, false ),
    };


    // â”€â”€ Singleton â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    private static VoiceCommandListener instance = null;
    private static final Object INSTANCE_LOCK = new Object();

    public static VoiceCommandListener getInstance()
    {
        synchronized( INSTANCE_LOCK )
        {
            if( instance == null ) instance = new VoiceCommandListener();
            return instance;
        }
    }

    // â”€â”€ State â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    private final byte[]        ring     = new byte[ BUFFER_BYTES ];
    private volatile int        writePos = 0;
    private volatile int        filled   = 0;

    private LinuxMicrophone linuxMic;
    private TargetDataLine      line     = null;
    private float               lineConvRatio    = 1.0f;
    private int                 lineConvChannels = 1;
    private Thread              captureThread = null;
    private ScheduledExecutorService pollExecutor = null;
    /** Only the newest waiting utterance is useful; old commands must never run minutes later. */
    private ThreadPoolExecutor transcriptionExecutor = null;
    private volatile long lastEndpointAtMs = 0;
    private static final long MAX_QUEUE_WAIT_MS = 8_000;
    private static final long MAX_UTTERANCE_AGE_MS = 30_000;
    private final AtomicBoolean running  = new AtomicBoolean( false );

    /** name (lowercase) -> trigger (receives the full mic transcript that fired it) */
    private final Map<String, java.util.function.Consumer<String>> callbacks = new ConcurrentHashMap<>();

    /** name (lowercase) -> overheard-speech reaction (receives the echo-stripped mic
     *  transcript). Fired when the user is heard talking but no mascot name matched â€”
     *  e.g. speaking on a voice call or reacting aloud to media. One random listener
     *  is picked per utterance; the mascot side applies its own cooldown. */
    private final Map<String, java.util.function.Consumer<String>> speechListeners = new ConcurrentHashMap<>();
    private final Random speechPickRng = new Random();

    /** Debounce: ignore commands within COOLDOWN_MS of the last one per name */
    private final Map<String, Long> lastCommandTime = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 4_000;

    /** Last transcript â€” avoid re-processing the same text */
    private String lastTranscript = "";

    // â”€â”€ Endpoint detection â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    // Monitors mic energy per chunk. On speech onset, records into a command
    // buffer. When silence persists for VoiceSilenceHoldMs after speech, the
    // segment is immediately sent to Whisper â€” no poll wait, no video bleed.

    /** Quiet needed to end an utterance. Default 1500 ms so a pause between words does not cut a command
     *  off; {@code VoiceSilenceHoldMs} (300-3000) overrides it. Read live, so no restart needed. */
    private static final int   DEFAULT_SILENCE_HOLD_MS = 1500;
    private static int silenceHoldMs()
    {
        try
        {
            final String v = com.group_finity.mascot.Main.getInstance().getProperties()
                .getProperty( "VoiceSilenceHoldMs", String.valueOf( DEFAULT_SILENCE_HOLD_MS ) );
            return Math.max( 300, Math.min( 3000, Integer.parseInt( v.trim() ) ) );
        }
        catch( final Throwable t ) { return DEFAULT_SILENCE_HOLD_MS; }
    }
    private static final int   PREROLL_BYTES = (int)( SAMPLE_RATE * 2 * 0.6 );   // 600 ms kept from before speech onset
    private static final int   MIN_SPEECH_BYTES =
        (int)( SAMPLE_RATE * 2 * 0.15 );                             // 150 ms minimum
    private static final int   MAX_CMD_BYTES    =
        (int)( SAMPLE_RATE * 2 * 12.0 );                             // 12 s hard cap (a spoken command can be long)
    private static final float SPEECH_MULT      = 3.5f;   // threshold = ambient * this
    private static final int   MIN_THRESHOLD    = 400;    // floor even in total silence
    private static final float AMBIENT_ALPHA    = 0.008f; // noise floor tracking (~16s time constant)

    // When speakers are playing (video, music), the acoustic echo that bleeds into
    // the mic would raise ambientRms over time, pushing the speech-onset threshold
    // too high. Freeze ambient tracking when system audio is detected.
    private static final int   AMBIENT_SYS_FREEZE = 200;
    // When audio is playing the mic echo keeps inSpeech=true, so the hard cap is
    // the only flush trigger. Shorten it so the user's utterance is in a smaller
    // window and easier for Whisper to extract from the mixed signal.
    private static final int   AUDIO_PLAYING_SYS_RMS = 300;
    private static final int   MAX_CMD_BYTES_AUDIO =
        (int)( SAMPLE_RATE * 2 * 7.0 );                          // 7 s cap when audio plays (3 s cut commands off mid-sentence)

    /** Adaptive ambient noise floor estimate (RMS units). Updated when not in speech. */
    private float   ambientRms    = 300f;

    private byte[]  cmdBuf        = null;
    private int     cmdLen        = 0;
    private boolean inSpeech      = false;
    private long    silenceStartMs = 0;
    // True if any sub-threshold chunk arrived during the current speech segment.
    // A full-cap flush with no silence = sustained background noise, not speech.
    private boolean hadSilence    = false;

    // Peak RMS seen in the current speech segment. Used for relative-silence detection:
    // a drop to RELATIVE_SILENCE_FRAC of the peak counts as silence even when still
    // above the global threshold (handles constant fan/AC noise raising the floor).
    private int     inSpeechMaxRms = 0;
    // Per-segment energy range for variance-based noise discrimination.
    private int     segMinRms      = Integer.MAX_VALUE;
    private int     segMaxRms      = 0;

    // Relative-silence fraction: RMS must fall below this fraction of the utterance
    // peak (and peak must be >= 1.2x threshold) to count as within-speech silence.
    private static final float RELATIVE_SILENCE_FRAC = 0.40f;
    // max/min RMS ratio below which a full-cap no-silence segment is pure noise.
    private static final float NOISE_VARIANCE_RATIO   = 1.4f;

    private volatile WakeWorker wake;

    public void registerTarget(AssistantHost host) {
        WakeWorker.hosts.put(host.getId(), host);
        if (host.isDisposed()) WakeWorker.hosts.remove(host.getId(), host);
    }
    public void unregisterTarget(AssistantHost host) { WakeWorker.hosts.remove(host.getId()); }

    private VoiceCommandListener() {}

    // â”€â”€ Public API â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    /**
     * Register a mascot name and its name-trigger callback.
     * Starts capture if not already running.
     * Name matching is case-insensitive.
     */
    public void register( final String mascotName, final java.util.function.Consumer<String> callback )
    {
        callbacks.put( mascotName.toLowerCase(), callback );
        log.info( "[Voice] Registered: " + mascotName );
        startIfNeeded();
    }

    /** Unregister a mascot. Stops capture if no callbacks remain. */
    public void unregister( final String mascotName )
    {
        callbacks.remove( mascotName.toLowerCase() );
        log.info( "[Voice] Unregistered: " + mascotName );
        if( callbacks.isEmpty() )
        {
            stop();
            WhisperProcess.releaseIfIdle();
        }
    }

    /** Register an overheard-speech reaction for a mascot. Capture lifecycle is
     *  driven by the name-trigger callbacks, not this map. */
    public void registerSpeechListener( final String mascotName,
                                        final java.util.function.Consumer<String> callback )
    {
        speechListeners.put( mascotName.toLowerCase(), callback );
    }

    public void unregisterSpeechListener( final String mascotName )
    {
        speechListeners.remove( mascotName.toLowerCase() );
    }

    public boolean isRunning() { return running.get(); }

    /**
     * Returns a snapshot of the mic ring buffer for external use (e.g. echo removal
     * in AudioTranscriptBuffer). The returned PCM is 16 kHz mono 16-bit signed LE.
     * Returns null if not running or buffer empty.
     */
    public byte[] snapshotMic()
    {
        if( !running.get() || wake != null || WakeWorker.enabled() || CloudSpeech.muted() ) return null;
        return snapshot();
    }

    // â”€â”€ Private â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    /** Stops the microphone without forgetting the registered mascots. */
    public void suspend() { stop(); }

    /** Starts the microphone again for mascots that are still registered. */
    public void resumeIfRegistered() { if( !callbacks.isEmpty() ) startIfNeeded(); }

    private synchronized void startIfNeeded()
    {
        if( running.get() ) return;
        if( !AssistantShared.whisperVoiceEnabled() ) return;

        if (com.sun.jna.Platform.isLinux()) {
            if (!LinuxMicrophone.installed()) {
                log.warning("[Voice] Install pulseaudio-utils for microphone capture.");
                return;
            }
            linuxMic = new LinuxMicrophone();
        } else if (!openJavaMicrophone()) {
            return;
        }
        startWorkers();
    }

    private boolean openJavaMicrophone() {
        line = findMicLine();
        if( line == null )
        {
            log.warning( "[Voice] No microphone found." );
            return false;
        }

        boolean opened = false;
        try
        {
            line.open( FORMAT, BUFFER_BYTES / 4 );
            lineConvRatio = 1.0f; lineConvChannels = 1;
            opened = true;
        }
        catch( LineUnavailableException e )
        {
            log.info( "[Voice] Mic does not support 16 kHz natively, trying native formats." );
            for( final AudioFormat nfmt : FALLBACK_MIC_FORMATS )
            {
                try
                {
                    line.open( nfmt );
                    lineConvRatio    = nfmt.getSampleRate() / FORMAT.getSampleRate();
                    lineConvChannels = nfmt.getChannels();
                    opened = true;
                    log.fine( "[Voice] Mic opened at " + (int) nfmt.getSampleRate()
                        + " Hz / " + nfmt.getChannels() + "ch (will downsample)." );
                    break;
                }
                catch( LineUnavailableException ex )
                {
                    log.info( "[Voice] Mic format " + (int) nfmt.getSampleRate()
                        + "/" + nfmt.getChannels() + "ch failed: " + ex.getMessage() );
                }
            }
        }
        if( !opened )
        {
            log.warning( "[Voice] Could not open mic line at any format." );
            return false;
        }
        line.start();
        return true;
    }

    private void startWorkers() {
        running.set( true );

        int pollMs = POLL_MS;
        try
        {
            final String v = com.group_finity.mascot.Main.getInstance()
                .getProperties().getProperty( "VoicePollMs", String.valueOf( POLL_MS ) );
            pollMs = Math.max( 1_000, Math.min( 30_000, Integer.parseInt( v.trim() ) ) );
        }
        catch( Exception ignored ) {}
        final int pollMsFinal = pollMs;

        pollExecutor = Executors.newSingleThreadScheduledExecutor( r ->
        {
            final Thread t = new Thread( r, "voice-poll" );
            t.setDaemon( true );
            return t;
        });
        transcriptionExecutor = new ThreadPoolExecutor( 1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>( 1 ), r ->
            {
                final Thread t = new Thread( r, "voice-transcribe" );
                t.setDaemon( true );
                return t;
            }, new ThreadPoolExecutor.DiscardOldestPolicy() );
        if (WakeWorker.enabled()) wake = new WakeWorker(this::transcribe);
        else pollExecutor.scheduleAtFixedRate( () ->
        {
            // The ring-buffer poll is a fallback for speech that endpoint detection
            // missed. It must never bury finished utterances in a transcription queue.
            final ThreadPoolExecutor worker = transcriptionExecutor;
            if( worker != null && worker.getActiveCount() == 0 && worker.getQueue().isEmpty()
                && System.currentTimeMillis() - lastEndpointAtMs > pollMsFinal )
                worker.execute( this::poll );
        }, pollMsFinal, pollMsFinal,
                                          TimeUnit.MILLISECONDS );
        LinuxMicrophone input = linuxMic;
        captureThread = new Thread(input == null ? this::captureLoop : () -> input.capture(this::linuxChunk),
                "voice-capture");
        captureThread.setDaemon( true );
        captureThread.start();
        // Startup info, not events -- FINE keeps them out of the INFO-level log file
        // (still captured by ConsoleTap/Debug.bat at Level.ALL).
        log.fine( "[Voice] Poll interval: " + pollMsFinal + " ms" );

        if (line != null) log.fine( "[Voice] Capture started on: " + line.getLineInfo() );
    }

    private synchronized void stop()
    {
        if( !running.get() ) return;
        running.set( false );
        if (wake != null) { wake.close(); wake = null; }
        synchronized (ring) { writePos = 0; filled = 0; }
        synchronized( pendingLock )
        {
            if( pending != null ) pending.timer.cancel( false );
            pending = null;
        }

        if( pollExecutor != null ) { pollExecutor.shutdownNow(); pollExecutor = null; }
        if( transcriptionExecutor != null ) { transcriptionExecutor.shutdownNow(); transcriptionExecutor = null; }
        if (linuxMic != null) { linuxMic.close(); linuxMic = null; }
        if( captureThread != null ) { captureThread.interrupt(); captureThread = null; }
        if( line != null ) { line.stop(); line.close(); line = null; }
        lineConvRatio = 1.0f; lineConvChannels = 1;
        cmdBuf = null; cmdLen = 0; inSpeech = false; silenceStartMs = 0; hadSilence = false;
        inSpeechMaxRms = 0; segMinRms = Integer.MAX_VALUE; segMaxRms = 0;

        log.info( "[Voice] Capture stopped." );
    }

    private void captureLoop()
    {
        final byte[] chunk = new byte[ 4096 ];
        while( running.get() )
        {
            final int n = line.read( chunk, 0, chunk.length );
            if( n <= 0 ) continue;
            if (!running.get() || Thread.currentThread() != captureThread) return;
            final byte[] pcm;
            final int    pcmLen;
            if( lineConvRatio == 1.0f )
            {
                pcm = chunk; pcmLen = n;
            }
            else
            {
                pcm = downmixResample16( chunk, n, lineConvChannels, lineConvRatio );
                pcmLen = pcm.length;
            }
            acceptPcm(pcm, pcmLen);
        }
    }

    private synchronized void linuxChunk(byte[] pcm, int length) {
        if (running.get() && Thread.currentThread() == captureThread) acceptPcm(pcm, length);
    }

    private void acceptPcm(byte[] pcm, int pcmLen) {
        WakeWorker detector = wake;
        if (detector != null) { detector.feed(pcm, pcmLen); return; }
        if (WakeWorker.enabled()) return;
        if (CloudSpeech.muted()) {
            synchronized (ring) { writePos = 0; filled = 0; }
            inSpeech = false;
            cmdBuf = null;
            cmdLen = 0;
            return;
        }
        synchronized( ring )
        {
            for( int i = 0; i < pcmLen; i++ )
            {
                ring[ writePos ] = pcm[ i ];
                writePos = ( writePos + 1 ) % BUFFER_BYTES;
            }
            filled = Math.min( filled + pcmLen, BUFFER_BYTES );
        }
        handleEndpoint( pcm, pcmLen );
    }

    private void handleEndpoint( final byte[] pcm, final int len )
    {
        if( callbacks.isEmpty() ) return;

        final int rms       = rms16( pcm, len );
        final int threshold = Math.max( MIN_THRESHOLD, (int)( ambientRms * SPEECH_MULT ) );

        // Relative silence: if RMS drops well below the utterance peak, treat it as
        // silence even when still above the global threshold. A constant noise floor
        // (fan, AC) raises the absolute floor â€” the drop back to that floor after
        // speech is the actual silence signal.  Guard requires the peak to be clearly
        // above threshold so a fan just barely over the threshold doesn't trigger this.
        final boolean relSilent = inSpeech
            && inSpeechMaxRms > (int)( threshold * 1.2f )
            && rms < (int)( inSpeechMaxRms * RELATIVE_SILENCE_FRAC )
            && rms < (int)( threshold * 1.8f );     // quiet speech is not silence: must also be near the noise floor

        if( rms >= threshold && !relSilent )
        {
            if( !inSpeech )
            {
                inSpeech       = true;
                cmdBuf         = new byte[ MAX_CMD_BYTES ];
                cmdLen         = 0;
                // Pre-roll: the onset threshold clips the quiet start of a phrase ("hey"), so
                // start the segment with the audio from just before this chunk.
                final byte[] pre = recentBeforeLatest( PREROLL_BYTES, len );
                System.arraycopy( pre, 0, cmdBuf, 0, pre.length );
                cmdLen = pre.length;
                silenceStartMs = 0;
                hadSilence     = false;
                inSpeechMaxRms = rms;
                segMinRms      = rms;
                segMaxRms      = rms;
            }
            if( rms > inSpeechMaxRms ) inSpeechMaxRms = rms;
            if( rms < segMinRms )      segMinRms      = rms;
            if( rms > segMaxRms )      segMaxRms      = rms;
            silenceStartMs = 0;
            appendCmd( pcm, len );
        }
        else
        {
            // Freeze ambient tracking when system audio is audible. Speaker echo
            // on the mic line would otherwise inflate ambientRms over time and
            // push the speech-onset threshold too high to detect the user's voice.
            if( !inSpeech && AudioTranscriptBuffer.currentSysRms <= AMBIENT_SYS_FREEZE )
                ambientRms = ambientRms * ( 1f - AMBIENT_ALPHA ) + rms * AMBIENT_ALPHA;

            if( inSpeech )
            {
                if( rms < segMinRms ) segMinRms = rms;
                appendCmd( pcm, len );
                if( silenceStartMs == 0 )
                {
                    silenceStartMs = System.currentTimeMillis();
                    hadSilence     = true;
                }
                if( System.currentTimeMillis() - silenceStartMs >= silenceHoldMs() )
                    flushCmd();
            }
        }
    }

    /** Audio that came just before the newest {@code latestLen} bytes written to the ring (up to {@code want} bytes). */
    private byte[] recentBeforeLatest( final int want, final int latestLen )
    {
        synchronized( ring )
        {
            final int n = Math.max( 0, Math.min( want, filled - latestLen ) );
            final byte[] out = new byte[ n ];
            int pos = ( writePos - latestLen - n + 2 * BUFFER_BYTES ) % BUFFER_BYTES;
            for( int i = 0; i < n; i++ )
            {
                out[ i ] = ring[ pos ];
                pos = ( pos + 1 ) % BUFFER_BYTES;
            }
            return out;
        }
    }

    private void appendCmd( final byte[] pcm, final int len )
    {
        if( cmdBuf == null ) return;
        // Use a tighter cap while speakers are active â€” the echo keeps inSpeech=true
        // permanently, so the cap is the only flush trigger. A 3 s window is small
        // enough that the user's name stands out against the background.
        final int capBytes = AudioTranscriptBuffer.currentSysRms > AUDIO_PLAYING_SYS_RMS
            ? MAX_CMD_BYTES_AUDIO : MAX_CMD_BYTES;
        if( cmdLen >= capBytes ) { flushCmd(); return; }
        final int copy = Math.min( len, capBytes - cmdLen );
        System.arraycopy( pcm, 0, cmdBuf, cmdLen, copy );
        cmdLen += copy;
        if( cmdLen >= capBytes ) flushCmd();
    }

    private void flushCmd()
    {
        if( cmdBuf == null ) return;
        final byte[] segment = java.util.Arrays.copyOf( cmdBuf, cmdLen );
        final boolean noSilence = !hadSilence;
        final int     snapMin   = segMinRms;
        final int     snapMax   = segMaxRms;
        cmdBuf         = null;
        cmdLen         = 0;
        inSpeech       = false;
        silenceStartMs = 0;
        hadSilence     = false;
        inSpeechMaxRms = 0;
        segMinRms      = Integer.MAX_VALUE;
        segMaxRms      = 0;

        if( segment.length < MIN_SPEECH_BYTES ) return;

        // Full-cap flush with no silence = potentially sustained background noise.
        // If energy was flat (low max/min variance ratio) it is pure noise â€” discard
        // and update ambient so the threshold rises above the noise floor next time.
        // If energy varied significantly (speech mixed with noise), send to Whisper.
        if( noSilence && segment.length >= MAX_CMD_BYTES - 8192
                && AudioTranscriptBuffer.currentSysRms <= AMBIENT_SYS_FREEZE )
        {
            final boolean hasVariance = snapMin > 0
                && (float) snapMax / snapMin >= NOISE_VARIANCE_RATIO;
            if( !hasVariance )
            {
                final int segRms = rms16( segment, segment.length );
                ambientRms = ambientRms * 0.5f + segRms * 0.5f;
                log.warning( "[Voice] Sustained noise â€” ambient=" + (int)ambientRms
                    + " threshold=" + (int)( ambientRms * SPEECH_MULT ) );
                return;
            }
            log.warning( "[Voice] Noisy cap-flush but has speech variance (max/min="
                + snapMax + "/" + snapMin + ") â€” sending to Whisper." );
        }

        log.fine( "[Voice] Endpoint flush: " + segment.length + " bytes, ambient="
            + (int)ambientRms + " threshold=" + Math.max( MIN_THRESHOLD, (int)( ambientRms * SPEECH_MULT ) ) );

        final ScheduledExecutorService exec = pollExecutor;
        final ThreadPoolExecutor worker = transcriptionExecutor;
        if( exec == null || exec.isShutdown() || worker == null || worker.isShutdown() ) return;
        final long capturedAt = System.currentTimeMillis();
        lastEndpointAtMs = capturedAt;
        try
        {
            worker.execute( () ->
            {
                if( System.currentTimeMillis() - capturedAt > MAX_QUEUE_WAIT_MS )
                {
                    log.info( "[Voice] Skipped stale queued utterance" );
                    return;
                }
                pollEndpoint( segment, capturedAt );
            } );
        }
        catch( java.util.concurrent.RejectedExecutionException ignored ) {}
    }

    private void pollEndpoint( final byte[] segment, final long capturedAt )
    {
        if( callbacks.isEmpty() ) return;

        final String transcript = transcribe( segment );
        final long ageMs = System.currentTimeMillis() - capturedAt;
        if( ageMs > MAX_UTTERANCE_AGE_MS )
        {
            log.info( "[Voice] Skipped stale transcription (" + ageMs + "ms)" );
            return;
        }
        if( transcript == null || transcript.isBlank() ) return;

        log.info( "[Voice] Endpoint transcript ready in " + ageMs + "ms" );
        lastTranscript = transcript;

        log.fine( "[Voice] Endpoint heard: " + transcript );

        final String sysHint  = AssistantShared.aiEnabled() ? AudioTranscriptBuffer.lastSysTranscript : null;
        final String stripped = ( sysHint != null )
            ? AudioTranscriptBuffer.stripOverlap( sysHint, transcript ) : null;
        final String toCheck  = ( stripped != null && !stripped.isBlank() )
            ? stripped : transcript;

        final boolean nameSeen = checkForCommands( toCheck, sysHint, true );
        // No name anywhere in the utterance: this is the user talking to something
        // or someone else. Offer it as an overheard-speech reaction. Only the
        // echo-stripped text qualifies â€” if stripping blanked it, the mic heard
        // nothing but speaker bleed.
        final String cleanMic = ( sysHint != null ) ? stripped : transcript;
        if( !nameSeen && cleanMic != null && !cleanMic.isBlank() )
            fireSpeechReaction( cleanMic );
    }

    private static int rms16( final byte[] pcm, final int len )
    {
        if( len < 2 ) return 0;
        long sum    = 0;
        final int frames = len / 2;
        for( int i = 0; i < frames; i++ )
        {
            final short s = (short)( ( pcm[ i * 2 ] & 0xFF ) | ( pcm[ i * 2 + 1 ] << 8 ) );
            sum += (long) s * s;
        }
        return (int) Math.sqrt( (double) sum / frames );
    }

    private static byte[] downmixResample16( final byte[] src, final int len,
                                              final int srcCh, final float ratio )
    {
        final int srcFrames = len / ( srcCh * 2 );
        if( srcFrames == 0 ) return new byte[0];
        final short[] mono = new short[ srcFrames ];
        for( int i = 0; i < srcFrames; i++ )
        {
            long sum = 0;
            for( int c = 0; c < srcCh; c++ )
            {
                final int off = ( i * srcCh + c ) * 2;
                sum += (short) ( ( src[off] & 0xFF ) | ( src[off + 1] << 8 ) );
            }
            mono[i] = (short) ( sum / srcCh );
        }
        final int dstFrames = Math.max( 1, (int) ( srcFrames / ratio ) );
        final byte[] dst = new byte[ dstFrames * 2 ];
        for( int i = 0; i < dstFrames; i++ )
        {
            final float pos  = i * ratio;
            final int   idx  = (int) pos;
            final float frac = pos - idx;
            final short s0   = mono[ Math.min( idx,     mono.length - 1 ) ];
            final short s1   = mono[ Math.min( idx + 1, mono.length - 1 ) ];
            final short out  = (short) ( s0 + (int) ( ( s1 - s0 ) * frac ) );
            dst[i * 2]     = (byte) (  out        & 0xFF );
            dst[i * 2 + 1] = (byte) ( (out >> 8)  & 0xFF );
        }
        return dst;
    }

    private void poll()
    {
        if( callbacks.isEmpty() ) return;

        final byte[] snapshot = snapshot();
        if( snapshot == null || snapshot.length < SAMPLE_RATE * 2 )
        {
            log.fine( "[Voice] Buffer too short to transcribe: "
                + ( snapshot == null ? "null" : snapshot.length + " bytes" ) );
            return;
        }

        final String transcript = transcribe( snapshot );
        if( transcript == null || transcript.isBlank() ) return;
        if( transcript.equals( lastTranscript ) ) return;
        lastTranscript = transcript;

        log.fine( "[Voice] Heard: " + transcript );

        // Strip system audio words from mic transcript before name checking.
        // Prevents video/speaker bleed from drowning out or polluting the name trigger.
        final String sysHint  = AssistantShared.aiEnabled() ? AudioTranscriptBuffer.lastSysTranscript : null;
        final String stripped = ( sysHint != null )
            ? AudioTranscriptBuffer.stripOverlap( sysHint, transcript )
            : transcript;
        // Fall back to full transcript if stripping removed too much â€” the name is
        // still likely present even in a mixed transcript.
        final String toCheck  = ( stripped != null && !stripped.isBlank() )
            ? stripped : transcript;

        log.fine( "[Voice] After strip: " + toCheck );
        final boolean nameSeen = checkForCommands( toCheck, sysHint, false );
        if( !nameSeen && stripped != null && !stripped.isBlank() )
            fireSpeechReaction( stripped );
    }

    /**
     * Scans the transcript for registered mascot names and fires the first
     * eligible trigger. Returns true if ANY registered name appeared in the
     * transcript â€” even when suppressed by echo or cooldown â€” so callers don't
     * route name-trigger territory to the overheard-speech reaction.
     */
    private boolean checkForCommands( final String transcriptIn, final String sysHint, final boolean allowHold )
    {
        if( !running.get() || !AssistantShared.whisperVoiceEnabled() ) return false;
        String transcript = transcriptIn;
        // A name-only call ("hey hornet") is waiting for the rest of the sentence: join them.
        if( allowHold )
        {
            final PendingCall p;
            synchronized( pendingLock ) { p = pending; pending = null; }
            if( p != null )
            {
                p.timer.cancel( false );
                transcript = p.text + " " + transcriptIn;
                log.fine( "[Voice] Joined held call with continuation: " + transcript );
            }
        }
        final String lower    = transcript.toLowerCase();
        final String sysLower = ( sysHint != null ) ? sysHint.toLowerCase() : "";
        boolean nameSeen = false;

        for( final Map.Entry<String, java.util.function.Consumer<String>> entry : callbacks.entrySet() )
        {
            final String name = entry.getKey(); // already lowercase
            if( !containsWholeName( lower, name ) ) continue;
            nameSeen = true;

            // Name also appears in system audio â€” almost certainly echo, not a user call.
            if( !sysLower.isEmpty() && containsWholeName( sysLower, name ) ) continue;

            // The periodic poll re-hears audio the endpoint path already holds: leave it to that path.
            synchronized( pendingLock ) { if( pending != null && !allowHold ) continue; }

            // Cooldown check
            final long now = System.currentTimeMillis();
            final Long last = lastCommandTime.get( name );
            if( last != null && now - last < COOLDOWN_MS ) continue;

            // "hey hornet" / "hey hornet, can you..." : the command has not been said yet. Give the
            // user a few seconds to finish before the mascot answers.
            final ScheduledExecutorService exec = pollExecutor;
            final int holdMs = nameGraceMs();
            if( allowHold && holdMs > 0 && exec != null && !exec.isShutdown()
                    && needsContinuation( transcript, name ) )
            {
                final String heldText = transcript;
                final java.util.function.Consumer<String> cb = entry.getValue();
                final PendingCall pc = new PendingCall( heldText );
                try
                {
                    synchronized( pendingLock )
                    {
                        pc.timer = exec.schedule( () ->
                        {
                            synchronized( pendingLock )
                            {
                                if( pending != pc ) return;
                                pending = null;
                            }
                            lastCommandTime.put( name, System.currentTimeMillis() );
                            log.warning( "[Voice] Name trigger: " + name + " (no continuation)" );
                            if( running.get() && AssistantShared.whisperVoiceEnabled() ) cb.accept( heldText );
                        }, holdMs, TimeUnit.MILLISECONDS );
                        pending = pc;
                    }
                    log.fine( "[Voice] Holding call for up to " + holdMs + " ms: " + heldText );
                    break;
                }
                catch( final RejectedExecutionException ignored ) { /* shutting down: fire now */ }
            }

            lastCommandTime.put( name, now );

            log.warning( "[Voice] Name trigger: " + name );
            entry.getValue().accept( transcript );
            // Only dispatch to the first matching name per transcript
            break;
        }
        return nameSeen;
    }

    /** Unicode-aware word boundaries: 'ko' must not match 'koaibo', 'Nikon' or 'Korea'. */
    static boolean containsWholeName( String transcript, String name )
    {
        if( transcript == null || name == null || name.isBlank() ) return false;
        return java.util.regex.Pattern.compile(
            "(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote( name )
                + "(?![\\p{L}\\p{N}])", java.util.regex.Pattern.CASE_INSENSITIVE
                | java.util.regex.Pattern.UNICODE_CASE ).matcher( transcript ).find();
    }

    // â”€â”€ Name-then-command grace â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    private static final class PendingCall
    {
        final String text;
        volatile ScheduledFuture<?> timer;
        PendingCall( final String t ) { text = t; }
    }
    private final Object pendingLock = new Object();
    private PendingCall pending = null;

    /** How long to wait for a command after the name alone or a dangling start ("hey hornet, can you").
     *  {@code VoiceNameGraceMs} (0 = off, max 15000; default 4000). Read live. */
    private static int nameGraceMs()
    {
        try
        {
            final String v = com.group_finity.mascot.Main.getInstance().getProperties()
                .getProperty( "VoiceNameGraceMs", "4000" );
            return Math.max( 0, Math.min( 15000, Integer.parseInt( v.trim() ) ) );
        }
        catch( final Throwable t ) { return 4000; }
    }

    private static final Set<String> GREETING_WORDS = new HashSet<>( Arrays.asList(
        "hey", "hi", "hello", "yo", "ok", "okay", "oh", "um", "uh", "so", "well", "please", "now", "again" ) );
    private static final Set<String> DANGLING_WORDS = new HashSet<>( Arrays.asList(
        "can", "could", "would", "will", "should", "you", "to", "and", "the", "a", "an", "of", "for", "with",
        "please", "that", "if", "my", "me", "i", "i'd", "i'm", "what", "how", "is", "are", "do", "does", "um", "uh" ) );

    /**
     * True when {@code transcript} calls {@code name} but the command part is missing or obviously unfinished:
     * nothing but greeting words after the name ("hey hornet"), or it trails off on a word that cannot end a
     * sentence ("hornet, can you"). One-word commands ("hornet sit") are complete and stay instant.
     */
    static boolean needsContinuation( final String transcript, final String name )
    {
        if( transcript == null || name == null ) return false;
        final String lower = transcript.toLowerCase();
        final int at = lower.lastIndexOf( name.toLowerCase() );
        if( at < 0 ) return false;
        final String after = lower.substring( at + name.length() );
        final List<String> words = new ArrayList<>();
        for( final String w : after.split( "[^a-z0-9']+" ) ) if( !w.isEmpty() ) words.add( w );
        // Words said before the name ("can you sit hornet") are a finished command.
        final String before = lower.substring( 0, at );
        boolean beforeHasCommand = false;
        for( final String w : before.split( "[^a-z0-9']+" ) )
            if( !w.isEmpty() && !GREETING_WORDS.contains( w ) ) { beforeHasCommand = true; break; }
        boolean allGreeting = true;
        for( final String w : words ) if( !GREETING_WORDS.contains( w ) ) { allGreeting = false; break; }
        if( allGreeting ) return !beforeHasCommand;
        return DANGLING_WORDS.contains( words.get( words.size() - 1 ) );
    }

    /**
     * Picks one random registered speech listener and hands it the overheard
     * mic transcript. Runs on the voice-poll thread â€” the mascot side gates
     * with its own global cooldown and does the heavy work off-thread.
     */
    private void fireSpeechReaction( final String micText )
    {
        if( !AssistantShared.aiEnabled() ) return;
        if( speechListeners.isEmpty() ) return;
        final java.util.List<java.util.function.Consumer<String>> listeners =
            new ArrayList<>( speechListeners.values() );
        final java.util.function.Consumer<String> pick =
            listeners.get( speechPickRng.nextInt( listeners.size() ) );
        try
        {
            pick.accept( micText );
        }
        catch( final Exception e )
        {
            log.log( Level.WARNING, "[Voice] Overheard-speech reaction failed", e );
        }
    }

    private byte[] snapshot()
    {
        synchronized( ring )
        {
            if( filled == 0 ) return null;
            final byte[] out = new byte[ filled ];
            if( filled < BUFFER_BYTES )
            {
                System.arraycopy( ring, 0, out, 0, filled );
            }
            else
            {
                final int tail = BUFFER_BYTES - writePos;
                System.arraycopy( ring, writePos, out, 0,    tail );
                System.arraycopy( ring, 0,         out, tail, writePos );
            }
            return out;
        }
    }

    private String transcribe( final byte[] pcm )
    {
        File wav    = null;
        File sysWav = null;
        try
        {
            wav = File.createTempFile( "shimeji_voice_", ".wav" );
            wav.deleteOnExit();
            writeWav( pcm, wav );

            // If system audio is being captured, pass it as an echo reference.
            // whisper_server.py uses it for non-stationary noise reduction to
            // strip speaker bleed from the mic signal before Whisper runs.
            final byte[] sysSnap = AudioTranscriptBuffer.staticSysSnapshot();
            if( sysSnap != null && sysSnap.length > 0 )
            {
                sysWav = File.createTempFile( "shimeji_sysref_", ".wav" );
                sysWav.deleteOnExit();
                writeWav( sysSnap, sysWav );
            }

            return WhisperProcess.getInstance().transcribe( wav, sysWav );
        }
        catch( IOException e )
        {
            log.log( Level.WARNING, "[Voice] Transcription error", e );
            return null;
        }
        finally
        {
            if( wav    != null ) wav.delete();
            if( sysWav != null ) sysWav.delete();
        }
    }

    private static final String[] LOOPBACK_FRAGS = {
        "cable", "vb-audio", "virtual", "loopback", "wave out", "stereo mix", "what u hear"
    };

    private static boolean isLoopback( final String name )
    {
        final String lower = name.toLowerCase();
        for( final String f : LOOPBACK_FRAGS )
            if( lower.contains( f ) ) return true;
        return false;
    }

    private static TargetDataLine findMicLine()
    {
        TargetDataLine preferred = null;
        TargetDataLine fallback  = null;

        for( final Mixer.Info mi : AudioSystem.getMixerInfo() )
        {
            final String name = mi.getName().toLowerCase();
            if( name.contains( "java sound" ) ) continue;
            if( isLoopback( name ) ) continue;

            try
            {
                final Mixer mixer = AudioSystem.getMixer( mi );
                for( final Line.Info info : mixer.getTargetLineInfo() )
                {
                    if( !TargetDataLine.class.isAssignableFrom( info.getLineClass() ) ) continue;
                    try
                    {
                        final TargetDataLine tdl = (TargetDataLine) mixer.getLine( info );
                        if( name.contains( "microphone" ) || name.contains( "mic" ) )
                        {
                            if( preferred == null )
                            {
                                log.info( "[Voice] Preferred mic device: " + mi.getName() );
                                preferred = tdl;
                            }
                        }
                        else if( fallback == null )
                        {
                            log.info( "[Voice] Candidate mic device: " + mi.getName() );
                            fallback = tdl;
                        }
                    }
                    catch( Exception ignored ) {}
                }
            }
            catch( Exception ignored ) {}
        }

        if( preferred == null && fallback == null )
            log.warning( "[Voice] No mic device found in hardware mixer scan." );
        return preferred != null ? preferred : fallback;
    }

    private static void writeWav( final byte[] pcm, final File dest ) throws IOException
    {
        final int dataLen  = pcm.length;
        final int fmtLen   = 16;
        final int totalLen = 4 + 8 + fmtLen + 8 + dataLen;
        try( DataOutputStream dos = new DataOutputStream(
                new BufferedOutputStream( new FileOutputStream( dest ) ) ) )
        {
            dos.writeBytes( "RIFF" );
            writeInt32LE( dos, totalLen );
            dos.writeBytes( "WAVE" );
            dos.writeBytes( "fmt " );
            writeInt32LE( dos, fmtLen );
            writeInt16LE( dos, 1 );
            writeInt16LE( dos, CHANNELS );
            writeInt32LE( dos, (int) SAMPLE_RATE );
            writeInt32LE( dos, (int) SAMPLE_RATE * CHANNELS * ( SAMPLE_BITS / 8 ) );
            writeInt16LE( dos, CHANNELS * ( SAMPLE_BITS / 8 ) );
            writeInt16LE( dos, SAMPLE_BITS );
            dos.writeBytes( "data" );
            writeInt32LE( dos, dataLen );
            dos.write( pcm );
        }
    }

    private static void writeInt32LE( final DataOutputStream d, final int v ) throws IOException
    { d.write(v&0xFF); d.write((v>>8)&0xFF); d.write((v>>16)&0xFF); d.write((v>>24)&0xFF); }

    private static void writeInt16LE( final DataOutputStream d, final int v ) throws IOException
    { d.write(v&0xFF); d.write((v>>8)&0xFF); }

}

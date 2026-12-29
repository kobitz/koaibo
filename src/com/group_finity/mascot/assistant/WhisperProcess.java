package com.group_finity.mascot.assistant;

import java.io.*;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages a single persistent whisper_server.py subprocess.
 * Shared singleton — both AudioTranscriptBuffer and VoiceCommandListener use it.
 *
 * The server loads the model once on startup, then accepts WAV file paths
 * via stdin and returns transcripts via stdout — one line per request.
 *
 * Thread-safe: a ReentrantLock serializes concurrent transcription requests.
 */
public class WhisperProcess
{
    private static final Logger log = Logger.getLogger( WhisperProcess.class.getName() );

    private static final String  SCRIPT     = "whisper_server.py";
    private static final long    READY_TIMEOUT_MS = 60_000; // model load can take a while
    // Overridable (-Dkoaibo.whisper.timeoutMs=...) so the restart path can be tested quickly.
    private static final long    TRANSCRIBE_TIMEOUT_MS = Long.getLong( "koaibo.whisper.timeoutMs", 30_000L );
    /** Replace the server after this many timeouts in a row with no answer in between. */
    private static final int     RESTART_AFTER_TIMEOUTS = 2;
    /** Answers slower than this are logged with their audio sizes to show what is slow. */
    private static final long    SLOW_ANSWER_MS = 10_000;
    /** 16 kHz, 16-bit, mono (VoiceCommandListener / AudioTranscriptBuffer). */
    private static final double  WAV_BYTES_PER_SEC = 32_000.0;

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static WhisperProcess instance = null;
    private static final Object INSTANCE_LOCK = new Object();

    public static WhisperProcess getInstance()
    {
        synchronized( INSTANCE_LOCK )
        {
            if( instance == null ) instance = new WhisperProcess();
            return instance;
        }
    }

    /** A model can outlive the last microphone or loopback client. Never wait
     * for startup or an in-flight transcription on the mascot or UI thread. */
    static void releaseIfIdle()
    {
        final WhisperProcess server;
        synchronized( INSTANCE_LOCK ) { server = instance; }
        if( server == null ) return;
        final Thread cleanup = new Thread( () ->
        {
            server.lock.lock();
            try
            {
                synchronized( server )
                {
                    if( !hasTranscriptionClients() && server.proc != null )
                        server.restartServer();
                }
            }
            finally { server.lock.unlock(); }
        }, "whisper-idle" );
        cleanup.setDaemon( true );
        cleanup.start();
    }

    // ── State ─────────────────────────────────────────────────────────────────
    private Process         proc          = null;
    private BufferedWriter  stdin         = null;
    private BufferedReader  stdout        = null;
    private Thread          stderrDrainer = null;
    private boolean         ready         = false;

    private final ReentrantLock   lock     = new ReentrantLock();
    private final WhisperTimeoutPolicy timeouts = new WhisperTimeoutPolicy( RESTART_AFTER_TIMEOUTS );
    /** Single reusable thread for stdout reads — avoids spawning a thread per transcription. */
    private volatile ExecutorService reader = newReader();

    private static ExecutorService newReader()
    {
        return Executors.newSingleThreadExecutor( r ->
        {
            final Thread t = new Thread( r, "whisper-read" );
            t.setDaemon( true );
            return t;
        });
    }

    private WhisperProcess() {}

    // ── Public API ────────────────────────────────────────────────────────────

    private static boolean hasTranscriptionClients()
    {
        return AssistantShared.hasActiveMascots()
            || ( AssistantShared.whisperVoiceEnabled() && VoiceCommandListener.getInstance().isRunning() );
    }

    /**
     * Ensure the server process is running. Blocks until "READY" is received.
     * Safe to call multiple times.
     */
    public synchronized boolean ensureStarted()
    {
        // An audio job may already be queued when the last assistant switches off.
        if( !hasTranscriptionClients() ) return false;
        if( ready && proc != null && proc.isAlive() ) return true;

        // Find whisper_server.py relative to the jar
        final File script = findScript();
        if( script == null )
        {
            log.severe( "[Whisper] Cannot find " + SCRIPT + " — place it next to koaibo.jar" );
            return false;
        }

        try
        {
            log.info( "[Whisper] Starting server: " + script.getAbsolutePath() );
            final File python = findPython();
            if( python == null )
            {
                log.severe( "[Whisper] Python not found on PATH (or WhisperPython is not a file) — "
                    + "install Python or set WhisperPython to the full path of python.exe" );
                return false;
            }
            log.info( "[Whisper] Using Python: " + python );
            final ProcessBuilder pb = new ProcessBuilder(
                python.getAbsolutePath(), script.getAbsolutePath(), getModel(), getThreads() );
            pb.redirectErrorStream( false );
            pb.environment().put( "PYTHONIOENCODING", "utf-8" );
            pb.environment().put( "PYTHONUNBUFFERED", "1" );

            proc = pb.start();

            // Whisper transcription saturates its threads — run it BELOW_NORMAL
            // so it yields to the tick loop (and everything else interactive).
            com.group_finity.mascot.environment.ProcessPriorityUtil
                .setBelowNormal( proc.pid() );
            // Also forbid it from scheduling onto the cores reserved for
            // Shimeji — priority alone can still lag a full quantum under
            // sustained all-core load (see ProcessPriorityUtil for why).
            com.group_finity.mascot.environment.ProcessPriorityUtil
                .restrictAffinity( proc.pid() );

            stdin  = new BufferedWriter(
                new OutputStreamWriter( proc.getOutputStream(),
                    java.nio.charset.StandardCharsets.UTF_8 ) );
            stdout = new BufferedReader(
                new InputStreamReader( proc.getInputStream(),
                    java.nio.charset.StandardCharsets.UTF_8 ) );

            // Drain stderr to log
            stderrDrainer = new Thread( () ->
            {
                try( BufferedReader err = new BufferedReader(
                        new InputStreamReader( proc.getErrorStream(),
                            java.nio.charset.StandardCharsets.UTF_8 ) ) )
                {
                    String line;
                    while( ( line = err.readLine() ) != null )
                        log.info( "[Whisper/py] " + line );
                }
                catch( IOException ignored ) {}
            }, "whisper-stderr" );
            stderrDrainer.setDaemon( true );
            stderrDrainer.start();

            // Wait for READY
            final long deadline = System.currentTimeMillis() + READY_TIMEOUT_MS;
            while( System.currentTimeMillis() < deadline )
            {
                final String line = stdout.readLine();
                if( line == null ) break;
                if( line.trim().equals( "READY" ) )
                {
                    ready = true;
                    log.info( "[Whisper] Server ready." );
                    return true;
                }
            }

            log.severe( "[Whisper] Server did not send READY in time." );
            stop();
            return false;
        }
        catch( IOException e )
        {
            log.log( Level.SEVERE, "[Whisper] Failed to start server", e );
            return false;
        }
    }

    /**
     * Transcribe a WAV file. Blocks until the result is returned.
     * Returns null on failure or empty transcript.
     */
    public String transcribe( final File wav ) { return transcribe( wav, null ); }

    /**
     * Transcribe a WAV file with an optional reference audio file for echo
     * suppression. When sysRef is non-null the server receives
     * "mic_path\tref_path" and applies non-stationary noise reduction using
     * the reference as the echo profile before calling Whisper.
     */
    public String transcribe( final File wav, final File sysRef )
    {
        lock.lock();
        try
        {
            if( !ensureStarted() ) return null;

            final long startNs = System.nanoTime();
            if( sysRef != null )
                stdin.write( wav.getAbsolutePath() + "\t" + sysRef.getAbsolutePath() );
            else
                stdin.write( wav.getAbsolutePath() );
            stdin.newLine();
            stdin.flush();

            // Read response with timeout via the reusable reader thread
            final Future<String> future = reader.submit( () ->
            {
                try { return stdout.readLine(); }
                catch( IOException e ) { return null; }
            });
            final String text;
            try
            {
                text = future.get( TRANSCRIBE_TIMEOUT_MS, TimeUnit.MILLISECONDS );
            }
            catch( java.util.concurrent.TimeoutException e )
            {
                // readLine() on a process pipe cannot be interrupted, so the reader thread
                // stays blocked and every later request would queue behind it.
                future.cancel( true );
                log.warning( "[Whisper] Transcription timed out. " + describe( wav, sysRef, startNs ) );
                if( timeouts.onTimeout() )
                {
                    log.warning( "[Whisper] Restarting the server after " + RESTART_AFTER_TIMEOUTS
                        + " timeouts in a row." );
                    restartServer();
                }
                return null;
            }
            catch( Exception e )
            {
                log.log( Level.WARNING, "[Whisper] Read error", e );
                return null;
            }
            timeouts.onAnswer();
            if( ( System.nanoTime() - startNs ) / 1_000_000L >= SLOW_ANSWER_MS )
                log.warning( "[Whisper] Slow transcription. " + describe( wav, sysRef, startNs ) );
            return ( text == null || text.isBlank() ) ? null : text.trim();
        }
        catch( Exception e )
        {
            log.log( Level.WARNING, "[Whisper] Transcription error", e );
            ready = false;
            return null;
        }
        finally
        {
            lock.unlock();
        }
    }

    /** Kills the server and gives the reader a fresh thread; the next request starts a new one. */
    private void restartServer()
    {
        stop();
        final ExecutorService old = reader;
        reader = newReader();
        old.shutdownNow();
    }

    /** What the request looked like, so a log shows whether long audio or a hung server is to blame. */
    private String describe( final File wav, final File sysRef, final long startNs )
    {
        final Process p = proc;
        return String.format( java.util.Locale.ROOT,
            "waited=%.1fs mic=%.1fs ref=%s serverAlive=%s",
            ( System.nanoTime() - startNs ) / 1e9,
            Math.max( 0, wav.length() - 44 ) / WAV_BYTES_PER_SEC,
            sysRef == null ? "none" : String.format( java.util.Locale.ROOT, "%.1fs",
                Math.max( 0, sysRef.length() - 44 ) / WAV_BYTES_PER_SEC ),
            p != null && p.isAlive() );
    }

    public synchronized void stop()
    {
        ready = false;
        try
        {
            if( stdin != null ) { stdin.write( "QUIT\n" ); stdin.flush(); }
        }
        catch( IOException ignored ) {}
        if( proc != null ) { proc.destroyForcibly(); proc = null; }
        stdin  = null;
        stdout = null;
    }

    // ── Private ───────────────────────────────────────────────────────────────

    /**
     * Absolute path to the Python interpreter. {@code WhisperPython} (settings) wins if it names
     * an existing file; otherwise the first {@code python}/{@code python3} on {@code PATH},
     * never the working directory (see {@link com.group_finity.mascot.environment.ExecutableLocator}).
     */
    static File findPython()
    {
        try
        {
            final String configured = com.group_finity.mascot.Main.getInstance()
                .getProperties().getProperty( "WhisperPython", "" ).trim();
            if( !configured.isEmpty() )
            {
                final File f = new File( configured );
                return f.isAbsolute() && f.isFile() ? f : null;
            }
        }
        catch( final Exception ignored ) {}
        final boolean win = System.getProperty( "os.name", "" ).toLowerCase().startsWith( "windows" );
        final File venv = venvPython( new File( System.getProperty( "user.dir" ) ), win );
        if( venv != null ) return venv;
        return com.group_finity.mascot.environment.ExecutableLocator.findOnPath(
            win ? new String[]{ "python.exe" } : new String[]{ "python3", "python" },
            System.getenv( "PATH" ), new File( System.getProperty( "user.dir" ) ) );
    }

    /** Interpreter of the voice-env beside the app, or null. The venv symlink is kept unresolved. */
    static File venvPython( final File appDir, final boolean windows )
    {
        final File python = new File( appDir,
            windows ? "voice-env/Scripts/python.exe" : "voice-env/bin/python3" ).getAbsoluteFile();
        return python.isFile() ? python : null;
    }

    private static String getModel()
    {
        try
        {
            final java.util.Properties props =
                com.group_finity.mascot.Main.getInstance().getProperties();
            return props.getProperty( "WhisperModel", "tiny" );
        }
        catch( final Exception e ) { return "tiny"; }
    }

    private static String getThreads()
    {
        try
        {
            final java.util.Properties props =
                com.group_finity.mascot.Main.getInstance().getProperties();
            final int t = Math.max( 1, Integer.parseInt(
                props.getProperty( "WhisperThreads", "1" ) ) );
            return String.valueOf( t );
        }
        catch( final Exception e ) { return "1"; }
    }

    private static File findScript()
    {
        // 1. Same directory as the running jar
        try
        {
            final File jarDir = new File(
                WhisperProcess.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI() ).getParentFile();
            final File f = new File( jarDir, SCRIPT );
            if( f.exists() ) return f;
        }
        catch( Exception ignored ) {}

        // 2. Working directory
        final File cwd = new File( System.getProperty( "user.dir" ), SCRIPT );
        if( cwd.exists() ) return cwd;

        return null;
    }
}

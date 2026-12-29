package com.group_finity.mascot.assistant;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * System audio on Linux: parec records the default output's monitor through PulseAudio
 * or pipewire-pulse. Java Sound does not list monitor sources.
 */
final class LinuxMonitorCapture
{
    private static final Logger log = Logger.getLogger( LinuxMonitorCapture.class.getName() );

    private LinuxMonitorCapture() { }

    static String defaultSink() throws InterruptedException {
        try {
            Process p = new ProcessBuilder("/usr/bin/pactl", "get-default-sink")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if (p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0)
                    return new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
            } finally { p.destroyForcibly(); }
        } catch (IOException unavailable) { }
        return "";
    }

    /** Starts 16 kHz mono signed 16-bit LE capture, or returns null if unavailable. */
    static Process open()
    {
        final File parec = com.group_finity.mascot.environment.ExecutableLocator.findOnPath(
            new String[]{ "parec" }, System.getenv( "PATH" ), new File( System.getProperty( "user.dir" ) ) );
        if( parec == null )
        {
            log.warning( "[Audio] parec not found. Install pulseaudio-utils to capture system audio." );
            return null;
        }
        return open( parec );
    }

    static Process open( final File parec )
    {
        Process process = null;
        try
        {
            process = new ProcessBuilder( parec.getAbsolutePath(),
                    "--device=@DEFAULT_MONITOR@", "--rate=16000", "--channels=1",
                    "--format=s16le", "--latency-msec=100", "--client-name=koaibo" )
                .redirectError( ProcessBuilder.Redirect.DISCARD )
                .start();
            // With no audio server or monitor, parec exits at once.
            if( process.waitFor( 300, TimeUnit.MILLISECONDS ) )
            {
                log.warning( "[Audio] parec exited with code " + process.exitValue() + "." );
                return null;
            }
            return process;
        }
        catch( IOException e )
        {
            log.log( Level.WARNING, "[Audio] Could not start parec", e );
        }
        catch( InterruptedException e ) {
            if (process != null) process.destroy();
            Thread.currentThread().interrupt();
        }
        return null;
    }
}

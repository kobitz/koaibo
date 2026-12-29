package com.group_finity.mascot.environment;

import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Drives MSI Cooler Boost. Manager.checkCoolerBoostState() calls triggerFanOn()
 * every tick while a mascot broadcasts the CoolerBoost affordance, triggerFanOff()
 * every tick while none does.
 *
 * Each toggle spawns a SHORT-LIVED "TempSensor.exe boost on|off" process that opens a
 * fresh WMI connection, does the one EC write, and exits. History of why:
 *   1. In-process WMI in the long-running TempSensor froze the whole process (a hung
 *      COM call stalls the GC -> all threads freeze).
 *   2. Moving the EC write into a child spawned BY TempSensor fixed that, but exposed
 *      that the long-lived stdin pipe (Java -> TempSensor) silently stops delivering
 *      after ~20 min (Java's PrintWriter.checkError stays false, TempSensor's ReadLine
 *      never returns; confirmed via fancontroller.log healthy + tempsensor.log frozen).
 *   3. So fan commands no longer go through that pipe at all: FanController spawns the
 *      boost process directly. No long-lived pipe, no long-lived WMI -> neither failure
 *      mode exists. TempSensor.exe stays purely the temperature streamer.
 *
 * LEVEL-TRIGGERED with periodic RE-ASSERT so a manual Fn+F8 / MSI Center toggle or an
 * external EC change self-heals within REASSERT_MS instead of sticking.
 * Writes fancontroller.log (install folder) for observability.
 */
public class FanController
{
    private static final Logger log = Logger.getLogger( FanController.class.getName( ) );

    private static final long REASSERT_MS            = 7000;
    private static final long OFF_REASSERT_WINDOW_MS = 30000;
    private static final long BOOST_PROC_TIMEOUT_S   = 8;
    /** Blue fire must be present continuously this long before the fans actually spin up,
     *  so a brief, self-resolving temperature spike never triggers Cooler Boost. */
    private static final long TURN_ON_DELAY_MS       = 2000;

    private static FanController instance;

    public static synchronized FanController getInstance( )
    {
        if( instance == null ) instance = new FanController( );
        return instance;
    }

    private volatile boolean desiredOn = false;
    private volatile long lastSendMs = 0;
    private volatile long lastOffTransitionMs = 0;
    private volatile long pendingOnSinceMs = 0;   // >0: turn-on debounce in progress

    private final boolean thinkPad = com.sun.jna.Platform.isLinux()
            && "thinkpad".equals(System.getenv("KOAIBO_FAN"));
    private final boolean platform = com.sun.jna.Platform.isLinux()
            && "platform".equals(System.getenv("KOAIBO_FAN"));
    private String previousProfile;
    private boolean profileChanged;
    private volatile boolean boosted;
    private final java.util.concurrent.ExecutorService writes = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread worker = new Thread(r, "ThinkPadCooling");
        worker.setDaemon(true);
        return worker;
    });

    private FanController( ) {
        if (thinkPad || platform) Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            desiredOn = false;
            setCooling(false);
        }, "RestoreFirmwareCooling"));
    }

    static String level(String report) {
        for (String line : report.split("\\n"))
            if (line.startsWith("level:")) return line.substring(6).trim();
        return "";
    }

    // Never take over another manual controller. Arm the kernel watchdog before entering manual mode.
    private void setCooling(boolean on) {
        synchronized (writes) {
            if (on != desiredOn) return;
            try {
                if (platform) {
                    profileRequest(on, java.nio.file.Path.of("/sys/firmware/acpi"));
                    return;
                }
                var fan = java.nio.file.Path.of("/proc/acpi/ibm/fan");
                coolingRequest(on, new FanPort() {
                    public String read() throws java.io.IOException { return java.nio.file.Files.readString(fan); }
                    public void write(String command) throws java.io.IOException {
                        java.nio.file.Files.writeString(fan, command, java.nio.file.StandardOpenOption.WRITE);
                    }
                });
            } catch (Exception failure) {
                log.warning("Linux cooling request failed: " + failure.getMessage());
            }
        }
    }

    // Use only a firmware-advertised cooling policy. Respect external changes.
    void profileRequest(boolean on, java.nio.file.Path root) throws java.io.IOException {
        var file = root.resolve("platform_profile");
        String current = java.nio.file.Files.readString(file).trim();
        if (previousProfile != null && !current.equals("cool")) {
            previousProfile = null;
            boosted = false;
            profileChanged = true;
        }
        if (!on) profileChanged = false;
        if (on && (profileChanged || current.equals("cool"))) return;
        if (!on && previousProfile == null) return;
        var choices = java.util.List.of(java.nio.file.Files.readString(
                root.resolve("platform_profile_choices")).trim().split("\\s+"));
        if (!choices.contains("cool") || !choices.contains(current) || current.equals("custom")) return;
        String target = on ? "cool" : previousProfile;
        if (!choices.contains(target)) return;
        java.nio.file.Files.writeString(file, target, java.nio.file.StandardOpenOption.WRITE,
                java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
        previousProfile = on ? current : null;
        boosted = on && java.nio.file.Files.readString(file).trim().equals(target);
    }

    interface FanPort {
        String read() throws java.io.IOException;
        void write(String command) throws java.io.IOException;
    }

    void coolingRequest(boolean on, FanPort fan) throws java.io.IOException {
        String state = level(fan.read());
        if (boosted && !state.equals("7")) boosted = false;
        if (on && !boosted) {
            if (!state.equals("auto")) return;
            fan.write("watchdog 15");
        }
        if (!on && !boosted) return;
        fan.write(on ? "level 7" : "level auto");
        boosted = on;
        if (!level(fan.read()).equals(on ? "7" : "auto"))
            throw new java.io.IOException("fan level not confirmed");
    }

    /** Affordance present this tick. */
    public synchronized void triggerFanOn( )
    {
        if (com.sun.jna.Platform.isLinux() && !thinkPad && !platform) return;
        long now = System.currentTimeMillis( );
        if( !desiredOn )
        {
            // Turn-on debounce: require TURN_ON_DELAY_MS of continuous presence before
            // spinning the fans up. If blue fire clears within the window, triggerFanOff
            // resets the clock and Cooler Boost never engages for that transient spike.
            if( pendingOnSinceMs == 0 )
            {
                pendingOnSinceMs = now;                 // start the clock; don't spawn yet
            }
            else if( now - pendingOnSinceMs >= TURN_ON_DELAY_MS )
            {
                desiredOn = true;
                pendingOnSinceMs = 0;
                spawnBoost( true, now, "blue fire sustained " + TURN_ON_DELAY_MS + "ms" );
            }
        }
        else if( now - lastSendMs >= REASSERT_MS )
        {
            spawnBoost( true, now, "re-assert" );
        }
    }

    /** Affordance absent this tick. */
    public synchronized void triggerFanOff( )
    {
        if (com.sun.jna.Platform.isLinux() && !thinkPad && !platform) return;
        long now = System.currentTimeMillis( );
        pendingOnSinceMs = 0;   // blue gone â€” cancel any in-progress turn-on debounce
        if( desiredOn )
        {
            desiredOn = false;
            lastOffTransitionMs = now;
            spawnBoost( false, now, "blue fire gone" );
        }
        else if( now - lastSendMs >= REASSERT_MS && now - lastOffTransitionMs < OFF_REASSERT_WINDOW_MS )
        {
            spawnBoost( false, now, "re-assert" );
        }
    }

    public boolean isFanOn( ) { return thinkPad || platform ? boosted : desiredOn; }

    private void spawnBoost( boolean on, long now, String why )
    {
        lastSendMs = now;
        if (thinkPad || platform) { writes.execute(() -> setCooling(on)); return; }
        try
        {
            // Absolute path from the install folder -- never a bare name (see InstallFiles).
            final java.io.File exe = InstallFiles.find( "TempSensor.exe" );
            if( exe == null ) throw new java.io.FileNotFoundException( "TempSensor.exe not found next to the application" );
            final Process p = new ProcessBuilder( exe.getAbsolutePath( ), "boost", on ? "on" : "off" )
                .directory( exe.getParentFile( ) )
                .redirectOutput( ProcessBuilder.Redirect.DISCARD )
                .redirectError( ProcessBuilder.Redirect.DISCARD )
                .start( );
            flog( "boost " + ( on ? "on" : "off" ) + " (" + why + ") -> spawned pid " + p.pid( ) );
            // Reap on a daemon so a (rare) hung fresh-connection write can't linger forever
            // and never blocks the tick thread.
            Thread reaper = new Thread( ( ) ->
            {
                try
                {
                    if( !p.waitFor( BOOST_PROC_TIMEOUT_S, TimeUnit.SECONDS ) )
                    {
                        p.destroyForcibly( );
                        flog( "boost process pid " + p.pid( ) + " exceeded " + BOOST_PROC_TIMEOUT_S + "s -- killed" );
                    }
                }
                catch( InterruptedException ie ) { Thread.currentThread( ).interrupt( ); }
            } );
            reaper.setDaemon( true );
            reaper.start( );
        }
        catch( Exception e )
        {
            flog( "boost " + ( on ? "on" : "off" ) + " (" + why + ") SPAWN FAILED: " + e.getMessage( ) );
        }
    }

    private static void flog( String msg )
    {
        try ( java.io.FileWriter fw = new java.io.FileWriter( "fancontroller.log", true ) )
        {
            fw.write( new java.text.SimpleDateFormat( "HH:mm:ss" ).format( new java.util.Date( ) )
                + "  " + msg + System.lineSeparator( ) );
        }
        catch( Exception ignore ) { }
    }
}

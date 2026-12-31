package com.group_finity.mascot.sound;

import com.group_finity.mascot.Main;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Sounds that could not be loaded, per image set. The mascot runs without them
 * and the user is warned once, the first time a mascot of that set appears.
 */
public final class MissingSounds
{
    private static final int LISTED = 5;
    private static final Map<String,Set<String>> FAILED = new ConcurrentHashMap<String,Set<String>>( );
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet( );

    private MissingSounds( )
    {
    }

    /** Returns true the first time a file is recorded for the set. */
    public static boolean record( final String imageSet, final String path )
    {
        FAILED.computeIfAbsent( imageSet, key -> new LinkedHashSet<String>( ) );
        final Set<String> paths = FAILED.get( imageSet );
        synchronized( paths )
        {
            return paths.add( path );
        }
    }

    /** The files to warn about, or an empty list if there are none or the set was already reported. */
    static List<String> takeUnreported( final String imageSet )
    {
        final Set<String> paths = imageSet == null ? null : FAILED.get( imageSet );
        if( paths == null || !WARNED.add( imageSet ) )
            return List.of( );
        synchronized( paths )
        {
            return new ArrayList<String>( paths );
        }
    }

    static String message( final String header, final String explanation, final String imageSet, final List<String> paths )
    {
        final StringBuilder text = new StringBuilder( header ).append( ": " ).append( imageSet ).append( '\n' );
        for( int i = 0; i < Math.min( LISTED, paths.size( ) ); i++ )
            text.append( '\n' ).append( paths.get( i ) );
        if( paths.size( ) > LISTED )
            text.append( "\n(+" ).append( paths.size( ) - LISTED ).append( ')' );
        return text.append( "\n\n" ).append( explanation ).toString( );
    }

    /** Call when a mascot appears. Does not block the caller. */
    public static void warnIfAny( final String imageSet )
    {
        if( GraphicsEnvironment.isHeadless( ) )
            return;
        final List<String> paths = takeUnreported( imageSet );
        if( paths.isEmpty( ) )
            return;
        final ResourceBundle bundle = Main.getInstance( ).getLanguageBundle( );
        final String text = message(
            text( bundle, "FailedLoadSoundErrorMessage", "Failed to load sound" ),
            text( bundle, "RunningWithoutSoundsMessage", "The mascot will run without these sounds." ),
            imageSet, paths );
        SwingUtilities.invokeLater( ( ) ->
            JOptionPane.showMessageDialog( null, text, "koaibo", JOptionPane.WARNING_MESSAGE ) );
    }

    // Upgraded installs can keep older language files, so a key may be absent.
    private static String text( final ResourceBundle bundle, final String key, final String fallback )
    {
        return bundle != null && bundle.containsKey( key ) ? bundle.getString( key ) : fallback;
    }
}

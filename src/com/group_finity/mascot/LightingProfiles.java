package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;

/**
 * Named Ambient Lighting presets (tint strength + scene brightness), kept in settings.properties as
 * AmbientLightingProfile.&lt;name&gt;=strength,brightness. "Default" always exists. Pure: no UI, no state.
 */
public final class LightingProfiles
{
    public static final String DEFAULT_NAME = "Default";
    public static final double DEFAULT_STRENGTH = 0.5;
    public static final double DEFAULT_BRIGHTNESS = 0.9;
    public static final String ACTIVE_KEY = "AmbientLightingProfile";
    private static final String PREFIX = "AmbientLightingProfile.";
    private static final int MAX_NAME = 40;

    public static final class Profile
    {
        public final double strength, brightness;

        public Profile( final double strength, final double brightness )
        {
            this.strength = clamp( strength, 0.05, 0.9, DEFAULT_STRENGTH );
            this.brightness = clamp( brightness, 0.0, 1.5, DEFAULT_BRIGHTNESS );
        }
    }

    private LightingProfiles( ) { }

    private static double clamp( final double v, final double lo, final double hi, final double fallback )
    {
        return Double.isNaN( v ) ? fallback : Math.max( lo, Math.min( hi, v ) );
    }

    private static double number( final String text, final double fallback )
    {
        try { return Double.parseDouble( text.trim( ) ); }
        catch( final RuntimeException e ) { return fallback; }
    }

    /** Trimmed and length-limited; empty when the input is unusable as a name. */
    public static String cleanName( final String name )
    {
        if( name == null ) return "";
        final String n = name.trim( );
        return n.length( ) > MAX_NAME ? n.substring( 0, MAX_NAME ).trim( ) : n;
    }

    /** "Default" first, then the saved profiles alphabetically. */
    public static List<String> names( final Properties p )
    {
        final TreeSet<String> saved = new TreeSet<>( String.CASE_INSENSITIVE_ORDER );
        for( final String key : p.stringPropertyNames( ) )
            if( key.startsWith( PREFIX ) && key.length( ) > PREFIX.length( ) )
                saved.add( key.substring( PREFIX.length( ) ) );
        saved.remove( DEFAULT_NAME );
        final List<String> all = new ArrayList<>( );
        all.add( DEFAULT_NAME );
        all.addAll( saved );
        return all;
    }

    public static Profile get( final Properties p, final String name )
    {
        final String[ ] parts = p.getProperty( PREFIX + name, "" ).split( "," );
        return new Profile( parts.length > 0 ? number( parts[ 0 ], DEFAULT_STRENGTH ) : DEFAULT_STRENGTH,
                            parts.length > 1 ? number( parts[ 1 ], DEFAULT_BRIGHTNESS ) : DEFAULT_BRIGHTNESS );
    }

    public static void put( final Properties p, final String name, final Profile profile )
    {
        p.setProperty( PREFIX + name, String.format( java.util.Locale.ROOT, "%.2f,%.2f", profile.strength, profile.brightness ) );
    }

    /** Deletes a saved profile; "Default" cannot be deleted. */
    public static void remove( final Properties p, final String name )
    {
        if( !DEFAULT_NAME.equals( name ) )
            p.remove( PREFIX + name );
    }

    public static String activeName( final Properties p )
    {
        final String n = p.getProperty( ACTIVE_KEY, DEFAULT_NAME );
        // Called for every mascot every tick, so check the one key instead of listing every setting.
        if( n.isEmpty( ) || n.equalsIgnoreCase( DEFAULT_NAME ) ) return DEFAULT_NAME;
        return p.containsKey( PREFIX + n ) ? n : DEFAULT_NAME;
    }

    /** The values in force: AmbientLightingStrength / AmbientLightingBrightness if set, else the active profile's. */
    public static Profile current( final Properties p )
    {
        final Profile base = get( p, activeName( p ) );
        return new Profile( number( p.getProperty( "AmbientLightingStrength" ), base.strength ),
                            number( p.getProperty( "AmbientLightingBrightness" ), base.brightness ) );
    }
}

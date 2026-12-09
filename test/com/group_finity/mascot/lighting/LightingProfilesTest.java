package com.group_finity.mascot.lighting;

import com.group_finity.mascot.LightingProfiles;
import java.util.Arrays;
import java.util.Properties;

public class LightingProfilesTest
{
    private static int failures = 0;

    private static void check( final String what, final Object expected, final Object actual )
    {
        if( !expected.equals( actual ) )
        {
            failures++;
            System.out.println( "FAIL " + what + ": expected " + expected + " got " + actual );
        }
    }

    public static void main( final String[ ] args )
    {
        final Properties p = new Properties( );
        check( "default list", Arrays.asList( "Default" ), LightingProfiles.names( p ) );
        check( "default strength", 0.5, LightingProfiles.current( p ).strength );
        check( "default brightness", 0.9, LightingProfiles.current( p ).brightness );

        LightingProfiles.put( p, "Night", new LightingProfiles.Profile( 0.7, 0.6 ) );
        LightingProfiles.put( p, "bright room", new LightingProfiles.Profile( 0.3, 1.2 ) );
        check( "order", Arrays.asList( "Default", "bright room", "Night" ), LightingProfiles.names( p ) );
        check( "round trip", 0.7, LightingProfiles.get( p, "Night" ).strength );

        LightingProfiles.remove( p, "bright room" );
        LightingProfiles.remove( p, "Default" );
        check( "removed", Arrays.asList( "Default", "Night" ), LightingProfiles.names( p ) );

        p.setProperty( LightingProfiles.ACTIVE_KEY, "Night" );
        check( "active profile used", 0.6, LightingProfiles.current( p ).brightness );
        p.setProperty( "AmbientLightingStrength", "0.2" );
        check( "explicit value wins", 0.2, LightingProfiles.current( p ).strength );

        p.setProperty( LightingProfiles.ACTIVE_KEY, "Gone" );
        check( "unknown active", "Default", LightingProfiles.activeName( p ) );
        p.setProperty( LightingProfiles.ACTIVE_KEY, "Night" );
        check( "saved active", "Night", LightingProfiles.activeName( p ) );
        p.setProperty( LightingProfiles.ACTIVE_KEY, "night" );
        check( "active name is case sensitive", "Default", LightingProfiles.activeName( p ) );
        p.setProperty( LightingProfiles.ACTIVE_KEY, "default" );
        check( "default in any case", "Default", LightingProfiles.activeName( p ) );
        p.setProperty( LightingProfiles.ACTIVE_KEY, "" );
        check( "blank active", "Default", LightingProfiles.activeName( p ) );
        p.remove( LightingProfiles.ACTIVE_KEY );
        check( "no active", "Default", LightingProfiles.activeName( p ) );

        p.setProperty( "AmbientLightingProfile.Bad", "x" );
        check( "garbage strength", 0.5, LightingProfiles.get( p, "Bad" ).strength );
        check( "clamp high", 0.9, new LightingProfiles.Profile( 5, 9 ).strength );
        check( "clamp brightness", 1.5, new LightingProfiles.Profile( 5, 9 ).brightness );
        check( "blank name", "", LightingProfiles.cleanName( "   " ) );
        check( "cancelled name", "", LightingProfiles.cleanName( null ) );

        System.out.println( failures == 0 ? "LightingProfilesTest passed" : failures + " failures" );
        System.exit( failures == 0 ? 0 : 1 );
    }
}

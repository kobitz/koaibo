package com.group_finity.mascot.movie;

import com.group_finity.mascot.MovieProfiles;
import java.util.Arrays;
import java.util.Properties;

public class MovieProfilesTest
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
        check( "default list", Arrays.asList( "Ambient" ), MovieProfiles.names( p ) );
        check( "default strength", 0.5, MovieProfiles.current( p ).strength );
        check( "default brightness", 0.9, MovieProfiles.current( p ).brightness );

        MovieProfiles.put( p, "Night", new MovieProfiles.Profile( 0.7, 0.6 ) );
        MovieProfiles.put( p, "bright room", new MovieProfiles.Profile( 0.3, 1.2 ) );
        check( "order", Arrays.asList( "Ambient", "bright room", "Night" ), MovieProfiles.names( p ) );
        check( "round trip", 0.7, MovieProfiles.get( p, "Night" ).strength );

        MovieProfiles.remove( p, "bright room" );
        MovieProfiles.remove( p, "Ambient" );
        check( "removed", Arrays.asList( "Ambient", "Night" ), MovieProfiles.names( p ) );

        p.setProperty( MovieProfiles.ACTIVE_KEY, "Night" );
        check( "active profile used", 0.6, MovieProfiles.current( p ).brightness );
        p.setProperty( "MovieModeStrength", "0.2" );
        check( "explicit value wins", 0.2, MovieProfiles.current( p ).strength );

        p.setProperty( MovieProfiles.ACTIVE_KEY, "Gone" );
        check( "unknown active", "Ambient", MovieProfiles.activeName( p ) );

        p.setProperty( "MovieModeProfile.Bad", "x" );
        check( "garbage strength", 0.5, MovieProfiles.get( p, "Bad" ).strength );
        check( "clamp high", 0.9, new MovieProfiles.Profile( 5, 9 ).strength );
        check( "clamp brightness", 1.5, new MovieProfiles.Profile( 5, 9 ).brightness );
        check( "blank name", "", MovieProfiles.cleanName( "   " ) );
        check( "cancelled name", "", MovieProfiles.cleanName( null ) );

        System.out.println( failures == 0 ? "MovieProfilesTest passed" : failures + " failures" );
        System.exit( failures == 0 ? 0 : 1 );
    }
}

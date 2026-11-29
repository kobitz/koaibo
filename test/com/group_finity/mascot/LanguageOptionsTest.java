package com.group_finity.mascot;

import java.util.HashSet;

/** The Settings selector covers the existing tray's language tags. */
public final class LanguageOptionsTest
{
    public static void main( final String[] args )
    {
        final var options = LanguageOptions.all();
        if( options.size() != 21 ) throw new AssertionError( "missing language options" );
        final var tags = new HashSet<String>();
        for( final var option : options )
        {
            if( !tags.add( option.tag() ) ) throw new AssertionError( "duplicate language " + option.tag() );
            if( !option.equals( LanguageOptions.forTag( option.tag() ) ) )
                throw new AssertionError( "lookup mismatch for " + option.tag() );
        }
        if( !LanguageOptions.forTag( "es-es" ).tag().equals( "es-ES" ) )
            throw new AssertionError( "language tags should be case insensitive" );
        if( !LanguageOptions.forTag( "en-US" ).tag().equals( "en-US" ) )
            throw new AssertionError( "unfamiliar existing tags must not be reset" );
        System.out.println( "LanguageOptionsTest: 3/3 passed" );
    }
}

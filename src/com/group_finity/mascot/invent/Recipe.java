package com.group_finity.mascot.invent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A behavior a mascot made up: a name and a short list of steps. Only walking and poses the pack
 * already has can be named, so a recipe cannot run scripts, spawn, or move windows.
 *
 * <pre>
 * name: inspect_screen
 * step: walk -120
 * step: pose SitAndLookUp 3 magnifying_glass sweep
 * step: pose Stand 2 sign "hmm"
 * </pre>
 */
public record Recipe( String name, List<Step> steps )
{
    public static final int MAX_STEPS = 6;
    public static final int TICKS_PER_SECOND = 25;

    /** {@code walk} in pixels when action is null; otherwise a pose held for {@code seconds}. */
    public record Step( int walk, String action, int seconds, String prop, String motion, String words ) { }

    private static final Pattern WORDS = Pattern.compile( "\"([^\"]*)\"" );

    /** Returns null unless at least one valid step survives. Unknown poses and props are dropped. */
    public static Recipe parse( final String text, final Set<String> poses, final Set<String> props )
    {
        if( text == null ) return null;
        String name = "something";
        final List<Step> steps = new ArrayList<>();
        for( final String raw : text.split( "\\R" ) )
        {
            String line = raw.trim().replaceFirst( "^[-*`]+\\s*", "" );
            final String lower = line.toLowerCase( Locale.ROOT );
            if( lower.startsWith( "name:" ) )
            {
                final String n = line.substring( 5 ).replaceAll( "[^A-Za-z0-9_ ]", "" ).trim().replace( ' ', '_' );
                if( !n.isEmpty() ) name = n.length() > 32 ? n.substring( 0, 32 ) : n;
                continue;
            }
            if( !lower.startsWith( "step:" ) || steps.size() >= MAX_STEPS ) continue;
            line = line.substring( 5 ).trim();
            String words = "";
            final Matcher quoted = WORDS.matcher( line );
            if( quoted.find() )
            {
                words = quoted.group( 1 ).replaceAll( "\\p{Cntrl}", "" );
                if( words.length() > 12 ) words = words.substring( 0, 12 );
                line = line.substring( 0, quoted.start() ) + line.substring( quoted.end() );
            }
            final String[] t = line.split( "\\s+" );
            if( t.length < 2 ) continue;
            if( t[ 0 ].equalsIgnoreCase( "walk" ) )
            {
                final Integer dx = number( t[ 1 ] );
                if( dx != null && dx != 0 ) steps.add( new Step( Math.max( -400, Math.min( 400, dx ) ), null, 0, null, null, "" ) );
                continue;
            }
            if( !t[ 0 ].equalsIgnoreCase( "pose" ) ) continue;
            final String action = match( t[ 1 ], poses );
            if( action == null ) continue;
            int seconds = 3;
            String prop = null, motion = "still";
            for( int i = 2; i < t.length; i++ )
            {
                final Integer n = number( t[ i ].replaceAll( "s$", "" ) );
                if( n != null ) seconds = Math.max( 1, Math.min( 8, n ) );
                else if( t[ i ].equalsIgnoreCase( "bob" ) || t[ i ].equalsIgnoreCase( "sweep" ) ) motion = t[ i ].toLowerCase( Locale.ROOT );
                else if( match( t[ i ], props ) != null ) prop = match( t[ i ], props );
            }
            steps.add( new Step( 0, action, seconds, prop, motion, words ) );
        }
        return steps.isEmpty() ? null : new Recipe( name, List.copyOf( steps ) );
    }

    private static Integer number( final String s )
    {
        try { return Integer.valueOf( s ); }
        catch( final NumberFormatException e ) { return null; }
    }

    private static String match( final String wanted, final Set<String> known )
    {
        for( final String k : known ) if( k.equalsIgnoreCase( wanted ) ) return k;
        return null;
    }

    public String toText()
    {
        final StringBuilder s = new StringBuilder( "name: " ).append( name ).append( '\n' );
        for( final Step step : steps )
        {
            if( step.action() == null ) s.append( "step: walk " ).append( step.walk() );
            else
            {
                s.append( "step: pose " ).append( step.action() ).append( ' ' ).append( step.seconds() );
                if( step.prop() != null ) s.append( ' ' ).append( step.prop() ).append( ' ' ).append( step.motion() );
                if( !step.words().isEmpty() ) s.append( " \"" ).append( step.words() ).append( '"' );
            }
            s.append( '\n' );
        }
        return s.toString();
    }
}

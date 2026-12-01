package com.group_finity.mascot.assistant;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Optional, per-image-set choreography. Window operations themselves stay in Java. */
public final class WindowErrandChoreography
{
    private static final Logger log = Logger.getLogger( WindowErrandChoreography.class.getName() );
    private static final Map<String, String> DEFAULTS = Map.of(
        "Press", "Jumping", "GrabFloor", "Walk", "GrabAir", "Jumping",
        "Carry", "Walk", "Land", "Fall", "Recover", "Fall" );

    public static final class Leg
    {
        public final String action;
        public final long timeoutMs;
        Leg( final String action, final long timeoutMs ) { this.action = action; this.timeoutMs = timeoutMs; }
    }

    private final Map<String, Leg> legs;
    private final long beforePressMs;

    private WindowErrandChoreography( final Map<String, Leg> legs, final long beforePressMs )
    {
        this.legs = Collections.unmodifiableMap( legs );
        this.beforePressMs = beforePressMs;
    }

    public Leg leg( final String stage ) { return legs.get( stage ); }
    public Leg pressLeg( final String stage, final WindowControl.Op op )
    {
        if( op != null )
        {
            final String suffix = op.name().substring( 0, 1 ) + op.name().substring( 1 ).toLowerCase( java.util.Locale.ROOT );
            final Leg specific = legs.get( stage + suffix );
            if( specific != null ) return specific;
        }
        return leg( stage );
    }
    public long beforePressMs() { return beforePressMs; }

    public static WindowErrandChoreography defaults()
    {
        final Map<String, Leg> legs = new HashMap<>();
        DEFAULTS.forEach( ( stage, action ) -> legs.put( stage, new Leg( action,
            stage.equals( "Press" ) || stage.equals( "GrabAir" ) ? 15000L :
            stage.equals( "GrabFloor" ) || stage.equals( "Carry" ) ? 60000L : 8000L ) ) );
        legs.put( "BeforePress", new Leg( "", 8000L ) );
        return new WindowErrandChoreography( legs, 0L );
    }

    /** Invalid or absent definitions fall back to the built-in choreography, never block an errand. */
    public static WindowErrandChoreography load( final String imageSet )
    {
        if( imageSet == null || imageSet.isEmpty() || imageSet.equals( "." ) || imageSet.equals( ".." )
            || imageSet.indexOf( '/' ) >= 0 || imageSet.indexOf( '\\' ) >= 0 ) return defaults();
        return loadFile( Path.of( "img", imageSet, "conf", "window-errands.xml" ) );
    }

    /**
     * Replaces stages that name an action this mascot does not have with the built-in choice, so a
     * typo only costs the custom animation. An operation-specific stage falls back to the general one.
     */
    public WindowErrandChoreography checked( final String imageSet, final java.util.function.Predicate<String> hasAction )
    {
        final WindowErrandChoreography base = defaults();
        final Map<String, Leg> result = new HashMap<>( legs );
        legs.forEach( ( stage, choice ) ->
        {
            final Leg fallback = base.legs.get( stage );
            if( choice.action.isEmpty() || ( fallback != null && fallback.action.equals( choice.action ) )
                || hasAction.test( choice.action ) ) return;
            if( fallback == null ) result.remove( stage ); else result.put( stage, fallback );
            log.warning( "Window choreography for mascot '" + imageSet + "': stage " + stage + " names action '"
                + choice.action + "', which is not in its actions.xml; using the default" );
        } );
        return new WindowErrandChoreography( result, beforePressMs );
    }

    public static WindowErrandChoreography loadFile( final Path file )
    {
        final WindowErrandChoreography base = defaults();
        if( !Files.isRegularFile( file ) ) return base;
        try
        {
            if( Files.size( file ) > 64 * 1024 ) throw new IllegalArgumentException( "file too large" );
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature( "http://apache.org/xml/features/disallow-doctype-decl", true );
            factory.setFeature( "http://xml.org/sax/features/external-general-entities", false );
            factory.setFeature( "http://xml.org/sax/features/external-parameter-entities", false );
            factory.setFeature( XMLConstants.FEATURE_SECURE_PROCESSING, true );
            factory.setXIncludeAware( false );
            factory.setExpandEntityReferences( false );
            final Element root = factory.newDocumentBuilder().parse( file.toFile() ).getDocumentElement();
            if( !"WindowErrands".equals( root.getTagName() ) ) throw new IllegalArgumentException( "expected WindowErrands root" );
            final Map<String, Leg> result = new HashMap<>( base.legs );
            long delay = 0L;
            for( Node node = root.getFirstChild(); node != null; node = node.getNextSibling() )
            {
                if( !( node instanceof Element ) ) continue;
                final Element e = (Element) node;
                if( "Leg".equals( e.getTagName() ) )
                {
                    final String stage = e.getAttribute( "Stage" );
                    if( !result.containsKey( stage ) && !stage.matches( "(Press|BeforePress)(Minimize|Maximize|Restore|Focus)" ) )
                        throw new IllegalArgumentException( "unknown stage: " + stage );
                    final String action = e.getAttribute( "Action" ).trim();
                    if( action.isEmpty() ) throw new IllegalArgumentException( "missing action for " + stage );
                    final long timeout = e.hasAttribute( "TimeoutMs" ) ? bounded( e.getAttribute( "TimeoutMs" ), 100, 120000 ) :
                        result.containsKey( stage ) ? result.get( stage ).timeoutMs :
                        stage.startsWith( "BeforePress" ) ? 8000L : 15000L;
                    result.put( stage, new Leg( action, timeout ) );
                }
                else if( "PressTiming".equals( e.getTagName() ) )
                    delay = bounded( e.getAttribute( "BeforeMs" ), 0, 5000 );
                else throw new IllegalArgumentException( "unknown element: " + e.getTagName() );
            }
            return new WindowErrandChoreography( result, delay );
        }
        catch( final Exception ex )
        {
            log.warning( "Invalid window choreography " + file + ": " + ex.getMessage() + "; using defaults" );
            return base;
        }
    }

    private static long bounded( final String text, final long min, final long max )
    {
        final long n = Long.parseLong( text.trim() );
        if( n < min || n > max ) throw new IllegalArgumentException( "value outside " + min + ".." + max + ": " + text );
        return n;
    }
}

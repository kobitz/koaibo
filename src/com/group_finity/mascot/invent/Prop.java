package com.group_finity.mascot.invent;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A toolbag item drawn from a few vector shapes, so a mascot can describe a new one in plain text
 * and nothing it writes is ever executed. Coordinates are sprite pixels (a 128 px sprite).
 *
 * <pre>
 * prop: flag
 * use: cheering
 * grip: 6 58          point of the drawing that sits on the mascot
 * at: -34 -40         where that point sits, from the feet, for a left-facing mascot
 * line 6 6 6 58 #555555 3
 * polygon 6 6 42 16 6 28 #ff5577 #333333 2
 * </pre>
 * Shapes: line x1 y1 x2 y2 colour width; rect/oval x y w h fill [outline width];
 * polygon x y x y x y... fill [outline width]; text x y size colour (shows the step's words).
 */
public final class Prop
{
    public static final int MAX_SIZE = 160;
    private static final int MAX_SHAPES = 24;
    private static final int MAX_POINTS = 16;
    private static final Pattern NAME = Pattern.compile( "[a-z][a-z0-9_]{1,31}" );
    private static final Pattern COLOUR = Pattern.compile( "#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?" );

    private record Draw( String kind, int[] n, Color fill, Color line, int width ) { }

    private final String name;
    private final String use;
    private final int gripX, gripY, atX, atY, width, height;
    private final List<Draw> shapes;
    private final String source;

    private Prop( String name, String use, int[] grip, int[] at, int[] size, List<Draw> shapes, String source )
    {
        this.name = name; this.use = use;
        gripX = grip[ 0 ]; gripY = grip[ 1 ]; atX = at[ 0 ]; atY = at[ 1 ];
        width = size[ 0 ]; height = size[ 1 ];
        this.shapes = shapes; this.source = source;
    }

    public String name() { return name; }
    public String use() { return use; }
    public int gripX() { return gripX; }
    public int gripY() { return gripY; }
    public int atX() { return atX; }
    public int atY() { return atY; }
    public int width() { return width; }
    public int height() { return height; }
    public String source() { return source; }

    public static boolean validName( final String name ) { return name != null && NAME.matcher( name ).matches(); }

    /** Parses a definition; returns null if it has no usable name or shape. Bad shape lines are skipped. */
    public static Prop parse( final String text )
    {
        if( text == null || text.length() > 4000 ) return null;
        String name = null, use = "";
        int[] grip = null, at = { -34, -40 };
        final List<Draw> shapes = new ArrayList<>();
        final StringBuilder kept = new StringBuilder();
        int right = 1, bottom = 1;
        for( final String raw : text.split( "\\R" ) )
        {
            final String line = raw.trim();
            if( line.isEmpty() ) continue;
            final int colon = line.indexOf( ':' );
            if( colon > 0 )
            {
                final String key = line.substring( 0, colon ).trim().toLowerCase( Locale.ROOT );
                final String value = line.substring( colon + 1 ).trim();
                if( key.equals( "prop" ) ) name = value.toLowerCase( Locale.ROOT ).replace( ' ', '_' );
                else if( key.equals( "use" ) ) use = value.length() > 80 ? value.substring( 0, 80 ) : value;
                else if( key.equals( "grip" ) ) grip = pair( value, 0, MAX_SIZE, grip );
                else if( key.equals( "at" ) ) at = pair( value, -200, 200, at );
                else continue;
                kept.append( line ).append( '\n' );
                continue;
            }
            final Draw draw = shape( line );
            if( draw == null || shapes.size() >= MAX_SHAPES ) continue;
            shapes.add( draw );
            kept.append( line ).append( '\n' );
            final int[] n = draw.n();
            switch( draw.kind() )
            {
                case "rect", "oval" -> { right = Math.max( right, n[ 0 ] + n[ 2 ] ); bottom = Math.max( bottom, n[ 1 ] + n[ 3 ] ); }
                case "text" -> { right = Math.max( right, n[ 0 ] * 2 ); bottom = Math.max( bottom, n[ 1 ] + n[ 2 ] ); }
                default ->
                {
                    for( int i = 0; i + 1 < n.length; i += 2 )
                    {
                        right = Math.max( right, n[ i ] + draw.width() );
                        bottom = Math.max( bottom, n[ i + 1 ] + draw.width() );
                    }
                }
            }
        }
        if( !validName( name ) || shapes.isEmpty() ) return null;
        final int[] size = { Math.min( MAX_SIZE, right + 4 ), Math.min( MAX_SIZE, bottom + 4 ) };
        if( grip == null ) grip = new int[]{ size[ 0 ] / 2, size[ 1 ] / 2 };
        return new Prop( name, use, grip, at, size, shapes, kept.toString() );
    }

    private static int[] pair( String value, int min, int max, int[] fallback )
    {
        final String[] p = value.split( "[ ,]+" );
        if( p.length < 2 ) return fallback;
        try { return new int[]{ clamp( Integer.parseInt( p[ 0 ] ), min, max ), clamp( Integer.parseInt( p[ 1 ] ), min, max ) }; }
        catch( final NumberFormatException e ) { return fallback; }
    }

    private static int clamp( int v, int min, int max ) { return Math.max( min, Math.min( max, v ) ); }

    private static Draw shape( final String line )
    {
        final String[] t = line.split( "[ ,]+" );
        final String kind = t[ 0 ].toLowerCase( Locale.ROOT );
        final List<Integer> numbers = new ArrayList<>();
        final List<Color> colours = new ArrayList<>();
        int trailing = -1;
        for( int i = 1; i < t.length; i++ )
        {
            if( COLOUR.matcher( t[ i ] ).matches() ) colours.add( colour( t[ i ] ) );
            else if( t[ i ].equals( "none" ) ) colours.add( null );
            else
            {
                final int v;
                try { v = Integer.parseInt( t[ i ] ); }
                catch( final NumberFormatException e ) { return null; }
                if( colours.isEmpty() ) numbers.add( clamp( v, 0, MAX_SIZE ) );
                else trailing = clamp( v, 1, 16 );
            }
        }
        if( colours.isEmpty() ) return null;
        final int count = numbers.size();
        final boolean fits = switch( kind )
        {
            case "line", "rect", "oval" -> count == 4;
            case "polygon" -> count >= 6 && count % 2 == 0 && count <= MAX_POINTS * 2;
            case "text" -> count == 3;
            default -> false;
        };
        if( !fits ) return null;
        final int[] n = numbers.stream().mapToInt( Integer::intValue ).toArray();
        final Color fill = colours.get( 0 );
        final Color outline = kind.equals( "line" ) || kind.equals( "text" ) ? fill
            : colours.size() > 1 ? colours.get( 1 ) : null;
        return new Draw( kind, n, fill, outline, trailing < 0 ? 2 : trailing );
    }

    private static Color colour( final String hex )
    {
        final long v = Long.parseLong( hex.substring( 1 ), 16 );
        return hex.length() == 7 ? new Color( (int) v )
            : new Color( (int)( v >> 24 ) & 255, (int)( v >> 16 ) & 255, (int)( v >> 8 ) & 255, (int) v & 255 );
    }

    /** Renders at the given scale, mirrored for a right-facing mascot; text is never mirrored. */
    public BufferedImage render( final double scale, final boolean mirrored, final String words )
    {
        final int w = Math.max( 1, (int) Math.ceil( width * scale ) ), h = Math.max( 1, (int) Math.ceil( height * scale ) );
        final BufferedImage image = new BufferedImage( w, h, BufferedImage.TYPE_INT_ARGB );
        final Graphics2D g = image.createGraphics();
        g.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
        g.setRenderingHint( RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON );
        g.scale( scale, scale );
        for( final Draw d : shapes )
        {
            final int[] n = d.n();
            if( d.kind().equals( "text" ) )
            {
                if( words == null || words.isBlank() ) continue;
                g.setFont( new Font( Font.SANS_SERIF, Font.BOLD, Math.max( 6, n[ 2 ] ) ) );
                final FontMetrics fm = g.getFontMetrics();
                final int cx = mirrored ? width - n[ 0 ] : n[ 0 ];
                g.setColor( d.fill() );
                g.drawString( words, cx - fm.stringWidth( words ) / 2, n[ 1 ] + fm.getAscent() / 2 );
                continue;
            }
            final Graphics2D sg = (Graphics2D) g.create();
            if( mirrored ) { sg.translate( width, 0 ); sg.scale( -1, 1 ); }
            sg.setStroke( new BasicStroke( d.width(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND ) );
            final Shape shape = switch( d.kind() )
            {
                case "line" -> new Line2D.Float( n[ 0 ], n[ 1 ], n[ 2 ], n[ 3 ] );
                case "rect" -> new Rectangle2D.Float( n[ 0 ], n[ 1 ], n[ 2 ], n[ 3 ] );
                case "oval" -> new Ellipse2D.Float( n[ 0 ], n[ 1 ], n[ 2 ], n[ 3 ] );
                default ->
                {
                    final Polygon p = new Polygon();
                    for( int i = 0; i < n.length; i += 2 ) p.addPoint( n[ i ], n[ i + 1 ] );
                    yield p;
                }
            };
            if( d.fill() != null && !d.kind().equals( "line" ) ) { sg.setColor( d.fill() ); sg.fill( shape ); }
            if( d.line() != null ) { sg.setColor( d.line() ); sg.draw( shape ); }
            sg.dispose();
        }
        g.dispose();
        return image;
    }
}

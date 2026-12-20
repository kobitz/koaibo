package com.group_finity.mascot;

import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import javax.imageio.ImageIO;
import javax.swing.JFrame;

/** Shared bits for the app's real windows (taskbar button, minimize/maximize). */
public final class WindowSupport
{
    private WindowSupport( ) { }

    /** The same cat-bot art in the Settings header, About page, and window icons. */
    private static final Image BRAND_IMAGE = loadIcon( "icon-large.png" );

    public static Image brandImage( )
    {
        return BRAND_IMAGE;
    }

    private static Image loadIcon( final String name )
    {
        // Prefer the copy bundled with the jar: the working directory need not be the install folder.
        try( final InputStream resource = WindowSupport.class.getResourceAsStream( "/img/" + name ) )
        {
            if( resource != null )
            {
                final Image image = ImageIO.read( resource );
                if( image != null ) return image;
            }
        }
        catch( final java.io.IOException e ) { /* development-tree fallback below */ }
        try
        {
            final File file = new File( "img", name );
            return file.isFile( ) ? ImageIO.read( file ) : null;
        }
        catch( final java.io.IOException e ) { return null; }
    }

    /** Window and taskbar sizes are derived from the same artwork as the Windows launcher. */
    public static List<Image> icons( )
    {
        return iconSizes( BRAND_IMAGE );
    }

    public static List<Image> icons( final String name )
    {
        return iconSizes( loadIcon( name ) );
    }

    private static List<Image> iconSizes( final Image source )
    {
        if( source == null )
            return List.of();

        final List<Image> icons = new ArrayList<>();
        for( final int side : new int[] { 256, 128, 96, 64, 48, 40, 32, 24, 20, 16 } )
        {
            if( source.getWidth( null ) == side && source.getHeight( null ) == side )
                icons.add( source );
            else
            {
                final BufferedImage resized = new BufferedImage( side, side, BufferedImage.TYPE_INT_ARGB_PRE );
                final var graphics = resized.createGraphics();
                try
                {
                    scaledIcon( source, side ).paintIcon( null, graphics, 0, 0 );
                }
                finally { graphics.dispose(); }
                icons.add( resized );
            }
        }
        return icons;
    }

    /**
     * A square icon that scales from the full-size source each time it is painted. Pre-scaling with
     * getScaledInstance throws pixels away that Windows display scaling (125%, 150%) then needs.
     */
    public static javax.swing.Icon scaledIcon( final Image source, final int side )
    {
        return new javax.swing.Icon( )
        {
            @Override public int getIconWidth( ) { return side; }
            @Override public int getIconHeight( ) { return side; }
            @Override public void paintIcon( final java.awt.Component c, final java.awt.Graphics g, final int x, final int y )
            {
                final java.awt.Graphics2D g2 = (java.awt.Graphics2D)g.create( );
                g2.setRenderingHint( java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC );
                g2.drawImage( source, x, y, side, side, null );
                g2.dispose( );
            }
        };
    }

    /**
     * Shows the frame and returns once it has been disposed, like a modal dialog's setVisible
     * (a JDialog cannot have a minimize button). Works on and off the event thread.
     */
    public static void showAndWait( final JFrame frame )
    {
        final CountDownLatch closed = new CountDownLatch( 1 );
        final java.awt.SecondaryLoop loop = EventQueue.isDispatchThread( )
            ? Toolkit.getDefaultToolkit( ).getSystemEventQueue( ).createSecondaryLoop( ) : null;
        frame.addWindowListener( new WindowAdapter( )
        {
            @Override
            public void windowClosed( final WindowEvent e )
            {
                closed.countDown( );
                if( loop != null ) loop.exit( );
            }
        } );
        frame.setVisible( true );
        if( loop != null )
        {
            loop.enter( );
        }
        else
        {
            try { closed.await( ); }
            catch( final InterruptedException e ) { Thread.currentThread( ).interrupt( ); }
        }
    }

    /** If a window of this class is already open, restore and raise it and return true. */
    public static boolean focusIfOpen( final Class<? extends Frame> type )
    {
        for( final Frame frame : Frame.getFrames( ) )
        {
            if( type.isInstance( frame ) && frame.isDisplayable( ) )
            {
                frame.setExtendedState( frame.getExtendedState( ) & ~Frame.ICONIFIED );
                frame.toFront( );
                return true;
            }
        }
        return false;
    }
}

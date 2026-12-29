package com.group_finity.mascot.invent;

import com.group_finity.mascot.effect.LinuxOverlay;
import com.group_finity.mascot.effect.WaylandOverlay;
import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.Platform;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;

/** A small click-through window drawn over its mascot. Exists only while a prop is held. */
public final class PropOverlay
{
    private static final Logger log = Logger.getLogger( PropOverlay.class.getName() );
    private static final int NO_ACTIVATE = 0x08000000;

    private record Frame( HeldProp held, int x, int y, double scale, boolean mirrored ) { }

    private final AtomicReference<Frame> next = new AtomicReference<>();
    private Frame last;
    private JWindow window;
    private BufferedImage image;
    private Frame drawn;

    /** Where the prop's top-left goes. {@code at} and {@code grip} mirror with the mascot. */
    public static Rectangle place( Prop prop, Point feet, double scale, boolean lookRight, String motion, long millis )
    {
        int atX = prop.atX(), atY = prop.atY();
        if( "bob".equals( motion ) ) atY += (int) Math.round( 4 * Math.sin( millis / 180.0 ) );
        if( "sweep".equals( motion ) ) atX += (int) Math.round( 14 * Math.sin( millis / 450.0 ) );
        final int gripX = lookRight ? prop.width() - prop.gripX() : prop.gripX();
        if( lookRight ) atX = -atX;
        return new Rectangle( feet.x + (int) Math.round( ( atX - gripX ) * scale ),
            feet.y + (int) Math.round( ( atY - prop.gripY() ) * scale ),
            (int) Math.ceil( prop.width() * scale ), (int) Math.ceil( prop.height() * scale ) );
    }

    /** Called from the tick thread; does nothing when the frame has not changed. */
    public void show( HeldProp held, Point feet, double scale, boolean lookRight )
    {
        if( GraphicsEnvironment.isHeadless() || !( Platform.isWindows() || Platform.isLinux() ) ) return;
        final Rectangle r = place( held.prop(), feet, scale, lookRight, held.motion(), System.currentTimeMillis() );
        final Frame frame = new Frame( held, r.x, r.y, scale, lookRight );
        if( frame.equals( last ) ) return;
        last = frame;
        if( next.getAndSet( frame ) == null ) SwingUtilities.invokeLater( this::update );
    }

    public void hide()
    {
        if( last == null ) return;
        last = null;
        next.set( null );
        SwingUtilities.invokeLater( () ->
        {
            if( next.get() != null || window == null ) return;
            window.dispose();
            window = null; image = null; drawn = null;
        } );
    }

    private void update()
    {
        final Frame f = next.getAndSet( null );
        if( f == null ) return;
        try
        {
            if( drawn == null || !drawn.held().equals( f.held() ) || drawn.scale() != f.scale() || drawn.mirrored() != f.mirrored() )
                image = f.held().prop().render( f.scale(), f.mirrored(), f.held().words() );
            drawn = f;
            if( window == null ) open();
            window.setBounds( f.x(), f.y(), image.getWidth(), image.getHeight() );
            window.repaint();
        }
        catch( final RuntimeException | LinkageError e )
        {
            if( window != null ) window.dispose();
            window = null;
            log.log( Level.WARNING, "[Invent] Prop window failed", e );
        }
    }

    private void open()
    {
        window = WaylandOverlay.create();
        window.setType( Window.Type.UTILITY );
        window.setFocusableWindowState( false );
        window.setAutoRequestFocus( false );
        window.setBackground( new Color( 0, 0, 0, 0 ) );
        window.setAlwaysOnTop( true );
        window.setContentPane( new JComponent()
        {
            @Override protected void paintComponent( Graphics g )
            {
                if( image != null ) g.drawImage( image, 0, 0, null );
            }
        } );
        window.setSize( image.getWidth(), image.getHeight() );
        window.setLocation( drawn.x(), drawn.y() );
        if( Platform.isLinux() )
        {
            window.addNotify();
            if( !LinuxOverlay.clickThrough( window ) ) throw new IllegalStateException( "No prop input transparency" );
            window.setVisible( true );
            if( !LinuxOverlay.clickThrough( window ) ) throw new IllegalStateException( "Prop input transparency lost" );
            return;
        }
        window.setVisible( true );
        final Pointer hwnd = Native.getComponentPointer( window );
        final int style = User32.INSTANCE.GetWindowLongW( hwnd, User32.GWL_EXSTYLE );
        User32.INSTANCE.SetWindowLongW( hwnd, User32.GWL_EXSTYLE, style
            | User32.WS_EX_LAYERED | User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | NO_ACTIVATE );
    }
}

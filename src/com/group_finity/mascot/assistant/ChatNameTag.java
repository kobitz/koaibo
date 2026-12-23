package com.group_finity.mascot.assistant;

import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The chatter's name, in its own window. It sits next to the mascot and takes no part in bubble
 * stacking; bubbles keep clear of it instead. {@link #place} may be called from any thread.
 */
final class ChatNameTag
{
    private static final int PAD  = 5;
    private static final int GAP  = 2;
    private static final int PARK = -20000;

    private final AtomicBoolean applyQueued = new AtomicBoolean();
    private JWindow window;
    private volatile Font font;
    private volatile String name = "";
    private volatile float alpha;
    private volatile int width, height;
    /** Screen rect while shown, else null. */
    private volatile Rectangle bounds;
    private volatile boolean above = true;
    private volatile boolean disposed;
    private Rectangle screenShownOn;

    /** Just above the mascot and centred on its anchor, or just below it when there is no room. */
    static Rectangle area( final Rectangle screen, final Rectangle mascot, final int anchorX,
                           final int w, final int h )
    {
        int y = mascot.y - h - GAP;
        if( y < screen.y ) y = mascot.y + mascot.height + GAP;
        return new Rectangle( Math.max( screen.x, Math.min( anchorX - w / 2, screen.x + screen.width - w ) ),
            Math.max( screen.y, Math.min( y, screen.y + screen.height - h ) ), w, h );
    }

    /** EDT only. */
    void setText( final String text, final Font base, final int maxWidth )
    {
        name = text;
        font = base.deriveFont( Font.BOLD );
        @SuppressWarnings("deprecation")
        final FontMetrics fm = java.awt.Toolkit.getDefaultToolkit().getFontMetrics( font );
        width  = Math.min( maxWidth, fm.stringWidth( text ) + 2 * PAD + 6 );
        height = fm.getHeight() + 2 * PAD;
        if( window != null ) window.repaint();
    }

    void setAlpha( final float value )
    {
        if( alpha == value ) return;
        alpha = value;
        if( value <= 0f ) bounds = null;
        apply();
    }

    void place( final Rectangle screen, final Rectangle mascot, final int anchorX )
    {
        if( disposed || alpha <= 0f ) return;
        final Rectangle next = area( screen, mascot, anchorX, width, height );
        above = next.getCenterY() < mascot.getCenterY();
        if( next.equals( bounds ) ) return;
        bounds = next;
        apply();
    }

    Rectangle bounds() { return bounds; }

    /** True when the tag is on the upper side of its mascot. */
    boolean above() { return above; }

    void dispose()
    {
        disposed = true;
        bounds = null;
        if( window != null ) window.dispose();
    }

    private void apply()
    {
        if( SwingUtilities.isEventDispatchThread() ) applyNow();
        else if( applyQueued.compareAndSet( false, true ) )
            SwingUtilities.invokeLater( () -> { applyQueued.set( false ); applyNow(); } );
    }

    private void applyNow()
    {
        if( disposed ) return;
        final Rectangle target = bounds;
        if( target == null || alpha <= 0f )
        {
            // Park instead of hiding: showing a topmost layered window again is slow on Windows.
            if( window != null ) window.setLocation( PARK, PARK );
            return;
        }
        if( window == null ) createWindow();
        if( !window.getBounds().equals( target ) ) window.setBounds( target );
        if( !window.isVisible() ) window.setVisible( true );
        window.repaint();
        repairTransparency( target );
    }

    /** Secondary monitors can lose per-pixel transparency on first show or after a monitor change. */
    private void repairTransparency( final Rectangle target )
    {
        Rectangle current = null;
        for( final var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices() )
        {
            final Rectangle candidate = device.getDefaultConfiguration().getBounds();
            if( candidate.intersects( target ) ) { current = candidate; break; }
        }
        if( current == null || current.equals( screenShownOn ) ) return;
        final boolean needed = screenShownOn != null || !current.equals( GraphicsEnvironment
            .getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getBounds() );
        screenShownOn = current;
        if( !needed ) return;
        final Timer repair = new Timer( 300, e -> {
            if( disposed ) return;
            window.setVisible( false );
            window.setVisible( true );
            window.setBackground( new Color( 0, 0, 0, 0 ) );
            window.repaint();
        } );
        repair.setRepeats( false );
        repair.start();
    }

    private void createWindow()
    {
        final JPanel panel = new JPanel()
        {
            @Override protected void paintComponent( final Graphics g )
            {
                final Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite( AlphaComposite.Clear );
                g2.fillRect( 0, 0, getWidth(), getHeight() );
                g2.setComposite( AlphaComposite.getInstance( AlphaComposite.SRC_OVER,
                    Math.max( 0f, Math.min( 1f, alpha ) ) ) );
                g2.setRenderingHint( RenderingHints.KEY_TEXT_ANTIALIASING,
                                     RenderingHints.VALUE_TEXT_ANTIALIAS_ON );
                g2.setFont( font );
                final FontMetrics fm = g2.getFontMetrics();
                final Rectangle text = new Rectangle();
                final String shown = SwingUtilities.layoutCompoundLabel( fm, name, null,
                    SwingConstants.CENTER, SwingConstants.CENTER, SwingConstants.CENTER, SwingConstants.CENTER,
                    new Rectangle( PAD, 0, Math.max( 0, getWidth() - 2 * PAD ), getHeight() ),
                    new Rectangle(), text, 0 );
                final int x = text.x, y = text.y + fm.getAscent();
                g2.setColor( new Color( 0, 0, 0, 140 ) );
                g2.drawString( shown, x - 1, y );
                g2.drawString( shown, x + 1, y );
                g2.drawString( shown, x, y - 1 );
                g2.drawString( shown, x, y + 1 );
                g2.drawString( shown, x + 2, y + 2 );
                g2.setColor( Color.WHITE );
                g2.drawString( shown, x, y );
                g2.dispose();
            }
        };
        panel.setOpaque( false );
        window = new JWindow();
        window.setAlwaysOnTop( true );
        window.setFocusableWindowState( false );
        window.setBackground( new Color( 0, 0, 0, 0 ) );
        window.setContentPane( panel );
    }
}

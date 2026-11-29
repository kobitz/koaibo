package com.group_finity.mascot;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** Simple slim scrollbar, preserving BasicScrollBarUI's model and input handling. */
public final class KoaiboScrollBarUI extends BasicScrollBarUI
{
    public static ComponentUI createUI( final JComponent component )
    {
        return new KoaiboScrollBarUI();
    }

    @Override protected void paintTrack( final Graphics graphics, final JComponent component,
                                          final Rectangle bounds )
    {
        graphics.setColor( SettingsLook.CARD );
        graphics.fillRect( bounds.x, bounds.y, bounds.width, bounds.height );
    }

    @Override protected void paintThumb( final Graphics graphics, final JComponent component,
                                          final Rectangle bounds )
    {
        if( bounds.isEmpty() || !scrollbar.isEnabled() ) return;
        final Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            final boolean vertical = scrollbar.getOrientation() == javax.swing.JScrollBar.VERTICAL;
            final int x = bounds.x + ( vertical ? 3 : 1 );
            final int y = bounds.y + ( vertical ? 1 : 3 );
            final int width = Math.max( 1, bounds.width - ( vertical ? 6 : 2 ) );
            final int height = Math.max( 1, bounds.height - ( vertical ? 2 : 6 ) );
            g.setColor( isDragging ? SettingsLook.ACCENT : SettingsLook.SELECTED );
            g.fillRoundRect( x, y, width, height, 8, 8 );
        }
        finally { g.dispose(); }
    }

    @Override protected JButton createDecreaseButton( final int direction )
    {
        return new ScrollArrow( direction );
    }

    @Override protected JButton createIncreaseButton( final int direction )
    {
        return new ScrollArrow( direction );
    }

    private static final class ScrollArrow extends JButton
    {
        private final int direction;

        ScrollArrow( final int direction )
        {
            this.direction = direction;
            setPreferredSize( new Dimension( 14, 14 ) );
            setMinimumSize( new Dimension( 12, 12 ) );
            setBorder( javax.swing.BorderFactory.createEmptyBorder() );
            setBorderPainted( false );
            setContentAreaFilled( false );
            setFocusable( false );
            setOpaque( false );
        }

        @Override protected void paintComponent( final Graphics graphics )
        {
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON );
                g.setColor( SettingsLook.CARD );
                g.fillRect( 0, 0, getWidth(), getHeight() );
                g.setColor( isEnabled() ? SettingsLook.MUTED : SettingsLook.OUTLINE );
                g.setStroke( new BasicStroke( 1.6f, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND ) );
                final int cx = getWidth() / 2;
                final int cy = getHeight() / 2;
                switch( direction )
                {
                    case javax.swing.SwingConstants.NORTH ->
                    {
                        g.drawLine( cx - 3, cy + 1, cx, cy - 2 );
                        g.drawLine( cx, cy - 2, cx + 3, cy + 1 );
                    }
                    case javax.swing.SwingConstants.SOUTH ->
                    {
                        g.drawLine( cx - 3, cy - 1, cx, cy + 2 );
                        g.drawLine( cx, cy + 2, cx + 3, cy - 1 );
                    }
                    case javax.swing.SwingConstants.WEST ->
                    {
                        g.drawLine( cx + 1, cy - 3, cx - 2, cy );
                        g.drawLine( cx - 2, cy, cx + 1, cy + 3 );
                    }
                    case javax.swing.SwingConstants.EAST ->
                    {
                        g.drawLine( cx - 1, cy - 3, cx + 2, cy );
                        g.drawLine( cx + 2, cy, cx - 1, cy + 3 );
                    }
                    default -> { }
                }
            }
            finally { g.dispose(); }
        }
    }
}

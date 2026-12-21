package com.group_finity.mascot;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JSlider;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicSliderUI;

/** Flat, palette-aware track and thumb. BasicSliderUI retains mouse/keyboard mechanics. */
public final class KoaiboSliderUI extends BasicSliderUI
{
    public static final String FRAME_MARKERS = "koaibo.slider.frameMarkers";

    public KoaiboSliderUI( final JSlider slider ) { super( slider ); }

    public static ComponentUI createUI( final JComponent component )
    {
        return new KoaiboSliderUI( (JSlider) component );
    }

    @Override public void installUI( final JComponent component )
    {
        super.installUI( component );
        // JColorChooser leaves its HSV sliders opaque, exposing Metal's white
        // Slider.background over the dark chooser. Let the parent show through.
        component.setOpaque( false );
    }

    @Override public void update( final Graphics graphics, final JComponent component )
    {
        // Some chooser panels restore opacity after installing the UI. Never
        // let BasicSliderUI.update() refill the track area in default white.
        if( component.isOpaque() )
        {
            graphics.setColor( SettingsLook.ROOT );
            graphics.fillRect( 0, 0, component.getWidth(), component.getHeight() );
        }
        paint( graphics, component );
    }

    @Override protected Dimension getThumbSize() { return new Dimension( 15, 15 ); }

    @Override public void setThumbLocation( final int x, final int y )
    {
        super.setThumbLocation( x, y );
        // The fill changes over the track between the old and new values.
        slider.repaint();
    }

    @Override protected TrackListener createTrackListener( final JSlider slider )
    {
        return new TrackListener()
        {
            @Override public void mousePressed( final MouseEvent event )
            {
                if( slider.isEnabled() && SwingUtilities.isLeftMouseButton( event )
                        && slider.getClientProperty( FRAME_MARKERS ) instanceof List<?> markers
                        && !thumbRect.contains( event.getPoint() ) )
                {
                    int value = valueForXPosition( event.getX() );
                    for( Object marker : markers )
                    {
                        if( marker instanceof Integer frame && xPositionForValue( frame ) == event.getX() )
                        {
                            value = frame;
                            break;
                        }
                    }
                    slider.setValue( value );
                    calculateThumbLocation();
                }
                super.mousePressed( event );
            }
        };
    }

    @Override public void paintTrack( final Graphics graphics )
    {
        final Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            if( slider.getOrientation() == SwingConstants.HORIZONTAL )
            {
                final int y = trackRect.y + trackRect.height / 2 - 2;
                final int left = trackRect.x;
                final int right = trackRect.x + trackRect.width;
                final int valueX = Math.max( left, Math.min( right,
                        thumbRect.x + thumbRect.width / 2 ) );
                g.setColor( SettingsLook.OUTLINE );
                g.fillRoundRect( left, y, right - left, 4, 4, 4 );
                g.setColor( slider.isEnabled() ? SettingsLook.ACCENT : SettingsLook.MUTED );
                if( drawInverted() )
                    g.clipRect( valueX, y, right - valueX, 4 );
                else
                    g.clipRect( left, y, valueX - left, 4 );
                g.fillRoundRect( left, y, right - left, 4, 4, 4 );
            }
            else
            {
                final int x = trackRect.x + trackRect.width / 2 - 2;
                final int top = trackRect.y;
                final int bottom = trackRect.y + trackRect.height;
                final int valueY = Math.max( top, Math.min( bottom,
                        thumbRect.y + thumbRect.height / 2 ) );
                g.setColor( SettingsLook.OUTLINE );
                g.fillRoundRect( x, top, 4, bottom - top, 4, 4 );
                g.setColor( slider.isEnabled() ? SettingsLook.ACCENT : SettingsLook.MUTED );
                if( drawInverted() )
                    g.clipRect( x, top, 4, valueY - top );
                else
                    g.clipRect( x, valueY, 4, bottom - valueY );
                g.fillRoundRect( x, top, 4, bottom - top, 4, 4 );
            }
        }
        finally { g.dispose(); }
    }

    @Override public void paint( final Graphics graphics, final JComponent component )
    {
        super.paint( graphics, component );
        if( !( slider.getClientProperty( FRAME_MARKERS ) instanceof List<?> markers ) )
            return;
        final int centerY = trackRect.y + trackRect.height / 2;
        graphics.setColor( SettingsLook.MUTED );
        for( Object marker : markers )
        {
            if( marker instanceof Integer frame )
            {
                final int x = xPositionForValue( frame );
                if( x < thumbRect.x || x >= thumbRect.x + thumbRect.width )
                    graphics.drawLine( x, centerY - 5, x, centerY + 5 );
            }
        }
    }

    @Override public void paintThumb( final Graphics graphics )
    {
        final Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g.setColor( slider.isEnabled() ? SettingsLook.ACCENT : SettingsLook.MUTED );
            g.fillOval( thumbRect.x + 1, thumbRect.y + 1,
                    thumbRect.width - 2, thumbRect.height - 2 );
            g.setColor( SettingsLook.RAIL );
            g.drawOval( thumbRect.x + 1, thumbRect.y + 1,
                    thumbRect.width - 2, thumbRect.height - 2 );
            if( slider.isFocusOwner() )
            {
                g.setColor( SettingsLook.ACCENT );
                g.drawOval( thumbRect.x - 1, thumbRect.y - 1,
                        thumbRect.width + 1, thumbRect.height + 1 );
            }
        }
        finally { g.dispose(); }
    }

    @Override public void paintFocus( final Graphics graphics ) { }
}

package com.group_finity.mascot;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicComboBoxUI;

/** Palette-aware dropdown arrow, preserving the normal editable/popup/keyboard behavior. */
public final class KoaiboComboBoxUI extends BasicComboBoxUI
{
    public static ComponentUI createUI( final JComponent component )
    {
        return new KoaiboComboBoxUI();
    }

    @Override protected void installDefaults()
    {
        super.installDefaults();
        comboBox.setBorder( new KoaiboControls.FieldBorder() );
    }

    @Override protected JButton createArrowButton()
    {
        final JButton arrow = new JButton()
        {
            @Override protected void paintComponent( final Graphics graphics )
            {
                final Graphics2D g = (Graphics2D) graphics.create();
                try
                {
                    g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON );
                    g.setColor( SettingsLook.FIELD );
                    g.fillRect( 0, 0, getWidth(), getHeight() );
                    g.setColor( isEnabled() ? SettingsLook.MUTED : SettingsLook.OUTLINE );
                    g.setStroke( new BasicStroke( 1.6f, BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND ) );
                    final int x = getWidth() / 2;
                    final int y = getHeight() / 2;
                    g.drawLine( x - 4, y - 2, x, y + 2 );
                    g.drawLine( x, y + 2, x + 4, y - 2 );
                }
                finally { g.dispose(); }
            }
        };
        arrow.setPreferredSize( new Dimension( 23, 24 ) );
        arrow.setBorder( BorderFactory.createEmptyBorder() );
        arrow.setBorderPainted( false );
        arrow.setContentAreaFilled( false );
        arrow.setFocusPainted( false );
        arrow.setOpaque( false );
        return arrow;
    }

    @Override public void paintCurrentValueBackground( final Graphics graphics,
                                                       final Rectangle bounds,
                                                       final boolean focused )
    {
        graphics.setColor( SettingsLook.FIELD );
        graphics.fillRect( bounds.x, bounds.y, bounds.width, bounds.height );
    }
}

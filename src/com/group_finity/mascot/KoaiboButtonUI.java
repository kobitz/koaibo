package com.group_finity.mascot;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicButtonUI;

/** Flat palette-aware buttons for JOptionPane, JFileChooser, and JColorChooser. */
public final class KoaiboButtonUI extends BasicButtonUI
{
    public static ComponentUI createUI( final JComponent component )
    {
        return new KoaiboButtonUI();
    }

    @Override protected void installDefaults( final AbstractButton button )
    {
        super.installDefaults( button );
        button.setOpaque( false );
        button.setContentAreaFilled( false );
        button.setBorderPainted( false );
        button.setRolloverEnabled( true );
    }

    @Override public Dimension getPreferredSize( final JComponent component )
    {
        final Dimension size = super.getPreferredSize( component );
        if( size != null && component instanceof AbstractButton button
                && button.getText() != null && !button.getText().isEmpty() )
        {
            size.width = Math.max( 66, size.width + 12 );
            size.height = Math.max( 30, size.height + 4 );
        }
        return size;
    }

    @Override public void update( final Graphics graphics, final JComponent component )
    {
        paint( graphics, component );
    }

    @Override public void paint( final Graphics graphics, final JComponent component )
    {
        final AbstractButton button = (AbstractButton) component;
        final Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            final boolean active = button.isEnabled();
            final boolean pressed = button.getModel().isArmed() && button.getModel().isPressed();
            g.setColor( !active ? SettingsLook.FIELD
                    : pressed || button.getModel().isSelected() || button.getModel().isRollover() ? SettingsLook.SELECTED
                    : SettingsLook.RAIL );
            g.fillRoundRect( 0, 0, component.getWidth() - 1,
                    component.getHeight() - 1, 9, 9 );
            g.setColor( SettingsLook.OUTLINE );
            g.drawRoundRect( 0, 0, component.getWidth() - 1,
                    component.getHeight() - 1, 9, 9 );
        }
        finally { g.dispose(); }
        // BasicButtonUI owns text, icons, mnemonics and keyboard activation.
        super.paint( graphics, component );
    }

    @Override protected void paintButtonPressed( final Graphics graphics,
                                                 final AbstractButton button )
    {
        // Pressed-state background is already drawn in paint().
    }

    @Override protected void paintFocus( final Graphics graphics,
                                        final AbstractButton button, final Rectangle view,
                                        final Rectangle text, final Rectangle icon )
    {
        graphics.setColor( SettingsLook.ACCENT );
        graphics.drawRoundRect( 2, 2, button.getWidth() - 5,
                button.getHeight() - 5, 7, 7 );
    }
}

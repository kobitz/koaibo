package com.group_finity.mascot;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.UIResource;

/** Palette-dynamic borders and toggle icons shared by app pages and Swing dialogs. */
final class KoaiboControls
{
    private KoaiboControls() { }

    static final class FieldBorder extends AbstractBorder implements UIResource
    {
        @Override public Insets getBorderInsets( final Component component )
        {
            return new Insets( 4, 7, 4, 7 );
        }

        @Override public Insets getBorderInsets( final Component component, final Insets insets )
        {
            insets.set( 4, 7, 4, 7 );
            return insets;
        }

        @Override public void paintBorder( final Component component, final Graphics graphics,
                                           final int x, final int y, final int width, final int height )
        {
            if( width < 2 || height < 2 ) return;
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON );
                final boolean focus = component.isFocusOwner()
                        || component instanceof javax.swing.JComboBox<?> combo
                        && combo.isEditable() && combo.getEditor().getEditorComponent().isFocusOwner();
                g.setColor( focus ? SettingsLook.ACCENT : SettingsLook.OUTLINE );
                g.drawRoundRect( x, y, width - 1, height - 1, 8, 8 );
            }
            finally { g.dispose(); }
        }
    }

    static final class ToggleIcon implements Icon, UIResource
    {
        private final boolean radio;

        ToggleIcon( final boolean radio ) { this.radio = radio; }

        @Override public int getIconWidth() { return 17; }
        @Override public int getIconHeight() { return 17; }

        @Override public void paintIcon( final Component component, final Graphics graphics,
                                         final int x, final int y )
        {
            if( !( component instanceof AbstractButton button ) ) return;
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON );
                final boolean active = button.isEnabled();
                final boolean selected = button.isSelected();
                final Color outline = active && selected ? SettingsLook.ACCENT : SettingsLook.OUTLINE;
                g.setColor( SettingsLook.FIELD );
                if( radio ) g.fillOval( x + 1, y + 1, 14, 14 );
                else g.fillRoundRect( x + 1, y + 1, 14, 14, 5, 5 );
                g.setColor( outline );
                if( radio ) g.drawOval( x + 1, y + 1, 14, 14 );
                else g.drawRoundRect( x + 1, y + 1, 14, 14, 5, 5 );
                if( selected )
                {
                    g.setColor( active ? SettingsLook.ACCENT : SettingsLook.MUTED );
                    if( radio ) g.fillOval( x + 5, y + 5, 7, 7 );
                    else
                    {
                        g.setStroke( new BasicStroke( 2f, BasicStroke.CAP_ROUND,
                                BasicStroke.JOIN_ROUND ) );
                        g.drawLine( x + 4, y + 8, x + 7, y + 11 );
                        g.drawLine( x + 7, y + 11, x + 13, y + 5 );
                    }
                }
                if( button.isFocusOwner() )
                {
                    g.setColor( SettingsLook.ACCENT );
                    if( radio ) g.drawOval( x, y, 16, 16 );
                    else g.drawRoundRect( x, y, 16, 16, 7, 7 );
                }
            }
            finally { g.dispose(); }
        }
    }
}

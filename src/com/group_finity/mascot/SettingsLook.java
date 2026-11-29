package com.group_finity.mascot;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import javax.swing.text.JTextComponent;

/**
 * Lightweight palette for koaibo settings and management windows. No global LookAndFeel
 * replacement, blur, timer, transparency animation, or native window is used.
 */
public final class SettingsLook
{
    static volatile Color ROOT     = AppearancePalettes.DARK.get( 0 );
    static volatile Color RAIL     = AppearancePalettes.DARK.get( 1 );
    static volatile Color CARD     = AppearancePalettes.DARK.get( 2 );
    static volatile Color FIELD    = AppearancePalettes.DARK.get( 3 );
    static volatile Color OUTLINE  = AppearancePalettes.DARK.get( 4 );
    static volatile Color SELECTED = AppearancePalettes.DARK.get( 5 );
    static volatile Color ACCENT   = AppearancePalettes.DARK.get( 6 );
    static volatile Color TEXT     = AppearancePalettes.DARK.get( 7 );
    static volatile Color MUTED    = AppearancePalettes.DARK.get( 8 );

    /** Palette changes happen on the Swing thread; paint code reads the current colors. */
    static void applyPalette( final AppearancePalettes.Palette palette )
    {
        ROOT = palette.get( 0 );
        RAIL = palette.get( 1 );
        CARD = palette.get( 2 );
        FIELD = palette.get( 3 );
        OUTLINE = palette.get( 4 );
        SELECTED = palette.get( 5 );
        ACCENT = palette.get( 6 );
        TEXT = palette.get( 7 );
        MUTED = palette.get( 8 );
    }

    private static final String SWATCH = "koaibo.colorSwatch";

    private SettingsLook() { }

    static void markSwatch( final JComponent component )
    {
        component.putClientProperty( SWATCH, Boolean.TRUE );
    }

    /** Keep intentionally coloured preview panels intact when styling the tree. */
    public static void styleTree( final Component component )
    {
        if( component == null ) return;
        if( component instanceof JComponent jc && Boolean.TRUE.equals( jc.getClientProperty( SWATCH ) ) )
            return;

        if( component instanceof JScrollPane scroll )
        {
            scroll.setBorder( BorderFactory.createEmptyBorder() );
            scroll.setViewportBorder( null );
            scroll.setBackground( CARD );
            scroll.setOpaque( false );
            // Legacy NimROD themes colour the viewport, even when the page's
            // grid panel is transparent. Give the viewport its own stable
            // card fill so light and user-edited themes cannot show through.
            scroll.getViewport().setBackground( CARD );
            scroll.getViewport().setOpaque( true );
            final Component view = scroll.getViewport().getView();
            if( view != null ) styleTree( view );
            return;
        }
        if( component instanceof JTabbedPane tabs )
        {
            tabs.setOpaque( false );
            tabs.setBackground( CARD );
            tabs.setForeground( TEXT );
            tabs.setUI( new FlatTabsUI() );
            for( int i = 0; i < tabs.getTabCount(); i++ )
                styleTree( tabs.getComponentAt( i ) );
            return;
        }
        if( component instanceof JPanel panel )
        {
            // Ordinary form panels are layout containers, not color previews.
            // Their NimROD background may already be stale after a live theme
            // change, so checking it against UIManager's current default is
            // unreliable. Real preview swatches are explicitly marked above.
            panel.setOpaque( false );
        }
        if( component instanceof JLabel label )
        {
            label.setForeground( TEXT );
            minimumFont( label, 13f );
        }
        else if( component instanceof JTextComponent text )
        {
            text.setForeground( TEXT );
            text.setCaretColor( ACCENT );
            minimumFont( text, 13f );
            if( text.isEditable() )
            {
                text.setBackground( FIELD );
                text.setBorder( BorderFactory.createCompoundBorder(
                        new RoundOutline( OUTLINE, 9 ),
                        BorderFactory.createEmptyBorder( 5, 9, 5, 9 ) ) );
            }
            else if( text instanceof javax.swing.JEditorPane )
            {
                // The legacy theme help pane is read-only HTML. Without an
                // explicit background it keeps NimROD's bright white fill.
                text.setBackground( CARD );
                text.setOpaque( true );
                text.setBorder( BorderFactory.createEmptyBorder( 12, 12, 12, 12 ) );
            }
            else if( text instanceof JTextArea ) text.setOpaque( false );
        }
        else if( component instanceof JCheckBox || component instanceof JRadioButton )
        {
            final AbstractButton button = (AbstractButton)component;
            button.setOpaque( false );
            button.setForeground( TEXT );
            minimumFont( button, 13f );
        }
        else if( component instanceof JButton button ) styleButton( button, false );
        else if( component instanceof JComboBox<?> combo )
        {
            combo.setBackground( FIELD );
            combo.setForeground( TEXT );
            minimumFont( combo, 13f );
            // The arrow button is owned by the active ComboBoxUI; replacing
            // its UI would break its built-in sizing and dropdown behaviour.
            if( combo.isEditable() ) styleTree( combo.getEditor().getEditorComponent() );
            return;
        }
        else if( component instanceof JSpinner spinner )
        {
            spinner.setBackground( FIELD );
            spinner.setForeground( TEXT );
            minimumFont( spinner, 13f );
            // Only style the editor: spinner arrow buttons are LAF internals.
            styleTree( spinner.getEditor() );
            return;
        }
        else if( component instanceof JSlider slider )
        {
            slider.setOpaque( false );
            slider.setForeground( ACCENT );
        }
        else if( component instanceof JList<?> list )
        {
            list.setBackground( FIELD );
            list.setForeground( TEXT );
            list.setSelectionBackground( SELECTED );
            list.setSelectionForeground( ACCENT );
            minimumFont( list, 13f );
        }

        if( component instanceof Container container )
            for( final Component child : container.getComponents() )
                styleTree( child );
    }

    static void styleButton( final JButton button, final boolean primary )
    {
        button.setUI( new SoftButtonUI( primary ) );
        button.setContentAreaFilled( false );
        button.setOpaque( false );
        button.setFocusPainted( false );
        button.setRolloverEnabled( true );
        button.setForeground( primary ? ROOT : TEXT );
        button.setBorder( BorderFactory.createEmptyBorder( 6, 13, 6, 13 ) );
        minimumFont( button, 13f );
        final Dimension size = button.getPreferredSize();
        if( size.height < 34 ) button.setPreferredSize( new Dimension( size.width, 34 ) );
    }

    private static void minimumFont( final Component c, final float size )
    {
        final Font font = c.getFont();
        if( font != null && font.getSize2D() < size ) c.setFont( font.deriveFont( size ) );
    }

    /** Background and hairline border drawn only when the component repaints. */
    public static final class Card extends JPanel
    {
        public Card( final java.awt.LayoutManager layout )
        {
            super( layout );
            setOpaque( false );
            setBorder( BorderFactory.createEmptyBorder( 16, 16, 16, 16 ) );
        }

        @Override protected void paintComponent( final Graphics g )
        {
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( CARD );
            g2.fillRoundRect( 0, 0, getWidth() - 1, getHeight() - 1, 18, 18 );
            g2.setColor( OUTLINE );
            g2.drawRoundRect( 0, 0, getWidth() - 1, getHeight() - 1, 18, 18 );
            g2.dispose();
            super.paintComponent( g );
        }
    }

    private static final class RoundOutline extends AbstractBorder
    {
        private final Color color;
        private final int radius;

        RoundOutline( final Color color, final int radius )
        {
            this.color = color;
            this.radius = radius;
        }

        @Override public Insets getBorderInsets( final Component c ) { return new Insets( 1, 1, 1, 1 ); }

        @Override public void paintBorder( final Component c, final Graphics g,
                                           final int x, final int y, final int width, final int height )
        {
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( color );
            g2.drawRoundRect( x, y, width - 1, height - 1, radius, radius );
            g2.dispose();
        }
    }

    private static final class SoftButtonUI extends BasicButtonUI
    {
        private final boolean primary;
        SoftButtonUI( final boolean primary ) { this.primary = primary; }

        @Override public void paint( final Graphics g, final JComponent c )
        {
            final AbstractButton button = (AbstractButton)c;
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            final Color fill = primary ? ACCENT : button.getModel().isRollover() ? SELECTED : FIELD;
            g2.setColor( button.isEnabled() ? fill : OUTLINE );
            g2.fillRoundRect( 0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10 );
            if( !primary )
            {
                g2.setColor( OUTLINE );
                g2.drawRoundRect( 0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10 );
            }
            g2.dispose();
            super.paint( g, c );
        }
    }

    private static final class FlatTabsUI extends BasicTabbedPaneUI
    {
        @Override protected void installDefaults()
        {
            super.installDefaults();
            tabAreaInsets = new Insets( 6, 4, 9, 4 );
            tabInsets = new Insets( 9, 15, 9, 15 );
            contentBorderInsets = new Insets( 0, 0, 0, 0 );
        }

        @Override protected void paintTabBackground( final Graphics g, final int placement,
                  final int index, final int x, final int y, final int width,
                  final int height, final boolean selected )
        {
            if( !selected ) return;
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( SELECTED );
            g2.fillRoundRect( x + 2, y + 2, width - 4, height - 4, 10, 10 );
            g2.dispose();
        }

        @Override protected void paintTabBorder( final Graphics g, final int placement,
                  final int index, final int x, final int y, final int width,
                  final int height, final boolean selected ) { }

        @Override protected void paintContentBorder( final Graphics g,
                                                       final int placement, final int selectedIndex ) { }
    }
}

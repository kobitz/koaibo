package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.Image;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSeparator;
import javax.swing.plaf.basic.BasicCheckBoxMenuItemUI;
import javax.swing.plaf.basic.BasicMenuItemUI;
import javax.swing.plaf.basic.BasicMenuUI;
import javax.swing.plaf.basic.BasicRadioButtonMenuItemUI;

/**
 * Local koaibo styling for tray and mascot menus. Menu models, listeners,
 * heavyweight popup behaviour and custom slider rows are left intact.
 */
public final class MenuStyle
{
    // Menu construction happens on a click. Decode the small brand asset only
    // once instead of synchronously reading both icon files for every popup.
    private static final Image BRAND_SOURCE = findBrandSource();

    private MenuStyle() { }

    static JPanel header( final String name, final String detail, final int iconSize )
    {
        final JPanel result = new JPanel( new BorderLayout( 10, 0 ) );
        result.setOpaque( true );
        result.setBackground( SettingsLook.RAIL );
        result.setBorder( BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder( 0, 0, 1, 0, SettingsLook.OUTLINE ),
                BorderFactory.createEmptyBorder( 7, 9, 9, 12 ) ) );

        final Icon icon = brandIcon( iconSize );
        if( icon != null ) result.add( new JLabel( icon ), BorderLayout.WEST );
        final JPanel labels = new JPanel();
        labels.setOpaque( false );
        labels.setLayout( new BoxLayout( labels, BoxLayout.Y_AXIS ) );
        final JLabel title = new JLabel( name );
        title.setForeground( SettingsLook.TEXT );
        title.setFont( title.getFont().deriveFont( Font.BOLD, 14f ) );
        final JLabel subtitle = new JLabel( detail );
        subtitle.setForeground( SettingsLook.MUTED );
        subtitle.setFont( subtitle.getFont().deriveFont( 11f ) );
        labels.add( Box.createVerticalGlue() );
        labels.add( title );
        labels.add( subtitle );
        labels.add( Box.createVerticalGlue() );
        result.add( labels, BorderLayout.CENTER );
        result.setFocusable( false );
        return result;
    }

    private static Icon brandIcon( final int size )
    {
        if( BRAND_SOURCE != null && BRAND_SOURCE.getWidth( null ) >= size
                && BRAND_SOURCE.getHeight( null ) >= size )
            return WindowSupport.scaledIcon( BRAND_SOURCE, size );
        return null;
    }

    private static Image findBrandSource()
    {
        for( final Image source : WindowSupport.icons() )
            if( source.getWidth( null ) >= 64 && source.getHeight( null ) >= 64 )
                return source;
        return null;
    }

    /** Only called after all items have been added, including nested menus. */
    public static void popup( final JPopupMenu menu )
    {
        menu.setOpaque( true );
        menu.setBackground( SettingsLook.RAIL );
        menu.setForeground( SettingsLook.TEXT );
        menu.setBorder( BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder( SettingsLook.OUTLINE ),
                BorderFactory.createEmptyBorder( 4, 4, 4, 4 ) ) );
        for( final Component child : menu.getComponents() )
        {
            if( child instanceof JMenu nested )
            {
                styleMenu( nested );
                popup( nested.getPopupMenu() );
            }
            else if( child instanceof JMenuItem item ) styleItem( item );
            else if( child instanceof JSeparator separator )
            {
                separator.setForeground( SettingsLook.OUTLINE );
                separator.setBackground( SettingsLook.RAIL );
            }
        }
    }

    private static void styleMenu( final JMenu menu )
    {
        menu.setUI( new StyledMenuUI() );
        styleText( menu );
    }

    private static void styleItem( final JMenuItem item )
    {
        // Avoid replacing the UI on rows with embedded controls (especially
        // SliderMenuItem): its sizing and click behaviour are custom.
        if( item.getClass() == JMenuItem.class ) item.setUI( new StyledItemUI() );
        else if( item.getClass() == JCheckBoxMenuItem.class )
            item.setUI( new StyledCheckUI() );
        else if( item.getClass() == JRadioButtonMenuItem.class )
            item.setUI( new StyledRadioUI() );
        styleText( item );
    }

    private static void styleText( final JMenuItem item )
    {
        item.setOpaque( true );
        item.setBackground( SettingsLook.RAIL );
        item.setForeground( SettingsLook.TEXT );
        item.setFont( item.getFont().deriveFont( Math.max( 12f, item.getFont().getSize2D() ) ) );
        if( item.getClass() == JMenuItem.class || item.getClass() == JCheckBoxMenuItem.class
                || item.getClass() == JRadioButtonMenuItem.class )
            item.setBorder( BorderFactory.createEmptyBorder( 4, 12, 4, 12 ) );
    }

    private static final class StyledItemUI extends BasicMenuItemUI
    {
        @Override protected void installDefaults()
        {
            super.installDefaults();
            selectionBackground = SettingsLook.SELECTED;
            selectionForeground = SettingsLook.ACCENT;
            disabledForeground = SettingsLook.MUTED;
        }
    }

    private static final class StyledCheckUI extends BasicCheckBoxMenuItemUI
    {
        @Override protected void installDefaults()
        {
            super.installDefaults();
            selectionBackground = SettingsLook.SELECTED;
            selectionForeground = SettingsLook.ACCENT;
            disabledForeground = SettingsLook.MUTED;
        }
    }

    private static final class StyledMenuUI extends BasicMenuUI
    {
        @Override protected void installDefaults()
        {
            super.installDefaults();
            selectionBackground = SettingsLook.SELECTED;
            selectionForeground = SettingsLook.ACCENT;
            disabledForeground = SettingsLook.MUTED;
        }
    }

    private static final class StyledRadioUI extends BasicRadioButtonMenuItemUI
    {
        @Override protected void installDefaults()
        {
            super.installDefaults();
            selectionBackground = SettingsLook.SELECTED;
            selectionForeground = SettingsLook.ACCENT;
            disabledForeground = SettingsLook.MUTED;
        }
    }
}

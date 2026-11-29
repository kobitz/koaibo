package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;

/**
 * Sidebar and content host for settings and management pages. Owns navigation only: the
 * existing SettingsWindow controls retain their listeners, load/save logic,
 * and configuration keys when they are moved into this host.
 *
 * Stable page identifiers stay independent of labels, for localization and
 * future settings search. All painting is lightweight and confined here.
 */
public final class SettingsNavigation extends JPanel
{
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final List<String> pageKeys = new ArrayList<>();
    private final DefaultListModel<String> names = new DefaultListModel<>();
    private final JList<String> sidebar = new JList<>( names );
    private final JScrollPane railScroll = new JScrollPane( sidebar );
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel( cardLayout );
    private final JPanel rail = new JPanel( new BorderLayout( 0, 22 ) );
    private final JPanel content = new JPanel( new BorderLayout( 0, 20 ) );
    private final JLabel brandName = new JLabel( "koaibo" );
    private final JLabel brandSub = new JLabel();
    private final JLabel caption = new JLabel();
    private final JLabel heading = new JLabel();
    private final JLabel subtitle = new JLabel();
    private java.util.function.Consumer<String> pageSelected;

    private static final class Page
    {
        final String label;
        final String description;
        final Component content;

        Page( final String label, final String description, final Component content )
        {
            this.label = label;
            this.description = description;
            this.content = content;
        }
    }

    public SettingsNavigation()
    {
        this( "S E T T I N G S", "Personalize your companions" );
    }

    /** Reuse the settings shell for other koaibo management windows. */
    public SettingsNavigation( final String workspaceLabel, final String footerCaption )
    {
        super( new BorderLayout( 0, 0 ) );
        setBackground( SettingsLook.ROOT );

        rail.setBackground( SettingsLook.RAIL );
        rail.setBorder( BorderFactory.createEmptyBorder( 22, 14, 18, 14 ) );
        rail.setPreferredSize( new Dimension( 236, 0 ) );
        final JPanel brand = new JPanel( new BorderLayout( 12, 0 ) );
        brand.setOpaque( false );
        brand.add( new JLabel( brandIcon() ), BorderLayout.WEST );
        final JPanel brandText = new JPanel( new BorderLayout( 0, 3 ) );
        brandText.setOpaque( false );
        brandName.setForeground( SettingsLook.TEXT );
        brandName.setFont( brandName.getFont().deriveFont( Font.BOLD, 23f ) );
        brandSub.setText( workspaceLabel );
        brandSub.setForeground( SettingsLook.MUTED );
        brandSub.setFont( brandSub.getFont().deriveFont( 10f ) );
        brandText.add( brandName, BorderLayout.CENTER );
        brandText.add( brandSub, BorderLayout.SOUTH );
        brand.add( brandText, BorderLayout.CENTER );
        rail.add( brand, BorderLayout.NORTH );

        sidebar.setSelectionMode( ListSelectionModel.SINGLE_SELECTION );
        sidebar.setFixedCellHeight( 46 );
        sidebar.setFocusable( true );
        sidebar.setBackground( SettingsLook.RAIL );
        sidebar.setForeground( SettingsLook.TEXT );
        sidebar.setFont( sidebar.getFont().deriveFont( 14f ) );
        sidebar.setCellRenderer( new CategoryRenderer() );
        sidebar.getAccessibleContext().setAccessibleName( "Settings categories" );
        sidebar.addListSelectionListener( e ->
        {
            if( e.getValueIsAdjusting() ) return;
            final int selected = sidebar.getSelectedIndex();
            if( selected < 0 ) return;
            final String key = pageKeys.get( selected );
            final Page page = pages.get( key );
            heading.setText( page.label );
            subtitle.setText( page.description );
            cardLayout.show( cards, key );
            if( pageSelected != null ) pageSelected.accept( key );
        } );
        restyleSidebar();
        railScroll.getVerticalScrollBar().setUnitIncrement( 20 );
        rail.add( railScroll, BorderLayout.CENTER );
        caption.setText( footerCaption );
        caption.setForeground( SettingsLook.MUTED );
        caption.setFont( caption.getFont().deriveFont( 11f ) );
        caption.setBorder( BorderFactory.createEmptyBorder( 10, 5, 4, 0 ) );
        rail.add( caption, BorderLayout.SOUTH );
        add( rail, BorderLayout.WEST );

        content.setBackground( SettingsLook.ROOT );
        content.setBorder( BorderFactory.createEmptyBorder( 27, 26, 20, 26 ) );
        final JPanel header = new JPanel( new BorderLayout( 0, 6 ) );
        header.setOpaque( false );
        heading.setForeground( SettingsLook.TEXT );
        subtitle.setForeground( SettingsLook.MUTED );
        heading.setFont( heading.getFont().deriveFont( Font.BOLD, 27f ) );
        subtitle.setFont( subtitle.getFont().deriveFont( 14f ) );
        header.add( heading, BorderLayout.NORTH );
        header.add( subtitle, BorderLayout.SOUTH );
        content.add( header, BorderLayout.NORTH );
        cards.setOpaque( false );
        content.add( cards, BorderLayout.CENTER );
        add( content, BorderLayout.CENTER );
    }

    public void addPage( final String key, final String label,
                         final String description, final Component content )
    {
        if( pages.containsKey( key ) )
            throw new IllegalArgumentException( "Duplicate settings page: " + key );
        pages.put( key, new Page( label, description, content ) );
        pageKeys.add( key );
        names.addElement( label );
        SettingsLook.styleTree( content );
        final SettingsLook.Card card = new SettingsLook.Card( new BorderLayout() );
        card.add( content, BorderLayout.CENTER );
        cards.add( card, key );
        if( names.size() == 1 ) sidebar.setSelectedIndex( 0 );
    }

    /** Restore local styling after the live legacy theme editor refreshes Swing UI delegates. */
    public void restylePages()
    {
        setBackground( SettingsLook.ROOT );
        rail.setBackground( SettingsLook.RAIL );
        content.setBackground( SettingsLook.ROOT );
        brandName.setForeground( SettingsLook.TEXT );
        brandSub.setForeground( SettingsLook.MUTED );
        caption.setForeground( SettingsLook.MUTED );
        heading.setForeground( SettingsLook.TEXT );
        subtitle.setForeground( SettingsLook.MUTED );
        for( final Page page : pages.values() ) SettingsLook.styleTree( page.content );
        restyleSidebar();
        repaint();
    }

    private void restyleSidebar()
    {
        // updateComponentTreeUI() reinstalls native scroll/list borders when
        // a theme is edited. Keep those outside the koaibo navigation rail.
        railScroll.setBorder( BorderFactory.createEmptyBorder() );
        railScroll.setViewportBorder( null );
        railScroll.setBackground( SettingsLook.RAIL );
        railScroll.setOpaque( false );
        railScroll.getViewport().setBackground( SettingsLook.RAIL );
        railScroll.getViewport().setOpaque( false );
        sidebar.setBorder( BorderFactory.createEmptyBorder() );
        sidebar.setBackground( SettingsLook.RAIL );
        sidebar.setForeground( SettingsLook.TEXT );
        sidebar.setCellRenderer( new CategoryRenderer() );
    }

    public void selectPage( final String key )
    {
        final int index = pageKeys.indexOf( key );
        if( index < 0 ) throw new IllegalArgumentException( "Unknown settings page: " + key );
        sidebar.setSelectedIndex( index );
    }

    public void onPageSelected( final java.util.function.Consumer<String> callback )
    {
        pageSelected = callback;
    }

    public int getPageCount() { return pages.size(); }

    public String getSelectedPage()
    {
        final int index = sidebar.getSelectedIndex();
        if( index < 0 ) return null;
        return pageKeys.get( index );
    }

    public Component getPageContent( final String key )
    {
        final Page page = pages.get( key );
        return page == null ? null : page.content;
    }

    private static Icon brandIcon()
    {
        // Use the same 112px koaibo artwork as the window/About icon.
        // Scaling from the source at paint time keeps the visor, ears, and
        // violet outline sharp at Windows 125% and 150% display scaling.
        for( final Image source : WindowSupport.icons() )
            if( source.getWidth( null ) >= 56 && source.getHeight( null ) >= 56 )
                return WindowSupport.scaledIcon( source, 64 );
        return new RobotIcon(); // portable fallback if img/ is unavailable
    }

    private static final class CategoryRenderer extends DefaultListCellRenderer
    {
        private boolean selected;

        @Override public Component getListCellRendererComponent( final JList<?> list,
                final Object value, final int index, final boolean isSelected,
                final boolean hasFocus )
        {
            super.getListCellRendererComponent( list, value, index, isSelected, hasFocus );
            selected = isSelected;
            setOpaque( false );
            setForeground( isSelected ? SettingsLook.ACCENT : SettingsLook.TEXT );
            setFont( list.getFont().deriveFont( isSelected ? Font.BOLD : Font.PLAIN ) );
            setIcon( new NavigationIcon( index, isSelected ) );
            setIconTextGap( 14 );
            setBorder( BorderFactory.createEmptyBorder( 0, 15, 0, 6 ) );
            return this;
        }

        @Override protected void paintComponent( final Graphics g )
        {
            if( selected )
            {
                final Graphics2D g2 = (Graphics2D)g.create();
                g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON );
                g2.setColor( SettingsLook.SELECTED );
                g2.fillRoundRect( 0, 2, getWidth(), getHeight() - 4, 12, 12 );
                g2.setColor( SettingsLook.ACCENT );
                g2.fillRoundRect( 0, 10, 3, getHeight() - 20, 3, 3 );
                g2.dispose();
            }
            super.paintComponent( g );
        }
    }

    private static final class NavigationIcon implements Icon
    {
        private final int index;
        private final Color color;
        NavigationIcon( final int index, final boolean selected )
        {
            this.index = index;
            color = selected ? SettingsLook.ACCENT : SettingsLook.MUTED;
        }
        @Override public int getIconWidth() { return 17; }
        @Override public int getIconHeight() { return 17; }
        @Override public void paintIcon( final Component c, final Graphics g, final int x, final int y )
        {
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.translate( x, y );
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( color );
            g2.setStroke( new java.awt.BasicStroke( 1.8f ) );
            if( index == 3 )
            {
                g2.drawRoundRect( 1, 2, 15, 11, 3, 3 );
                g2.drawLine( 4, 13, 7, 16 );
                g2.drawLine( 7, 16, 9, 13 );
            }
            else if( index == 5 )
            {
                g2.drawRoundRect( 1, 1, 15, 14, 3, 3 );
                g2.drawLine( 1, 5, 16, 5 );
            }
            else
            {
                g2.drawOval( 1, 1, 14, 14 );
                if( index == 0 || index == 6 )
                {
                    g2.drawLine( 8, 4, 8, 12 );
                    g2.drawLine( 4, 8, 12, 8 );
                }
                else if( index == 7 )
                {
                    g2.drawLine( 8, 7, 8, 12 );
                    g2.fillOval( 7, 4, 2, 2 );
                }
                else g2.drawArc( 4, 4, 8, 8, 30, 250 );
            }
            g2.dispose();
        }
    }

    private static final class RobotIcon implements Icon
    {
        @Override public int getIconWidth() { return 56; }
        @Override public int getIconHeight() { return 56; }
        @Override public void paintIcon( final Component c, final Graphics g, final int x, final int y )
        {
            final Graphics2D g2 = (Graphics2D)g.create();
            g2.translate( x, y );
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( new Color( 232, 241, 249 ) );
            g2.fillPolygon( new int[]{ 7, 15, 23 }, new int[]{ 19, 2, 18 }, 3 );
            g2.fillPolygon( new int[]{ 33, 42, 49 }, new int[]{ 18, 2, 19 }, 3 );
            g2.fillRoundRect( 2, 14, 52, 40, 19, 19 );
            g2.setColor( new Color( 15, 27, 41 ) );
            g2.fillRoundRect( 8, 21, 40, 25, 13, 13 );
            g2.setColor( SettingsLook.ACCENT );
            g2.fillOval( 18, 27, 7, 12 );
            g2.fillOval( 32, 27, 7, 12 );
            g2.dispose();
        }
    }
}

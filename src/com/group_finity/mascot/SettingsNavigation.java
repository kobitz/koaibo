package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;

/**
 * Sidebar and content host for settings pages. Owns navigation only: the
 * existing SettingsWindow controls retain their listeners, load/save logic,
 * and configuration keys when they are moved into this host.
 *
 * Pass 2 will style this shell; keep page identifiers independent of labels
 * so localization and future settings search do not change the navigation API.
 */
public final class SettingsNavigation extends JPanel
{
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final List<String> pageKeys = new ArrayList<>();
    private final DefaultListModel<String> names = new DefaultListModel<>();
    private final JList<String> sidebar = new JList<>( names );
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel( cardLayout );
    private final JLabel heading = new JLabel();
    private final JLabel subtitle = new JLabel();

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
        super( new BorderLayout( 0, 0 ) );

        final JPanel rail = new JPanel( new BorderLayout( 0, 14 ) );
        rail.setBorder( BorderFactory.createEmptyBorder( 20, 14, 14, 14 ) );
        rail.setPreferredSize( new Dimension( 204, 0 ) );
        final JLabel brand = new JLabel( "koaibo", SwingConstants.LEFT );
        brand.setFont( brand.getFont().deriveFont( Font.BOLD, 23f ) );
        rail.add( brand, BorderLayout.NORTH );

        sidebar.setSelectionMode( ListSelectionModel.SINGLE_SELECTION );
        sidebar.setFixedCellHeight( 42 );
        sidebar.setFocusable( true );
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
        } );
        final JScrollPane railScroll = new JScrollPane( sidebar );
        railScroll.setBorder( BorderFactory.createEmptyBorder() );
        rail.add( railScroll, BorderLayout.CENTER );
        add( rail, BorderLayout.WEST );

        final JPanel content = new JPanel( new BorderLayout( 0, 12 ) );
        content.setBorder( BorderFactory.createEmptyBorder( 18, 20, 12, 18 ) );
        final JPanel header = new JPanel( new BorderLayout( 0, 5 ) );
        heading.setFont( heading.getFont().deriveFont( Font.BOLD, 23f ) );
        header.add( heading, BorderLayout.NORTH );
        header.add( subtitle, BorderLayout.SOUTH );
        content.add( header, BorderLayout.NORTH );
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
        cards.add( content, key );
        if( names.size() == 1 ) sidebar.setSelectedIndex( 0 );
    }

    public void selectPage( final String key )
    {
        final int index = pageKeys.indexOf( key );
        if( index < 0 ) throw new IllegalArgumentException( "Unknown settings page: " + key );
        sidebar.setSelectedIndex( index );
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
}

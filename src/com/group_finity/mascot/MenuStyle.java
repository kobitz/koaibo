package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSeparator;
import javax.swing.JWindow;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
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
    private static final int CORNER_RADIUS = 14;
    private static final String ROUNDED_POPUP_KEY = "koaibo.roundedPopup";
    private static final String HEADER_TITLE_KEY = "koaibo.header.title";
    private static final String HEADER_SUBTITLE_KEY = "koaibo.header.subtitle";
    private static final Map<String, Icon> MASCOT_THUMBNAILS = new ConcurrentHashMap<>();
    private static final Set<String> THUMBNAILS_LOADING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService THUMBNAIL_WORKER = Executors.newSingleThreadExecutor( task ->
    {
        final Thread worker = new Thread( task, "mascot-menu-thumbnail" );
        worker.setDaemon( true );
        return worker;
    } );

    private MenuStyle() { }

    static Border trayBorder()
    {
        return BorderFactory.createCompoundBorder( new RoundedPopupBorder(),
                BorderFactory.createEmptyBorder( 3, 5, 3, 5 ) );
    }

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
        result.putClientProperty( HEADER_TITLE_KEY, title );
        result.putClientProperty( HEADER_SUBTITLE_KEY, subtitle );
        result.setFocusable( false );
        return result;
    }

    /** Make the whole companion identity card a spawn shortcut, including its child labels and art. */
    static void makeHeaderClickable( final JPanel header, final String actionLabel, final Runnable onClick )
    {
        final JLabel title = (JLabel) header.getClientProperty( HEADER_TITLE_KEY );
        final JLabel subtitle = (JLabel) header.getClientProperty( HEADER_SUBTITLE_KEY );
        final MouseAdapter clickHandler = new MouseAdapter()
        {
            private void setHovered( final boolean hovered )
            {
                header.setBackground( hovered ? SettingsLook.SELECTED : SettingsLook.RAIL );
                title.setForeground( hovered ? SettingsLook.ACCENT : SettingsLook.TEXT );
                subtitle.setForeground( hovered ? SettingsLook.TEXT : SettingsLook.MUTED );
                header.repaint();
            }

            @Override public void mouseEntered( final MouseEvent event )
            {
                setHovered( true );
            }

            @Override public void mouseExited( final MouseEvent event )
            {
                // Moving between the thumbnail, labels and surrounding panel must
                // not flicker the hover treatment off between child components.
                final Component source = (Component) event.getSource();
                final java.awt.Point withinHeader = SwingUtilities.convertPoint(
                        source, event.getPoint(), header );
                if( !header.contains( withinHeader ) ) setHovered( false );
            }

            @Override public void mouseClicked( final MouseEvent event )
            {
                if( SwingUtilities.isLeftMouseButton( event ) ) onClick.run();
            }
        };
        installHeaderClickTarget( header, clickHandler, actionLabel );
        header.getAccessibleContext().setAccessibleDescription( actionLabel );
    }

    private static void installHeaderClickTarget( final Component component,
                                                  final MouseAdapter clickHandler,
                                                  final String tooltip )
    {
        component.setCursor( Cursor.getPredefinedCursor( Cursor.HAND_CURSOR ) );
        component.addMouseListener( clickHandler );
        if( component instanceof JComponent view ) view.setToolTipText( tooltip );
        if( component instanceof Container container )
            for( final Component child : container.getComponents() )
                installHeaderClickTarget( child, clickHandler, tooltip );
    }

    /** Swap the brand mark for the actual character art once its thumbnail is ready. */
    static JPanel mascotHeader( final String imageSet, final String name,
                                final String detail, final int iconSize )
    {
        final JPanel result = header( name, detail, iconSize );
        final BorderLayout layout = (BorderLayout) result.getLayout();
        final Component west = layout.getLayoutComponent( BorderLayout.WEST );
        final JLabel thumbnail;
        if( west instanceof JLabel label ) thumbnail = label;
        else
        {
            thumbnail = new JLabel();
            result.add( thumbnail, BorderLayout.WEST );
        }
        thumbnail.setPreferredSize( new Dimension( iconSize, iconSize ) );
        thumbnail.setHorizontalAlignment( JLabel.CENTER );
        final Icon cached = MASCOT_THUMBNAILS.get( imageSet );
        if( cached != null ) thumbnail.setIcon( cached );
        else if( imageSet != null && THUMBNAILS_LOADING.add( imageSet ) )
        {
            THUMBNAIL_WORKER.execute( () ->
            {
                try
                {
                    final Path source = Paths.get( "img", imageSet, "shime1.png" );
                    if( !Files.isRegularFile( source ) ) return;
                    final BufferedImage art = ImageIO.read( source.toFile() );
                    if( art == null ) return;
                    try
                    {
                        final ImageIcon icon = new ImageIcon( cropThumbnail( art, iconSize ) );
                        MASCOT_THUMBNAILS.put( imageSet, icon );
                        SwingUtilities.invokeLater( () -> thumbnail.setIcon( icon ) );
                    }
                    finally { art.flush(); }
                }
                catch( final Exception ignored ) { /* Retain the bundled icon if a set has no sprite. */ }
                finally { THUMBNAILS_LOADING.remove( imageSet ); }
            } );
        }
        return result;
    }

    /** Crop the empty transparent canvas before shrinking a mascot to a menu avatar. */
    static BufferedImage cropThumbnail( final BufferedImage source, final int size )
    {
        int left = source.getWidth(), top = source.getHeight(), right = -1, bottom = -1;
        for( int y = 0; y < source.getHeight(); y++ )
            for( int x = 0; x < source.getWidth(); x++ )
                if( ( source.getRGB( x, y ) >>> 24 ) > 16 )
                {
                    left = Math.min( left, x );
                    top = Math.min( top, y );
                    right = Math.max( right, x );
                    bottom = Math.max( bottom, y );
                }
        if( right < left || bottom < top )
        {
            left = 0; top = 0; right = source.getWidth() - 1; bottom = source.getHeight() - 1;
        }
        final int contentW = right - left + 1, contentH = bottom - top + 1;
        final double scale = Math.min( (double)( size - 2 ) / contentW, (double)( size - 2 ) / contentH );
        final int outputW = Math.max( 1, (int)Math.round( contentW * scale ) );
        final int outputH = Math.max( 1, (int)Math.round( contentH * scale ) );
        final BufferedImage result = new BufferedImage( size, size, BufferedImage.TYPE_INT_ARGB );
        final Graphics2D g = result.createGraphics();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC );
            final int dx = ( size - outputW ) / 2, dy = ( size - outputH ) / 2;
            g.drawImage( source, dx, dy, dx + outputW, dy + outputH,
                    left, top, right + 1, bottom + 1, null );
        }
        finally { g.dispose(); }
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
        menu.setBorder( new RoundedPopupBorder() );
        installRoundedWindow( menu );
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
                separator.setPreferredSize( new Dimension( 1, 7 ) );
                separator.setForeground( SettingsLook.OUTLINE );
                separator.setBackground( SettingsLook.RAIL );
            }
        }
    }

    /** Native popup windows need a matching clip; otherwise the outer corners stay square. */
    private static void installRoundedWindow( final JPopupMenu menu )
    {
        if( Boolean.TRUE.equals( menu.getClientProperty( ROUNDED_POPUP_KEY ) ) ) return;
        menu.putClientProperty( ROUNDED_POPUP_KEY, Boolean.TRUE );
        menu.addPopupMenuListener( new PopupMenuListener()
        {
            private Window shapedWindow;

            @Override public void popupMenuWillBecomeVisible( final PopupMenuEvent event )
            {
                SwingUtilities.invokeLater( () ->
                {
                    if( !menu.isShowing() ) return;
                    final Window window = SwingUtilities.getWindowAncestor( menu );
                    if( !( window instanceof JWindow ) ) return;
                    try
                    {
                        window.setShape( new RoundRectangle2D.Double( 0, 0,
                                window.getWidth(), window.getHeight(), CORNER_RADIUS, CORNER_RADIUS ) );
                        shapedWindow = window;
                    }
                    catch( final UnsupportedOperationException | IllegalArgumentException | SecurityException ignored )
                    {
                        // Some compositors cannot shape heavyweight windows. The rounded
                        // border and item highlights still work without native clipping.
                    }
                } );
            }

            @Override public void popupMenuWillBecomeInvisible( final PopupMenuEvent event )
            {
                resetShape();
            }

            @Override public void popupMenuCanceled( final PopupMenuEvent event )
            {
                resetShape();
            }

            private void resetShape()
            {
                if( shapedWindow == null ) return;
                try { shapedWindow.setShape( null ); }
                catch( final UnsupportedOperationException | IllegalArgumentException | SecurityException ignored ) { }
                shapedWindow = null;
            }
        } );
    }

    private static final class RoundedPopupBorder extends AbstractBorder
    {
        @Override public Insets getBorderInsets( final Component c )
        {
            return new Insets( 6, 6, 6, 6 );
        }

        @Override public Insets getBorderInsets( final Component c, final Insets insets )
        {
            insets.set( 6, 6, 6, 6 );
            return insets;
        }

        @Override public void paintBorder( final Component c, final Graphics graphics,
                final int x, final int y, final int width, final int height )
        {
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
                g.setColor( SettingsLook.OUTLINE );
                g.setStroke( new BasicStroke( 1f ) );
                g.drawRoundRect( x, y, width - 1, height - 1, CORNER_RADIUS, CORNER_RADIUS );
            }
            finally { g.dispose(); }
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
                || item.getClass() == JRadioButtonMenuItem.class || item instanceof JMenu )
            item.setBorder( BorderFactory.createEmptyBorder() );
    }

    /** All text begins at the same inset; state and navigation live on the right. */
    private static Dimension rowSize( final JComponent component )
    {
        final JMenuItem item = (JMenuItem) component;
        final FontMetrics metrics = item.getFontMetrics( item.getFont() );
        return new Dimension( Math.max( 148, metrics.stringWidth( item.getText() == null ? "" : item.getText() ) + 53 ),
                Math.max( 29, metrics.getHeight() + 10 ) );
    }

    private static void paintRow( final Graphics graphics, final JComponent component )
    {
        final JMenuItem item = (JMenuItem) component;
        final Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
            final int width = item.getWidth();
            final int height = item.getHeight();
            final boolean highlighted = item.getModel().isArmed()
                    || ( item instanceof JMenu && item.getModel().isSelected() );
            g.setColor( SettingsLook.RAIL );
            g.fillRect( 0, 0, width, height );
            if( highlighted )
            {
                g.setColor( SettingsLook.SELECTED );
                g.fillRoundRect( 3, 1, width - 6, height - 2, 9, 9 );
            }

            g.setFont( item.getFont() );
            final FontMetrics metrics = g.getFontMetrics();
            g.setColor( !item.isEnabled() ? SettingsLook.MUTED
                    : highlighted ? SettingsLook.ACCENT : SettingsLook.TEXT );
            final int baseline = ( height - metrics.getHeight() ) / 2 + metrics.getAscent();
            final String label = item.getText();
            if( label != null )
            {
                final java.awt.Shape originalClip = g.getClip();
                g.clipRect( 15, 0, Math.max( 0, width - 58 ), height );
                g.drawString( label, 15, baseline );
                g.setClip( originalClip );
            }

            final int right = width - 18;
            if( item instanceof JMenu )
            {
                g.setStroke( new BasicStroke( 1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND ) );
                g.drawLine( right - 3, height / 2 - 4, right + 1, height / 2 );
                g.drawLine( right + 1, height / 2, right - 3, height / 2 + 4 );
            }
            else if( item instanceof JCheckBoxMenuItem || item instanceof JRadioButtonMenuItem )
            {
                final boolean active = item.isSelected();
                final int sx = right - 15, sy = ( height - 15 ) / 2;
                g.setColor( active ? SettingsLook.ACCENT : SettingsLook.OUTLINE );
                g.fillRoundRect( sx, sy, 27, 15, 15, 15 );
                g.setColor( active ? SettingsLook.RAIL : SettingsLook.MUTED );
                g.fillOval( active ? sx + 14 : sx + 2, sy + 2, 11, 11 );
            }
        }
        finally { g.dispose(); }
    }

    private static final class StyledItemUI extends BasicMenuItemUI
    {
        @Override public void paint( final Graphics g, final JComponent c ) { paintRow( g, c ); }
        @Override public Dimension getPreferredSize( final JComponent c ) { return rowSize( c ); }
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
        @Override public void paint( final Graphics g, final JComponent c ) { paintRow( g, c ); }
        @Override public Dimension getPreferredSize( final JComponent c ) { return rowSize( c ); }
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
        @Override public void paint( final Graphics g, final JComponent c ) { paintRow( g, c ); }
        @Override public Dimension getPreferredSize( final JComponent c ) { return rowSize( c ); }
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
        @Override public void paint( final Graphics g, final JComponent c ) { paintRow( g, c ); }
        @Override public Dimension getPreferredSize( final JComponent c ) { return rowSize( c ); }
        @Override protected void installDefaults()
        {
            super.installDefaults();
            selectionBackground = SettingsLook.SELECTED;
            selectionForeground = SettingsLook.ACCENT;
            disabledForeground = SettingsLook.MUTED;
        }
    }
}

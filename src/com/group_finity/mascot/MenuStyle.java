package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Window;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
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
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSeparator;
import javax.swing.JSlider;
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
import javax.swing.plaf.basic.BasicPopupMenuUI;
import javax.swing.plaf.basic.BasicRadioButtonMenuItemUI;
import javax.swing.plaf.basic.BasicSliderUI;

/**
 * Local koaibo styling for tray and mascot menus. Menu models, listeners,
 * heavyweight popup behaviour and custom slider rows are left intact.
 */
public final class MenuStyle
{
    // Menu construction happens on a click. Decode the small brand asset only
    // once instead of synchronously reading both icon files for every popup.
    private static final Image BRAND_SOURCE = findBrandSource();
    private static final int CORNER_RADIUS = 28;
    private static final String ROUNDED_POPUP_KEY = "koaibo.roundedPopup";
    private static final String POINTER_CORNER_KEY = "koaibo.pointerCorner";
    enum PointerCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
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

    /** The embedded volume slider keeps its existing event routing and custom track. */
    static void slider( final JSlider slider )
    {
        slider.setBorder( BorderFactory.createEmptyBorder() );
        slider.setBackground( SettingsLook.RAIL );
        slider.setForeground( SettingsLook.ACCENT );
        slider.setUI( new BasicSliderUI( slider )
        {
            @Override protected Dimension getThumbSize() { return new Dimension( 11, 17 ); }

            @Override public void paintTrack( final Graphics graphics )
            {
                final Graphics2D g = (Graphics2D) graphics.create();
                try
                {
                    final int middle = trackRect.y + trackRect.height / 2;
                    final int width = trackRect.width;
                    final int range = slider.getMaximum() - slider.getMinimum();
                    final int filled = range == 0 ? 0 : Math.round(
                            width * ( slider.getValue() - slider.getMinimum() ) / (float)range );
                    g.setColor( SettingsLook.OUTLINE );
                    g.fillRoundRect( trackRect.x, middle - 2, width, 4, 4, 4 );
                    g.setColor( SettingsLook.ACCENT );
                    g.fillRoundRect( trackRect.x, middle - 2, filled, 4, 4, 4 );
                }
                finally { g.dispose(); }
            }

            @Override public void paintThumb( final Graphics graphics )
            {
                final Graphics2D g = (Graphics2D) graphics.create();
                try
                {
                    g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON );
                    g.setColor( SettingsLook.ACCENT );
                    g.fillRoundRect( thumbRect.x, thumbRect.y, thumbRect.width - 1,
                            thumbRect.height - 1, 7, 7 );
                    g.setColor( SettingsLook.RAIL );
                    g.drawRoundRect( thumbRect.x, thumbRect.y, thumbRect.width - 1,
                            thumbRect.height - 1, 7, 7 );
                }
                finally { g.dispose(); }
            }

            @Override public void paintFocus( final Graphics graphics ) { }
        } );
    }

    static JPanel header( final String name, final String detail, final int iconSize )
    {
        final JPanel result = new JPanel( new BorderLayout( 10, 0 ) );
        result.setOpaque( true );
        result.setBackground( SettingsLook.RAIL );
        result.setBorder( BorderFactory.createEmptyBorder( 7, 9, 9, 12 ) );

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

    /** A real menu item handles mouse press/release and selection more reliably than a nested JPanel. */
    static JMenuItem mascotHeaderAction( final String imageSet, final String name,
                                         final String actionLabel, final int iconSize,
                                         final MascotHealth.Snapshot health, final com.group_finity.mascot.effect.StatusBadge.Model status,
                                         final Runnable onClick )
    {
        final MascotIdentityItem item = new MascotIdentityItem( name, actionLabel, iconSize, health, status );
        item.setToolTipText( actionLabel );
        item.getAccessibleContext().setAccessibleDescription(
            item.healthLabel == null ? actionLabel : actionLabel + ", " + item.healthLabel + " HP");
        item.addActionListener( e -> onClick.run() );

        final Icon cached = MASCOT_THUMBNAILS.get( imageSet );
        if( cached != null ) item.setThumbnail( cached );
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
                        SwingUtilities.invokeLater( () -> item.setThumbnail( icon ) );
                    }
                    finally { art.flush(); }
                }
                catch( final Exception ignored ) { /* Retain the bundled icon if a set has no sprite. */ }
                finally { THUMBNAILS_LOADING.remove( imageSet ); }
            } );
        }
        return item;
    }

    private static final class MascotIdentityItem extends JMenuItem
    {
        private final String actionLabel;
        private final String healthLabel;
        private final int healthPercent;
        private final com.group_finity.mascot.effect.StatusBadge.Model status;
        private final boolean showStatus;
        private final int iconSize;
        private final Font titleFont;
        private final Font detailFont;
        private Icon thumbnail;

        MascotIdentityItem( final String name, final String actionLabel, final int iconSize,
                            final MascotHealth.Snapshot health, final com.group_finity.mascot.effect.StatusBadge.Model status )
        {
            super( name );
            this.actionLabel = actionLabel;
            this.healthLabel = health == null ? null : health.remaining() + " / " + health.maximum();
            this.healthPercent = health == null ? 0 : Mascot.healthPercent(health);
            this.status = status;
            this.showStatus = status != null && (status.hasMajor() || !status.tags().isEmpty() || !status.pills().isEmpty());
            this.iconSize = iconSize;
            titleFont = getFont().deriveFont( Font.BOLD, 14f );
            detailFont = getFont().deriveFont( Font.PLAIN, 11f );
            thumbnail = brandIcon( iconSize );
            setUI( new BasicMenuItemUI() );
            setBorder( BorderFactory.createEmptyBorder() );
            setCursor( Cursor.getPredefinedCursor( Cursor.HAND_CURSOR ) );
            // Entering the card must clear an armed top-level item or open submenu.
            addMouseListener( new java.awt.event.MouseAdapter()
            {
                @Override public void mouseEntered( final java.awt.event.MouseEvent event )
                {
                    if( getParent() instanceof JPopupMenu popup )
                        MenuSelectionManager.defaultManager().setSelectedPath(
                                new MenuElement[]{ popup, MascotIdentityItem.this } );
                }
            } );
        }

        void setThumbnail( final Icon icon )
        {
            thumbnail = icon;
            repaint();
        }

        @Override public Dimension getPreferredSize()
        {
            final FontMetrics titleMetrics = getFontMetrics( titleFont );
            final FontMetrics detailMetrics = getFontMetrics( detailFont );
            int healthWidth = healthLabel == null ? 0 : detailMetrics.stringWidth(healthLabel) + 12;
            int textWidth = Math.max(112, Math.max(titleMetrics.stringWidth(getText()),
                Math.max(detailMetrics.stringWidth(actionLabel), healthWidth)));
            Dimension badgeSize = showStatus ? status.size() : new Dimension();
            int baseHeight = healthLabel == null ? 54 : 72;
            return new Dimension(iconSize + 31 + textWidth + (showStatus ? badgeSize.width + 10 : 0),
                Math.max(Math.max(baseHeight, iconSize + 16), showStatus ? badgeSize.height + 16 : 0));
        }

        @Override protected void paintComponent( final Graphics graphics )
        {
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
                final boolean highlighted = getModel().isArmed() || getModel().isSelected();
                g.setColor( highlighted ? SettingsLook.SELECTED : SettingsLook.RAIL );
                g.fillRect( 0, 0, getWidth(), getHeight() );
                g.setColor( SettingsLook.OUTLINE );
                g.drawLine( 0, getHeight() - 1, getWidth(), getHeight() - 1 );
                if( thumbnail != null ) thumbnail.paintIcon( this, g, 9,
                        ( getHeight() - iconSize ) / 2 );
                final int textX = iconSize + 19;
                final int titleY = 21;
                g.setFont( titleFont );
                g.setColor( highlighted ? SettingsLook.ACCENT : SettingsLook.TEXT );
                g.drawString( getText(), textX, titleY );
                g.setFont( detailFont );
                g.setColor( highlighted ? SettingsLook.TEXT : SettingsLook.MUTED );
                g.drawString(actionLabel, textX, titleY + (healthLabel == null ? 18 : 36));
                if (healthLabel == null) return;
                int width = getWidth() - textX - 10;
                if (showStatus) width -= status.size().width + 10;
                g.translate(textX, titleY + 5);
                com.group_finity.mascot.effect.StatusBadge.paintHealthBar(g, width, 17, healthPercent, healthLabel);
                if (showStatus) {
                    g.translate(width + 10, 8 - (titleY + 5));
                    com.group_finity.mascot.effect.StatusBadge.paint(g, status);
                }
            }
            finally { g.dispose(); }
        }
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
        // The local popup owns its window/background instead of inheriting a
        // global look-and-feel's popup rendering.
        menu.setUI( new BasicPopupMenuUI() );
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

    /** The mascot's primary popup has one corner reserved for the cursor. */
    static void mascotPopup( final JPopupMenu menu )
    {
        menu.putClientProperty( POINTER_CORNER_KEY, PointerCorner.BOTTOM_RIGHT );
        popup( menu );
    }

    /** Prefer the bottom-right corner at the click; flip axes when near a screen edge. */
    static Point mascotPopupLocation( final Point click, final Dimension popupSize,
                                      final Rectangle monitor )
    {
        final int x = click.x - popupSize.width >= monitor.x
                ? click.x - popupSize.width : click.x;
        final int y = click.y - popupSize.height >= monitor.y
                ? click.y - popupSize.height : click.y;
        return new Point( Math.max( monitor.x, Math.min( x, monitor.x + monitor.width - popupSize.width ) ),
                Math.max( monitor.y, Math.min( y, monitor.y + monitor.height - popupSize.height ) ) );
    }

    /** Identify the actual corner nearest the click after placement/clamping. */
    static PointerCorner closestCorner( final Point click, final Point location,
                                        final Dimension popupSize )
    {
        final boolean left = Math.abs( click.x - location.x )
                <= Math.abs( click.x - ( location.x + popupSize.width ) );
        final boolean top = Math.abs( click.y - location.y )
                <= Math.abs( click.y - ( location.y + popupSize.height ) );
        return top ? ( left ? PointerCorner.TOP_LEFT : PointerCorner.TOP_RIGHT )
                : ( left ? PointerCorner.BOTTOM_LEFT : PointerCorner.BOTTOM_RIGHT );
    }

    static void setPointerCorner( final JPopupMenu menu, final PointerCorner corner )
    {
        menu.putClientProperty( POINTER_CORNER_KEY, corner );
    }

    private static PointerCorner pointerCorner( final Component component )
    {
        return component instanceof JPopupMenu popup
                && popup.getClientProperty( POINTER_CORNER_KEY ) instanceof PointerCorner corner
                ? corner : null;
    }

    /** Both the peer's shape and our painted border use this same contour. */
    private static Shape popupShape( final double x, final double y,
                                     final double width, final double height,
                                     final PointerCorner pointer )
    {
        final double r = Math.min( CORNER_RADIUS / 2.0, Math.min( width, height ) / 2.0 );
        final Path2D.Double shape = new Path2D.Double();
        final double tl = pointer == PointerCorner.TOP_LEFT ? 0 : r;
        final double tr = pointer == PointerCorner.TOP_RIGHT ? 0 : r;
        final double br = pointer == PointerCorner.BOTTOM_RIGHT ? 0 : r;
        final double bl = pointer == PointerCorner.BOTTOM_LEFT ? 0 : r;
        shape.moveTo( x + tl, y );
        shape.lineTo( x + width - tr, y );
        if( tr > 0 ) shape.quadTo( x + width, y, x + width, y + tr );
        shape.lineTo( x + width, y + height - br );
        if( br > 0 ) shape.quadTo( x + width, y + height, x + width - br, y + height );
        shape.lineTo( x + bl, y + height );
        if( bl > 0 ) shape.quadTo( x, y + height, x, y + height - bl );
        shape.lineTo( x, y + tl );
        if( tl > 0 ) shape.quadTo( x, y, x + tl, y );
        shape.closePath();
        return shape;
    }

    /** Tray dialog and popup border share the exact same outer contour. */
    static Shape roundedWindowShape( final int width, final int height )
    {
        return popupShape( 0, 0, width, height, null );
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
                        // Keep the heavyweight popup's native clip in sync with
                        // the same contour used by the menu border.
                        final JWindow popupWindow = (JWindow) window;
                        popupWindow.setBackground( SettingsLook.RAIL );
                        popupWindow.getContentPane().setBackground( SettingsLook.RAIL );
                        popupWindow.getRootPane().setBorder( BorderFactory.createEmptyBorder() );
                        window.setShape( popupShape( 0, 0, window.getWidth(),
                                window.getHeight(), pointerCorner( menu ) ) );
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
            return new Insets( 7, 7, 7, 7 );
        }

        @Override public Insets getBorderInsets( final Component c, final Insets insets )
        {
            insets.set( 7, 7, 7, 7 );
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
                g.draw( popupShape( x + 0.5, y + 0.5,
                        width - 1, height - 1, pointerCorner( c ) ) );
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

    private static final int LABEL_LEFT = 15;
    private static final int LABEL_OVERHANG = 2;
    private static final int CONTROL_RIGHT = 18;
    private static final int SWITCH_LEFT_OFFSET = 15;

    /** Reserve only the space this row actually paints to the right of its caption. */
    private static int labelRightInset( final JMenuItem item )
    {
        if( item instanceof JCheckBoxMenuItem || item instanceof JRadioButtonMenuItem )
            return CONTROL_RIGHT + SWITCH_LEFT_OFFSET + 10;
        if( item instanceof JMenu )
            return CONTROL_RIGHT + 3 + 10;
        return 12;
    }

    /** All text begins at the same inset; state and navigation live on the right. */
    private static Dimension rowSize( final JComponent component )
    {
        final JMenuItem item = (JMenuItem) component;
        final FontMetrics metrics = item.getFontMetrics( item.getFont() );
        final int textWidth = item.getText() == null ? 0 : metrics.stringWidth( item.getText() );
        return new Dimension( Math.max( 148, LABEL_LEFT + textWidth + LABEL_OVERHANG + labelRightInset( item ) ),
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
                g.clipRect( LABEL_LEFT, 0, Math.max( 0, width - LABEL_LEFT - labelRightInset( item ) ), height );
                g.drawString( label, LABEL_LEFT, baseline );
                g.setClip( originalClip );
            }

            final int right = width - CONTROL_RIGHT;
            if( item instanceof JMenu )
            {
                g.setStroke( new BasicStroke( 1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND ) );
                g.drawLine( right - 3, height / 2 - 4, right + 1, height / 2 );
                g.drawLine( right + 1, height / 2, right - 3, height / 2 + 4 );
            }
            else if( item instanceof JCheckBoxMenuItem || item instanceof JRadioButtonMenuItem )
            {
                final boolean active = item.isSelected();
                final int sx = right - SWITCH_LEFT_OFFSET, sy = ( height - 15 ) / 2;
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

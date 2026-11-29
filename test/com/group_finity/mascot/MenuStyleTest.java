package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ButtonUI;

/** Headless coverage for local menu styling without rebuilding menu actions. */
public final class MenuStyleTest
{
    private static int checks;

    private static void check( final boolean value, final String message )
    {
        checks++;
        if( !value ) throw new AssertionError( message );
    }

    private static final class EmbeddedRow extends JMenuItem { }

    public static void main( final String[] args ) throws Exception
    {
        SwingUtilities.invokeAndWait( () ->
        {
            final JPopupMenu popup = new JPopupMenu();
            final JPanel header = MenuStyle.header( "koaibo", "MASCOT 1 | ACTIVE", 36 );
            final JMenuItem action = new JMenuItem( "Follow Cursor" );
            final int[] invoked = { 0 };
            action.addActionListener( e -> invoked[0]++ );
            final JCheckBoxMenuItem enabled = new JCheckBoxMenuItem( "Assistant Mode", true );
            final JMenu nested = new JMenu( "Behaviours" );
            nested.add( new JMenuItem( "Stand" ) );
            final EmbeddedRow custom = new EmbeddedRow();
            final ButtonUI originalUI = custom.getUI();
            popup.add( header );
            popup.add( action );
            popup.add( enabled );
            popup.add( nested );
            popup.add( custom );
            MenuStyle.popup( popup );
            check( popup.getComponent( 0 ) == header, "non-interactive header stays first" );
            check( SettingsLook.RAIL.equals( popup.getBackground() ), "popup uses koaibo rail color" );
            check( SettingsLook.RAIL.equals( nested.getPopupMenu().getBackground() ),
                    "nested menus inherit the same palette" );
            check( enabled.isSelected(), "restyling preserves selected toggles" );
            check( custom.getUI() == originalUI, "embedded control row keeps its UI delegate" );
            check( action.getPreferredSize().height >= 29, "command rows have a comfortable hit area" );
            check( enabled.getPreferredSize().height == action.getPreferredSize().height,
                    "toggle and command rows share the same alignment" );
            check( popup.getBorder().getBorderInsets( popup ).left >= 6,
                    "rounded popup keeps its content away from clipped corners" );
            final BufferedImage painted = new BufferedImage( 210, 30, BufferedImage.TYPE_INT_ARGB );
            enabled.setSize( 210, 30 );
            final Graphics2D graphics = painted.createGraphics();
            enabled.paint( graphics );
            graphics.dispose();
            check( painted.getRGB( 7, 15 ) == SettingsLook.RAIL.getRGB(),
                    "no old checkbox gutter is painted at the left" );
            check( painted.getRGB( 184, 15 ) == SettingsLook.ACCENT.getRGB(),
                    "enabled switches are rendered at the right edge" );
            final BufferedImage sprite = new BufferedImage( 80, 80, BufferedImage.TYPE_INT_ARGB );
            for( int y = 30; y < 50; y++ )
                for( int x = 4; x < 24; x++ ) sprite.setRGB( x, y, 0xff88e5ff );
            final BufferedImage avatar = MenuStyle.cropThumbnail( sprite, 36 );
            check( avatar.getWidth() == 36 && avatar.getHeight() == 36,
                    "mascot thumbnails use a fixed menu avatar size" );
            check( ( avatar.getRGB( 18, 18 ) >>> 24 ) > 0
                    && ( avatar.getRGB( 0, 0 ) >>> 24 ) == 0,
                    "off-center sprite art is centered without its empty canvas" );
            action.doClick();
            check( invoked[0] == 1, "restyling preserves action handlers" );

            final JPanel identity = MenuStyle.mascotHeader( "__missing_test_sprite__",
                    "koaibo", "MASCOT 2 | ACTIVE", 36 );
            final int[] spawned = { 0 };
            MenuStyle.makeHeaderClickable( identity, "Call Another", () -> spawned[0]++ );
            final BorderLayout identityLayout = (BorderLayout) identity.getLayout();
            final JLabel thumbnail = (JLabel) identityLayout.getLayoutComponent( BorderLayout.WEST );
            final JPanel identityLabels = (JPanel) identityLayout.getLayoutComponent( BorderLayout.CENTER );
            final JLabel identityName = (JLabel) identityLabels.getComponent( 1 );
            final JLabel identityDetail = (JLabel) identityLabels.getComponent( 2 );
            check( identity.getCursor().getType() == Cursor.HAND_CURSOR
                    && thumbnail.getCursor().getType() == Cursor.HAND_CURSOR
                    && identityName.getCursor().getType() == Cursor.HAND_CURSOR
                    && identityDetail.getCursor().getType() == Cursor.HAND_CURSOR,
                    "the whole identity card advertises a clickable link" );
            check( "Call Another".equals( thumbnail.getToolTipText() )
                    && "Call Another".equals( identityName.getToolTipText() ),
                    "portrait and name share the localized action hint" );
            identityName.dispatchEvent( mouse( identityName, MouseEvent.MOUSE_ENTERED, MouseEvent.NOBUTTON ) );
            check( identityName.getForeground().equals( SettingsLook.ACCENT )
                    && identity.getBackground().equals( SettingsLook.SELECTED ),
                    "hover highlights the name and card" );
            identityName.dispatchEvent( mouse( identityName, MouseEvent.MOUSE_CLICKED, MouseEvent.BUTTON1 ) );
            thumbnail.dispatchEvent( mouse( thumbnail, MouseEvent.MOUSE_CLICKED, MouseEvent.BUTTON1 ) );
            check( spawned[0] == 2, "name and thumbnail trigger the same spawn action" );
            identityDetail.dispatchEvent( mouse( identityDetail, MouseEvent.MOUSE_CLICKED, MouseEvent.BUTTON3 ) );
            check( spawned[0] == 2, "right-clicking the identity card does not spawn" );
            identity.dispatchEvent( new MouseEvent( identity, MouseEvent.MOUSE_EXITED,
                    System.currentTimeMillis(), 0, -10, -10, 0, false ) );
            check( identityName.getForeground().equals( SettingsLook.TEXT )
                    && identity.getBackground().equals( SettingsLook.RAIL ),
                    "the hover style resets on exit" );
        } );
        System.out.println( "MenuStyleTest: " + checks + "/" + checks + " passed" );
    }


    private static MouseEvent mouse( final java.awt.Component source, final int type, final int button )
    {
        return new MouseEvent( source, type, System.currentTimeMillis(), 0, 2, 2,
                type == MouseEvent.MOUSE_CLICKED ? 1 : 0, false, button );
    }
}

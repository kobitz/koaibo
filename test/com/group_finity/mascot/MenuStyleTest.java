package com.group_finity.mascot;

import javax.swing.JCheckBoxMenuItem;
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
            action.doClick();
            check( invoked[0] == 1, "restyling preserves action handlers" );
        } );
        System.out.println( "MenuStyleTest: " + checks + "/" + checks + " passed" );
    }
}

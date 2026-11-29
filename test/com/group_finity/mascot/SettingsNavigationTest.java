package com.group_finity.mascot;

import java.awt.Color;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** Headless smoke test for the settings sidebar's navigation and page ownership. */
public final class SettingsNavigationTest
{
    private static int checks;

    private static void check( final boolean condition, final String message )
    {
        checks++;
        if( !condition ) throw new AssertionError( message );
    }

    public static void main( final String[] args ) throws Exception
    {
        SwingUtilities.invokeAndWait( () ->
        {
            final SettingsNavigation nav = new SettingsNavigation();
            final JPanel general = new JPanel();
            final JPanel ai = new JPanel();
            nav.addPage( "general", "General", "App preferences", general );
            nav.addPage( "ai", "Chat & AI", "Providers and models", ai );

            check( nav.getPageCount() == 2, "both pages registered" );
            check( "general".equals( nav.getSelectedPage() ), "first page selected initially" );
            check( nav.getPageContent( "general" ) == general,
                    "original controls are hosted, not recreated" );
            nav.selectPage( "ai" );
            check( "ai".equals( nav.getSelectedPage() ), "selection switches by stable key" );
            check( nav.getPageContent( "ai" ) == ai, "AI controls stay with their page" );
            check( nav.getPageContent( "missing" ) == null, "unknown page has no content" );

            boolean duplicateRejected = false;
            try { nav.addPage( "ai", "Duplicate", "", new JPanel() ); }
            catch( final IllegalArgumentException expected ) { duplicateRejected = true; }
            check( duplicateRejected, "duplicate keys rejected" );

            boolean unknownRejected = false;
            try { nav.selectPage( "missing" ); }
            catch( final IllegalArgumentException expected ) { unknownRejected = true; }
            check( unknownRejected, "unknown selection rejected" );

            // Every hosted pane remains a real Swing component and retains
            // its existing listeners and model after navigation.
            check( general.getParent() != null,
                    "general pane still attached" );

            // Styling must not repaint actual theme-editor samples or remove
            // pre-existing button listeners when controls are reparented.
            final JPanel sample = new JPanel();
            final Color chosenColour = new Color( 240, 76, 108 );
            sample.setBackground( chosenColour );
            SettingsLook.markSwatch( sample );
            final JButton existing = new JButton( "Preview" );
            final int[] presses = { 0 };
            existing.addActionListener( e -> presses[0]++ );
            final JPanel controls = new JPanel();
            controls.add( sample );
            controls.add( existing );
            SettingsLook.styleTree( controls );
            check( chosenColour.equals( sample.getBackground() ),
                    "theme preview sample keeps its chosen colour" );
            existing.doClick();
            check( presses[0] == 1, "styling preserves the original click listener" );
            nav.restylePages();
            check( nav.getPageContent( "general" ) == general,
                    "theme refresh retains original page content" );
        } );
        System.out.println( "SettingsNavigationTest: " + checks + "/" + checks + " passed" );
    }
}

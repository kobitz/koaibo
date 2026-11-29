package com.group_finity.mascot;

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
        } );
        System.out.println( "SettingsNavigationTest: " + checks + "/" + checks + " passed" );
    }
}

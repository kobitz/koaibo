package com.group_finity.mascot;

import com.group_finity.mascot.config.WindowInteractionRules;
import com.group_finity.mascot.config.WindowInteractionRules.Mode;
import java.awt.Color;
import java.util.Properties;
import java.awt.Image;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.JTabbedPane;
import javax.swing.Icon;

/** Headless smoke test for the settings sidebar's navigation and page ownership. */
public final class SettingsNavigationTest
{
    private static int checks;

    private static void check( final boolean condition, final String message )
    {
        checks++;
        if( !condition ) throw new AssertionError( message );
    }

    private static void checkWindowRules() {
        var settings = new Properties();
        check(WindowInteractionRules.read(settings).mode() == Mode.NONE, "legacy empty rules disable window interaction");
        settings.setProperty("InteractiveWindowsBlacklist", "Private");
        var ignoredOnly = WindowInteractionRules.read(settings);
        check(ignoredOnly.mode() == Mode.ALL && ignoredOnly.accepts("Files"), "legacy ignore-only rules allow other windows");
        settings.setProperty("InteractiveWindows", "Editor");
        var listed = WindowInteractionRules.read(settings);
        check(listed.mode() == Mode.LISTED && listed.accepts("Text Editor") && !listed.accepts("Files"), "legacy allow list limits matching");
        check(!listed.accepts("Private Editor"), "ignored titles take precedence over allowed titles");
        settings.setProperty(WindowInteractionRules.MODE_PROPERTY, Mode.ALL.name());
        var all = WindowInteractionRules.read(settings);
        check(all.accepts("Files") && !all.accepts("Private Editor"), "all-windows mode keeps ignored titles and bypasses the saved allow list");
        check(!all.accepts("") && !all.accepts("Program Manager"), "all-windows mode preserves desktop exclusions");
        settings.setProperty(WindowInteractionRules.MODE_PROPERTY, Mode.NONE.name());
        check(!WindowInteractionRules.read(settings).accepts("Text Editor"), "off mode bypasses both lists");
        settings.setProperty(WindowInteractionRules.MODE_PROPERTY, Mode.ALL.name());
        settings.remove("InteractiveWindowsBlacklist");
        check(WindowInteractionRules.read(settings).accepts("Files"), "an empty ignore list still allows eligible windows");
    }

    public static void main( final String[] args ) throws Exception
    {
        checkWindowRules();
        SwingUtilities.invokeAndWait( () ->
        {
            // Icons belong to page identifiers (also used by the two-page Mascot Library),
            // not their list positions. Shapes must stay distinct with every palette.
            final String[] pageIds = { "general", "mascots", "appearance", "chat", "voice",
                    "desktop", "advanced", "about", "installed", "discover" };
            for( final AppearancePalettes.Palette palette : AppearancePalettes.PRESETS )
            {
                SettingsLook.applyPalette( palette );
                final Set<Integer> silhouettes = new HashSet<>();
                for( final String pageId : pageIds )
                {
                    final Icon icon = SettingsNavigation.pageIcon( pageId, false );
                    check( icon.getIconWidth() == 17 && icon.getIconHeight() == 17,
                            "navigation icons retain 17px layout for " + pageId );
                    final BufferedImage pixels = new BufferedImage( 17, 17, BufferedImage.TYPE_INT_ARGB );
                    final Graphics2D paint = pixels.createGraphics();
                    icon.paintIcon( null, paint, 0, 0 );
                    paint.dispose();
                    final int fingerprint = java.util.Arrays.hashCode(
                            pixels.getRGB( 0, 0, 17, 17, null, 0, 17 ) );
                    check( silhouettes.add( fingerprint ), "distinct icon silhouette for " + pageId );
                }
            }
            SettingsLook.applyPalette( AppearancePalettes.DARK );

            final Image brand = WindowSupport.brandImage();
            check( brand != null, "the cat-bot logo is available to settings and About" );
            check( brand.getWidth( null ) == 256 && brand.getHeight( null ) == 256,
                    "full-resolution 256px launcher artwork is available as the brand image" );
            check( !WindowSupport.icons().isEmpty() && WindowSupport.icons().get( 0 ) == brand,
                    "window branding uses the same source as Settings and About" );

            final SettingsNavigation nav = new SettingsNavigation();
            final JPanel general = new JPanel();
            final JPanel ai = new JPanel();
            nav.addPage( "general", "General", "App preferences", general );
            nav.addPage( "ai", "Chat & AI", "Providers and models", ai );

            check( nav.getPageCount() == 2, "both pages registered" );
            check( "general".equals( nav.getSelectedPage() ), "first page selected initially" );
            check( nav.getPageContent( "general" ) == general,
                    "original controls are hosted, not recreated" );
            final String[] notification = { null };
            nav.onPageSelected( key -> notification[0] = key );
            nav.selectPage( "ai" );
            check( "ai".equals( nav.getSelectedPage() ), "selection switches by stable key" );
            check( "ai".equals( notification[0] ), "pages can start lazy work when selected" );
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
            final JPanel legacyFill = new JPanel();
            legacyFill.setBackground( new Color( 188, 188, 190 ) );
            SettingsLook.styleTree( legacyFill );
            check( !legacyFill.isOpaque(),
                    "legacy colored layout panel no longer paints over the card" );
            existing.doClick();
            check( presses[0] == 1, "styling preserves the original click listener" );
            nav.restylePages();
            check( nav.getPageContent( "general" ) == general,
                    "theme refresh retains original page content" );

            // The legacy form has transparent panels inside scroll panes.
            // An opaque viewport painted NimROD's gray/cyan theme behind them.
            final JPanel transparentPage = new JPanel();
            transparentPage.setOpaque( false );
            final JScrollPane appearanceScroll = new JScrollPane( transparentPage );
            final JTabbedPane appearanceTabs = new JTabbedPane();
            appearanceTabs.addTab( "Display", appearanceScroll );
            nav.addPage( "appearance", "Appearance", "Mascot display", appearanceTabs );
            check( appearanceScroll.getViewport().isOpaque(),
                    "content viewport owns the card background" );
            check( SettingsLook.CARD.equals( appearanceScroll.getViewport().getBackground() ),
                    "light-theme viewport is replaced by the dark card color" );
            SwingUtilities.updateComponentTreeUI( nav );
            nav.restylePages();
            check( SettingsLook.CARD.equals( appearanceScroll.getViewport().getBackground() ),
                    "live theme refresh restores the viewport card color" );
            check( appearanceScroll.getViewport().isOpaque(),
                    "live theme refresh keeps the viewport opaque" );
            final JEditorPane themeHelp = new JEditorPane( "text/html", "" );
            themeHelp.setEditable( false );
            themeHelp.setBackground( Color.WHITE );
            SettingsLook.styleTree( themeHelp );
            check( themeHelp.isOpaque() && SettingsLook.CARD.equals( themeHelp.getBackground() ),
                    "the old white theme-help rectangle becomes a dark card" );
        } );
        System.out.println( "SettingsNavigationTest: " + checks + "/" + checks + " passed" );
    }
}

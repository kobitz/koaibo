package com.group_finity.mascot;

import com.group_finity.mascot.imagesetchooser.ImageSetChooser;
import com.group_finity.mascot.shop.ShopWindow;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/**
 * One place for choosing installed mascots, discovering new ones and importing
 * packages. The existing shop's validated download/import pipeline is embedded
 * rather than duplicated, and startup's legacy chooser remains available.
 */
public final class MascotLibraryWindow extends JFrame
{
    private static final Path IMAGE_ROOT = Paths.get( "img" );
    private final SettingsNavigation navigation = new SettingsNavigation(
            "M A S C O T   L I B R A R Y", "Find and manage your companions" );
    private final JPanel installedRows = new JPanel();
    private final JPanel discoverHost = new JPanel( new BorderLayout() );
    private final JLabel selectionStatus = new JLabel();
    private final Map<String, JCheckBox> installedChecks = new LinkedHashMap<>();
    private final Map<String, ImageIcon> previewCache = new LinkedHashMap<>();
    private final ExecutorService previewPool = Executors.newFixedThreadPool( 2, task ->
    {
        final Thread thread = new Thread( task, "library-preview" );
        thread.setDaemon( true );
        return thread;
    } );
    private ShopWindow shop;
    private boolean closed;

    public static void showLibrary( final JFrame owner, final boolean discover )
    {
        for( final java.awt.Window window : java.awt.Window.getWindows() )
        {
            if( window instanceof MascotLibraryWindow library && library.isDisplayable() )
            {
                library.setExtendedState( library.getExtendedState() & ~JFrame.ICONIFIED );
                library.setVisible( true );
                library.toFront();
                library.navigate( discover );
                return;
            }
        }
        final MascotLibraryWindow library = new MascotLibraryWindow( owner );
        library.setVisible( true );
        library.navigate( discover );
    }

    private MascotLibraryWindow( final JFrame owner )
    {
        super( "Mascot Library - koaibo" );
        setDefaultCloseOperation( DISPOSE_ON_CLOSE );
        setIconImages( WindowSupport.icons() );
        setContentPane( navigation );
        setMinimumSize( new Dimension( 760, 540 ) );
        setSize( 1000, 700 );
        setLocationRelativeTo( owner );

        navigation.addPage( "installed", "Installed",
                "Select the mascots you want on your desktop", installedPage() );
        navigation.addPage( "discover", "Discover & Import",
                "Browse mascots or install a downloaded ZIP", discoverHost );
        navigation.onPageSelected( page ->
        {
            if( "discover".equals( page ) ) ensureShop();
        } );
        addWindowListener( new java.awt.event.WindowAdapter()
        {
            @Override public void windowClosed( final java.awt.event.WindowEvent event )
            {
                closed = true;
                previewPool.shutdownNow();
                if( shop != null ) shop.shutdown();
            }
        } );
        refreshInstalled();
    }

    /** Called when another management window changed shared state (settings saved, selection applied). */
    void refreshFromOthers()
    {
        navigation.restylePages();
        refreshInstalled();
    }

    private void navigate( final boolean discover )
    {
        navigation.selectPage( discover ? "discover" : "installed" );
    }

    private void ensureShop()
    {
        if( shop != null ) return;
        shop = new ShopWindow( this::refreshInstalled );
        discoverHost.add( shop, BorderLayout.CENTER );
        SettingsLook.styleTree( shop );
        discoverHost.revalidate();
        discoverHost.repaint();
    }

    private JPanel installedPage()
    {
        final JPanel page = new JPanel( new BorderLayout( 0, 14 ) );
        page.setOpaque( false );
        installedRows.setLayout( new BoxLayout( installedRows, BoxLayout.Y_AXIS ) );
        installedRows.setOpaque( false );
        final JScrollPane scroll = new JScrollPane( installedRows,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER );
        scroll.getVerticalScrollBar().setUnitIncrement( 18 );
        page.add( scroll, BorderLayout.CENTER );

        final JPanel footer = new JPanel( new BorderLayout( 8, 12 ) );
        footer.setOpaque( false );
        selectionStatus.setForeground( SettingsLook.MUTED );
        footer.add( selectionStatus, BorderLayout.NORTH );
        final JPanel controls = new JPanel( new java.awt.FlowLayout( java.awt.FlowLayout.RIGHT, 8, 0 ) );
        controls.setOpaque( false );
        final JButton refresh = new JButton( "Refresh" );
        final JButton all = new JButton( "Select All" );
        final JButton none = new JButton( "Clear" );
        final JButton apply = new JButton( "Apply Selection" );
        refresh.addActionListener( e -> refreshInstalled() );
        all.addActionListener( e -> toggleAll( true ) );
        none.addActionListener( e -> toggleAll( false ) );
        apply.addActionListener( e -> applySelection() );
        SettingsLook.styleButton( refresh, false );
        SettingsLook.styleButton( all, false );
        SettingsLook.styleButton( none, false );
        SettingsLook.styleButton( apply, true );
        final JButton respawnAll = new JButton( "Respawn All" );
        SettingsLook.styleButton( respawnAll, false );
        respawnAll.addActionListener( e -> Main.getInstance().respawn(null) );
        controls.add( respawnAll );
        controls.add( refresh );
        controls.add( all );
        controls.add( none );
        controls.add( apply );
        footer.add( controls, BorderLayout.CENTER );
        page.add( footer, BorderLayout.SOUTH );
        return page;
    }

    /** Sorted visible folders; helper/sidekick sets deliberately stay hidden. */
    static List<String> discoverInstalled( final Path imageRoot )
    {
        if( !Files.isDirectory( imageRoot ) ) return List.of();
        try( final java.util.stream.Stream<Path> folders = Files.list( imageRoot ) )
        {
            return folders.filter( Files::isDirectory )
                    .map( folder -> folder.getFileName().toString() )
                    .filter( name -> !name.startsWith( "." ) && !name.equalsIgnoreCase( "unused" ) )
                    .filter( name -> !ImageSetChooser.isHidden( imageRoot, name ) )
                    .sorted( String.CASE_INSENSITIVE_ORDER )
                    .toList();
        }
        catch( final IOException ignored ) { return List.of(); }
    }

    private void refreshInstalled()
    {
        if( closed ) return;
        final Map<String, Boolean> previousChoices = new LinkedHashMap<>();
        installedChecks.forEach( ( name, check ) -> previousChoices.put( name, check.isSelected() ) );
        installedChecks.clear();
        installedRows.removeAll();
        final Set<String> active = new HashSet<>( Main.getInstance().getImageSets() );
        final Set<String> respawnable = Main.getInstance().respawnableSets();
        final List<String> installed = discoverInstalled( IMAGE_ROOT );
        for( final String name : installed )
        {
            final JCheckBox check = new JCheckBox();
            check.setSelected( previousChoices.getOrDefault( name, active.contains( name ) ) );
            check.addActionListener( e -> updateSelectionStatus() );
            installedChecks.put( name, check );
            installedRows.add( installedCard( name, check, active.contains( name ), respawnable.contains(name) ) );
            installedRows.add( Box.createVerticalStrut( 9 ) );
        }
        if( installed.isEmpty() )
        {
            final JLabel empty = new JLabel( "No mascots installed. Visit Discover & Import to find some." );
            empty.setForeground( SettingsLook.MUTED );
            empty.setBorder( BorderFactory.createEmptyBorder( 24, 12, 24, 12 ) );
            installedRows.add( empty );
        }
        installedRows.add( Box.createVerticalGlue() );
        installedRows.revalidate();
        installedRows.repaint();
        updateSelectionStatus();
    }

    private JPanel installedCard( final String name, final JCheckBox check, final boolean active, final boolean respawnable )
    {
        final JPanel card = new SettingsLook.Card( new BorderLayout( 13, 0 ) );
        card.setMaximumSize( new Dimension( Integer.MAX_VALUE, 112 ) );
        card.setPreferredSize( new Dimension( 380, 112 ) );
        check.setOpaque( false );
        check.setToolTipText( "Use " + name + " on the desktop" );
        card.add( check, BorderLayout.WEST );

        final JLabel image = new JLabel();
        image.setPreferredSize( new Dimension( 72, 72 ) );
        image.setHorizontalAlignment( JLabel.CENTER );
        final ImageIcon cached = previewCache.get( name );
        if( cached != null ) image.setIcon( cached );
        else loadPreview( name, image );
        final JPanel details = new JPanel( new BorderLayout( 0, 4 ) );
        details.setOpaque( false );
        final JLabel title = new JLabel( name );
        title.setFont( title.getFont().deriveFont( Font.BOLD, 16f ) );
        title.setForeground( SettingsLook.TEXT );
        final JLabel subtitle = new JLabel( active ? "Active on desktop" : "Installed - not active" );
        subtitle.setForeground( SettingsLook.MUTED );
        final JLabel folder = new JLabel( "img/" + name );
        folder.setForeground( SettingsLook.MUTED );
        final JPanel status = new JPanel();
        status.setOpaque( false );
        status.setLayout( new BoxLayout( status, BoxLayout.Y_AXIS ) );
        status.add( title );
        status.add( subtitle );
        status.add( folder );
        details.add( status, BorderLayout.CENTER );

        final JPanel center = new JPanel( new BorderLayout( 14, 0 ) );
        center.setOpaque( false );
        center.add( image, BorderLayout.WEST );
        center.add( details, BorderLayout.CENTER );
        card.add( center, BorderLayout.CENTER );

        final JButton call = new JButton( "Call Another" );
        call.setEnabled( active );
        call.setToolTipText( active ? "Create one more " + name : "Apply the selection to activate this mascot first" );
        call.addActionListener( e -> Main.getInstance().createMascot( name ) );
        SettingsLook.styleButton( call, false );
        final JButton respawn = new JButton( "Respawn" );
        SettingsLook.styleButton( respawn, false );
        respawn.setEnabled( respawnable );
        respawn.setToolTipText( "Reload " + name + " and restore its instances" );
        respawn.addActionListener( e -> Main.getInstance().respawn(name) );
        final JPanel actions = new JPanel( new java.awt.GridLayout( 2, 1, 0, 4 ) );
        actions.setOpaque( false );
        actions.add( call );
        actions.add( respawn );
        card.add( actions, BorderLayout.EAST );
        return card;
    }

    private void loadPreview( final String name, final JLabel label )
    {
        previewPool.execute( () ->
        {
            final Path source = IMAGE_ROOT.resolve( name ).resolve( "shime1.png" );
            if( !Files.isRegularFile( source ) ) return;
            try
            {
                final BufferedImage original = ImageIO.read( source.toFile() );
                if( original == null ) return;
                final double scale = Math.min( 1.0, Math.min( 72.0 / original.getWidth(), 72.0 / original.getHeight() ) );
                final int width = Math.max( 1, (int)Math.round( original.getWidth() * scale ) );
                final int height = Math.max( 1, (int)Math.round( original.getHeight() * scale ) );
                final BufferedImage thumb = new BufferedImage( width, height, BufferedImage.TYPE_INT_ARGB );
                final java.awt.Graphics2D g = thumb.createGraphics();
                try
                {
                    g.setRenderingHint( java.awt.RenderingHints.KEY_INTERPOLATION,
                            java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC );
                    g.drawImage( original, 0, 0, width, height, null );
                }
                finally { g.dispose(); original.flush(); }
                final ImageIcon icon = new ImageIcon( thumb );
                SwingUtilities.invokeLater( () ->
                {
                    if( closed ) return;
                    previewCache.put( name, icon );
                    if( label.isDisplayable() ) label.setIcon( icon );
                } );
            }
            catch( final IOException | RuntimeException ignored ) { }
        } );
    }

    private void toggleAll( final boolean selected )
    {
        installedChecks.values().forEach( check -> check.setSelected( selected ) );
        updateSelectionStatus();
    }

    private void updateSelectionStatus()
    {
        selectionStatus.setForeground( SettingsLook.MUTED );
        final long count = installedChecks.values().stream().filter( JCheckBox::isSelected ).count();
        selectionStatus.setText( count + " of " + installedChecks.size()
                + " selected  -  changes take effect when you choose Apply Selection" );
    }

    private void applySelection()
    {
        final List<String> selected = new ArrayList<>();
        installedChecks.forEach( ( name, check ) -> { if( check.isSelected() ) selected.add( name ); } );
        Main.getInstance().applyLibrarySelection( selected );
        refreshInstalled();
        ManagementWindows.refreshAll();
        selectionStatus.setForeground( SettingsLook.ACCENT );
        selectionStatus.setText( "Selection applied. " + selected.size() + " mascot sets requested." );
    }
}

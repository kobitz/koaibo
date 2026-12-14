package com.group_finity.mascot;

import com.group_finity.mascot.environment.ScreenLight;
import java.awt.AWTException;
import java.awt.Point;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.JCheckBoxMenuItem;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.image.ImagePairs;
import com.group_finity.mascot.config.SavedMascotData;
import com.group_finity.mascot.imagesetchooser.ImageSetChooser;
import com.group_finity.mascot.sound.Sounds;
import com.joconner.i18n.Utf8ResourceBundleControl;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.ResourceBundle;
import javax.swing.JDialog;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.UIManager;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

/**
 * Program entry point.
 *
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public class Main
{
    private static final Logger log = Logger.getLogger( Main.class.getName() );

    /** Ubuntu Regular loaded once at class init; used for all Swing menus and the tooltip. */
    public static final java.awt.Font UBUNTU_R = loadFont( "/Ubuntu-R.ttf" );
    /** Ubuntu Bold loaded once at class init; default bubble font. */
    public static final java.awt.Font UBUNTU_B = loadFont( "/Ubuntu-B.ttf" );

    private static java.awt.Font loadFont( final String resource )
    {
        try ( InputStream is = Main.class.getResourceAsStream( resource ) )
        {
            if( is != null )
                return java.awt.Font.createFont( java.awt.Font.TRUETYPE_FONT, is );
        }
        catch( Exception e )
        {
            // fall through to system fallback
        }
        return new java.awt.Font( java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 12 );
    }
    static
    {
        try
        {
            final java.io.InputStream logCfg = Main.class.getResourceAsStream( "/logging.properties" );
            if( logCfg != null )
                LogManager.getLogManager( ).readConfiguration( logCfg );
        }
        catch( final SecurityException e )
        {
            e.printStackTrace( );
        }
        catch( final IOException e )
        {
            e.printStackTrace( );
        }
        catch( OutOfMemoryError err )
        {
            showMemoryError( err );
        }
    }
    /**
     * Frees image memory, resets the scaling setting to its default (a too-high scale is a common cause),
     * tells the user how much memory Shimeji actually has, and exits.
     */
    public static void showMemoryError( final OutOfMemoryError err )
    {
        String memory = "unknown";
        try
        {
            ImagePairs.clear( );
            getInstance( ).getProperties( ).setProperty( "Scaling", "1.0" );
            getInstance( ).updateConfigFile( );
            memory = String.format( "%.2f MB", java.lang.management.ManagementFactory.getMemoryMXBean( ).getHeapMemoryUsage( ).getMax( ) / 1048576.0 );
        }
        catch( Throwable ignored )
        {
            // already out of memory; carry on and show the dialog
        }
        log.log( Level.SEVERE, "Out of Memory Exception.  There are probably too many "
                + "mascots in the image folder, or a scaling value set too high "
                + "for your computer to handle.  Select fewer image sets or move some "
                + "to the img/unused folder and try again.  Your scaling setting has "
                + "been reset to default.  Memory currently available to koaibo: " + memory, err );
        Main.showError( "Out of Memory.  There are probably too many \n"
                + "mascots in the image folder, or a scaling \n"
                + "value set too high for your computer to handle.\n\n"
                + "Select fewer image sets or move some to the \n"
                + "img/unused folder and try again. Your scaling \n"
                + "setting has been reset to default.\n\n"
                + "Memory currently available to koaibo: " + memory );
        System.exit( 0 );
    }

    private final Manager manager = new Manager( );
    private volatile boolean savedInstancesReady;
    private volatile boolean preservingSavedInstances=true;
    private ArrayList<String> imageSets = new ArrayList<String>( );
    private ConcurrentHashMap<String, Configuration> configurations = new ConcurrentHashMap<String, Configuration>( );
    private ConcurrentHashMap<String, ArrayList<String>> childImageSets = new ConcurrentHashMap<String, ArrayList<String>>( );
    // BornMascot creates a new instance; only TransformMascot links alternate forms.
    private final ConcurrentHashMap<String, java.util.List<String>> transformImageSets = new ConcurrentHashMap<>();
    private static Main instance = new Main( );
    private Properties properties = new Properties( );
    private final Object savedInstancesLock = new Object();
    private volatile boolean hasStoredCaptures;

    boolean hasStoredCaptures() { return hasStoredCaptures; }
    private final Platform platform = "64".equals(System.getProperty("sun.arch.data.model")) ? Platform.x86_64 : Platform.x86;
    private ResourceBundle languageBundle;
    
    private JDialog form;
    
    public static Main getInstance( )
    {
        return instance;
    }
    private static JFrame frame = java.awt.GraphicsEnvironment.isHeadless() ? null : new javax.swing.JFrame( );

    public static void showError( String message )
    {
        javax.swing.SwingUtilities.invokeLater( () ->
            JOptionPane.showMessageDialog( frame, message, "Error", JOptionPane.ERROR_MESSAGE ) );
    }
    
    public static void showError( String message, Throwable exception )
    {
        do
        {
            if( exception.getClass( ).getName( ).startsWith( "com.group_finity.mascot.exception" ) )
                message += "\n" + exception.getMessage( );
            else if( exception instanceof org.xml.sax.SAXParseException )
                message += "\n" + "Line " + ((org.xml.sax.SAXParseException)exception).getLineNumber( ) + ": " + exception.getMessage( );
            else
                message += "\n" + exception.toString( );
            exception = exception.getCause( );
        }
        while( exception != null );
        Main.showError( message + "\n" + instance.languageBundle.getString( "SeeLogForDetails" ) );
    }

    public static void main( final String[] args )
    {
        try
        {
            getInstance( ).run( );
        }
        catch( OutOfMemoryError err )
        {
            showMemoryError( err );
        }
    }

    public void run( )
    {
        // Outrank the local inference processes in the Windows scheduler so the
        // 40ms tick loop stays smooth during Ollama/Whisper generation bursts.
        com.group_finity.mascot.environment.ProcessPriorityUtil.raiseSelfAboveNormal( );

        // Begin capturing the console/log stream for 2B's on-screen system readout.
        // Installed early so startup lines are caught; idempotent.
        com.group_finity.mascot.assistant.ConsoleTap.install( );

        // load properties
        properties = new Properties( );
        FileInputStream input;
        try
        {
            input = new FileInputStream( Paths.get( "conf", "settings.properties" ).toString( ) );
            properties.load( input );
        }
        catch( FileNotFoundException ex )
        {
        }
        catch( IOException ex )
        {
        }

        ScreenLight.setCaptureMode(properties.getProperty(ScreenLight.CAPTURE_KEY));

        // Use the same palette for modern windows and remaining standard dialogs.
        SettingsLook.applyPalette( AppearancePalettes.active( properties ) );

        // load languages
        try   
        {
            ResourceBundle.Control utf8Control = new Utf8ResourceBundleControl( false );
            languageBundle = ResourceBundle.getBundle( "language", Locale.forLanguageTag( properties.getProperty( "Language", "en-GB" ) ), utf8Control );
        }
        catch( Exception ex )
        {
            Main.showError( "The default language file could not be loaded. Ensure that you have the latest language.properties in your conf directory." );
            exit( );
        }
        
        // Install the built-in Swing look and feel. MenuDPI and the Ubuntu font
        // remain supported; the obsolete legacy theme.properties is not read.
        try
        {
            if( !properties.containsKey( "MenuDPI" ) )
            {
                properties.setProperty( "MenuDPI", Math.max( java.awt.Toolkit.getDefaultToolkit( ).getScreenResolution( ), 96 ) + "" );
                updateConfigFile( );
            }
            float menuScaling = Float.parseFloat( properties.getProperty( "MenuDPI", "96" ) ) / 96;
            java.awt.Font font = UBUNTU_R.deriveFont( java.awt.Font.PLAIN, 12f * menuScaling );
            AppLookAndFeel.install( font );
        }
        catch( Exception ex )
        {
            try
            {
                UIManager.setLookAndFeel( UIManager.getCrossPlatformLookAndFeelClassName( ) );
            }
            catch( Exception ex1 )
            {
                log.log( Level.SEVERE, "Look & Feel unsupported.", ex1 );
                exit( );
            }
        }
        
        // Get the image sets to use
        if( !Boolean.parseBoolean( properties.getProperty( "AlwaysShowShimejiChooser", "false" ) ) )
        {
            for( String set : properties.getProperty( "ActiveShimeji", "" ).split( "/" ) )
                if( !set.trim( ).isEmpty( ) )
                    imageSets.add( set.trim( ) );
        }
        do
        {
            if( imageSets.isEmpty( ) )
            {
                imageSets = new ImageSetChooser( frame, true ).display( );
                if( imageSets == null )
                    exit( );
            }

            // Load shimejis
            for( int index = 0; index < imageSets.size( ); index++ )
            {
                if( loadConfiguration( imageSets.get( index ) ) == false )
                {
                    // failed validation
                    configurations.remove( imageSets.get( index ) );
                    imageSets.remove( imageSets.get( index ) );
                    index--;
                }
            }
        }
        while( imageSets.isEmpty( ) );

        // Create the tray icon
        createTrayIcon( );
        
        // Show pack information before restoring saved instances and default spawns.
        for( String imageSet : imageSets )
        {
            String informationAlreadySeen = properties.getProperty( "InformationDismissed", "" );
            if( ( configurations.get( imageSet ).containsInformationKey( "SplashImage" ) || configurations.get( imageSet ).containsInformationKey( "SplashImages" ) ) &&
                ( Boolean.parseBoolean( properties.getProperty( "AlwaysShowInformationScreen", "false" ) ) ||
                  !informationAlreadySeen.contains( imageSet ) ) )
            {
                InformationWindow info = new InformationWindow( );
                info.init( imageSet, configurations.get( imageSet ) );
                info.display( );
                setMascotInformationDismissed( imageSet );
                updateConfigFile( );
            }
        }

        restoreSavedInstances();
        savedInstancesReady=true;
        preservingSavedInstances=false;
        updateConfigFile();
        getManager( ).start( );
        HotkeyManager.getInstance( ).init( getManager( ) );
        // Start the video area HTTP server so browser extensions can
        // register live video player rects as synthetic Shimeji windows.
        com.group_finity.mascot.VideoAreaServer.start( getProperties( ).getProperty( "VideoAreaAllowedHosts", "" ) );
    }

    public synchronized boolean loadConfiguration( final String imageSet )
    {
        return loadConfiguration(imageSet, true);
    }

    private boolean loadConfiguration( final String imageSet, final boolean reportFailure )
    {
        transformImageSets.remove(imageSet);
        try
        {
            // ── Actions ───────────────────────────────────────────────────────
            // Original override logic: per-image-set file replaces global if present.
            Path filePath = Paths.get( ".", "conf" );
            Path actionsPath = filePath.resolve( "actions.xml" );
            if( filePath.resolve( "\u52D5\u4F5C.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u52D5\u4F5C.xml" );

            filePath = Paths.get( ".", "conf", imageSet );
            if( filePath.resolve( "actions.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "actions.xml" );
            else if( filePath.resolve( "\u52D5\u4F5C.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u52D5\u4F5C.xml" );
            else if( filePath.resolve( "\u00D5\u00EF\u00F2\u00F5\u00A2\u00A3.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00D5\u00EF\u00F2\u00F5\u00A2\u00A3.xml" );
            else if( filePath.resolve( "\u00A6-\u00BA@.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00A6-\u00BA@.xml" );
            else if( filePath.resolve( "\u00F4\u00AB\u00EC\u00FD.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00F4\u00AB\u00EC\u00FD.xml" );
            else if( filePath.resolve( "one.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "one.xml" );
            else if( filePath.resolve( "1.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "1.xml" );

            filePath = Paths.get( ".", "img", imageSet, "conf" );
            if( filePath.resolve( "actions.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "actions.xml" );
            else if( filePath.resolve( "\u52D5\u4F5C.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u52D5\u4F5C.xml" );
            else if( filePath.resolve( "\u00D5\u00EF\u00F2\u00F5\u00A2\u00A3.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00D5\u00EF\u00F2\u00F5\u00A2\u00A3.xml" );
            else if( filePath.resolve( "\u00A6-\u00BA@.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00A6-\u00BA@.xml" );
            else if( filePath.resolve( "\u00F4\u00AB\u00EC\u00FD.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "\u00F4\u00AB\u00EC\u00FD.xml" );
            else if( filePath.resolve( "one.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "one.xml" );
            else if( filePath.resolve( "1.xml" ).toFile( ).exists( ) )
                actionsPath = filePath.resolve( "1.xml" );

            log.log( Level.INFO, imageSet + " Read Action File ({0})", actionsPath );
            final Document actions = DocumentBuilderFactory.newInstance( ).newDocumentBuilder( ).parse( new FileInputStream( actionsPath.toFile( ) ) );
            Configuration configuration = new Configuration( );
            configuration.load( new Entry( actions.getDocumentElement( ) ), imageSet );

            // ── Behaviors ─────────────────────────────────────────────────────
            filePath = Paths.get( ".", "conf" );
            Path behaviorsPath = filePath.resolve( "behaviors.xml" );
            if( filePath.resolve( "\u884C\u52D5.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u884C\u52D5.xml" );

            filePath = Paths.get( ".", "conf", imageSet );
            if( filePath.resolve( "behaviors.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "behaviors.xml" );
            else if( filePath.resolve( "behavior.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "behavior.xml" );
            else if( filePath.resolve( "\u884C\u52D5.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u884C\u52D5.xml" );
            else if( filePath.resolve( "\u00DE\u00ED\u00EE\u00D5\u00EF\u00F2.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00DE\u00ED\u00EE\u00D5\u00EF\u00F2.xml" );
            else if( filePath.resolve( "\u00AA\u00B5\u00A6-.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00AA\u00B5\u00A6-.xml" );
            else if( filePath.resolve( "\u00ECs\u00F4\u00AB.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00ECs\u00F4\u00AB.xml" );
            else if( filePath.resolve( "two.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "two.xml" );
            else if( filePath.resolve( "2.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "2.xml" );

            filePath = Paths.get( ".", "img", imageSet, "conf" );
            if( filePath.resolve( "behaviors.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "behaviors.xml" );
            else if( filePath.resolve( "behavior.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "behavior.xml" );
            else if( filePath.resolve( "\u884C\u52D5.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u884C\u52D5.xml" );
            else if( filePath.resolve( "\u00DE\u00ED\u00EE\u00D5\u00EF\u00F2.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00DE\u00ED\u00EE\u00D5\u00EF\u00F2.xml" );
            else if( filePath.resolve( "\u00AA\u00B5\u00A6-.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00AA\u00B5\u00A6-.xml" );
            else if( filePath.resolve( "\u00ECs\u00F4\u00AB.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "\u00ECs\u00F4\u00AB.xml" );
            else if( filePath.resolve( "two.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "two.xml" );
            else if( filePath.resolve( "2.xml" ).toFile( ).exists( ) )
                behaviorsPath = filePath.resolve( "2.xml" );

            log.log( Level.INFO, imageSet + " Read Behavior File ({0})", behaviorsPath );
            final Document behaviors = DocumentBuilderFactory.newInstance( ).newDocumentBuilder( ).parse( new FileInputStream( behaviorsPath.toFile( ) ) );
            configuration.load( new Entry( behaviors.getDocumentElement( ) ), imageSet );
            if( "moves".equals( imageSet ) )
                for( final Document generated : MoveCatalog.shippedDocuments( ) )
                    configuration.load( new Entry( generated.getDocumentElement( ) ), imageSet );

            // ── Info ──────────────────────────────────────────────────────────
            filePath = Paths.get( ".", "conf" );
            Path infoPath = filePath.resolve( "info.xml" );
            filePath = Paths.get( ".", "conf", imageSet );
            if( filePath.resolve( "info.xml" ).toFile( ).exists( ) )
                infoPath = filePath.resolve( "info.xml" );
            filePath = Paths.get( ".", "img", imageSet, "conf" );
            if( filePath.resolve( "info.xml" ).toFile( ).exists( ) )
                infoPath = filePath.resolve( "info.xml" );

            if( infoPath.toFile( ).exists( ) )
            {
                log.log( Level.INFO, imageSet + " Read Information File ({0})", infoPath );
                final Document information = DocumentBuilderFactory.newInstance( ).newDocumentBuilder( ).parse( new FileInputStream( infoPath.toFile( ) ) );
                configuration.load( new Entry( information.getDocumentElement( ) ), imageSet );
            }

            configuration.validate( );
            configurations.put( imageSet, configuration );
            if (Capsule.supported(configuration)) SavedMascotData.enableByDefault(properties, imageSet);
            
            ArrayList<String> childMascots = new ArrayList<String>( );
            ArrayList<String> transformMascots = new ArrayList<String>( );
            
            // born mascot bit goes here...
            for( final Entry list : new Entry( actions.getDocumentElement( ) ).selectChildren( "ActionList" ) )
            {
                for( final Entry node : list.selectChildren( "Action" ) )
                {
                    if( node.getAttributes( ).containsKey( "BornMascot" ) )
                    {
                        String set = node.getAttribute( "BornMascot" );
                        if( !childMascots.contains( set ) )
                            childMascots.add( set );
                        if( !configurations.containsKey( set ) )
                            loadConfiguration( set, reportFailure );
                    }
                    if( node.getAttributes( ).containsKey( "TransformMascot" ) )
                    {
                        String set = node.getAttribute( "TransformMascot" );
                        if( !transformMascots.contains( set ) ) transformMascots.add( set );
                        if( !childMascots.contains( set ) )
                            childMascots.add( set );
                        if( !configurations.containsKey( set ) )
                            loadConfiguration( set, reportFailure );
                    }
                }
            }
            
            childImageSets.put( imageSet, childMascots );
            transformImageSets.put(imageSet,java.util.List.copyOf(transformMascots));

            return true;
        }
        catch( final Exception e )
        {
            log.log(reportFailure ? Level.SEVERE : Level.FINE, "Failed to load configuration for " + imageSet, e);
            if (reportFailure) Main.showError(languageBundle.getString("FailedLoadConfigErrorMessage"), e);
        }
        
        return false;
    }

    /**
     * Create a tray icon.
     *
     * @ Throws AWTException
     * @ Throws IOException
     */
    private void createTrayIcon( )
    {
        log.log( Level.INFO, "create a tray icon" );
        
        // get the tray icon image
        BufferedImage image = null;
        try
        {
            image = ImageIO.read( Paths.get( ".", "img", "icon.png" ).toFile( ) );
        }
        catch( final Exception e )
        {
            log.log( Level.SEVERE, "Failed to create tray icon", e );
            Main.showError( languageBundle.getString( "FailedDisplaySystemTrayErrorMessage" ), e );
        }
        finally
        {
            if( image == null )
                image = new BufferedImage( 16, 16, BufferedImage.TYPE_INT_RGB );
        }

        try
        {
            // Create the tray icon
            String caption = properties.getProperty( "ShimejiEENameOverride", "" ).trim( );
            if( caption.isEmpty( ) )
                caption = languageBundle.getString( "ShimejiEE" );
            final TrayIcon icon = new TrayIcon( image, caption );
            
            // attach menu
            icon.addMouseListener( new MouseListener( )
            {
                @Override
                public void mouseClicked( MouseEvent event )
                {
                }

                @Override
                public void mousePressed( MouseEvent e )
                {
                }

                @Override
                public void mouseReleased( MouseEvent event )
                {
                    if( event.isPopupTrigger( ) )
                    {
                        // close the form if it's open
                        if( form != null )
                            form.dispose( );
                        
                        // create the form and border
                        form = new JDialog( frame, false );
                        form.setUndecorated( true );
                        form.setResizable( false );
                        final JDialog trayMenu = form;
                        final JPanel panel = new JPanel( );
                        panel.setBackground( SettingsLook.RAIL );
                        panel.setBorder( MenuStyle.trayBorder() );
                        form.getContentPane().setBackground( SettingsLook.RAIL );
                        form.add( panel );
                        // A context menu should disappear on outside clicks, just like a
                        // native popup. Defer the focus check so the two nested menus can
                        // temporarily hold the mouse without dismissing their parent.
                        trayMenu.addWindowFocusListener( new WindowAdapter()
                        {
                            @Override public void windowLostFocus( final WindowEvent e )
                            {
                                final javax.swing.Timer dismiss = new javax.swing.Timer( 120, null );
                                dismiss.addActionListener( timerEvent ->
                                {
                                    if( !trayMenu.isDisplayable() || trayMenu.isFocused() )
                                    {
                                        dismiss.stop();
                                        return;
                                    }
                                    // A nested menu may have focus temporarily. Close
                                    // once that menu finishes unless focus returned.
                                    if( MenuSelectionManager.defaultManager().getSelectedPath().length > 0 ) return;
                                    dismiss.stop();
                                    trayMenu.dispose();
                                } );
                                dismiss.setDelay( 250 );
                                dismiss.start();
                            }
                        } );
                        trayMenu.getRootPane().registerKeyboardAction( escapeEvent -> trayMenu.dispose(),
                                KeyStroke.getKeyStroke( java.awt.event.KeyEvent.VK_ESCAPE, 0 ),
                                JComponent.WHEN_IN_FOCUSED_WINDOW );
        
                        // buttons and action handling
                        JButton btnCallShimeji = new JButton( languageBundle.getString( "CallShimeji" ) );
                        btnCallShimeji.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent event )
                            {
                                createMascot( );
                                form.dispose( );
                            }
                        } );
                        
                        JButton btnReduceToOne = new JButton( languageBundle.getString( "ReduceToOne" ) );
                        btnReduceToOne.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent event )
                            {
                                getManager( ).remainOne( );
                                form.dispose( );
                            }
                        } );
                        
                        JButton btnRestoreWindows = new JButton( languageBundle.getString( "RestoreWindows" ) );
                        btnRestoreWindows.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent event )
                            {
                                NativeFactory.getInstance( ).getEnvironment( ).restoreIE( );
                                form.dispose( );
                            }
                        } );
                        
                        final JButton btnAllowedBehaviours = new JButton( languageBundle.getString( "AllowedBehaviours" ) );
                        btnAllowedBehaviours.addMouseListener( new MouseListener( )
                        {
                            @Override
                            public void mouseClicked( MouseEvent e )
                            {
                            }

                            @Override
                            public void mousePressed( MouseEvent e )
                            {
                            }

                            @Override
                            public void mouseReleased( MouseEvent e )
                            {
                                btnAllowedBehaviours.setEnabled( true );
                            }

                            @Override
                            public void mouseEntered( MouseEvent e )
                            {
                            }

                            @Override
                            public void mouseExited( MouseEvent e )
                            {
                            }
                        } );
                        btnAllowedBehaviours.addActionListener( new ActionListener( )
                        {
                            @Override
                            public void actionPerformed( final ActionEvent event )
                            {
                                // "Disable Breeding" menu item
                                final JCheckBoxMenuItem breedingMenu = new JCheckBoxMenuItem( languageBundle.getString( "BreedingCloning" ), Boolean.parseBoolean( properties.getProperty( "Breeding", "true" ) ) );
                                breedingMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        breedingMenu.setState( toggleBooleanSetting( "Breeding", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );
                                
                                // "Disable Breeding Transient" menu item
                                final JCheckBoxMenuItem transientMenu = new JCheckBoxMenuItem( languageBundle.getString( "BreedingTransient" ), Boolean.parseBoolean( properties.getProperty( "Transients", "true" ) ) );
                                transientMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        transientMenu.setState( toggleBooleanSetting( "Transients", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );
                                
                                // "Disable Transformations" menu item
                                final JCheckBoxMenuItem transformationMenu = new JCheckBoxMenuItem( languageBundle.getString( "Transformation" ), Boolean.parseBoolean( properties.getProperty( "Transformation", "true" ) ) );
                                transformationMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        transformationMenu.setState( toggleBooleanSetting( "Transformation", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Throwing Windows" menu item
                                final JCheckBoxMenuItem throwingMenu = new JCheckBoxMenuItem( languageBundle.getString( "ThrowingWindows" ), Boolean.parseBoolean( properties.getProperty( "Throwing", "true" ) ) );
                                throwingMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        throwingMenu.setState( toggleBooleanSetting( "Throwing", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Mute Sounds" menu item
                                final JCheckBoxMenuItem soundsMenu = new JCheckBoxMenuItem( languageBundle.getString( "SoundEffects" ), Boolean.parseBoolean( properties.getProperty( "Sounds", "true" ) ) );
                                soundsMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        boolean result = toggleBooleanSetting( "Sounds", true );
                                        soundsMenu.setState( result );
                                        Sounds.setMuted( !result );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Multiscreen" menu item
                                final JCheckBoxMenuItem multiscreenMenu = new JCheckBoxMenuItem( languageBundle.getString( "Multiscreen" ), Boolean.parseBoolean( properties.getProperty( "Multiscreen", "true" ) ) );
                                multiscreenMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        multiscreenMenu.setState( toggleBooleanSetting( "Multiscreen", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Screen Loop" menu item
                                final JCheckBoxMenuItem screenLoopMenu = new JCheckBoxMenuItem( languageBundle.getString( "ScreenLoop" ), Boolean.parseBoolean( properties.getProperty( "ScreenLoop", "false" ) ) );
                                screenLoopMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        screenLoopMenu.setState( toggleBooleanSetting( "ScreenLoop", false ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Floor Collision" menu item
                                final JCheckBoxMenuItem floorCollisionMenu = new JCheckBoxMenuItem( "Floor Collision", Boolean.parseBoolean( properties.getProperty( "FloorCollision", "true" ) ) );
                                floorCollisionMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        floorCollisionMenu.setState( toggleBooleanSetting( "FloorCollision", true ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Mascot Collision" menu item
                                final JCheckBoxMenuItem collisionMenu = new JCheckBoxMenuItem( getLanguageString( "MascotCollision", "Mascot Collision" ), Boolean.parseBoolean( properties.getProperty( "Collision", "false" ) ) );
                                collisionMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        collisionMenu.setState( toggleBooleanSetting( "Collision", false ) );
                                        // "Toggle for all": drop per-image-set overrides so every mascot follows this
                                        properties.keySet( ).removeIf( k -> String.valueOf( k ).startsWith( "Collision.imageset." ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Agent Tools" menu item (off by default; takes effect immediately)
                                final JCheckBoxMenuItem agentMenu = new JCheckBoxMenuItem( getLanguageString( "AgentTools", "Agent Tools" ), Boolean.parseBoolean( properties.getProperty( "AgentEnabled", "false" ) ) );
                                agentMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        final boolean on = toggleBooleanSetting( "AgentEnabled", false );
                                        agentMenu.setState( on );
                                        if( on ) com.group_finity.mascot.assistant.AgentPolicy.resume( );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Ambient Lighting": mascots are lit by the colour of the screen they stand on (off by default)
                                final JCheckBoxMenuItem lightingMenu = new JCheckBoxMenuItem( getLanguageString( "AmbientLighting", "Ambient Lighting" ), Boolean.parseBoolean( properties.getProperty( "AmbientLighting", "false" ) ) );
                                lightingMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        lightingMenu.setState( toggleBooleanSetting( "AmbientLighting", false ) );
                                        // "Toggle for all": drop per-image-set overrides so every mascot follows this
                                        properties.keySet( ).removeIf( k -> String.valueOf( k ).startsWith( "AmbientLighting.imageset." ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                // "Weather (online)" menu item (off by default: it is the one feature that contacts outside services)
                                final JCheckBoxMenuItem weatherMenu = new JCheckBoxMenuItem( getLanguageString( "WeatherOnline", "Weather (online)" ), Boolean.parseBoolean( properties.getProperty( "WeatherEnabled", "false" ) ) );
                                weatherMenu.addItemListener( new ItemListener( )
                                {
                                    public void itemStateChanged( final ItemEvent e )
                                    {
                                        weatherMenu.setState( toggleBooleanSetting( "WeatherEnabled", false ) );
                                        updateConfigFile( );
                                        btnAllowedBehaviours.setEnabled( true );
                                    }
                                } );

                                JPopupMenu behaviourPopup = new JPopupMenu( );
                                behaviourPopup.add( breedingMenu );
                                behaviourPopup.add( transientMenu );
                                behaviourPopup.add( transformationMenu );
                                behaviourPopup.add( throwingMenu );
                                behaviourPopup.add( soundsMenu );
                                behaviourPopup.add( multiscreenMenu );
                                behaviourPopup.add( screenLoopMenu );
                                behaviourPopup.add( floorCollisionMenu );
                                behaviourPopup.add( collisionMenu );
                                behaviourPopup.addSeparator( );
                                behaviourPopup.add( lightingMenu );
                                behaviourPopup.add( agentMenu );
                                behaviourPopup.add( weatherMenu );
                                behaviourPopup.addPopupMenuListener( new PopupMenuListener( )
                                {
                                    @Override
                                    public void popupMenuWillBecomeVisible( PopupMenuEvent e )
                                    {
                                    }

                                    @Override
                                    public void popupMenuWillBecomeInvisible( PopupMenuEvent e )
                                    {
                                        if( panel.getMousePosition( ) != null )
                                        {
                                            btnAllowedBehaviours.setEnabled( !( panel.getMousePosition( ).x > btnAllowedBehaviours.getX( ) && 
                                                panel.getMousePosition( ).x < btnAllowedBehaviours.getX( ) + btnAllowedBehaviours.getWidth( ) &&
                                                panel.getMousePosition( ).y > btnAllowedBehaviours.getY( ) && 
                                                panel.getMousePosition( ).y < btnAllowedBehaviours.getY( ) + btnAllowedBehaviours.getHeight( ) ) );
                                        }
                                        else
                                        {
                                            btnAllowedBehaviours.setEnabled( true );
                                        }
                                    }

                                    @Override
                                    public void popupMenuCanceled( PopupMenuEvent e )
                                    {
                                    }
                                } );
                                MenuStyle.popup( behaviourPopup );
                                behaviourPopup.show( btnAllowedBehaviours, 0, btnAllowedBehaviours.getHeight( ) );
                                btnAllowedBehaviours.requestFocusInWindow( );
                            }
                        } );
                        
                        final JButton btnLibrary = new JButton( getLanguageString( "MascotLibrary", "Mascot Library..." ) );
                        btnLibrary.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent event )
                            {
                                form.dispose( );
                                if( focusSettingsOrChooser( ) )
                                    return;
                                MascotLibraryWindow.showLibrary( frame, false );
                            }
                        } );
                        
                        final JButton btnSettings = new JButton( languageBundle.getString( "Settings" ) );
                        btnSettings.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent event )
                            {
                                form.dispose( );
                                openSettings( frame );
                            }
                        } );
                        
                        final JButton btnLanguage = new JButton( languageBundle.getString( "Language" ) );
                        btnLanguage.addMouseListener( new MouseListener( )
                        {
                            @Override
                            public void mouseClicked( MouseEvent e )
                            {
                            }

                            @Override
                            public void mousePressed( MouseEvent e )
                            {
                            }

                            @Override
                            public void mouseReleased( MouseEvent e )
                            {
                                btnLanguage.setEnabled( true );
                            }

                            @Override
                            public void mouseEntered( MouseEvent e )
                            {
                            }

                            @Override
                            public void mouseExited( MouseEvent e )
                            {
                            }
                        } );
                        btnLanguage.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent e )
                            {
                                // English menu item
                                final JMenuItem englishMenu = new JMenuItem( "English" );
                                englishMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "en-GB" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Arabic menu item
                                final JMenuItem arabicMenu = new JMenuItem( "\u0639\u0631\u0628\u064A" );
                                arabicMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ar-SA" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Catalan menu item
                                final JMenuItem catalanMenu = new JMenuItem( "Catal\u00E0" );
                                catalanMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ca-ES" );
                                        updateConfigFile( );
                                    }
                                } );

                                // German menu item
                                final JMenuItem germanMenu = new JMenuItem( "Deutsch" );
                                germanMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "de-DE" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Spanish menu item
                                final JMenuItem spanishMenu = new JMenuItem( "Espa\u00F1ol" );
                                spanishMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "es-ES" );
                                        updateConfigFile( );
                                    }
                                } );

                                // French menu item
                                final JMenuItem frenchMenu = new JMenuItem( "Fran\u00E7ais" );
                                frenchMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "fr-FR" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Croatian menu item
                                final JMenuItem croatianMenu = new JMenuItem( "Hrvatski" );
                                croatianMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "hr-HR" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Italian menu item
                                final JMenuItem italianMenu = new JMenuItem( "Italiano" );
                                italianMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "it-IT" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Dutch menu item
                                final JMenuItem dutchMenu = new JMenuItem( "Nederlands" );
                                dutchMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "nl-NL" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Polish menu item
                                final JMenuItem polishMenu = new JMenuItem( "Polski" );
                                polishMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "pl-PL" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Brazilian Portuguese menu item
                                final JMenuItem brazilianPortugueseMenu = new JMenuItem( "Portugu\u00eas Brasileiro" );
                                brazilianPortugueseMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "pt-BR" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Portuguese menu item
                                final JMenuItem portugueseMenu = new JMenuItem( "Portugu\u00eas" );
                                portugueseMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "pt-PT" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Russian menu item
                                final JMenuItem russianMenu = new JMenuItem( "\u0440\u0443\u0301\u0441\u0441\u043a\u0438\u0439 \u044f\u0437\u044b\u0301\u043a" );
                                russianMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ru-RU" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Romanian menu item
                                final JMenuItem romanianMenu = new JMenuItem( "Rom\u00e2n\u0103" );
                                romanianMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ro-RO" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Srpski menu item
                                final JMenuItem serbianMenu = new JMenuItem( "Srpski" );
                                serbianMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "sr-RS" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Finnish menu item
                                final JMenuItem finnishMenu = new JMenuItem( "Suomi" );
                                finnishMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "fi-FI" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Vietnamese menu item
                                final JMenuItem vietnameseMenu = new JMenuItem( "ti\u1ebfng Vi\u1ec7t" );
                                vietnameseMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "vi-VN" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Chinese menu item
                                final JMenuItem chineseMenu = new JMenuItem( "\u7b80\u4f53\u4e2d\u6587" );
                                chineseMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "zh-CN" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Chinese (Traditional) menu item
                                final JMenuItem chineseTraditionalMenu = new JMenuItem( "\u7E41\u9AD4\u4E2D\u6587" );
                                chineseTraditionalMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "zh-TW" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Korean menu item
                                final JMenuItem koreanMenu = new JMenuItem( "\ud55c\uad6d\uc5b4" );
                                koreanMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ko-KR" );
                                        updateConfigFile( );
                                    }
                                } );

                                // Japanese menu item
                                final JMenuItem japaneseMenu = new JMenuItem( "\u65E5\u672C\u8A9E" );
                                japaneseMenu.addActionListener( new ActionListener( )
                                {
                                    public void actionPerformed( final ActionEvent e )
                                    {
                                        form.dispose( );
                                        updateLanguage( "ja-JP" );
                                        updateConfigFile( );
                                    }
                                } );
                                
                                JPopupMenu languagePopup = new JPopupMenu( );
                                languagePopup.add( englishMenu );
                                languagePopup.addSeparator( );
                                languagePopup.add( arabicMenu );
                                languagePopup.add( catalanMenu );
                                languagePopup.add( germanMenu );
                                languagePopup.add( spanishMenu );
                                languagePopup.add( frenchMenu );
                                languagePopup.add( croatianMenu );
                                languagePopup.add( italianMenu );
                                languagePopup.add( dutchMenu );
                                languagePopup.add( polishMenu );
                                languagePopup.add( portugueseMenu );
                                languagePopup.add( brazilianPortugueseMenu );
                                languagePopup.add( russianMenu );
                                languagePopup.add( romanianMenu );
                                languagePopup.add( serbianMenu );
                                languagePopup.add( finnishMenu );
                                languagePopup.add( vietnameseMenu );
                                languagePopup.add( chineseMenu );
                                languagePopup.add( chineseTraditionalMenu );
                                languagePopup.add( koreanMenu );
                                languagePopup.add( japaneseMenu );
                                languagePopup.addPopupMenuListener( new PopupMenuListener( )
                                {
                                    @Override
                                    public void popupMenuWillBecomeVisible( PopupMenuEvent e )
                                    {
                                    }

                                    @Override
                                    public void popupMenuWillBecomeInvisible( PopupMenuEvent e )
                                    {
                                        if( panel.getMousePosition( ) != null )
                                        {
                                            btnLanguage.setEnabled( !( panel.getMousePosition( ).x > btnLanguage.getX( ) && 
                                                panel.getMousePosition( ).x < btnLanguage.getX( ) + btnLanguage.getWidth( ) &&
                                                panel.getMousePosition( ).y > btnLanguage.getY( ) && 
                                                panel.getMousePosition( ).y < btnLanguage.getY( ) + btnLanguage.getHeight( ) ) );
                                        }
                                        else
                                        {
                                            btnLanguage.setEnabled( true );
                                        }
                                    }

                                    @Override
                                    public void popupMenuCanceled( PopupMenuEvent e )
                                    {
                                    }
                                } );
                                MenuStyle.popup( languagePopup );
                                languagePopup.show( btnLanguage, 0, btnLanguage.getHeight( ) );
                                btnLanguage.requestFocusInWindow( );
                            }
                        } );
                        
                        JButton btnPauseAll = new JButton( getManager( ).isPaused( ) ? languageBundle.getString( "ResumeAnimations" ) : languageBundle.getString( "PauseAnimations" ) );
                        btnPauseAll.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent e )
                            {
                                form.dispose( );
                                getManager( ).togglePauseAll( );
                            }
                        } );
                        
                        JButton btnDismissAll = new JButton( languageBundle.getString( "DismissAll" ) );
                        btnDismissAll.addActionListener( new ActionListener( )
                        {
                            public void actionPerformed( final ActionEvent e )
                            {
                                exit( );
                            }
                        } );

                        for( final JButton button : new JButton[]{ btnCallShimeji,
                                btnReduceToOne, btnRestoreWindows,
                                btnAllowedBehaviours, btnLibrary,
                                btnSettings, btnLanguage, btnPauseAll, btnDismissAll } )
                            SettingsLook.styleButton( button, false );

                        // layout
                        float scaling = Float.parseFloat( properties.getProperty( "MenuDPI", "96" ) ) / 96;
                        panel.setLayout( new java.awt.GridBagLayout( ) );
                        GridBagConstraints gridBag = new GridBagConstraints( );
                        gridBag.fill = GridBagConstraints.HORIZONTAL;
                        gridBag.gridx = 0;
                        gridBag.gridy = 0;
                        gridBag.weightx = 1;
                        panel.add( MenuStyle.header( "koaibo", "COMPANION CONTROL", 38 ), gridBag );
                        gridBag.gridy++;
                        panel.add( btnCallShimeji, gridBag );
                        gridBag.insets = new Insets( (int)( 5 * scaling ), 0, 0, 0 );
                        gridBag.gridy++;
                        panel.add( btnReduceToOne, gridBag );
                        gridBag.gridy++;
                        panel.add( btnRestoreWindows, gridBag );
                        gridBag.gridy++;
                        panel.add( btnAllowedBehaviours, gridBag );
                        gridBag.gridy++;
                        panel.add( btnLibrary, gridBag );
                        gridBag.gridy++;
                        panel.add( btnSettings, gridBag );
                        gridBag.gridy++;
                        panel.add( btnLanguage, gridBag );
                        gridBag.gridy++;
                        panel.add( btnPauseAll, gridBag );
                        gridBag.gridy++;
                        panel.add( btnDismissAll, gridBag );

                        form.setIconImage( icon.getImage( ) );
                        form.setTitle( icon.getToolTip( ) );
                        form.setDefaultCloseOperation( javax.swing.WindowConstants.DISPOSE_ON_CLOSE );
                        form.setAlwaysOnTop( true );
                        
                        // set the form dimensions
                        java.awt.FontMetrics metrics = btnCallShimeji.getFontMetrics( btnCallShimeji.getFont( ) );
                        int width = metrics.stringWidth( btnCallShimeji.getText( ) );
                        width = Math.max( metrics.stringWidth( btnReduceToOne.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnRestoreWindows.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnAllowedBehaviours.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnLibrary.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnSettings.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnLanguage.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnPauseAll.getText( ) ), width );
                        width = Math.max( metrics.stringWidth( btnDismissAll.getText( ) ), width );
                        // Derive height from the actual styled buttons. The
                        // legacy fixed formula clipped taller controls.
                        // Never force the tray narrower than GridBagLayout's natural width:
                        // otherwise it switches to minimum row sizes and vertically centers
                        // the commands in an oversized dialog (and clips the header subtitle).
                        final Dimension naturalTraySize = panel.getPreferredSize();
                        panel.setPreferredSize( new Dimension( Math.max( width + 74, naturalTraySize.width ),
                                naturalTraySize.height ) );
                        form.pack( );
                        try
                        {
                            form.setShape( MenuStyle.roundedWindowShape( form.getWidth(), form.getHeight() ) );
                        }
                        catch( final UnsupportedOperationException | IllegalArgumentException | SecurityException ignored )
                        {
                            // The rounded painted border remains if window shaping is unavailable.
                        }
                        
                        // setting location of the form
                        form.setLocation( event.getPoint( ).x - form.getWidth( ), event.getPoint( ).y - form.getHeight( ) );
                        
                        // make sure that it is on the screen if people are using exotic taskbar locations
                        Rectangle screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment( ).getMaximumWindowBounds( );
                        if( form.getX( ) < screen.getX( ) )
                        {
                            form.setLocation( event.getPoint( ).x, form.getY( ) );
                        }
                        if( form.getY( ) < screen.getY( ) )
                        {
                            form.setLocation( form.getX( ), event.getPoint( ).y );
                        }
                        form.setVisible( true );
                        form.requestFocus();
                        form.setMinimumSize( form.getSize( ) );
                    }
                    else if( event.getButton( ) == MouseEvent.BUTTON1 )
                    {
                        createMascot( );
                    }
                    else if( event.getButton( ) == MouseEvent.BUTTON2 && event.getClickCount( ) == 2 )
                    {
                        if( getManager( ).isExitOnLastRemoved( ) )
                        {
                            getManager( ).setExitOnLastRemoved( false );
                            checkpointSavedInstances();
                            preservingSavedInstances=true;
                            getManager( ).disposeAll( );
                        }
                        else
                        {
                            restoreSavedInstances();
                            preservingSavedInstances=false;
                            getManager( ).setExitOnLastRemoved( true );
                        }
                    }
                }

                @Override
                public void mouseEntered( MouseEvent e )
                {
                }

                @Override
                public void mouseExited( MouseEvent e )
                {
                }
            } );

            // Show tray icon
            SystemTray.getSystemTray( ).add( icon );
        }
        catch( final AWTException e )
        {
            log.log( Level.SEVERE, "Failed to create tray icon", e );
            Main.showError( languageBundle.getString( "FailedDisplaySystemTrayErrorMessage" ) + "\n" + languageBundle.getString( "SeeLogForDetails" ) );
            exit( );
        }
    }

    // Randomly creates a mascot
    public void createMascot( )
    {
        // sets with conf/hidden.txt are never picked here; fall back to all of them if nothing else is active
        ArrayList<String> pool = new ArrayList<String>( );
        for( String imageSet : imageSets )
            if( !ImageSetChooser.isHidden( imageSet ) )
                pool.add( imageSet );
        if( pool.isEmpty( ) )
            pool.addAll( imageSets );
        if( pool.isEmpty( ) )
            return;
        int random = ( int ) ( pool.size( ) * Math.random( ) );
        createMascot( pool.get( random ) );
    }

    /**
     * Create a mascot
     */
    public void createMascot( String imageSet )
    {
        createMascot(imageSet,null);
    }

    private Mascot createMascot(String imageSet,com.group_finity.mascot.config.SavedMascotData.Entry saved)
    {
        return createMascot(imageSet, saved, null);
    }

    String capsuleReleaseSource(SavedMascotData.Entry saved) {
        return SavedMascotData.activeSource(saved, imageSets, transformImageSets);
    }

    Mascot releaseFromCapsule(SavedMascotData.Entry saved, Point spawn) {
        String source = capsuleReleaseSource(saved);
        if (source == null) return null;
        if (!configurations.containsKey(saved.imageSet()))
            loadTransformForm(source, saved.imageSet());
        if (!configurations.containsKey(saved.imageSet())) return null;
        var settings = new java.util.HashMap<>(saved.settings());
        settings.put(SavedMascotData.RELEASED_FROM_CAPSULE, "true");
        return createMascot(saved.imageSet(), new SavedMascotData.Entry(saved.id(), saved.imageSet(), settings), spawn);
    }

    private Mascot createMascot(String imageSet, SavedMascotData.Entry saved, Point releaseTip)
    {
        log.log( Level.INFO, "create a mascot" );

        final Mascot mascot = new Mascot( imageSet,saved );
        restoreDisabledBehaviours(mascot,imageSet,saved);

        boolean capsule = mascot.getCapsule() != null;
        Point spawn = releaseTip;
        if (spawn == null) {
            final Rectangle primaryBounds = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
            int spawnX = primaryBounds.x + (int) (Math.random() * primaryBounds.width);
            spawn = capsule
                ? Capsule.visiblePoint(primaryBounds, new Point(spawnX, primaryBounds.y + 64))
                : new Point(spawnX, primaryBounds.y - 256);
        }
        mascot.setAnchor(new Point(spawn));

        // Tick the environment once so that screen, workArea, floor, ceiling, etc.
        // are fully initialised before buildNextBehavior reads them.
        mascot.getEnvironment( ).tick( );

        // Randomize the initial orientation
        mascot.setLookRight( Math.random( ) < 0.5 );

        try
        {
            this.getManager().add( mascot );
            Configuration config = getConfiguration(imageSet);
            if (releaseTip != null || capsule) {
                mascot.setBehavior(config.buildArrivalBehavior(mascot));
                if (releaseTip == null) mascot.setAnchor(new Point(spawn));
                else mascot.placeArrivalPoseAt(releaseTip);
                mascot.getEnvironment().tick();
            } else {
                mascot.setBehavior(config.buildNextBehavior(null, mascot));
            }
        }
        catch( final BehaviorInstantiationException e )
        {
            log.log( Level.SEVERE, "Failed to initialize the first action", e );
            Main.showError( languageBundle.getString( "FailedInitialiseFirstActionErrorMessage" ), e );
            mascot.dispose( );
        }
        catch( final CantBeAliveException e )
        {
            log.log( Level.SEVERE, "Fatal Error", e );
            Main.showError( languageBundle.getString( "FailedInitialiseFirstActionErrorMessage" ), e );
            mascot.dispose( );
        }
        catch( Exception e )
        {
            log.log( Level.SEVERE, imageSet + " fatal error, can not be started.", e );
            Main.showError( languageBundle.getString( "CouldNotCreateShimejiErrorMessage" ) + " " + imageSet, e );
            mascot.dispose( );
        }
        return mascot;
    }
    
    /**
     * Spawns a mascot of the given imageSet at an exact saved position, restoring
     * the named behavior directly so it starts in the same state it was pinned in.
     * Falls back to buildNextBehavior if the behavior name is missing or unknown.
     */
    private void createMascotAt( final String imageSet, final String behaviorName,
                                  final int x, final int y, final boolean lookRight,
                                  final String pinnedPropertyKey )
    {
        createMascotAt(imageSet,behaviorName,x,y,lookRight,pinnedPropertyKey,
            com.group_finity.mascot.config.SavedMascotData.forPin(properties,pinnedPropertyKey,imageSet));
    }

    private Mascot createMascotAt(String imageSet,String behaviorName,int x,int y,boolean lookRight,
                                String pinnedPropertyKey,com.group_finity.mascot.config.SavedMascotData.Entry saved)
    {
        log.log( Level.INFO, "Restoring pinned mascot ({0}) at ({1},{2})", new Object[]{ imageSet, x, y } );

        final Mascot mascot = new Mascot( imageSet,saved );
        restoreDisabledBehaviours(mascot,imageSet,saved);

        mascot.setAnchor( new java.awt.Point( x, y ) );
        mascot.getEnvironment( ).tick( );
        mascot.setLookRight( lookRight );
        mascot.setPinnedLocation( true );
        mascot.setPinnedKey( pinnedPropertyKey );
        String[] pin = properties.getProperty(pinnedPropertyKey, "").split("\\|", -1);
        if (pin.length >= 6) mascot.restoreTransformOrigin(pin[5]);

        try
        {
            com.group_finity.mascot.behavior.Behavior behavior = null;
            if( behaviorName != null && !behaviorName.isEmpty( ) )
            {
                try
                {
                    behavior = getConfiguration( imageSet ).buildBehavior( behaviorName );
                }
                catch( Exception ignored )
                {
                    // Saved behavior no longer exists — fall through to default
                }
            }
            if( behavior == null )
                behavior = getConfiguration( imageSet ).buildNextBehavior( null, mascot );

            this.getManager( ).add( mascot );
            mascot.setBehavior( behavior );
        }
        catch( final com.group_finity.mascot.exception.BehaviorInstantiationException e )
        {
            log.log( Level.SEVERE, "Failed to restore pinned mascot", e );
            mascot.dispose( );
        }
        catch( final com.group_finity.mascot.exception.CantBeAliveException e )
        {
            log.log( Level.SEVERE, "Fatal Error restoring pinned mascot", e );
            mascot.dispose( );
        }
        catch( Exception e )
        {
            log.log( Level.SEVERE, imageSet + " error restoring pinned mascot", e );
            mascot.dispose( );
        }
        return mascot;
    }

    java.util.Set<String> respawnableSets() {
        var sets = new java.util.HashSet<>(imageSets);
        for (var data : SavedMascotData.respawnRecords(properties).values()) {
            sets.add(data.imageSet());
            if (data.get("transformOrigin") != null) sets.add(data.get("transformOrigin"));
        }
        for (var mascot : getManager().persistenceSnapshot()) {
            if (mascot.getOwnerId() >= 0) continue;
            sets.add(mascot.getImageSet());
            if (mascot.getTransformOrigin() != null) sets.add(mascot.getTransformOrigin());
        }
        return sets;
    }

    /** Called on the library EDT. A null selection means all active sets. */
    void respawn(String requested) {
        var population = getManager().persistenceSnapshot();
        var live = new java.util.LinkedHashMap<String,Mascot>();
        var records = SavedMascotData.respawnRecords(properties);
        var captured = SavedMascotData.captured(properties);
        var selected = requested == null ? imageSets : java.util.List.of(requested);
        records.values().removeIf(data -> !data.belongsTo(selected));
        for (Mascot mascot : population) {
            if (mascot.getOwnerId() >= 0 || mascot.isDiceRollCopy() || "moves".equals(mascot.getImageSet())) continue;
            var data = mascot.savedData();
            if (requested != null && !data.belongsTo(selected)) continue;
            live.put(data.id(), mascot);
            records.put(data.id(), data);
        }
        var sets = new java.util.LinkedHashSet<String>();
        if (requested == null) sets.addAll(imageSets);
        else sets.add(requested);
        for (var data : records.values()) sets.add(data.imageSet());

        // Parse before disposing anything so an XML typo leaves the original instances alive.
        BattleData.reload();
        if (configurations.containsKey("moves")) {
            if (!loadConfiguration("moves")) return;
            com.group_finity.mascot.action.MoveProjectile.clearSpriteCache();
        }
        sets.remove("moves");
        for (String set : sets) if (!loadConfiguration(set)) return;

        boolean previous = preservingSavedInstances;
        preservingSavedInstances = true;
        try {
            var replacedIds = new java.util.HashSet<Integer>();
            boolean restored = false;
            for (var data : records.values()) {
                Mascot old = live.get(data.id());
                Mascot replacement = restoreReplacement(data);
                if (replacement.isDisposed()) continue;
                restored = true;
                if (old != null) {
                    replacement.setPaused(old.isPaused());
                    replacedIds.add(old.getId());
                    old.dispose();
                }
            }
            // An in-flight shot still identifies its owner by the old runtime ID.
            for (Mascot m : population)
                if (replacedIds.contains(m.getOwnerId()) && !m.isDisposed()) m.dispose();
            if (requested != null && records.isEmpty() && imageSets.contains(requested) && !captured.covers(requested))
                createMascot(requested);
            if (requested != null && restored && live.isEmpty() && !imageSets.contains(requested)) {
                imageSets.add(requested);
                properties.setProperty("ActiveShimeji", imageSets.stream()
                    .filter(name -> !ImageSetChooser.isHidden(name)).collect(java.util.stream.Collectors.joining("/")));
            }
        } finally {
            preservingSavedInstances = previous;
        }
        ManagementWindows.refreshAll();
    }

    private Mascot restoreReplacement(SavedMascotData.Entry data) {
        String key = SavedMascotData.pinKey(data.id());
        String[] pin = properties.getProperty(key, "").split("\\|", -1);
        if (pin.length >= 5 && pin[0].equals(data.imageSet())) {
            try {
                final int px = Integer.parseInt(pin[2]), py = Integer.parseInt(pin[3]);
                int x = px, y = py;
                var screens = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
                if (java.util.Arrays.stream(screens).noneMatch(d -> d.getDefaultConfiguration().getBounds().intersects(px-1, py-1, 3, 3))) {
                    Rectangle bounds = screens[0].getDefaultConfiguration().getBounds();
                    x = (int) bounds.getCenterX();
                    y = (int) bounds.getCenterY();
                }
                return createMascotAt(data.imageSet(), pin[1], x, y, Boolean.parseBoolean(pin[4]), key, data);
            } catch (NumberFormatException ignored) { }
        }
        return createMascot(data.imageSet(), data);
    }

    /** Personal-filter reload is a replacement, not a dismissal. */
    void reloadMascotForFilter(Mascot mascot) {
        var data=mascot.savedData();
        String key=com.group_finity.mascot.config.SavedMascotData.pinKey(data.id());
        String pin=properties.getProperty(key);
        boolean wasPreserving=preservingSavedInstances;
        preservingSavedInstances=true;
        try {
            mascot.dispose();
            loadConfiguration(data.imageSet());
            if(pin!=null) {
                String[] parts=pin.split("\\|",-1);
                if(parts.length>=5 && parts[0].equals(data.imageSet())) {
                    try {
                        createMascotAt(data.imageSet(),parts[1],Integer.parseInt(parts[2]),Integer.parseInt(parts[3]),
                            Boolean.parseBoolean(parts[4]),key,data);
                        return;
                    } catch(NumberFormatException ignored) { }
                }
            }
            createMascot(data.imageSet(),data);
        } finally {
            preservingSavedInstances=wasPreserving;
            updateConfigFile();
        }
    }

    private void restoreDisabledBehaviours(Mascot mascot,String set,com.group_finity.mascot.config.SavedMascotData.Entry saved)
    {
        String disabled=saved==null?null:saved.get("disabled");
        if(disabled==null) disabled=properties.getProperty("DisabledBehaviours.imageset."+set);
        if(disabled!=null) properties.setProperty("DisabledBehaviours.mascot"+mascot.getId(),disabled);
    }

    public boolean isSaveDataEnabled(String set) {
        return com.group_finity.mascot.config.SavedMascotData.enabled(properties,set);
    }
    public void setSaveDataEnabled(String set,boolean enabled) {
        com.group_finity.mascot.config.SavedMascotData.setEnabled(properties,set,enabled);
        if(enabled)
            for(Mascot mascot:getManager().persistenceSnapshot())
                if(mascot.getImageSet().equals(set)) mascot.saveBattleProfile();
        updateConfigFile();
    }
    boolean preservingSavedInstances() { return preservingSavedInstances; }

    /** Commit the transfer and its saved snapshot together. Disk writes stay off the tick thread. */
    boolean transferCapsuleContents(java.util.function.BooleanSupplier transfer) {
        synchronized (savedInstancesLock) {
            if (!savedInstancesReady || preservingSavedInstances || !transfer.getAsBoolean()) return false;
            checkpointSavedInstances();
            return true;
        }
    }

    private void checkpointSavedInstances() {
        synchronized (savedInstancesLock) {
            if (!savedInstancesReady || preservingSavedInstances) return;
            var live = new java.util.ArrayList<SavedMascotData.Entry>();
            var loaded = new java.util.HashSet<>(configurations.keySet());
            for (Mascot mascot : getManager().persistenceSnapshot()) {
                String set = mascot.getImageSet();
                loaded.add(set);
                if (mascot.getOwnerId() >= 0 || mascot.isSubstituteDoll() || mascot.isDiceRollCopy()) continue;
                if (mascot.retainsCapsuleData() || !mascot.isFainted() || mascot.isMoveFainted())
                    live.add(mascot.savedData());
            }
            hasStoredCaptures = !SavedMascotData.checkpoint(properties, loaded, live).ids().isEmpty();
        }
    }

    private void restoreSavedInstances() {
        if (!configurations.containsKey("moves") && java.nio.file.Files.isRegularFile(Paths.get("img", "moves", "conf", "actions.xml")))
            loadConfiguration("moves", false);
        SavedMascotData.migratePins(properties);
        var captured = SavedMascotData.captured(properties);
        hasStoredCaptures = !captured.ids().isEmpty();
        for (var entry : com.group_finity.mascot.config.SavedMascotData.readAll(properties))
        {
            String origin = entry.get("transformOrigin");
            if (origin != null && configurations.containsKey(origin) && !configurations.containsKey(entry.imageSet()))
                loadTransformForm(origin, entry.imageSet());
        }
        for (String key : properties.stringPropertyNames())
        {
            if (com.group_finity.mascot.config.SavedMascotData.idForPin(key) == null) continue;
            String[] pin = properties.getProperty(key, "").split("\\|", -1);
            if (pin.length >= 6 && configurations.containsKey(pin[5]) && !configurations.containsKey(pin[0]))
                loadTransformForm(pin[5], pin[0]);
        }
        java.util.Set<String> pinIds=restorePinnedMascots(captured.ids());
        for(String set:new java.util.ArrayList<>(configurations.keySet())) {
            for(var data:com.group_finity.mascot.config.SavedMascotData.unpinned(properties,set,pinIds))
                createMascot(set,data);
        }
        // A pin or saved record may restore an alternate form rather than the selected root.
        // Count only successfully restored live instances, including queued additions.
        var restoredForms=getManager().persistenceSnapshot().stream()
            .map(mascot -> mascot.getTransformOrigin() == null ? mascot.getImageSet() : mascot.getTransformOrigin())
            .toList();
        var graph=new java.util.HashMap<>(transformImageSets);
        graph.keySet().retainAll(configurations.keySet());
        var covered = SavedMascotData.coveredSelectedSets(imageSets, restoredForms, graph);
        var storedSets = captured.imageSets();
        for (String set : imageSets) {
            if (shouldSpawnDefault(set, isSaveDataEnabled(set), Capsule.supported(getConfiguration(set)), covered, storedSets))
                createMascot(set);
        }
        // The fallback must also respect inventory ownership when no live mascot was restored.
        if (getManager().persistenceSnapshot().isEmpty())
            imageSets.stream().filter(set -> !storedSets.contains(set)).findFirst().ifPresent(this::createMascot);
    }

    static boolean shouldSpawnDefault(String set, boolean saveData, boolean capsuleSet,
                                      java.util.Set<String> restoredSets, java.util.Set<String> storedSets) {
        return (!saveData || capsuleSet) && !restoredSets.contains(set) && !storedSets.contains(set);
    }

    /**
     * Reads all "PinnedMascot.N" entries from properties and spawns each one at
     * its saved location. Called once at startup after configurations are loaded.
     */
    private java.util.Set<String> restorePinnedMascots(java.util.Set<String> capturedIds)
    {
        java.util.Set<String> restored=new java.util.HashSet<>();
        for( String key : new java.util.ArrayList<>( properties.stringPropertyNames( ) ) )
        {
            if( !key.startsWith( "PinnedMascot." ) ) continue;

            final String value = properties.getProperty( key );
            if( value == null || value.isEmpty( ) ) continue;

            final String[] parts = value.split( "\\|", -1 );
            if( parts.length < 5 ) continue;

            final String imageSet   = parts[ 0 ];
            final String behavior   = parts[ 1 ];
            final int    x;
            final int    y;
            final boolean lookRight;
            try
            {
                x         = Integer.parseInt( parts[ 2 ] );
                y         = Integer.parseInt( parts[ 3 ] );
                lookRight = Boolean.parseBoolean( parts[ 4 ] );
            }
            catch( NumberFormatException ignored ) { continue; }

            // Only restore if we actually have a configuration loaded for this imageSet
            if( !configurations.containsKey( imageSet ) ) continue;
            String stableId=com.group_finity.mascot.config.SavedMascotData.idForPin(key);
            if (stableId == null || capturedIds.contains(stableId)) continue;
            createMascotAt( imageSet, behavior, x, y, lookRight, key );
            restored.add(stableId);
        }
        return restored;
    }

    private void loadLanguageBundle( )
    {
        ResourceBundle.Control utf8Control = new Utf8ResourceBundleControl( false );
        languageBundle = ResourceBundle.getBundle( "language", Locale.forLanguageTag( properties.getProperty( "Language", "en-GB" ) ), utf8Control );
    }

    private void refreshLanguage( )
    {
        loadLanguageBundle();

        boolean isExit = getManager( ).isExitOnLastRemoved( );
        getManager( ).setExitOnLastRemoved( false );
        checkpointSavedInstances();
        preservingSavedInstances=true;
        getManager( ).disposeAll( );

        // Load settings
        for( String imageSet : imageSets )
        {
            loadConfiguration( imageSet );
        }

        restoreSavedInstances();
        preservingSavedInstances=false;
        getManager( ).setExitOnLastRemoved( isExit );
    }
    
    private void updateLanguage( String language )
    {
        if( !properties.getProperty( "Language", "en-GB" ).equals( language ) )
        {
            properties.setProperty( "Language", language );
            refreshLanguage( );
        }        
    }
    
    /** Language string that never throws: returns {@code fallback} if the installed language file predates the key. */
    public String getLanguageString( final String key, final String fallback )
    {
        try { return languageBundle.getString( key ); }
        catch( final java.util.MissingResourceException e ) { return fallback; }
    }

    /**
     * Effective value of a universal-behavior toggle for one mascot: its own override
     * ({@code Key.mascot<id>}), else its image set's ({@code Key.imageset.<set>}), else the global {@code Key}.
     */
    public boolean getMascotBooleanSetting( final String key, final Mascot mascot )
    {
        String v = properties.getProperty( key + ".mascot" + mascot.diceSettingsId() );
        if( v == null ) v = properties.getProperty( key + ".imageset." + mascot.getImageSet( ) );
        if( v == null ) v = properties.getProperty( key, "true" );
        return Boolean.parseBoolean( v );
    }

    /** Ambient Lighting (off by default): per-mascot > per-image-set > global, like the other universal toggles. */
    public boolean getAmbientLightingFor( final Mascot mascot )
    {
        String v = properties.getProperty( "AmbientLighting.mascot" + mascot.diceSettingsId() );
        if( v == null ) v = properties.getProperty( "AmbientLighting.imageset." + mascot.getImageSet( ) );
        if( v == null ) v = properties.getProperty( "AmbientLighting", "false" );
        return Boolean.parseBoolean( v );
    }

    /** True when Ambient Lighting was switched on for this mascot or its image set specifically (right-click
     *  menu), as opposed to the global Allowed Behaviours switch. Only then does it override the
     *  mascot's own tint. */
    public boolean isAmbientLightingForced( final Mascot mascot )
    {
        String v = properties.getProperty( "AmbientLighting.mascot" + mascot.diceSettingsId() );
        if( v == null ) v = properties.getProperty( "AmbientLighting.imageset." + mascot.getImageSet( ) );
        return Boolean.parseBoolean( v );
    }

    boolean toggleBooleanSetting( String propertyName, boolean defaultValue )
    {
        if( Boolean.parseBoolean( properties.getProperty( propertyName, defaultValue + "" ) ) )
        {
            properties.setProperty( propertyName, "false" );
            return false;
        }
        else
        {
            properties.setProperty( propertyName, "true" );
            return true;
        }
    }
    
    private void setMascotInformationDismissed( final String imageSet )
    {
        ArrayList<String> list = new ArrayList<String>( );
        String[ ] data = properties.getProperty( "InformationDismissed", "" ).split( "/" );
        
        if( data.length > 0 && !data[ 0 ].equals( "" ) )
            list.addAll( Arrays.asList( data ) );
        if( !list.contains( imageSet ) )
            list.add( imageSet );
        
        properties.setProperty( "InformationDismissed", list.toString( ).replace( "[", "" ).replace( "]", "" ).replace( ", ", "/" ) );
    }
    
    public void setMascotBehaviorEnabled( final String name, final Mascot mascot, boolean enabled )
    {
        ArrayList<String> list = new ArrayList<String>( );
        String perMascotRaw = properties.getProperty( "DisabledBehaviours.mascot" + mascot.getId( ), null );
        String seedRaw = perMascotRaw != null ? perMascotRaw
            : properties.getProperty( "DisabledBehaviours.imageset." + mascot.getImageSet( ), "" );
        String[ ] data = seedRaw.split( "/" );
        
        if( data.length > 0 && !data[ 0 ].equals( "" ) )
            list.addAll( Arrays.asList( data ) );
        
        if( list.contains( name ) && enabled )
            list.remove( name );
        else if( !list.contains( name ) && !enabled )
            list.add( name );
        
        if( list.size( ) > 0 )
            properties.setProperty( "DisabledBehaviours.mascot" + mascot.getId( ), list.toString( ).replace( "[", "" ).replace( "]", "" ).replace( ", ", "/" ) );
        else
            properties.setProperty( "DisabledBehaviours.mascot" + mascot.getId( ), "" );

        // Re-derive the imageset key immediately so the setting persists on next launch.
        // A behaviour is disabled for the imageset only if ALL mascots of that set have it disabled.
        final String imageSet = mascot.getImageSet( );
        final java.util.List<Mascot> mascots = getManager( ).getMascotList( );
        java.util.Set<String> disabledUnion = new java.util.LinkedHashSet<>( );
        for( Mascot m : mascots )
        {
            if( !m.getImageSet( ).equals( imageSet ) ) continue;
            String raw = properties.getProperty( "DisabledBehaviours.mascot" + m.getId( ), "" );
            for( String b : raw.split( "/" ) )
                if( !b.isEmpty( ) ) disabledUnion.add( b );
        }
        // Remove any behaviour that at least one mascot has enabled
        java.util.Set<String> toRemove = new java.util.LinkedHashSet<>( );
        for( String behaviour : disabledUnion )
        {
            for( Mascot m : mascots )
            {
                if( !m.getImageSet( ).equals( imageSet ) ) continue;
                String raw = properties.getProperty( "DisabledBehaviours.mascot" + m.getId( ), "" );
                java.util.List<String> mList = new java.util.ArrayList<>( Arrays.asList( raw.split( "/" ) ) );
                if( !mList.contains( behaviour ) )
                {
                    toRemove.add( behaviour );
                    break;
                }
            }
        }
        disabledUnion.removeAll( toRemove );
        if( !disabledUnion.isEmpty( ) )
            properties.setProperty( "DisabledBehaviours.imageset." + imageSet, String.join( "/", disabledUnion ) );
        else
            properties.remove( "DisabledBehaviours.imageset." + imageSet );

        updateConfigFile( );
    }
    
    /** Opens Settings without blocking; it can sit beside the Library and Build windows. */
    private void openSettings( final JFrame frame )
    {
        if( WindowSupport.focusIfOpen( SettingsWindow.class ) || WindowSupport.focusIfOpen( ImageSetChooser.class ) )
            return;
                // Keep mascots running while Settings is open. Only an
                // explicitly paused mascot needs the frozen Ambient Lighting preview.
                Mascot.setPreviewWhilePaused( true );
        
                final SettingsWindow dialog = new SettingsWindow( frame, true );
                resumeWhileMinimized( dialog );
                dialog.init( );
                dialog.display( );
                // Non-blocking: Settings, the Library and Build windows live side by side.
                // What follows Done/Cancel runs when this window closes.
                dialog.addWindowListener( new java.awt.event.WindowAdapter( )
                {
                    @Override public void windowClosed( final java.awt.event.WindowEvent closed )
                    {
                        afterSettingsClosed( frame, dialog );
                    }
                } );
    }

    private void afterSettingsClosed( final JFrame frame, final SettingsWindow dialog )
    {

                // Apply the new locale only after Done and only once. If
                // images/environment already need a reload below, use the
                // new bundle for that same reload rather than respawning twice.
                final String chosenLanguage = dialog.getCommittedLanguageTag();
                final boolean languageChanged = chosenLanguage != null
                        && !chosenLanguage.equalsIgnoreCase(
                                properties.getProperty( "Language", "en-GB" ) );
                if( languageChanged )
                {
                    properties.setProperty( "Language", chosenLanguage );
                    loadLanguageBundle();
                    updateConfigFile();
                }
        
                if( dialog.getEnvironmentReloadRequired( ) )
                {
                    NativeFactory.getInstance( ).getEnvironment( ).dispose( );
                    NativeFactory.resetInstance( );
                }
                if( dialog.getEnvironmentReloadRequired( ) || dialog.getImageReloadRequired( ) )
                {
                    // need to reload the shimeji as the images have rescaled
                    boolean isExit = getManager( ).isExitOnLastRemoved( );
                    getManager( ).setExitOnLastRemoved( false );
                    checkpointSavedInstances();
                    preservingSavedInstances=true;
                    getManager( ).disposeAll( );

                    // Wipe all loaded data
                    ImagePairs.clear( );
                    configurations.clear( );
                    transformImageSets.clear();

                    // The global Scaling value is cached statically in two places
                    // (Mascot.cachedGlobalScaling for render-anchor math, and
                    // ActionBase.scalingConstant for the XML "scaling" constant).
                    // Images get reloaded at the new scale above, but without these
                    // invalidations the anchor/velocity math keeps using the OLD
                    // scale — sprites clip through the floor and teleport on turn
                    // until restart. Refresh both so the new Scaling takes effect live.
                    Mascot.invalidateGlobalScaling( );
                    com.group_finity.mascot.action.ActionBase.invalidateScalingConstant( );

                    // Load settings
                    for( String imageSet : imageSets )
                    {
                        loadConfiguration( imageSet );
                    }

                    restoreSavedInstances();
                    preservingSavedInstances=false;
                    Main.this.getManager( ).setExitOnLastRemoved( isExit );
                }
                else
                {
                    if( languageChanged ) refreshLanguage();
                }
                Mascot.setPreviewWhilePaused( false );
                if( dialog.getInteractiveWindowReloadRequired( ) )
                    NativeFactory.getInstance( ).getEnvironment( ).refreshCache( );
                if( dialog.shouldOpenLibraryAfterClose() )
                    MascotLibraryWindow.showLibrary( frame, false );
        ManagementWindows.refreshAll( );
    }

    /** Focus an existing management window instead of opening a conflicting second one. */
    private static boolean focusSettingsOrChooser( )
    {
        return WindowSupport.focusIfOpen( ImageSetChooser.class );
    }

    /** Mascots are paused while these windows are up; let them move again while one is minimized. */
    private void resumeWhileMinimized( final java.awt.Window window )
    {
        window.addWindowListener( new java.awt.event.WindowAdapter( )
        {
            @Override
            public void windowIconified( final java.awt.event.WindowEvent e )
            {
                if( getManager( ).isPaused( ) )
                    getManager( ).togglePauseAll( );
            }

            @Override
            public void windowDeiconified( final java.awt.event.WindowEvent e )
            {
                if( !getManager( ).isPaused( ) )
                    getManager( ).togglePauseAll( );
            }
        } );
    }

    public void updateConfigFile( )
    {
        try
        {
            checkpointSavedInstances();
            // Filter per-mascot runtime keys (e.g. Breeding.mascot3) out of the SAVED copy
            // only — they are transient and should never persist to disk. The live
            // Properties must keep them: DisabledBehaviours.mascotN is read back at
            // runtime by Configuration.isBehaviorEnabled(), so removing it from memory
            // here silently re-enabled per-mascot toggles whenever two or more mascots
            // of the same image set were active (the imageset-level key only exists
            // when ALL of them have the behaviour disabled).
            // Note: "PinnedMascot.N" keys don't match the pattern and always persist.
            final Properties toStore = new Properties( );
            for( String key : properties.stringPropertyNames( ) )
            {
                if( !key.matches( ".+\\.mascot\\d+$" ) )
                    toStore.setProperty( key, properties.getProperty( key ) );
            }

            FileOutputStream output = new FileOutputStream( Paths.get( ".", "conf", "settings.properties" ).toFile( ) );
            try
            {
                toStore.store( output, "koaibo Configuration Options" );
            }
            finally
            {
                output.close( );
            }
        }
        catch( Exception unimportant )
        {
        }
    }
    
    /** 
     * Replaces the current set of active imageSets without modifying
     * valid imageSets that are already active. Does nothing if newImageSets 
     * are null
     *
     * @param newImageSets All the imageSets that should now be active
     * @author snek, with some tweaks by Kilkakon
     * */
    private void setActiveImageSets( ArrayList<String> newImageSets )
    {
        if( newImageSets == null )
            return;

        // I don't think there would be enough imageSets chosen at any given
        // time for it to be worth using HashSet but i might be wrong
        ArrayList<String> toRemove = new ArrayList<String>( imageSets );
        toRemove.removeAll( newImageSets );

        ArrayList<String> toAdd = new ArrayList<String>( );
        ArrayList<String> toRetain = new ArrayList<String>( );
        for( String set : newImageSets )
        {
            if( !imageSets.contains( set ) )
                toAdd.add( set );
            if( !toRetain.contains( set ) )
                toRetain.add( set );
            populateArrayListWithChildSets( set, toRetain );
        }
        
        boolean isExit = Main.this.getManager( ).isExitOnLastRemoved( );
        Main.this.getManager( ).setExitOnLastRemoved( false );

        checkpointSavedInstances();
        boolean wasPreserving=preservingSavedInstances;
        preservingSavedInstances=true;
        try {
            for( String r : toRemove )
                removeLoadedImageSet( r, toRetain );
            for( String a : toAdd )
                addImageSet( a );
        } finally { preservingSavedInstances=wasPreserving; }
        
        Main.this.getManager( ).setExitOnLastRemoved( isExit );
    }

    /** Adds one image set to the running set (used by the Get Mascots after an install). Call on the EDT. */
    public void activateImageSet( final String imageSet )
    {
        if( imageSet == null || imageSets.contains( imageSet ) ) return;
        final ArrayList<String> next = new ArrayList<String>( imageSets );
        next.add( imageSet );
        setActiveImageSets( next );
    }

    /** Apply the Library's installed selection without disturbing hidden helper mascots. */
    public void applyLibrarySelection( final java.util.List<String> selected )
    {
        if( selected == null ) return;
        final java.util.LinkedHashSet<String> visible = new java.util.LinkedHashSet<>( );
        for( final String name : selected )
        {
            if( name != null && !ImageSetChooser.isHidden( name )
                    && java.nio.file.Files.isDirectory( Paths.get( "img", name ) ) )
                visible.add( name );
        }
        final ArrayList<String> next = new ArrayList<>( visible );
        for( final String active : imageSets )
            if( ImageSetChooser.isHidden( active ) && !next.contains( active ) ) next.add( active );

        final boolean alreadyPaused = getManager( ).isPaused( );
        if( !alreadyPaused ) getManager( ).togglePauseAll( );
        try
        {
            setActiveImageSets( next );
            properties.setProperty( "ActiveShimeji", String.join( "/", visible ) );
            updateConfigFile( );
        }
        finally
        {
            if( !alreadyPaused && getManager( ).isPaused( ) ) getManager( ).togglePauseAll( );
        }
    }

    private void populateArrayListWithChildSets( String imageSet, ArrayList<String> childList )
    {
        if( childImageSets.containsKey( imageSet ) )
        {
            for( String set : childImageSets.get( imageSet ) )
            {
                if( !childList.contains( set ) )
                {
                    // add before recursing so a child that links back to its parent can't loop forever
                    childList.add( set );
                    populateArrayListWithChildSets( set, childList );
                }
            }
        }
    }

    private void removeLoadedImageSet( String imageSet, ArrayList<String> setsToIgnore )
    {
        if( childImageSets.containsKey( imageSet ) )
        {
            for( String set : childImageSets.get( imageSet ) )
            {
                if( !setsToIgnore.contains( set ) )
                {
                    setsToIgnore.add( set );
                    imageSets.remove( imageSet );
                    getManager( ).remainNone( imageSet );
                    configurations.remove( imageSet );
                    ImagePairs.removeAll( imageSet );
                    removeLoadedImageSet( set, setsToIgnore );
                }
            }
        }
        
        if( !setsToIgnore.contains( imageSet ) )
        {
            imageSets.remove( imageSet );
            getManager( ).remainNone( imageSet );
            configurations.remove( imageSet );
            ImagePairs.removeAll( imageSet );
        }
    }
    
    private void spawnSelectedSet(String set) {
        if(getManager().persistenceSnapshot().stream().anyMatch(m->m.getImageSet().equals(set))) return;
        // A user selected this set. Restore live copies and pins around any stored copies.
        var captured = SavedMascotData.captured(properties);
        java.util.Set<String> restored = new java.util.HashSet<>();
        boolean liveRestored = false;
        for(String key:properties.stringPropertyNames()) {
            String id=com.group_finity.mascot.config.SavedMascotData.idForPin(key);
            if (id == null || captured.ids().contains(id)) continue;
            String[] pin=properties.getProperty(key,"").split("\\|",-1);
            if(pin.length<5 || !pin[0].equals(set)) continue;
            try {
                createMascotAt(set,pin[1],Integer.parseInt(pin[2]),Integer.parseInt(pin[3]),Boolean.parseBoolean(pin[4]),key);
                restored.add(id);
                liveRestored = true;
            } catch(NumberFormatException ignored) { }
        }
        for (var data : SavedMascotData.unpinned(properties, set, restored)) {
            createMascot(set,data);
            liveRestored = true;
        }
        if (!liveRestored && !captured.covers(set)) createMascot(set);
    }

    private void addImageSet( String imageSet )
    {
        if( configurations.containsKey( imageSet ) )
        {
            imageSets.add( imageSet );
            spawnSelectedSet( imageSet );
        }
        else
        {
            if( loadConfiguration( imageSet ) )
            {
                imageSets.add( imageSet );
                String informationAlreadySeen = properties.getProperty( "InformationDismissed", "" );
                if( ( configurations.get( imageSet ).containsInformationKey( "SplashImage" ) || configurations.get( imageSet ).containsInformationKey( "SplashImages" ) ) &&
                    ( Boolean.parseBoolean( properties.getProperty( "AlwaysShowInformationScreen", "false" ) ) ||
                      !informationAlreadySeen.contains( imageSet ) ) )
                {
                    InformationWindow info = new InformationWindow( );
                    info.init( imageSet, configurations.get( imageSet ) );
                    info.display( );
                    setMascotInformationDismissed( imageSet );
                    updateConfigFile( );
                }
                spawnSelectedSet( imageSet );
            }
            else
            {
                // conf failed
                configurations.remove( imageSet ); // maybe move this to the loadConfig catch
            }
        }
    }

    public java.util.List<String> transformForms(String source)
    {
        return MascotLibraryWindow.discoverInstalled(Paths.get("img")).stream()
            .filter(name -> !name.equalsIgnoreCase(source)).toList();
    }

    public synchronized String loadTransformForm(String source, String requested)
    {
        var candidates = new ArrayList<>(transformForms(source));
        if (requested != null)
        {
            if (!candidates.contains(requested)) return null;
            return configurations.containsKey(requested) || loadConfiguration(requested, false) ? requested : null;
        }
        java.util.Collections.shuffle(candidates);
        for (String candidate : candidates)
            if (configurations.containsKey(candidate) || loadConfiguration(candidate, false)) return candidate;
        return null;
    }

    /** A dot-prefixed form with one reciprocal parent uses that parent's battle data. */
    static String battleSetFor(String form, java.util.Map<String, java.util.List<String>> links)
    {
        if (!form.startsWith(".")) return form;
        String parent = null;
        for (String candidate : links.getOrDefault(form, java.util.List.of()))
        {
            if (candidate.startsWith(".") || !links.getOrDefault(candidate, java.util.List.of()).contains(form))
                continue;
            if (parent != null && !parent.equals(candidate)) return form;
            parent = candidate;
        }
        return parent == null ? form : parent;
    }

    String battleSetFor(String form)
    {
        return battleSetFor(form, transformImageSets);
    }

    public Configuration getConfiguration( String imageSet )
    {
        return configurations.get( imageSet );
    }

    public java.util.List<String> getImageSets( )
    {
        return java.util.Collections.unmodifiableList( imageSets );
    }

    public Manager getManager( )
    {
        return this.manager;
    }
        
    public Platform getPlatform( )
    {
        return platform;
    }

    public Properties getProperties( )
    {
        return properties;
    }

    public ResourceBundle getLanguageBundle( )
    {
        return languageBundle;
    }

    public void exit( )
    {
        synchronized (savedInstancesLock) {
            checkpointSavedInstances();
            preservingSavedInstances = true;
        }
        try
        {
            HotkeyManager.getInstance( ).shutdown( );
        }
        catch( Throwable t ) { }
        try
        {
            this.getManager( ).disposeAll( );
            this.getManager( ).stop( );
        }
        catch( Throwable t ) { }
        try { com.group_finity.mascot.assistant.MascotMemory.flushStats( ); }
        catch( Throwable t ) { }
        // disposeAll() writes each mascot's current scale to properties —
        // flush to disk now before the process exits.
        updateConfigFile( );
        Thread exitThread = new Thread( ( ) -> System.exit( 0 ), "ForceExit" );
        exitThread.setDaemon( false );
        exitThread.start( );
        System.exit( 0 );
    }
}

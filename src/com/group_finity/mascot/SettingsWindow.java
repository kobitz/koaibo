/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.group_finity.mascot;

import com.group_finity.mascot.environment.ScreenLight;
import com.group_finity.mascot.config.WindowInteractionRules;
import com.group_finity.mascot.config.WindowInteractionRules.Mode;
import java.awt.Desktop;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Image;
import java.awt.event.ItemEvent;
import java.io.*;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.ResourceBundle;
import javax.swing.ImageIcon;
import javax.swing.JColorChooser;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SpinnerNumberModel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.nio.file.Paths;
import java.nio.file.Path;

/**
 * @author Kilkakon
 */
public class SettingsWindow extends javax.swing.JFrame
{
    private void linuxSetup(String action) {
        try {
            new ProcessBuilder("/usr/bin/python3", "-I", "manage.py", action).inheritIO().start();
        } catch (java.io.IOException unavailable) {
            JOptionPane.showMessageDialog(this, "Could not open Linux setup.");
        }
    }

    private final Path configPath = Paths.get( ".", "conf", "settings.properties" );	// Config file name
    private final ArrayList<String> listData = new ArrayList<String>( );
    private final ArrayList<String> blacklistData = new ArrayList<String>( );
    private Boolean alwaysShowShimejiChooser = false;
    private Boolean alwaysShowInformationScreen = false;
    private Boolean alwaysOnTopDebugWindow = false;
    private Boolean alwaysOnTop = true;
    private String filter = "nearest";
    private double scaling = 1.0;
    private double opacity = 1.0;
    private String lightingCapture;
    private String lightingProfile = LightingProfiles.DEFAULT_NAME;
    private double lightingStrength = LightingProfiles.DEFAULT_STRENGTH;
    private double lightingBrightness = LightingProfiles.DEFAULT_BRIGHTNESS;
    private LocalLighting.Emission emission;
    private boolean settingsCommitted = false;   // set by Done
    private boolean openLibraryAfterClose = false;
    private final javax.swing.JLabel libraryCount = new javax.swing.JLabel();
    private boolean lightingProfilesChanged = false;
    private Boolean windowedMode = false;
    private Dimension windowSize = new Dimension( 600, 500 );
    private Color backgroundColour = new Color( 0, 255, 0 );
    private String backgroundMode = "centre";
    private String backgroundImage = null;
    private final String[ ] backgroundModes = { "centre", "fill", "fit", "stretch" };
    private Color primaryColour1;
    private Color primaryColour2;
    private Color primaryColour3;
    private Color secondaryColour1;
    private Color secondaryColour2;
    private Color secondaryColour3;
    private Color blackColour;
    private Color whiteColour;
    private Font font;
    private double menuOpacity = 1.0;
    private Boolean colourWasChanged = false;
    
    private Boolean suppressTextChanged = true;

    // Chat bubble settings
    private int    bubbleWidth    = 180;
    private int    bubbleFontSize = 14;
    private int    bubbleOffset   = 50;   // percent of mascot height, in front of its anchor
    private String bubbleFontName = "";
    private boolean bubbleBg      = false;
    private boolean aiEnabled     = true;
    private com.group_finity.mascot.assistant.IntegrationPanel integrations;
    private boolean whisperVoiceEnabled = true;
    private String ollamaModel    = "gemma4:e2b-it-qat";
    private String visionModel    = "gemma4:e2b-it-qat";
    private String aiProvider     = "ollama";
    private String embeddedModelPath = "";
    private String embeddedProjectorPath = "";
    private String embeddedEmbeddingPath = "";
    private int embeddedGpuLayers = -1;
    private int embeddedThreads = 4;
    private int embeddedContext = 8192;
    private boolean embeddedDesktopPacing = true;
    private String aiBaseUrl      = "";
    private String aiApiKey       = "";
    private String aiTextModel    = "";
    private String aiVisionModel  = "";
    private String aiEmbeddingModel = "";
    private String whisperModel   = "tiny";
    private int    whisperThreads = 1;
    private int    voicePollMs    = 6000;
    // Pass 1: move existing controls without rebuilding their listeners or save path.
    private javax.swing.JComboBox<Mode> windowInteractionMode;
    private javax.swing.JComponent mascotSettingsPage;
    private javax.swing.JComponent appearanceSettingsPage;
    private SettingsNavigation settingsNavigation;
    private AppearancePalettes.Palette initialAppearancePalette;
    private AppearancePalettes.Palette selectedAppearancePalette;
    private AppearancePalettes.Palette customAppearancePalette;
    private javax.swing.JComboBox<String> paletteSelector;
    private final javax.swing.JPanel[] paletteChips = new javax.swing.JPanel[ AppearancePalettes.ROLES.length ];
    private final javax.swing.JLabel[] paletteValues = new javax.swing.JLabel[ AppearancePalettes.ROLES.length ];
    private javax.swing.JPanel palettePreview;
    private javax.swing.JPanel settingsFooter;
    private javax.swing.JLabel settingsFooterHint;
    private String themeHelpKey;
    private final Map<String, javax.swing.JCheckBox> additionalOptions = new LinkedHashMap<>();
    private javax.swing.JSpinner keepAliveControl;
    private javax.swing.JSpinner resourceCapControl;
    private javax.swing.JComboBox<LanguageOptions.Option> languageControl;
    private Boolean imageReloadRequired = false;
    private Boolean interactiveWindowReloadRequired = false;
    private Boolean environmentReloadRequired = false;
    
    /**
     * Creates new form SettingsWindow
     */    
    public SettingsWindow( java.awt.Frame parent, boolean modal )
    {
        // A JFrame (taskbar button, minimize/maximize); display( ) still blocks like the old modal dialog.
        super( );
        initComponents( );
        setIconImages( WindowSupport.icons( ) );
    }
    
    /**
     * Fetch model IDs from the selected AI provider for the Settings dropdowns.
     * Returns an empty list on any error, so the existing entries stay visible.
     */
    private static java.util.List<String> fetchModelIds( final String provider,
                                                         final String baseUrl,
                                                         final String apiKey )
    {
        final java.util.List<String> models = new java.util.ArrayList<>();
        try
        {
            final boolean openai = "openai".equalsIgnoreCase( provider );
            final String urlStr = openai
                ? com.group_finity.mascot.assistant.AiSettings.normalizeOpenAiBase( baseUrl ) + "/models"
                : com.group_finity.mascot.assistant.AiSettings.ollamaBaseFrom( baseUrl ) + "/api/tags";
            final java.net.URL url = new java.net.URL( urlStr );
            final java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection( );
            conn.setRequestMethod( "GET" );
            conn.setConnectTimeout( 5000 );
            conn.setReadTimeout( 5000 );
            if( openai && apiKey != null && !apiKey.trim( ).isEmpty( ) )
                conn.setRequestProperty( "Authorization", "Bearer " + apiKey.trim( ) );

            final java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader( conn.getInputStream( ), java.nio.charset.StandardCharsets.UTF_8 ) );
            final StringBuilder sb = new StringBuilder( );
            String line;
            while( ( line = br.readLine( ) ) != null ) sb.append( line );
            br.close( );

            final String json = sb.toString( );
            final String key = openai ? "\"id\":" : "\"name\":";
            int idx = 0;
            while( ( idx = json.indexOf( key, idx ) ) >= 0 )
            {
                final int q1 = json.indexOf( '"', idx + key.length( ) );
                if( q1 < 0 ) break;
                final int q2 = json.indexOf( '"', q1 + 1 );
                if( q2 <= q1 ) break;
                models.add( json.substring( q1 + 1, q2 ) );
                idx = q2 + 1;
            }
        }
        catch( final Exception ignored )
        {
            // Provider unreachable — caller keeps the current dropdown contents.
        }
        return models;
    }

    /**
     * Keep an instance field in sync with a text field as the user types.
     * Used so the Save path (which only reads fields) sees edits to controls
     * built locally inside init().
     */
    private static void onDocumentChange( final javax.swing.text.JTextComponent field,
                                          final java.util.function.Consumer<String> setter )
    {
        field.getDocument( ).addDocumentListener( new javax.swing.event.DocumentListener( )
        {
            @Override public void insertUpdate( final javax.swing.event.DocumentEvent e ) { setter.accept( field.getText( ) ); }
            @Override public void removeUpdate( final javax.swing.event.DocumentEvent e ) { setter.accept( field.getText( ) ); }
            @Override public void changedUpdate( final javax.swing.event.DocumentEvent e ) { setter.accept( field.getText( ) ); }
        } );
    }

    public boolean init( )
    {
        // initialise controls
        setLocationRelativeTo( null );
        grpFilter.add( radFilterNearest );
        grpFilter.add( radFilterBicubic );
        grpFilter.add( radFilterHqx );
        java.util.Hashtable<Integer,JLabel> labelTable = new java.util.Hashtable<Integer,JLabel>( );
        for( int index = 0; index < 9; index++ )
            labelTable.put( index * 10, new JLabel( index + "x" ) );
        sldScaling.setLabelTable( labelTable );
        sldScaling.setPaintLabels( true );
        sldScaling.setSnapToTicks( true );
        
        // load existing settings
        Properties properties = Main.getInstance( ).getProperties( );
        alwaysShowShimejiChooser = Boolean.parseBoolean( properties.getProperty( "AlwaysShowShimejiChooser", "false" ) );
        alwaysShowInformationScreen = Boolean.parseBoolean( properties.getProperty( "AlwaysShowInformationScreen", "false" ) );
        alwaysOnTopDebugWindow = Boolean.parseBoolean( properties.getProperty( "AlwaysOnTopDebugWindow", "false" ) );
        alwaysOnTop = Boolean.parseBoolean( properties.getProperty( "AlwaysOnTop", "true" ) );
        String filterText = Main.getInstance( ).getProperties( ).getProperty( "Filter", "false" );
        filter = "nearest";
        if( filterText.equalsIgnoreCase( "true" ) || filterText.equalsIgnoreCase( "hqx" ) )
            filter = "hqx";
        else if( filterText.equalsIgnoreCase( "bicubic" ) )
            filter = "bicubic";
        opacity = Double.parseDouble( properties.getProperty( "Opacity", "1.0" ) );
        scaling = Double.parseDouble( properties.getProperty( "Scaling", "1.0" ) );
        windowedMode = properties.getProperty( "Environment", "generic" ).equals( "virtual" );
        String[ ] windowArray = properties.getProperty( "WindowSize", "600x500" ).split( "x" );
        windowSize = new Dimension( Integer.parseInt( windowArray[ 0 ] ), Integer.parseInt( windowArray[ 1 ] ) );
        backgroundColour = Color.decode( properties.getProperty( "Background", "#00FF00" ) );
        backgroundImage = properties.getProperty( "BackgroundImage", "" );
        backgroundMode = properties.getProperty( "BackgroundMode", "centre" );
        float menuScaling = Float.parseFloat( properties.getProperty( "MenuDPI", "96" ) ) / 96;
        chkAlwaysShowShimejiChooser.setSelected( alwaysShowShimejiChooser );
        chkAlwaysShowInformationScreen.setSelected( alwaysShowInformationScreen );
        chkAlwaysOnTopDebugWindow.setSelected( alwaysOnTopDebugWindow );
        chkAlwaysOnTop.setSelected( alwaysOnTop );
        if( filter.equals( "bicubic" ) )
            radFilterBicubic.setSelected( true );
        else if( filter.equals( "hqx" ) )
            radFilterHqx.setSelected( true );
        else
            radFilterNearest.setSelected( true );
        sldOpacity.setValue( (int)( opacity * 100 ) );
        sldScaling.setValue( (int)( scaling * 10 ) );
        
        bubbleWidth    = Integer.parseInt( properties.getProperty( "BubbleWidth",    "180" ) );
        bubbleFontSize = Integer.parseInt( properties.getProperty( "BubbleFontSize", "14"  ) );
        try { bubbleOffset = Math.max( -100, Math.min( 150, Integer.parseInt( properties.getProperty( "BubbleOffset", "50" ).trim() ) ) ); }
        catch( final NumberFormatException ex ) { bubbleOffset = 50; }
        bubbleFontName = properties.getProperty( "BubbleFontName", "" );
        bubbleBg       = Boolean.parseBoolean( properties.getProperty( "BubbleBackground", "false" ) );
        aiEnabled      = Boolean.parseBoolean( properties.getProperty( "AiEnabled", "true" ).trim( ) );
        whisperVoiceEnabled = com.group_finity.mascot.assistant.AssistantShared.whisperVoiceEnabled( properties, aiEnabled );
        ollamaModel    = properties.getProperty( "OllamaModel",   "gemma4:e2b-it-qat" );
        visionModel    = properties.getProperty( "VisionModel",   "gemma4:e2b-it-qat" );
        aiProvider     = properties.getProperty( "AiProvider",    "ollama" );
        embeddedModelPath = properties.getProperty( "EmbeddedModelPath", com.group_finity.mascot.assistant.AiSettings.DEFAULT_EMBEDDED_MODEL );
        embeddedProjectorPath = properties.getProperty( "EmbeddedProjectorPath", com.group_finity.mascot.assistant.AiSettings.DEFAULT_EMBEDDED_PROJECTOR );
        embeddedEmbeddingPath = properties.getProperty( "EmbeddedEmbeddingPath", "" );
        embeddedGpuLayers = com.group_finity.mascot.assistant.AiSettings.embeddedNumber( "EmbeddedGpuLayers", -1, -1, 999 );
        embeddedThreads = com.group_finity.mascot.assistant.AiSettings.embeddedNumber( "EmbeddedThreads", 4, 1, 64 );
        embeddedContext = com.group_finity.mascot.assistant.AiSettings.embeddedNumber( "EmbeddedContext", 8192, 1024, 32768 );
        embeddedDesktopPacing = Boolean.parseBoolean( properties.getProperty( "EmbeddedDesktopPacing", "true" ).trim() );
        aiBaseUrl      = properties.getProperty( "AiBaseUrl",     "" );
        aiApiKey       = com.group_finity.mascot.assistant.AiSettings.storedApiKey( );
        aiTextModel    = properties.getProperty( "AiTextModel",   "" );
        aiVisionModel  = properties.getProperty( "AiVisionModel", "" );
        aiEmbeddingModel = properties.getProperty( "AiEmbeddingModel", "" );
        whisperModel   = properties.getProperty( "WhisperModel",  "tiny" );
        try { whisperThreads = Math.max( 1, Math.min( 16,
            Integer.parseInt( properties.getProperty( "WhisperThreads", "1" ) ) ) ); }
        catch( NumberFormatException ignored ) { whisperThreads = 1; }
        try { voicePollMs = Integer.parseInt( properties.getProperty( "VoicePollMs", "6000" ) ); }
        catch( NumberFormatException ignored ) { voicePollMs = 6000; }

        for( String item : properties.getProperty( "InteractiveWindows", "" ).split( "/" ) )
            if( !item.isEmpty( ) )
                listData.add( item );
        lstInteractiveWindows.setListData( listData.toArray( ) );
        for( String item : properties.getProperty( "InteractiveWindowsBlacklist", "" ).split( "/" ) )
            if( !item.isEmpty( ) )
                blacklistData.add( item );
        lstInteractiveWindowsBlacklist.setListData( blacklistData.toArray( ) );
        
        // The obsolete theme form remains in the generated template for now,
        // but is no longer mounted or persisted. AppearancePalettes owns colors.
        primaryColour1 = Color.decode( "#1EA6EB" );
        primaryColour2 = Color.decode( "#28B0F5" );
        primaryColour3 = Color.decode( "#32BAFF" );
        secondaryColour1 = Color.decode( "#BCBCBE" );
        secondaryColour2 = Color.decode( "#C6C6C8" );
        secondaryColour3 = Color.decode( "#D0D0D2" );
        blackColour = Color.BLACK;
        whiteColour = Color.WHITE;
        font = Font.decode( "SansSerif-PLAIN-12" );
        font = font.deriveFont( font.getSize( ) * menuScaling );
        pnlPrimaryColour1Preview.setBackground( primaryColour1 );
        txtPrimaryColour1.setText( String.format( "#%02X%02X%02X", primaryColour1.getRed( ), primaryColour1.getGreen( ), primaryColour1.getBlue( ) ) );
        pnlPrimaryColour2Preview.setBackground( primaryColour2 );
        txtPrimaryColour2.setText( String.format( "#%02X%02X%02X", primaryColour2.getRed( ), primaryColour2.getGreen( ), primaryColour2.getBlue( ) ) );
        pnlSecondaryColour1Preview.setBackground( secondaryColour1 );
        txtSecondaryColour1.setText( String.format( "#%02X%02X%02X", secondaryColour1.getRed( ), secondaryColour1.getGreen( ), secondaryColour1.getBlue( ) ) );
        pnlSecondaryColour2Preview.setBackground( secondaryColour2 );
        txtSecondaryColour2.setText( String.format( "#%02X%02X%02X", secondaryColour2.getRed( ), secondaryColour2.getGreen( ), secondaryColour2.getBlue( ) ) );
        pnlSecondaryColour3Preview.setBackground( secondaryColour3 );
        txtSecondaryColour3.setText( String.format( "#%02X%02X%02X", secondaryColour3.getRed( ), secondaryColour3.getGreen( ), secondaryColour3.getBlue( ) ) );
        pnlBlackColourPreview.setBackground( blackColour );
        txtBlackColour.setText( String.format( "#%02X%02X%02X", blackColour.getRed( ), blackColour.getGreen( ), blackColour.getBlue( ) ) );
        pnlWhiteColourPreview.setBackground( whiteColour );
        txtWhiteColour.setText( String.format( "#%02X%02X%02X", whiteColour.getRed( ), whiteColour.getGreen( ), whiteColour.getBlue( ) ) );
        sldMenuOpacity.setValue( (int)( menuOpacity * 100 ) );
        
        chkWindowModeEnabled.setSelected( windowedMode );
        spnWindowWidth.setBackground( txtBackgroundColour.getBackground( ) );
        spnWindowHeight.setBackground( txtBackgroundColour.getBackground( ) );
        spnWindowWidth.setEnabled( windowedMode );
        spnWindowHeight.setEnabled( windowedMode );
        spnWindowWidth.setValue( windowSize.width );
        spnWindowHeight.setValue( windowSize.height );
        txtBackgroundColour.setText( String.format( "#%02X%02X%02X", backgroundColour.getRed( ), backgroundColour.getGreen( ), backgroundColour.getBlue( ) ) );
        btnBackgroundColourChange.setEnabled( windowedMode );
        btnBackgroundImageChange.setEnabled( windowedMode );
        pnlBackgroundPreview.setBackground( backgroundColour );
        if( backgroundImage != null )
        {
            try
            {
                Dimension size = pnlBackgroundImage.getPreferredSize( );
                refreshBackgroundImage( );
                pnlBackgroundImage.setPreferredSize( size );
            }
            catch( Exception e )
            {
                backgroundImage = null;
                lblBackgroundImage.setIcon( null );
            }
        }
        cmbBackgroundImageMode.setEnabled( windowedMode && backgroundImage != null );
        btnBackgroundImageRemove.setEnabled( windowedMode && backgroundImage != null );
        
        lightingProfile = LightingProfiles.activeName( properties );
        final LightingProfiles.Profile lighting = LightingProfiles.current( properties );
        lightingStrength = lighting.strength;
        lightingBrightness = lighting.brightness;
        buildGeneralTab( properties );
        restoreLightingValuesUnlessDone( properties );

        // localisation
        ResourceBundle language = Main.getInstance( ).getLanguageBundle( );
        setTitle( language.getString( "Settings" ) );
        pnlTabs.setTitleAt( 0, language.getString( "General" ) );
        pnlTabs.setTitleAt( 1, language.getString( "InteractiveWindows" ) );
        pnlTabs.setTitleAt( 2, language.getString( "Theme" ) );
        pnlTabs.setTitleAt( 3, language.getString( "WindowMode" ) );
        pnlTabs.setTitleAt( pnlTabs.indexOfTab( "About" ) >= 0 ? pnlTabs.indexOfTab( "About" ) : 4, language.getString( "About" ) );
        lblShimejiEE.setText( "Koaibo" );
        lblDevelopedBy.setText( language.getString( "DevelopedBy" ) );
        chkAlwaysShowShimejiChooser.setText( language.getString( "AlwaysShowShimejiChooser" ) );
        chkAlwaysShowInformationScreen.setText( language.getString( "AlwaysShowInformationScreen" ) );
        chkAlwaysOnTopDebugWindow.setText( language.getString( "AlwaysOnTopDebugWindow" ) );
        chkAlwaysOnTop.setText( language.containsKey( "AlwaysOnTop" ) ? language.getString( "AlwaysOnTop" ) : "Always On Top" );
        lblOpacity.setText( language.getString( "Opacity" ) );
        lblScaling.setText( language.getString( "Scaling" ) );
        lblFilter.setText( language.getString( "FilterOptions" ) );
        radFilterNearest.setText( language.getString( "NearestNeighbour" ) );
        radFilterHqx.setText( language.getString( "Filter" ) );
        radFilterBicubic.setText( language.getString( "BicubicFilter" ) );
        btnAddInteractiveWindow.setText( language.getString( "Add" ) );
        btnRemoveInteractiveWindow.setText( language.getString( "Remove" ) );
        lblPrimaryColour1.setText( language.getString( "PrimaryColour1" ) );
        lblPrimaryColour2.setText( language.getString( "PrimaryColour2" ) );
        lblSecondaryColour1.setText( language.getString( "SecondaryColour1" ) );
        lblSecondaryColour2.setText( language.getString( "SecondaryColour2" ) );
        lblSecondaryColour3.setText( language.getString( "SecondaryColour3" ) );
        lblBlackColour.setText( language.getString( "BlackColour" ) );
        lblWhiteColour.setText( language.getString( "WhiteColour" ) );
        lblMenuOpacity.setText( language.getString( "MenuOpacity" ) );
        btnChangeFont.setText( language.getString( "ChangeFont" ) );
        btnReset.setText( language.getString( "Reset" ) );
        chkWindowModeEnabled.setText( language.getString( "WindowedModeEnabled" ) );
        lblDimensions.setText( language.getString( "Dimensions" ) );
        lblBackground.setText( language.getString( "Background" ) );
        btnBackgroundColourChange.setText( language.getString( "Change" ) );
        btnBackgroundImageChange.setText( language.getString( "Change" ) );
        cmbBackgroundImageMode.addItem( language.getString( "BackgroundModeCentre" ) );
        cmbBackgroundImageMode.addItem( language.getString( "BackgroundModeFill" ) );
        cmbBackgroundImageMode.addItem( language.getString( "BackgroundModeFit" ) );
        cmbBackgroundImageMode.addItem( language.getString( "BackgroundModeStretch" ) );
        btnBackgroundImageRemove.setText( language.getString( "Remove" ) );
        // About tab: this fork's own identity (the localized strings still name upstream Shimeji-ee)
        lblShimejiEE.setText( "koaibo" );
        lblDevelopedBy.setText( language.getString( "DevelopedBy" ) );
        btnWebsite.setText( "GitHub" );
        javax.swing.JButton updateButton = new javax.swing.JButton("Check for updates");
        updateButton.setToolTipText("Check this fork’s stable releases on GitHub");
        updateButton.setEnabled(ReleaseUpdater.VERSION != null);
        updateButton.addActionListener(e -> ReleaseUpdater.checkFrom(updateButton));
        if (!com.sun.jna.Platform.isLinux()) pnlAboutButtons.add(updateButton, 0);
        else if ("1".equals(System.getenv("KOAIBO_MANAGED"))) {
            for (var listener : updateButton.getActionListeners()) updateButton.removeActionListener(listener);
            updateButton.setEnabled(true);
            updateButton.setToolTipText("Check GitHub for a newer Linux preview and stage it for next launch");
            updateButton.setText("Check and download update");
            updateButton.addActionListener(e -> linuxSetup("--check-updates"));
            pnlAboutButtons.add(updateButton, 0);
            var setup = new javax.swing.JButton("Linux setup");
            setup.addActionListener(e -> linuxSetup("--configure"));
            pnlAboutButtons.add(setup, 0);
        }
        btnDiscord.setText( "Shimeji-ee" );
        btnPatreon.setVisible( false );
        btnDone.setText( language.getString( "Done" ) );
        btnCancel.setText( language.getString( "Cancel" ) );
        
        // come back around to this one now that the dropdown is populated
        for( int index = 0; index < backgroundModes.length; index++ )
        {
            if( backgroundMode.equals( backgroundModes[ index ] ) )
            {
                cmbBackgroundImageMode.setSelectedIndex( index );
                break;
            }
        }
        // ── Chat Bubbles Tab (built here so property values are already loaded) ──
        javax.swing.JPanel pnlChatBubbles = new javax.swing.JPanel();
        pnlChatBubbles.setLayout(new javax.swing.BoxLayout(pnlChatBubbles, javax.swing.BoxLayout.Y_AXIS));
        pnlChatBubbles.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12));

        final javax.swing.JLabel lblWidth = new javax.swing.JLabel("Bubble Width: " + bubbleWidth + "px");
        lblWidth.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JSlider sldBubbleWidth = new javax.swing.JSlider(100, 400, bubbleWidth);
        sldBubbleWidth.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        sldBubbleWidth.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 40));
        sldBubbleWidth.addChangeListener(e -> {
            bubbleWidth = sldBubbleWidth.getValue();
            lblWidth.setText("Bubble Width: " + bubbleWidth + "px");
        });

        final javax.swing.JLabel lblFontSize = new javax.swing.JLabel("Font Size: " + bubbleFontSize + "pt");
        lblFontSize.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JSlider sldBubbleFontSize = new javax.swing.JSlider(8, 32, bubbleFontSize);
        sldBubbleFontSize.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        sldBubbleFontSize.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 40));
        sldBubbleFontSize.addChangeListener(e -> {
            bubbleFontSize = sldBubbleFontSize.getValue();
            lblFontSize.setText("Font Size: " + bubbleFontSize + "pt");
        });

        final javax.swing.JLabel lblOffset = new javax.swing.JLabel("Horizontal Offset: " + bubbleOffset + "% of mascot height (in front)");
        lblOffset.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblOffset.setToolTipText("Where the bubble sits relative to the mascot: 0 = centered over it, positive = in front of it, negative = behind it.");
        final javax.swing.JSlider sldBubbleOffset = new javax.swing.JSlider(-100, 150, bubbleOffset);
        sldBubbleOffset.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        sldBubbleOffset.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 40));
        sldBubbleOffset.addChangeListener(e -> {
            bubbleOffset = sldBubbleOffset.getValue();
            lblOffset.setText("Horizontal Offset: " + bubbleOffset + "% of mascot height (in front)");
        });

        final javax.swing.JLabel lblFont = new javax.swing.JLabel("Font:");
        lblFont.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final String[] availFonts = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        final String[] fontChoices = new String[availFonts.length + 1];
        fontChoices[0] = "(Default)";
        System.arraycopy(availFonts, 0, fontChoices, 1, availFonts.length);
        final javax.swing.JComboBox<String> cmbFont = new javax.swing.JComboBox<>(fontChoices);
        cmbFont.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        cmbFont.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));
        cmbFont.setSelectedItem(bubbleFontName.isEmpty() ? "(Default)" : bubbleFontName);
        cmbFont.addActionListener(e -> {
            String sel = (String) cmbFont.getSelectedItem();
            bubbleFontName = "(Default)".equals(sel) ? "" : sel;
        });

        final javax.swing.JCheckBox chkBubbleBg = new javax.swing.JCheckBox("Show chat bubble background", bubbleBg);
        chkBubbleBg.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        chkBubbleBg.addActionListener(e -> bubbleBg = chkBubbleBg.isSelected());

        pnlChatBubbles.add(lblWidth);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(sldBubbleWidth);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(10));
        pnlChatBubbles.add(lblFontSize);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(sldBubbleFontSize);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(10));
        pnlChatBubbles.add(lblOffset);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(sldBubbleOffset);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(10));
        pnlChatBubbles.add(lblFont);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(cmbFont);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(12));
        pnlChatBubbles.add(chkBubbleBg);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(12));

        // ── AI provider / model selectors ─────────────────────────────────
        final boolean remoteInit = "openai".equalsIgnoreCase( aiProvider );
        final String initText = remoteInit
            ? ( aiTextModel.isEmpty( ) ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_MODEL : aiTextModel )
            : ollamaModel;
        final String initVision = remoteInit
            ? ( aiVisionModel.isEmpty( ) ? initText : aiVisionModel )
            : visionModel;
        if( remoteInit )
        {
            aiTextModel   = initText;
            aiVisionModel = initVision;
        }

        final javax.swing.JLabel lblProvider = new javax.swing.JLabel("AI Provider:");
        lblProvider.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JComboBox<String> cmbProvider = new javax.swing.JComboBox<>(
            new String[]{ "Local Ollama", "OpenAI-compatible API", "Built-in llama.cpp" });
        cmbProvider.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        cmbProvider.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));
        cmbProvider.setSelectedIndex( "embedded".equalsIgnoreCase( aiProvider ) ? 2 : remoteInit ? 1 : 0 );

        final javax.swing.JLabel lblBaseUrl = new javax.swing.JLabel("API Base URL:");
        lblBaseUrl.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JTextField txtBaseUrl = new javax.swing.JTextField(
            aiBaseUrl.isEmpty( ) ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_BASE_URL : aiBaseUrl );
        txtBaseUrl.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        txtBaseUrl.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));

        final javax.swing.JLabel lblApiKey = new javax.swing.JLabel("API Key:");
        lblApiKey.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JPasswordField txtApiKey = new javax.swing.JPasswordField(aiApiKey, 20);
        txtApiKey.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        txtApiKey.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));

        final javax.swing.JLabel lblKeyHint = new javax.swing.JLabel(
            com.sun.jna.Platform.isLinux() ? "Saved to your desktop keyring. SHIMEJI_AI_API_KEY overrides this field." :
            "<html>Stored in conf/api.properties (not committed). Set SHIMEJI_AI_API_KEY<br>"
            + "to keep the key entirely out of the install folder.</html>");
        lblKeyHint.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblKeyHint.setFont(lblKeyHint.getFont().deriveFont(lblKeyHint.getFont().getSize2D() - 1f));

        final javax.swing.JButton btnRefreshModels = new javax.swing.JButton("Load models");
        btnRefreshModels.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        // ── Text / vision model selectors ─────────────────────────────────
        final javax.swing.JLabel lblModel = new javax.swing.JLabel("Text Model:");
        lblModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JComboBox<String> cmbModel = new javax.swing.JComboBox<>();
        cmbModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        cmbModel.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));
        cmbModel.addItem(initText); // always start with current

        final javax.swing.JLabel lblVisionModel = new javax.swing.JLabel("Vision Model:");
        lblVisionModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JComboBox<String> cmbVisionModel = new javax.swing.JComboBox<>();
        cmbVisionModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        cmbVisionModel.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));
        cmbVisionModel.addItem(initVision);

        final javax.swing.JLabel lblEmbeddingModel = new javax.swing.JLabel(
            "Embedding Model (optional, semantic drive search):");
        lblEmbeddingModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final String initEmbedding = remoteInit && aiEmbeddingModel.isEmpty( )
            ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_EMBEDDING
            : aiEmbeddingModel;
        if( remoteInit && aiEmbeddingModel.isEmpty( ) ) aiEmbeddingModel = initEmbedding;
        final javax.swing.JTextField txtEmbeddingModel = new javax.swing.JTextField(
            initEmbedding, 20);
        txtEmbeddingModel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        txtEmbeddingModel.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));

        final javax.swing.JPanel embeddedPanel = new javax.swing.JPanel();
        embeddedPanel.setLayout( new javax.swing.BoxLayout( embeddedPanel, javax.swing.BoxLayout.Y_AXIS ) );
        embeddedPanel.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        final javax.swing.JTextField embeddedModelField = new javax.swing.JTextField( embeddedModelPath );
        final javax.swing.JTextField embeddedProjectorField = new javax.swing.JTextField( embeddedProjectorPath );
        final javax.swing.JSpinner gpuLayersField = new javax.swing.JSpinner( new javax.swing.SpinnerNumberModel( embeddedGpuLayers, -1, 999, 1 ) );
        final javax.swing.JSpinner threadsField = new javax.swing.JSpinner( new javax.swing.SpinnerNumberModel( embeddedThreads, 1, 64, 1 ) );
        final javax.swing.JSpinner contextField = new javax.swing.JSpinner( new javax.swing.SpinnerNumberModel( embeddedContext, 1024, 32768, 1024 ) );
        embeddedPanel.setBorder( javax.swing.BorderFactory.createEmptyBorder( 4, 0, 0, 0 ) );
        embeddedPanel.add( settingsSection( "Local model files" ) );
        embeddedPanel.add( wrappingNote( "Download the recommended model and vision files, or choose GGUF files you already have." ) );
        for( final javax.swing.JComponent field : new javax.swing.JComponent[]{
                embeddedModelField, embeddedProjectorField, gpuLayersField, threadsField, contextField } )
        {
            field.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
            field.setMaximumSize( new Dimension( Integer.MAX_VALUE, 30 ) );
        }
        embeddedPanel.add( new javax.swing.JLabel( "GGUF model path" ) );
        embeddedPanel.add( embeddedModelField );
        embeddedPanel.add( new javax.swing.JLabel( "Matching vision projector path (optional for text)" ) );
        embeddedPanel.add( embeddedProjectorField );
        final javax.swing.JTextField embeddedEmbeddingField = new javax.swing.JTextField( embeddedEmbeddingPath );
        embeddedPanel.add( new javax.swing.JLabel( "Optional embedding GGUF path (semantic drive search)" ) );
        embeddedEmbeddingField.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        embeddedEmbeddingField.setMaximumSize( new Dimension( Integer.MAX_VALUE, 30 ) );
        embeddedPanel.add( embeddedEmbeddingField );
        onDocumentChange( embeddedEmbeddingField, v -> embeddedEmbeddingPath = v.trim( ) );
        final javax.swing.JButton downloadEmbedded = new javax.swing.JButton( "Download Gemma 4 E2B IT QAT (4.34 GB)" );
        downloadEmbedded.addActionListener( e -> com.group_finity.mascot.assistant.EmbeddedModelDownload.start(
            this, () -> {
                embeddedModelField.setText( com.group_finity.mascot.assistant.AiSettings.DEFAULT_EMBEDDED_MODEL );
                embeddedProjectorField.setText( com.group_finity.mascot.assistant.AiSettings.DEFAULT_EMBEDDED_PROJECTOR );
            } ) );
        downloadEmbedded.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        embeddedPanel.add( javax.swing.Box.createVerticalStrut( 8 ) );
        embeddedPanel.add( downloadEmbedded );
        embeddedPanel.add( javax.swing.Box.createVerticalStrut( 16 ) );
        embeddedPanel.add( settingsSection( "Performance" ) );
        embeddedPanel.add( new javax.swing.JLabel( "GPU layers (-1 automatic/all, 0 CPU only)" ) );
        embeddedPanel.add( gpuLayersField );
        embeddedPanel.add( new javax.swing.JLabel( "CPU threads" ) );
        embeddedPanel.add( threadsField );
        embeddedPanel.add( new javax.swing.JLabel( "Context tokens" ) );
        embeddedPanel.add( contextField );
        final javax.swing.JCheckBox desktopPacingField = new javax.swing.JCheckBox(
            "Prioritize desktop responsiveness", embeddedDesktopPacing );
        desktopPacingField.setToolTipText( "Wait briefly when the desktop is busy and run inference in smaller batches." );
        desktopPacingField.addActionListener( e -> embeddedDesktopPacing = desktopPacingField.isSelected() );
        embeddedPanel.add( desktopPacingField );
        onDocumentChange( embeddedModelField, v -> embeddedModelPath = v.trim( ) );
        onDocumentChange( embeddedProjectorField, v -> embeddedProjectorPath = v.trim( ) );
        gpuLayersField.addChangeListener( e -> embeddedGpuLayers = (Integer)gpuLayersField.getValue( ) );
        threadsField.addChangeListener( e -> embeddedThreads = (Integer)threadsField.getValue( ) );
        contextField.addChangeListener( e -> embeddedContext = (Integer)contextField.getValue( ) );

        final javax.swing.JPanel apiPanel = settingsColumn();
        apiPanel.setBorder( javax.swing.BorderFactory.createEmptyBorder( 4, 0, 0, 0 ) );
        apiPanel.add( settingsSection( "API connection" ) );
        apiPanel.add( lblBaseUrl );
        apiPanel.add( txtBaseUrl );
        apiPanel.add( javax.swing.Box.createVerticalStrut( 8 ) );
        apiPanel.add( lblApiKey );
        apiPanel.add( txtApiKey );
        apiPanel.add( lblKeyHint );
        apiPanel.add( javax.swing.Box.createVerticalStrut( 8 ) );
        apiPanel.add( lblEmbeddingModel );
        apiPanel.add( txtEmbeddingModel );

        final javax.swing.JPanel serverModels = settingsColumn();
        serverModels.setBorder( javax.swing.BorderFactory.createEmptyBorder( 12, 0, 0, 0 ) );
        serverModels.add( settingsSection( "Server models" ) );
        serverModels.add( lblModel );
        serverModels.add( cmbModel );
        serverModels.add( javax.swing.Box.createVerticalStrut( 8 ) );
        serverModels.add( lblVisionModel );
        serverModels.add( cmbVisionModel );
        serverModels.add( javax.swing.Box.createVerticalStrut( 8 ) );
        serverModels.add( btnRefreshModels );

        // Only show the controls for the selected provider.
        final Runnable updateProviderControls = () -> {
            final boolean remote = cmbProvider.getSelectedIndex( ) == 1;
            final boolean embedded = cmbProvider.getSelectedIndex( ) == 2;
            embeddedPanel.setVisible( embedded );
            apiPanel.setVisible( remote );
            serverModels.setVisible( !embedded );
        };

        // Fetch model IDs for the selected provider in the background.
        final Runnable refreshModels = () -> {
            if( "embedded".equals( aiProvider ) ) return;
            new Thread( () -> {
            final boolean remote = "openai".equals( aiProvider );
            final java.util.List<String> models = fetchModelIds(
                remote ? "openai" : "ollama",
                txtBaseUrl.getText( ).trim( ),
                new String( txtApiKey.getPassword( ) ).trim( ) );
            if( models.isEmpty( ) ) return;
            javax.swing.SwingUtilities.invokeLater( () -> {
                final String wantText = remote
                    ? ( aiTextModel.isEmpty( ) ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_MODEL : aiTextModel )
                    : ollamaModel;
                final String wantVision = remote
                    ? ( aiVisionModel.isEmpty( ) ? wantText : aiVisionModel )
                    : visionModel;

                cmbModel.removeAllItems( );
                for( final String m : models ) cmbModel.addItem( m );
                cmbModel.setSelectedItem( wantText );
                if( cmbModel.getSelectedIndex( ) < 0 && cmbModel.getItemCount( ) > 0 )
                    cmbModel.setSelectedIndex( 0 );

                cmbVisionModel.removeAllItems( );
                for( final String m : models ) cmbVisionModel.addItem( m );
                cmbVisionModel.setSelectedItem( wantVision );
                if( cmbVisionModel.getSelectedIndex( ) < 0 && cmbVisionModel.getItemCount( ) > 0 )
                    cmbVisionModel.setSelectedIndex( 0 );
            });
        }, "ai-model-fetch" ).start( );
        };

        cmbProvider.addActionListener( e -> {
            final boolean remote = cmbProvider.getSelectedIndex( ) == 1;
            aiProvider = cmbProvider.getSelectedIndex( ) == 2 ? "embedded" : remote ? "openai" : "ollama";
            updateProviderControls.run( );
            if( "embedded".equals( aiProvider ) ) return;
            // Show the model names saved for the newly selected provider, then refresh.
            cmbModel.removeAllItems( );
            cmbModel.addItem( remote
                ? ( aiTextModel.isEmpty( ) ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_MODEL : aiTextModel )
                : ollamaModel );
            cmbVisionModel.removeAllItems( );
            cmbVisionModel.addItem( remote
                ? ( aiVisionModel.isEmpty( )
                    ? ( aiTextModel.isEmpty( )
                        ? com.group_finity.mascot.assistant.AiSettings.DEFAULT_OPENAI_MODEL
                        : aiTextModel )
                    : aiVisionModel )
                : visionModel );
            refreshModels.run( );
        });

        btnRefreshModels.addActionListener( e -> refreshModels.run( ) );

        cmbModel.addActionListener( e -> {
            if( "embedded".equals( aiProvider ) ) return;
            final String sel = (String) cmbModel.getSelectedItem( );
            if( sel == null || sel.isEmpty( ) ) return;
            if( "openai".equals( aiProvider ) ) aiTextModel = sel;
            else ollamaModel = sel;
        });

        cmbVisionModel.addActionListener( e -> {
            if( "embedded".equals( aiProvider ) ) return;
            final String sel = (String) cmbVisionModel.getSelectedItem( );
            if( sel == null || sel.isEmpty( ) ) return;
            if( "openai".equals( aiProvider ) ) aiVisionModel = sel;
            else visionModel = sel;
        });

        updateProviderControls.run( );

        onDocumentChange( txtBaseUrl,        v -> aiBaseUrl = v.trim( ) );
        onDocumentChange( txtApiKey,         v -> aiApiKey = v );
        onDocumentChange( txtEmbeddingModel, v -> aiEmbeddingModel = v.trim( ) );

        final javax.swing.JCheckBox chkAiEnabled = new javax.swing.JCheckBox("Enable AI (chat replies, reactions, screen and system audio)", aiEnabled);
        chkAiEnabled.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        chkAiEnabled.setToolTipText("Controls generated replies and AI reactions. Voice recognition has its own setting.");
        chkAiEnabled.addActionListener(e -> aiEnabled = chkAiEnabled.isSelected());
        pnlChatBubbles.add(chkAiEnabled);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(12));
        pnlChatBubbles.add(lblProvider);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(cmbProvider);
        pnlChatBubbles.add( javax.swing.Box.createVerticalStrut( 12 ) );
        pnlChatBubbles.add( embeddedPanel );
        pnlChatBubbles.add( apiPanel );
        pnlChatBubbles.add( serverModels );

        // Populate the dropdowns for the initially selected provider.
        refreshModels.run( );

        // ── Voice poll interval ───────────────────────────────────────────
        // Snap to multiples of 40 ms; round loaded value to nearest multiple
        final int pollSnapped = Math.max( 1000, Math.min( 10000,
            (int) Math.round( voicePollMs / 40.0 ) * 40 ) );
        voicePollMs = pollSnapped;
        final javax.swing.JLabel lblPoll = new javax.swing.JLabel(
            "Voice poll interval: " + voicePollMs + " ms (takes effect on restart)");
        lblPoll.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JSlider sldPoll = new javax.swing.JSlider(1000, 10000, pollSnapped);
        sldPoll.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        sldPoll.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 40));
        sldPoll.setMinorTickSpacing(40);
        sldPoll.setMajorTickSpacing(2000);
        sldPoll.setPaintTicks(true);
        sldPoll.setSnapToTicks(true);
        sldPoll.addChangeListener(e -> {
            voicePollMs = sldPoll.getValue();
            lblPoll.setText("Voice poll interval: " + voicePollMs + " ms (takes effect on restart)");
        });

        pnlChatBubbles.add(lblPoll);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(sldPoll);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(12));

        // ── Whisper model selector ────────────────────────────────────────
        final javax.swing.JLabel lblWhisper = new javax.swing.JLabel("Whisper Model (takes effect on restart):");
        lblWhisper.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JComboBox<String> cmbWhisper = new javax.swing.JComboBox<>(
                new String[]{ "tiny", "base", "small", "medium" });
        cmbWhisper.setSelectedItem(whisperModel);
        cmbWhisper.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        cmbWhisper.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 30));
        cmbWhisper.addActionListener(e -> {
            final String sel = (String) cmbWhisper.getSelectedItem();
            if (sel != null) whisperModel = sel;
        });

        pnlChatBubbles.add(lblWhisper);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(cmbWhisper);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(12));

        // ── Whisper thread count ──────────────────────────────────────────
        // Whisper runs in its own process, outside koaibo's reserved core set.
        // The JVM's live processor count shrinks after affinity is applied.
        final int maxThreads = Math.max( 1,
            com.group_finity.mascot.environment.ProcessPriorityUtil.hostLogicalCoreCount()
            - com.group_finity.mascot.environment.ProcessPriorityUtil.reservedCoreCount() );
        final javax.swing.JLabel lblThreads = new javax.swing.JLabel(
            "Whisper CPU Threads: " + whisperThreads + " (takes effect on restart)" );
        lblThreads.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        final javax.swing.JSlider sldThreads = new javax.swing.JSlider( 1, maxThreads, whisperThreads );
        sldThreads.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        sldThreads.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 40));
        sldThreads.setMajorTickSpacing( Math.max( 1, maxThreads / 4 ) );
        sldThreads.setMinorTickSpacing( 1 );
        sldThreads.setPaintTicks( true );
        sldThreads.setPaintLabels( true );
        sldThreads.setSnapToTicks( true );
        sldThreads.addChangeListener(e -> {
            whisperThreads = sldThreads.getValue();
            lblThreads.setText( "Whisper CPU Threads: " + whisperThreads + " (takes effect on restart)" );
        });

        pnlChatBubbles.add(lblThreads);
        pnlChatBubbles.add(javax.swing.Box.createVerticalStrut(2));
        pnlChatBubbles.add(sldThreads);
        pnlChatBubbles.add(javax.swing.Box.createVerticalGlue());

        // Rehome the existing controls into separate Chat, Bubble, and Voice
        // sections. Reparenting preserves every listener and the Done save path.
        final javax.swing.JPanel bubbleControls = settingsColumn();
        final javax.swing.JPanel providerControls = settingsColumn();
        final javax.swing.JPanel voiceControls = settingsColumn();
        final javax.swing.JPanel[] sections = { bubbleControls, providerControls, voiceControls };
        int section = 0;
        for( final java.awt.Component c : pnlChatBubbles.getComponents() )
        {
            if( c == chkAiEnabled ) section = 1;
            if( c == lblPoll ) section = 2;
            sections[section].add( c );
        }
        final javax.swing.JTabbedPane chatGroups = new javax.swing.JTabbedPane();
        chatGroups.addTab( "Provider & Models", columnScroll( providerControls ) );
        chatGroups.addTab( "Bubble Appearance", columnScroll( bubbleControls ) );
        voiceControls.add(settingsSection("Mascot sound effects"), 0);
        voiceControls.add(option(properties, "Sounds", true,
            Main.getInstance().getLanguageString("SoundEffects", "Sound effects")), 1);
        voiceControls.add(javax.swing.Box.createVerticalStrut(12), 2);
        final javax.swing.JCheckBox chkWhisperVoice = new javax.swing.JCheckBox(
            "Enable Whisper voice recognition", whisperVoiceEnabled );
        chkWhisperVoice.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        chkWhisperVoice.setToolTipText( "Listen for commands addressed to a mascot in Assistant Mode, even when AI replies are disabled." );
        chkWhisperVoice.addActionListener( e -> whisperVoiceEnabled = chkWhisperVoice.isSelected() );
        voiceControls.add( chkWhisperVoice, 3 );
        if (com.sun.jna.Platform.isLinux()) {
            voiceControls.add(option(properties, "LinuxSystemAudio", false,
                    "Use system audio for Assistant Mode"), 4);
            voiceControls.add(wrappingNote("Run ./setup-voice.sh in the Koaibo folder for local transcription. "
                    + "Voice recognition uses your default microphone. System audio uses the default output monitor."), 5);
        }
        integrations = new com.group_finity.mascot.assistant.IntegrationPanel(properties);
        chatGroups.addTab("Hermes & Voice", columnScroll(integrations));
        installSettingsNavigation( chatGroups, columnScroll( voiceControls ) );

        return true;

    }

    private static javax.swing.JPanel settingsColumn()
    {
        final javax.swing.JPanel panel = new javax.swing.JPanel();
        panel.setLayout( new javax.swing.BoxLayout( panel, javax.swing.BoxLayout.Y_AXIS ) );
        panel.setBorder( javax.swing.BorderFactory.createEmptyBorder( 12, 12, 12, 12 ) );
        return panel;
    }

    /**
     * Read-only text that wraps to the width it is given and never takes spare
     * height (a plain JTextArea in a BoxLayout column absorbs all of it).
     */
    private static javax.swing.JTextArea wrappingNote( final String text )
    {
        final javax.swing.JTextArea note = new javax.swing.JTextArea( text )
        {
            // Let GridBagLayout shrink it; its default minimum is its current width.
            @Override public Dimension getMinimumSize()
            {
                return new Dimension( 40, getPreferredSize().height );
            }

            @Override public Dimension getMaximumSize()
            {
                return new Dimension( Integer.MAX_VALUE, getPreferredSize().height );
            }
        };
        note.setEditable( false );
        note.setOpaque( false );
        note.setBorder( null );
        note.setLineWrap( true );
        note.setWrapStyleWord( true );
        note.setFocusable( false );
        note.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        return note;
    }

    /** Scroll view that follows the viewport's width, so page text wraps instead of being cut off. */
    private static final class FitWidthPage extends javax.swing.JPanel implements javax.swing.Scrollable
    {
        FitWidthPage( final javax.swing.JComponent page )
        {
            super( new java.awt.BorderLayout() );
            setOpaque( false );
            add( page );
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement( final java.awt.Rectangle r, final int o, final int d ) { return 16; }
        @Override public int getScrollableBlockIncrement( final java.awt.Rectangle r, final int o, final int d ) { return r.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight()
        {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    private static javax.swing.JScrollPane columnScroll( final javax.swing.JPanel panel )
    {
        final javax.swing.JScrollPane scroll = new javax.swing.JScrollPane( new FitWidthPage( panel ),
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER );
        scroll.setBorder( javax.swing.BorderFactory.createEmptyBorder() );
        scroll.getVerticalScrollBar().setUnitIncrement( 16 );
        return scroll;
    }

    private javax.swing.JComponent createAppearanceThemesPage( final Properties properties )
    {
        initialAppearancePalette = AppearancePalettes.active( properties );
        selectedAppearancePalette = initialAppearancePalette;
        customAppearancePalette = AppearancePalettes.custom( properties );
        final javax.swing.JPanel page = settingsColumn();
        final javax.swing.JLabel title = new javax.swing.JLabel( "Interface color palette" );
        title.setFont( title.getFont().deriveFont( java.awt.Font.BOLD, 16f ) );
        title.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        page.add( title );
        page.add( javax.swing.Box.createVerticalStrut( 8 ) );
        paletteSelector = new javax.swing.JComboBox<>();
        for( final AppearancePalettes.Palette preset : AppearancePalettes.PRESETS )
            paletteSelector.addItem( preset.name() );
        paletteSelector.addItem( "Custom" );
        paletteSelector.setSelectedItem( selectedAppearancePalette.name() );
        paletteSelector.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        paletteSelector.setMaximumSize( new Dimension( Integer.MAX_VALUE, 35 ) );
        page.add( paletteSelector );
        page.add( javax.swing.Box.createVerticalStrut( 8 ) );
        final javax.swing.JLabel note = new javax.swing.JLabel(
                "Changes preview live. Done saves; Cancel restores the previous palette." );
        note.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        page.add( note );
        page.add( javax.swing.Box.createVerticalStrut( 13 ) );
        palettePreview = new javax.swing.JPanel()
        {
            @Override protected void paintComponent( final java.awt.Graphics graphics )
            {
                final java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
                try
                {
                    final AppearancePalettes.Palette p = selectedAppearancePalette;
                    if( p == null ) return;
                    g.setRenderingHint( java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON );
                    final int w = getWidth(), h = getHeight();
                    g.setColor( p.get( 0 ) );
                    g.fillRoundRect( 0, 0, w - 1, h - 1, 15, 15 );
                    g.setColor( p.get( 1 ) );
                    g.fillRoundRect( 5, 5, w / 3, h - 10, 12, 12 );
                    g.setColor( p.get( 2 ) );
                    g.fillRoundRect( w / 3 + 15, 12, w * 2 / 3 - 29, h - 24, 12, 12 );
                    g.setColor( p.get( 5 ) );
                    g.fillRoundRect( 14, 27, w / 3 - 17, 27, 9, 9 );
                    g.setFont( getFont().deriveFont( java.awt.Font.BOLD, 13f ) );
                    g.setColor( p.get( 6 ) );
                    g.drawString( "Appearance", 22, 46 );
                    g.setColor( p.get( 7 ) );
                    g.drawString( "Welcome back!", w / 3 + 29, 39 );
                    g.setFont( getFont().deriveFont( 12f ) );
                    g.setColor( p.get( 8 ) );
                    g.drawString( "Your companions, your colors.", w / 3 + 29, 59 );
                    g.setColor( p.get( 6 ) );
                    g.fillRoundRect( w / 3 + 29, 73, 85, 24, 8, 8 );
                    g.setColor( p.get( 0 ) );
                    g.drawString( "Preview", w / 3 + 47, 89 );
                }
                finally { g.dispose(); }
            }
        };
        palettePreview.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        palettePreview.setPreferredSize( new Dimension( 520, 118 ) );
        palettePreview.setMaximumSize( new Dimension( Integer.MAX_VALUE, 118 ) );
        page.add( palettePreview );
        page.add( javax.swing.Box.createVerticalStrut( 15 ) );
        final javax.swing.JLabel customLabel = new javax.swing.JLabel(
                "Fine-tune any color to create your Custom palette:" );
        customLabel.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        page.add( customLabel );
        page.add( javax.swing.Box.createVerticalStrut( 6 ) );
        for( int i = 0; i < AppearancePalettes.ROLES.length; i++ )
        {
            final int index = i;
            final javax.swing.JPanel row = new javax.swing.JPanel( new java.awt.BorderLayout( 9, 0 ) );
            row.setOpaque( false );
            row.setMaximumSize( new Dimension( Integer.MAX_VALUE, 30 ) );
            row.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
            row.add( new javax.swing.JLabel( AppearancePalettes.ROLES[i] ), java.awt.BorderLayout.WEST );
            final javax.swing.JPanel right = new javax.swing.JPanel( new java.awt.FlowLayout(
                    java.awt.FlowLayout.RIGHT, 7, 1 ) );
            right.setOpaque( false );
            paletteValues[i] = new javax.swing.JLabel();
            right.add( paletteValues[i] );
            final javax.swing.JPanel chip = new javax.swing.JPanel();
            chip.setPreferredSize( new Dimension( 24, 20 ) );
            SettingsLook.markSwatch( chip );
            paletteChips[i] = chip;
            right.add( chip );
            final javax.swing.JButton change = new javax.swing.JButton( "Change" );
            change.addActionListener( e ->
            {
                final Color chosen = JColorChooser.showDialog( this,
                        "Choose " + AppearancePalettes.ROLES[index], selectedAppearancePalette.get( index ) );
                if( chosen == null ) return;
                customAppearancePalette = selectedAppearancePalette.with( index, chosen );
                paletteSelector.setSelectedItem( "Custom" );
                selectedAppearancePalette = customAppearancePalette;
                previewAppearancePalette();
            } );
            right.add( change );
            row.add( right, java.awt.BorderLayout.EAST );
            page.add( row );
        }
        paletteSelector.addActionListener( e ->
        {
            final String selected = (String)paletteSelector.getSelectedItem();
            if( "Custom".equals( selected ) ) selectedAppearancePalette = customAppearancePalette;
            else for( final AppearancePalettes.Palette preset : AppearancePalettes.PRESETS )
                if( preset.name().equals( selected ) ) selectedAppearancePalette = preset;
            previewAppearancePalette();
        } );
        addWindowListener( new java.awt.event.WindowAdapter()
        {
            @Override public void windowClosed( final java.awt.event.WindowEvent e )
            {
                if( !settingsCommitted )
                {
                    SettingsLook.applyPalette( initialAppearancePalette );
                    AppLookAndFeel.applyPalette();
                }
            }
        } );
        previewAppearancePalette();
        return columnScroll( page );
    }

    private void previewAppearancePalette()
    {
        if( selectedAppearancePalette == null ) return;
        SettingsLook.applyPalette( selectedAppearancePalette );
        AppLookAndFeel.applyPalette();
        ManagementWindows.refreshAll();
        for( int i = 0; i < paletteChips.length; i++ )
        {
            if( paletteChips[i] != null ) paletteChips[i].setBackground( selectedAppearancePalette.get( i ) );
            if( paletteValues[i] != null ) paletteValues[i].setText(
                    AppearancePalettes.hex( selectedAppearancePalette.get( i ) ) );
        }
        if( palettePreview != null ) palettePreview.repaint();
        if( settingsNavigation != null ) settingsNavigation.restylePages();
        getContentPane().setBackground( SettingsLook.ROOT );
        if( settingsFooter != null )
        {
            settingsFooter.setBackground( SettingsLook.RAIL );
            settingsFooter.setBorder( javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createMatteBorder( 1, 0, 0, 0, SettingsLook.OUTLINE ),
                    javax.swing.BorderFactory.createEmptyBorder( 6, 22, 6, 18 ) ) );
            settingsFooterHint.setForeground( SettingsLook.MUTED );
            SettingsLook.styleButton( btnCancel, false );
            SettingsLook.styleButton( btnDone, true );
        }
        repaint();
    }

    /**
     * Install the sidebar around the loaded legacy controls. The NetBeans
     * generated form remains an initialization template until a later pass;
     * the original controls are reused, not recreated or duplicated.
     */
    private void installSettingsNavigation( final java.awt.Component chat,
                                            final java.awt.Component voice )
    {
        final java.awt.Component general = pnlTabs.getComponentAt( 0 );
        final java.awt.Component interactions = pnlTabs.getComponentAt( 1 );
        final java.awt.Component windowedModeSettings = pnlTabs.getComponentAt( 3 );
        final java.awt.Component about = pnlTabs.getComponentAt( 4 );

        final javax.swing.JTabbedPane appearance = new javax.swing.JTabbedPane();
        appearance.addTab( "Mascot Display & Effects", appearanceSettingsPage );

        appearance.addTab( "Color Themes", createAppearanceThemesPage( Main.getInstance().getProperties() ) );

        final javax.swing.JPanel advanced = settingsColumn();
        final javax.swing.JLabel advancedTitle = new javax.swing.JLabel( "Performance & diagnostics" );
        advancedTitle.setFont( advancedTitle.getFont().deriveFont( java.awt.Font.BOLD, 16f ) );
        advancedTitle.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( advancedTitle );
        advanced.add( javax.swing.Box.createVerticalStrut( 12 ) );
        final javax.swing.JTextArea advancedHelp = wrappingNote(
                "These options are read live by koaibo. Lower CPU limits may reduce contention, "
                + "while longer model keep-alive avoids repeated model reloads at the cost of memory." );
        advanced.add( advancedHelp );
        advanced.add( javax.swing.Box.createVerticalStrut( 16 ) );
        final Properties appSettings = Main.getInstance().getProperties();
        advanced.add( option( appSettings, "BubbleNativeParking", true,
                "Reuse parked chat bubble windows" ) );
        advanced.add( javax.swing.Box.createVerticalStrut( 16 ) );
        final javax.swing.JLabel keepAliveLabel = new javax.swing.JLabel( "Ollama keep-alive (seconds)" );
        keepAliveLabel.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( keepAliveLabel );
        keepAliveControl = new javax.swing.JSpinner( new SpinnerNumberModel(
                Math.max( 0, Math.min( 86400, intProperty( appSettings, "OllamaKeepAliveSec", 45 ) ) ),
                0, 86400, 15 ) );
        keepAliveControl.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        keepAliveControl.setMaximumSize( new Dimension( Integer.MAX_VALUE, 34 ) );
        advanced.add( keepAliveControl );
        advanced.add( javax.swing.Box.createVerticalStrut( 12 ) );
        final javax.swing.JLabel resourceLabel = new javax.swing.JLabel( "Ollama CPU resource cap (0.10 - 1.00)" );
        resourceLabel.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( resourceLabel );
        final double resourceCap = Math.max( 0.1, Math.min( 1.0,
                doubleProperty( appSettings, "OllamaResourceCap", 0.5 ) ) );
        resourceCapControl = new javax.swing.JSpinner( new SpinnerNumberModel(
                resourceCap, 0.1, 1.0, 0.025 ) );
        resourceCapControl.setEditor( new javax.swing.JSpinner.NumberEditor( resourceCapControl, "0.000" ) );
        resourceCapControl.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        resourceCapControl.setMaximumSize( new Dimension( Integer.MAX_VALUE, 34 ) );
        advanced.add( resourceCapControl );
        advanced.add( javax.swing.Box.createVerticalStrut( 12 ) );
        final javax.swing.JLabel diagnosticsTitle = new javax.swing.JLabel( "Diagnostics" );
        diagnosticsTitle.setFont( diagnosticsTitle.getFont().deriveFont( java.awt.Font.BOLD, 16f ) );
        diagnosticsTitle.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( diagnosticsTitle );
        advanced.add( javax.swing.Box.createVerticalStrut( 8 ) );
        chkAlwaysOnTopDebugWindow.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( chkAlwaysOnTopDebugWindow );
        final javax.swing.JButton openLogs = new javax.swing.JButton( "Open log folder" );
        openLogs.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        openLogs.addActionListener( e ->
        {
            try
            {
                final java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
                if( !desktop.isSupported( java.awt.Desktop.Action.OPEN ) )
                    throw new UnsupportedOperationException( "Opening folders isn't supported on this desktop." );
                desktop.open( Paths.get( "." ).toAbsolutePath().normalize().toFile() );
            }
            catch( final Exception ex )
            {
                JOptionPane.showMessageDialog( this, ex.getMessage(),
                        "Couldn't open log folder", JOptionPane.INFORMATION_MESSAGE );
            }
        } );
        advanced.add( javax.swing.Box.createVerticalStrut( 8 ) );
        advanced.add( openLogs );
        advanced.add( javax.swing.Box.createVerticalStrut( 12 ) );
        final javax.swing.JLabel advancedNote = new javax.swing.JLabel(
                "Other experimental settings remain in conf/settings.properties." );
        advancedNote.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        advanced.add( advancedNote );

        // Preserve real colour/image samples when the dark settings palette is
        // applied to legacy controls. A swatch must never inherit the card fill.
        for( final javax.swing.JComponent swatch : new javax.swing.JComponent[]{
                pnlPrimaryColour1Preview, pnlPrimaryColour2Preview,
                pnlSecondaryColour1Preview, pnlSecondaryColour2Preview,
                pnlSecondaryColour3Preview, pnlBlackColourPreview,
                pnlWhiteColourPreview, pnlBackgroundPreview, pnlBackgroundImage } )
            SettingsLook.markSwatch( swatch );

        final SettingsNavigation navigation = new SettingsNavigation();
        final ResourceBundle language = Main.getInstance().getLanguageBundle();
        navigation.addPage( "general", language.getString( "General" ),
                "Application and desktop preferences", general );
        navigation.addPage( "mascots", "Mascots",
                "Mascot selection and information", mascotSettingsPage );
        navigation.addPage( "appearance", "Appearance",
                "Mascot display, ambient lighting, and theme", appearance );
        navigation.addPage( "chat", "Chat & AI",
                "AI providers, models, and chat bubbles", chat );
        navigation.addPage( "voice", "Voice & Audio",
                "Whisper model and voice polling", voice );
        navigation.addPage( "desktop", "Desktop",
                "Monitors, window interaction, and windowed mode",
                desktopSettings(interactions, windowedModeSettings) );
        navigation.addPage( "advanced", "Advanced",
                "Performance settings and diagnostics", columnScroll( advanced ) );
        navigation.addPage( "about", language.getString( "About" ),
                "koaibo version and credits", about );

        // The old GroupLayout and its tab strip are no longer displayed. Its
        // footer is the very same Done/Cancel pair with unchanged event handlers.
        getContentPane().removeAll();
        getContentPane().setLayout( new java.awt.BorderLayout( 0, 0 ) );
        getContentPane().setBackground( SettingsLook.ROOT );
        settingsNavigation = navigation;
        getContentPane().add( navigation, java.awt.BorderLayout.CENTER );
        pnlFooter.setLayout( new java.awt.FlowLayout( java.awt.FlowLayout.RIGHT, 10, 5 ) );
        pnlFooter.setOpaque( false );
        SettingsLook.styleButton( btnCancel, false );
        SettingsLook.styleButton( btnDone, true );
        final javax.swing.JPanel footer = new javax.swing.JPanel( new java.awt.BorderLayout( 10, 0 ) );
        settingsFooter = footer;
        footer.setBackground( SettingsLook.RAIL );
        footer.setBorder( javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder( 1, 0, 0, 0, SettingsLook.OUTLINE ),
                javax.swing.BorderFactory.createEmptyBorder( 6, 22, 6, 18 ) ) );
        final javax.swing.JLabel hint = new javax.swing.JLabel(
                "<html>Your changes are saved when you choose Done.</html>" ); // wraps
        settingsFooterHint = hint;
        hint.setForeground( SettingsLook.MUTED );
        footer.add( hint, java.awt.BorderLayout.CENTER ); // takes what the buttons leave
        footer.add( pnlFooter, java.awt.BorderLayout.EAST );
        getContentPane().add( footer, java.awt.BorderLayout.SOUTH );
        getContentPane().revalidate();
    }
    
    private java.awt.Component desktopSettings(java.awt.Component interactions, java.awt.Component windowedMode) {
        var main = Main.getInstance();
        var properties = main.getProperties();
        var monitors = settingsColumn();
        monitors.add(settingsSection("Monitors"));
        monitors.add(option(properties, "Multiscreen", true,
            main.getLanguageString("Multiscreen", "Multiple monitors")));
        monitors.add(option(properties, "ScreenLoop", false,
            main.getLanguageString("ScreenLoop", "Screen loop")));

        windowInteractionMode = new javax.swing.JComboBox<>(
            Mode.values());
        windowInteractionMode.setSelectedItem(WindowInteractionRules.read(properties).mode());
        var rules = settingsGrid();
        var ruleLabel = new JLabel("Windows mascots can interact with");
        ruleLabel.setLabelFor(windowInteractionMode);
        addRow(rules, ruleLabel, 0);
        addRow(rules, windowInteractionMode, 4);
        addRow(rules, wrappingNote("Match any part of a window title. Ignored titles always take precedence."), 4);
        var windowRules = new JPanel(new java.awt.BorderLayout());
        windowRules.add(rules, java.awt.BorderLayout.NORTH);
        windowRules.add(interactions, java.awt.BorderLayout.CENTER);
        windowInteractionMode.addActionListener(e -> updateWindowLists());
        updateWindowLists();

        var pages = new javax.swing.JTabbedPane();
        pages.addTab("Window Interaction", windowRules);
        pages.addTab("Windowed Mode", windowedMode);
        var desktop = new JPanel(new java.awt.BorderLayout());
        desktop.add(monitors, java.awt.BorderLayout.NORTH);
        desktop.add(pages, java.awt.BorderLayout.CENTER);
        return desktop;
    }

    private void updateWindowLists() {
        var mode = (Mode) windowInteractionMode.getSelectedItem();
        boolean listed = mode == Mode.LISTED;
        boolean disabled = mode == Mode.NONE;
        var previous = pnlInteractiveTabs.getSelectedComponent();
        pnlInteractiveTabs.removeAll();
        if (listed) pnlInteractiveTabs.addTab("Allowed Windows", pnlWhitelistTab);
        if (!disabled) pnlInteractiveTabs.addTab("Ignored Windows", pnlBlacklistTab);
        if (previous != null && pnlInteractiveTabs.indexOfComponent(previous) >= 0)
            pnlInteractiveTabs.setSelectedComponent(previous);
        pnlInteractiveButtons.setVisible(!disabled);
    }

    /** Separate the original General controls into logical pages without replacing them. */
    private void buildGeneralTab( final Properties properties )
    {
        additionalOptions.clear();
        final javax.swing.JPanel general = settingsGrid();
        final javax.swing.JPanel mascots = settingsGrid();
        final javax.swing.JPanel page = settingsGrid();
        addRow( general, settingsSection( "Language" ), 2 );
        final LanguageOptions.Option selectedLanguage = LanguageOptions.forTag(
                properties.getProperty( "Language", "en-GB" ) );
        languageControl = new javax.swing.JComboBox<>( );
        for( final LanguageOptions.Option language : LanguageOptions.all() )
            languageControl.addItem( language );
        if( !LanguageOptions.all().contains( selectedLanguage ) )
            languageControl.addItem( selectedLanguage );
        languageControl.setSelectedItem( selectedLanguage );
        addRow( general, languageControl, 5 );
        addRow( general, wrappingNote(
                "Language changes take effect when you choose Done." ), 6 );
        addRow( general, settingsSection( "Application windows" ), 18 );
        addRow( general, chkAlwaysOnTop, 6 );
        addRow( mascots, settingsSection( "Your mascot library" ), 2 );
        final int installed = MascotLibraryWindow.discoverInstalled( Paths.get( "img" ) ).size();
        final int active = Main.getInstance().getImageSets().size();
        libraryCount.setText( installed + " installed  |  " + active + " active" );
        addRow( mascots, libraryCount, 6 );
        final javax.swing.JButton openLibrary = new javax.swing.JButton( "Open Mascot Library..." );
        openLibrary.addActionListener( e ->
        {
            // Settings stays open; the Library is an independent window.
            MascotLibraryWindow.showLibrary( this, false );
        } );
        addRow( mascots, openLibrary, 8 );
        addRow( mascots, settingsSection( "At startup" ), 19 );
        addRow( mascots, chkAlwaysShowShimejiChooser, 6 );
        addRow( mascots, chkAlwaysShowInformationScreen, 4 );
        addRow( mascots, settingsSection( "Global behavior defaults" ), 19 );
        addRow( mascots, option( properties, "Breeding", true,
                Main.getInstance().getLanguageString( "BreedingCloning", "Breeding / cloning" ) ), 4 );
        addRow( mascots, option( properties, "Transients", true,
                Main.getInstance().getLanguageString( "BreedingTransient", "Transient clones" ) ), 4 );
        addRow( mascots, option( properties, "Transformation", true,
                Main.getInstance().getLanguageString( "Transformation", "Transformations" ) ), 4 );
        addRow( mascots, option( properties, "Throwing", true,
                Main.getInstance().getLanguageString( "ThrowingWindows", "Throwing windows" ) ), 4 );
        addRow( mascots, option( properties, "Collision", false,
                Main.getInstance().getLanguageString( "MascotCollision", "Mascot collision" ) ), 4 );
        addRow( mascots, new javax.swing.JLabel(
                "Per-mascot overrides remain in each mascot's right-click menu." ), 12 );
        for( final java.awt.Component c : new java.awt.Component[ ] {
                lblOpacity, sldOpacity, lblScaling, sldScaling } )
            addRow( page, c, c == lblOpacity || c == lblScaling ? 8 : 2 );

        addRow( page, settingsSection( "Battle overlays" ), 12 );
        if (com.sun.jna.Platform.isLinux()) {
            addRow(page, option(properties, "GpuWeather", true, "Accelerate weather effects"), 4);
            addRow(page, option(properties, "GpuTerrain", true, "Accelerate terrain particles"), 4);
        }
        addRow( page, option( properties, com.group_finity.mascot.effect.StatusBadge.SHOW_SETTING,
                true, "Show health and status above mascots" ), 4 );
        addRow( page, wrappingNote( "Overlays begin fading after 20 seconds without a change and disappear after 30." ), 4 );

        final javax.swing.JLabel lblLighting = new javax.swing.JLabel( Main.getInstance( ).getLanguageString( "AmbientLighting", "Ambient Lighting" ) );
        addRow( page, lblLighting, 8 );

        final Main main = Main.getInstance();
        final javax.swing.JLabel lblCapture = new javax.swing.JLabel(
            main.getLanguageString("AmbientLightingCapture", "Screen capture") );
        final javax.swing.JComboBox<String> cmbCapture = new javax.swing.JComboBox<>(new String[] {
            main.getLanguageString("AmbientLightingCaptureGpu", "GPU (more responsive)"),
            main.getLanguageString("AmbientLightingCaptureCpu", "CPU")
        });
        lblCapture.setLabelFor(cmbCapture);
        cmbCapture.setToolTipText(main.getLanguageString("AmbientLightingCaptureTip",
            "GPU responds faster on supported displays and falls back to CPU when unavailable."));
        lightingCapture = ScreenLight.CAPTURE_CPU.equalsIgnoreCase(properties.getProperty(ScreenLight.CAPTURE_KEY))
            ? ScreenLight.CAPTURE_CPU : ScreenLight.CAPTURE_GPU;
        cmbCapture.setSelectedIndex(ScreenLight.CAPTURE_CPU.equals(lightingCapture) ? 1 : 0);
        cmbCapture.addActionListener(e ->
        {
            lightingCapture = cmbCapture.getSelectedIndex() == 1 ? ScreenLight.CAPTURE_CPU : ScreenLight.CAPTURE_GPU;
            ScreenLight.setCaptureMode(lightingCapture);
        });
        addRow(page, lblCapture, 4);
        if (DesktopSession.isWayland()) {
            var retry = new javax.swing.JButton("Retry screen sharing");
            retry.setToolTipText("The next lighting or screen capture request can ask for permission again.");
            retry.addActionListener(event -> DesktopSession.retrySharing());
            addRow(page, retry, 2);
        } else if (com.sun.jna.Platform.isLinux()) {
            addRow(page, new javax.swing.JLabel("X11 desktop"), 2);
        } else {
            addRow(page, cmbCapture, 2);
        }

        final javax.swing.JComboBox<String> cmbProfile = new javax.swing.JComboBox<>( );
        for( final String name : LightingProfiles.names( properties ) )
            cmbProfile.addItem( name );
        cmbProfile.setSelectedItem( lightingProfile );
        final javax.swing.JButton btnSave = new javax.swing.JButton( "Save" );
        btnSave.setToolTipText( "Store these values in the selected profile" );
        final javax.swing.JButton btnSaveAs = new javax.swing.JButton( "Save as..." );
        btnSaveAs.setToolTipText( "Store these values as a new profile" );
        final javax.swing.JPanel profileRow = new javax.swing.JPanel( new java.awt.BorderLayout( 4, 0 ) );
        profileRow.setOpaque( false );
        final javax.swing.JPanel profileButtons = new javax.swing.JPanel( new java.awt.GridLayout( 1, 2, 4, 0 ) );
        profileButtons.setOpaque( false );
        profileButtons.add( btnSave );
        profileButtons.add( btnSaveAs );
        profileRow.add( cmbProfile, java.awt.BorderLayout.CENTER );
        profileRow.add( profileButtons, java.awt.BorderLayout.EAST );
        addRow( page, profileRow, 2 );

        final javax.swing.JLabel lblStrength = new javax.swing.JLabel( );
        final javax.swing.JSlider sldStrength = new javax.swing.JSlider( 5, 90, (int)Math.round( lightingStrength * 100 ) );
        final javax.swing.JLabel lblBrightness = new javax.swing.JLabel( );
        final javax.swing.JSlider sldBrightness = new javax.swing.JSlider( 0, 150, (int)Math.round( lightingBrightness * 100 ) );
        final Runnable showValues = ( ) ->
        {
            lblStrength.setText( String.format( "Strength: %.2f", lightingStrength ) );
            lblBrightness.setText( String.format( "Brightness: %.2f", lightingBrightness ) );
        };
        // Applied to the running mascots at once; undone on close unless Done was pressed.
        sldStrength.addChangeListener( e ->
        {
            lightingStrength = sldStrength.getValue( ) / 100.0;
            properties.setProperty( "AmbientLightingStrength", lightingValue( lightingStrength ) );
            showValues.run( );
        } );
        sldBrightness.addChangeListener( e ->
        {
            lightingBrightness = sldBrightness.getValue( ) / 100.0;
            properties.setProperty( "AmbientLightingBrightness", lightingValue( lightingBrightness ) );
            showValues.run( );
        } );
        showValues.run( );
        addRow( page, lblStrength, 4 );
        addRow( page, sldStrength, 0 );
        addRow( page, lblBrightness, 4 );
        addRow( page, sldBrightness, 0 );

        cmbProfile.addActionListener( e ->
        {
            lightingProfile = (String)cmbProfile.getSelectedItem( );
            final LightingProfiles.Profile p = LightingProfiles.get( Main.getInstance( ).getProperties( ), lightingProfile );
            sldStrength.setValue( (int)Math.round( p.strength * 100 ) );
            sldBrightness.setValue( (int)Math.round( p.brightness * 100 ) );
        } );
        installProfileDeleting( cmbProfile );
        btnSave.addActionListener( e -> saveLightingProfile( lightingProfile ) );
        btnSaveAs.addActionListener( e ->
        {
            final String name = LightingProfiles.cleanName( JOptionPane.showInputDialog( this, "New profile name:",
                    "Save Ambient Lighting profile", JOptionPane.QUESTION_MESSAGE ) );
            if( name.isEmpty( ) ) return;
            String existing = null;
            for( int i = 0; i < cmbProfile.getItemCount( ); i++ )
                if( cmbProfile.getItemAt( i ).equalsIgnoreCase( name ) ) existing = cmbProfile.getItemAt( i );
            if( existing != null && JOptionPane.showConfirmDialog( this, "Replace the profile \"" + existing + "\"?",
                    "Save Ambient Lighting profile", JOptionPane.YES_NO_OPTION ) != JOptionPane.YES_OPTION )
                return;
            final String target = existing != null ? existing : name;
            saveLightingProfile( target );
            if( existing == null ) cmbProfile.addItem( target );
            cmbProfile.setSelectedItem( target );
        } );

        addEmissionControls( page, properties );
        addRow( page, lblFilter, 8 );
        for( final java.awt.Component c : new java.awt.Component[ ] { radFilterNearest, radFilterBicubic, radFilterHqx } )
            addRow( page, c, 2 );
        pnlTabs.setComponentAt( 0, settingsScroll( general ) );
        mascotSettingsPage = settingsScroll( mascots );
        appearanceSettingsPage = settingsScroll( page );
    }

    private void addEmissionControls( final javax.swing.JPanel page, final Properties properties )
    {
        final Main app = Main.getInstance();
        emission = LocalLighting.Emission.read( properties );
        addRow( page, settingsSection( app.getLanguageString( "EmitLight", "Emit Light" ) ), 12 );
        final String rangeLabel = app.getLanguageString( "EmitLightRange", "Range" );
        final String intensityLabel = app.getLanguageString( "EmitLightIntensity", "Intensity" );
        final javax.swing.JSlider range = new javax.swing.JSlider(
                LocalLighting.Emission.MIN_RANGE, LocalLighting.Emission.MAX_RANGE, emission.range() );
        final javax.swing.JSlider intensity = new javax.swing.JSlider(
                0, LocalLighting.Emission.MAX_INTENSITY, emission.intensity() );
        final javax.swing.JLabel rangeValue = new javax.swing.JLabel();
        final javax.swing.JLabel intensityValue = new javax.swing.JLabel();
        rangeValue.setLabelFor( range );
        intensityValue.setLabelFor( intensity );
        final Runnable showValues = () ->
        {
            rangeValue.setText( rangeLabel + " " + emission.range() + "%" );
            intensityValue.setText( intensityLabel + " " + emission.intensity() + "%" );
        };
        final javax.swing.event.ChangeListener preview = e ->
        {
            emission = new LocalLighting.Emission( range.getValue(), intensity.getValue() );
            app.getManager().setEmissionPreview( emission );
            showValues.run();
        };
        range.addChangeListener( preview );
        intensity.addChangeListener( preview );
        showValues.run();
        addRow( page, rangeValue, 4 );
        addRow( page, range, 0 );
        addRow( page, intensityValue, 4 );
        addRow( page, intensity, 0 );
    }

    private static javax.swing.JLabel settingsSection( final String text )
    {
        final javax.swing.JLabel heading = new javax.swing.JLabel( text );
        heading.setFont( heading.getFont().deriveFont( java.awt.Font.BOLD, 16f ) );
        return heading;
    }

    /** Main opens the Library after this window has finished its normal Cancel cleanup. */
    /** Live update after the Library applies a selection or a mascot reload. */
    void refreshLibraryCount()
    {
        final int installed = MascotLibraryWindow.discoverInstalled( Paths.get( "img" ) ).size();
        libraryCount.setText( installed + " installed  |  " + Main.getInstance().getImageSets().size() + " active" );
    }

    public boolean shouldOpenLibraryAfterClose() { return openLibraryAfterClose; }

    /** Null means Cancel/close; language is not applied until Main resumes. */
    public String getCommittedLanguageTag()
    {
        if( !settingsCommitted || languageControl == null ) return null;
        final LanguageOptions.Option selection = (LanguageOptions.Option)languageControl.getSelectedItem();
        return selection == null ? null : selection.tag();
    }

    private static javax.swing.JPanel settingsGrid()
    {
        final javax.swing.JPanel page = new javax.swing.JPanel( new java.awt.GridBagLayout() );
        page.setOpaque( false );
        page.setBorder( javax.swing.BorderFactory.createEmptyBorder( 8, 10, 8, 10 ) );
        return page;
    }

    private javax.swing.JCheckBox option( final Properties settings, final String key,
                                          final boolean defaultValue, final String caption )
    {
        final javax.swing.JCheckBox checkbox = new javax.swing.JCheckBox( caption,
                Boolean.parseBoolean( settings.getProperty( key, String.valueOf( defaultValue ) ) ) );
        checkbox.setAlignmentX( java.awt.Component.LEFT_ALIGNMENT );
        additionalOptions.put( key, checkbox );
        return checkbox;
    }

    private static int intProperty( final Properties settings, final String key, final int fallback )
    {
        try { return Integer.parseInt( settings.getProperty( key, String.valueOf( fallback ) ).trim() ); }
        catch( final NumberFormatException ignored ) { return fallback; }
    }

    private static double doubleProperty( final Properties settings, final String key, final double fallback )
    {
        try { return Double.parseDouble( settings.getProperty( key, String.valueOf( fallback ) ).trim() ); }
        catch( final NumberFormatException ignored ) { return fallback; }
    }

    private static javax.swing.JScrollPane settingsScroll( final javax.swing.JPanel page )
    {
        final java.awt.GridBagConstraints filler = new java.awt.GridBagConstraints();
        filler.gridx = 0;
        filler.weighty = 1;
        page.add( javax.swing.Box.createGlue(), filler );
        final javax.swing.JScrollPane scroll = new javax.swing.JScrollPane( new FitWidthPage( page ),
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER );
        scroll.setBorder( javax.swing.BorderFactory.createEmptyBorder() );
        scroll.getVerticalScrollBar().setUnitIncrement( 16 );
        return scroll;
    }

    private static void addRow( final javax.swing.JPanel page, final java.awt.Component c, final int gapAbove )
    {
        final java.awt.GridBagConstraints g = new java.awt.GridBagConstraints( );
        g.gridx = 0;
        g.weightx = 1;
        g.anchor = java.awt.GridBagConstraints.NORTHWEST;
        if( c instanceof javax.swing.JSlider || c instanceof javax.swing.JPanel
                || c instanceof javax.swing.JTextArea )
            g.fill = java.awt.GridBagConstraints.HORIZONTAL;
        g.insets = new java.awt.Insets( gapAbove, 0, 0, 0 );
        page.add( c, g );
    }

    /** Save / Save as act at once, independently of Done and Cancel. */
    private void saveLightingProfile( final String name )
    {
        LightingProfiles.put( Main.getInstance( ).getProperties( ), name,
                           new LightingProfiles.Profile( lightingStrength, lightingBrightness ) );
        lightingProfilesChanged = true;
        Main.getInstance( ).updateConfigFile( );
    }

    private static String lightingValue( final double value )
    {
        return String.format( java.util.Locale.ROOT, "%.2f", value );
    }

    /** Cancel and the close button put the previewed Ambient Lighting values back. */
    private void restoreLightingValuesUnlessDone( final Properties properties )
    {
        final String capture = properties.getProperty(ScreenLight.CAPTURE_KEY);
        final String strength = properties.getProperty( "AmbientLightingStrength" );
        final String brightness = properties.getProperty( "AmbientLightingBrightness" );
        addWindowListener( new java.awt.event.WindowAdapter( )
        {
            @Override
            public void windowClosed( final java.awt.event.WindowEvent e )
            {
                Main.getInstance().getManager().setEmissionPreview( null );
                if( settingsCommitted ) return;
                ScreenLight.setCaptureMode(capture);
                restore( "AmbientLightingStrength", strength );
                restore( "AmbientLightingBrightness", brightness );
                // a profile save or delete wrote the previewed values to disk; write the originals back
                if( lightingProfilesChanged ) Main.getInstance( ).updateConfigFile( );
            }

            private void restore( final String key, final String value )
            {
                if( value == null ) properties.remove( key );
                else properties.setProperty( key, value );
            }
        } );
    }

    /** Width of the clickable strip at the right of a dropdown row that holds the red X. */
    private static final int DELETE_ZONE = 24;

    private static boolean deletableProfile( final javax.swing.JComboBox<String> combo, final Object name )
    {
        return name != null && !LightingProfiles.DEFAULT_NAME.equals( name ) && !name.equals( combo.getSelectedItem( ) );
    }

    private static final class RedCross implements javax.swing.Icon
    {
        @Override public int getIconWidth( ) { return 9; }
        @Override public int getIconHeight( ) { return 9; }

        @Override
        public void paintIcon( final java.awt.Component c, final java.awt.Graphics g, final int x, final int y )
        {
            final java.awt.Graphics2D g2 = (java.awt.Graphics2D)g.create( );
            g2.setRenderingHint( java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( new Color( 200, 30, 30 ) );
            g2.setStroke( new java.awt.BasicStroke( 2f ) );
            g2.drawLine( x + 1, y + 1, x + 7, y + 7 );
            g2.drawLine( x + 7, y + 1, x + 1, y + 7 );
            g2.dispose( );
        }
    }

    /**
     * Adds the red X to every dropdown row except Ambient and the selected profile. Rows are only
     * painted, not live components, so clicks are caught on the popup's list: its own mouse
     * listeners are wrapped so a click on the X does not also select the row.
     */
    private void installProfileDeleting( final javax.swing.JComboBox<String> combo )
    {
        @SuppressWarnings( "unchecked" )
        final javax.swing.ListCellRenderer<Object> base = (javax.swing.ListCellRenderer<Object>)(javax.swing.ListCellRenderer<?>)combo.getRenderer( );
        combo.setRenderer( ( list, value, index, selected, focus ) ->
        {
            final java.awt.Component text = base.getListCellRendererComponent( list, value, index, selected, focus );
            if( index < 0 || !deletableProfile( combo, value ) ) return text;
            final javax.swing.JPanel row = new javax.swing.JPanel( new java.awt.BorderLayout( ) );
            row.setBackground( text.getBackground( ) );
            final JLabel cross = new JLabel( new RedCross( ), JLabel.CENTER );
            cross.setPreferredSize( new Dimension( DELETE_ZONE, 9 ) );
            row.add( text, java.awt.BorderLayout.CENTER );
            row.add( cross, java.awt.BorderLayout.EAST );
            return row;
        } );
        combo.addPopupMenuListener( new javax.swing.event.PopupMenuListener( )
        {
            @Override
            public void popupMenuWillBecomeVisible( final javax.swing.event.PopupMenuEvent e )
            {
                // looked up each time: a theme change builds a new popup
                final Object popup = combo.getUI( ).getAccessibleChild( combo, 0 );
                if( !( popup instanceof javax.swing.plaf.basic.ComboPopup ) ) return;
                final javax.swing.JList<?> list = ( (javax.swing.plaf.basic.ComboPopup)popup ).getList( );
                if( list.getClientProperty( "profileDelete" ) != null ) return;
                list.putClientProperty( "profileDelete", Boolean.TRUE );
                final java.awt.event.MouseListener[ ] originals = list.getMouseListeners( );
                for( final java.awt.event.MouseListener original : originals )
                    list.removeMouseListener( original );
                list.addMouseListener( new java.awt.event.MouseAdapter( )
                {
                    private String crossAt( final java.awt.event.MouseEvent event )
                    {
                        final int row = list.locationToIndex( event.getPoint( ) );
                        if( row < 0 ) return null;
                        final java.awt.Rectangle cell = list.getCellBounds( row, row );
                        final Object name = list.getModel( ).getElementAt( row );
                        return cell.contains( event.getPoint( ) ) && event.getX( ) >= cell.x + cell.width - DELETE_ZONE
                               && deletableProfile( combo, name ) ? (String)name : null;
                    }

                    @Override
                    public void mousePressed( final java.awt.event.MouseEvent event )
                    {
                        if( crossAt( event ) != null ) return;
                        for( final java.awt.event.MouseListener l : originals ) l.mousePressed( event );
                    }

                    @Override
                    public void mouseReleased( final java.awt.event.MouseEvent event )
                    {
                        final String name = crossAt( event );
                        if( name != null )
                        {
                            combo.hidePopup( );
                            SwingUtilities.invokeLater( ( ) -> deleteLightingProfile( combo, name ) );
                            return;
                        }
                        for( final java.awt.event.MouseListener l : originals ) l.mouseReleased( event );
                    }

                    @Override
                    public void mouseClicked( final java.awt.event.MouseEvent event )
                    {
                        for( final java.awt.event.MouseListener l : originals ) l.mouseClicked( event );
                    }

                    @Override
                    public void mouseEntered( final java.awt.event.MouseEvent event )
                    {
                        for( final java.awt.event.MouseListener l : originals ) l.mouseEntered( event );
                    }

                    @Override
                    public void mouseExited( final java.awt.event.MouseEvent event )
                    {
                        for( final java.awt.event.MouseListener l : originals ) l.mouseExited( event );
                    }
                } );
            }

            @Override public void popupMenuWillBecomeInvisible( final javax.swing.event.PopupMenuEvent e ) { }
            @Override public void popupMenuCanceled( final javax.swing.event.PopupMenuEvent e ) { }
        } );
    }

    private void deleteLightingProfile( final javax.swing.JComboBox<String> combo, final String name )
    {
        if( JOptionPane.showConfirmDialog( this, "Delete the profile \"" + name + "\"?",
                "Delete Ambient Lighting profile", JOptionPane.YES_NO_OPTION ) != JOptionPane.YES_OPTION )
            return;
        LightingProfiles.remove( Main.getInstance( ).getProperties( ), name );
        lightingProfilesChanged = true;
        Main.getInstance( ).updateConfigFile( );
        combo.removeItem( name );
    }

    public boolean display( )
    {
        float menuScaling = Float.parseFloat( Main.getInstance( ).getProperties( ).getProperty( "MenuDPI", "96" ) ) / 96;
        
        // Wider sidebar layout; still cap the window to the usable desktop.
        final java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment( ).getMaximumWindowBounds( );
        setPreferredSize( new Dimension( Math.min( (int)( 1000 * menuScaling ), usable.width ),
                                         Math.min( (int)( 730 * menuScaling ), usable.height ) ) );
        sldOpacity.setPreferredSize( new Dimension( (int)( sldOpacity.getPreferredSize( ).width * menuScaling ), (int)( sldOpacity.getPreferredSize( ).height * menuScaling ) ) );
        sldScaling.setPreferredSize( new Dimension( (int)( sldScaling.getPreferredSize( ).width * menuScaling ), (int)( sldScaling.getPreferredSize( ).height * menuScaling ) ) );
        btnAddInteractiveWindow.setPreferredSize( new Dimension( (int)( btnAddInteractiveWindow.getPreferredSize( ).width * menuScaling ), (int)( btnAddInteractiveWindow.getPreferredSize( ).height * menuScaling ) ) );
        btnRemoveInteractiveWindow.setPreferredSize( new Dimension( (int)( btnRemoveInteractiveWindow.getPreferredSize( ).width * menuScaling ), (int)( btnRemoveInteractiveWindow.getPreferredSize( ).height * menuScaling ) ) );
        pnlInteractiveButtons.setPreferredSize( new Dimension( pnlInteractiveButtons.getPreferredSize( ).width, btnAddInteractiveWindow.getPreferredSize( ).height + 6 ) );
        txtPrimaryColour1.setPreferredSize( new Dimension( (int)( txtPrimaryColour1.getPreferredSize( ).width * menuScaling ), (int)( txtPrimaryColour1.getPreferredSize( ).height * menuScaling ) ) );
        txtPrimaryColour2.setPreferredSize( new Dimension( (int)( txtPrimaryColour2.getPreferredSize( ).width * menuScaling ), (int)( txtPrimaryColour2.getPreferredSize( ).height * menuScaling ) ) );
        txtSecondaryColour1.setPreferredSize( new Dimension( (int)( txtSecondaryColour1.getPreferredSize( ).width * menuScaling ), (int)( txtSecondaryColour1.getPreferredSize( ).height * menuScaling ) ) );
        txtSecondaryColour2.setPreferredSize( new Dimension( (int)( txtSecondaryColour2.getPreferredSize( ).width * menuScaling ), (int)( txtSecondaryColour2.getPreferredSize( ).height * menuScaling ) ) );
        txtSecondaryColour3.setPreferredSize( new Dimension( (int)( txtSecondaryColour3.getPreferredSize( ).width * menuScaling ), (int)( txtSecondaryColour3.getPreferredSize( ).height * menuScaling ) ) );
        txtBlackColour.setPreferredSize( new Dimension( (int)( txtBlackColour.getPreferredSize( ).width * menuScaling ), (int)( txtBlackColour.getPreferredSize( ).height * menuScaling ) ) );
        txtWhiteColour.setPreferredSize( new Dimension( (int)( txtWhiteColour.getPreferredSize( ).width * menuScaling ), (int)( txtWhiteColour.getPreferredSize( ).height * menuScaling ) ) );
        pnlPrimaryColour1PreviewContainer.setPreferredSize( new Dimension( (int)( pnlPrimaryColour1PreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlPrimaryColour1PreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlPrimaryColour1Preview.setPreferredSize( new Dimension( (int)( pnlPrimaryColour1Preview.getPreferredSize( ).width * menuScaling ), (int)( pnlPrimaryColour1Preview.getPreferredSize( ).height * menuScaling ) ) );
        pnlPrimaryColour2PreviewContainer.setPreferredSize( new Dimension( (int)( pnlPrimaryColour2PreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlPrimaryColour2PreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlPrimaryColour2Preview.setPreferredSize( new Dimension( (int)( pnlPrimaryColour2Preview.getPreferredSize( ).width * menuScaling ), (int)( pnlPrimaryColour2Preview.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour1PreviewContainer.setPreferredSize( new Dimension( (int)( pnlSecondaryColour1PreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour1PreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour1Preview.setPreferredSize( new Dimension( (int)( pnlSecondaryColour1Preview.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour1Preview.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour2PreviewContainer.setPreferredSize( new Dimension( (int)( pnlSecondaryColour2PreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour2PreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour2Preview.setPreferredSize( new Dimension( (int)( pnlSecondaryColour2Preview.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour2Preview.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour3PreviewContainer.setPreferredSize( new Dimension( (int)( pnlSecondaryColour3PreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour3PreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlSecondaryColour3Preview.setPreferredSize( new Dimension( (int)( pnlSecondaryColour3Preview.getPreferredSize( ).width * menuScaling ), (int)( pnlSecondaryColour3Preview.getPreferredSize( ).height * menuScaling ) ) );
        pnlBlackColourPreviewContainer.setPreferredSize( new Dimension( (int)( pnlBlackColourPreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlBlackColourPreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlBlackColourPreview.setPreferredSize( new Dimension( (int)( pnlBlackColourPreview.getPreferredSize( ).width * menuScaling ), (int)( pnlBlackColourPreview.getPreferredSize( ).height * menuScaling ) ) );
        pnlWhiteColourPreviewContainer.setPreferredSize( new Dimension( (int)( pnlWhiteColourPreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlWhiteColourPreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlWhiteColourPreview.setPreferredSize( new Dimension( (int)( pnlWhiteColourPreview.getPreferredSize( ).width * menuScaling ), (int)( pnlWhiteColourPreview.getPreferredSize( ).height * menuScaling ) ) );
        btnPrimaryColour1Change.setPreferredSize( new Dimension( (int)( btnPrimaryColour1Change.getPreferredSize( ).width * menuScaling ), (int)( btnPrimaryColour1Change.getPreferredSize( ).height * menuScaling ) ) );
        btnPrimaryColour2Change.setPreferredSize( new Dimension( (int)( btnPrimaryColour2Change.getPreferredSize( ).width * menuScaling ), (int)( btnPrimaryColour2Change.getPreferredSize( ).height * menuScaling ) ) );
        btnSecondaryColour1Change.setPreferredSize( new Dimension( (int)( btnSecondaryColour1Change.getPreferredSize( ).width * menuScaling ), (int)( btnSecondaryColour1Change.getPreferredSize( ).height * menuScaling ) ) );
        btnSecondaryColour2Change.setPreferredSize( new Dimension( (int)( btnSecondaryColour2Change.getPreferredSize( ).width * menuScaling ), (int)( btnSecondaryColour2Change.getPreferredSize( ).height * menuScaling ) ) );
        btnSecondaryColour3Change.setPreferredSize( new Dimension( (int)( btnSecondaryColour3Change.getPreferredSize( ).width * menuScaling ), (int)( btnSecondaryColour3Change.getPreferredSize( ).height * menuScaling ) ) );
        btnBlackColourChange.setPreferredSize( new Dimension( (int)( btnBlackColourChange.getPreferredSize( ).width * menuScaling ), (int)( btnBlackColourChange.getPreferredSize( ).height * menuScaling ) ) );
        btnWhiteColourChange.setPreferredSize( new Dimension( (int)( btnWhiteColourChange.getPreferredSize( ).width * menuScaling ), (int)( btnWhiteColourChange.getPreferredSize( ).height * menuScaling ) ) );
        sldMenuOpacity.setPreferredSize( new Dimension( (int)( sldMenuOpacity.getPreferredSize( ).width * menuScaling ), (int)( sldMenuOpacity.getPreferredSize( ).height * menuScaling ) ) );
        btnChangeFont.setPreferredSize( new Dimension( (int)( btnChangeFont.getPreferredSize( ).width * menuScaling ), (int)( btnChangeFont.getPreferredSize( ).height * menuScaling ) ) );
        btnReset.setPreferredSize( new Dimension( (int)( btnReset.getPreferredSize( ).width * menuScaling ), (int)( btnReset.getPreferredSize( ).height * menuScaling ) ) );
        pnlThemeButtons.setPreferredSize( new Dimension( pnlThemeButtons.getPreferredSize( ).width, btnReset.getPreferredSize( ).height + 6 ) );
        spnWindowWidth.setPreferredSize( new Dimension( (int)( spnWindowWidth.getPreferredSize( ).width * menuScaling ), (int)( spnWindowWidth.getPreferredSize( ).height * menuScaling ) ) );
        spnWindowHeight.setPreferredSize( new Dimension( (int)( spnWindowHeight.getPreferredSize( ).width * menuScaling ), (int)( spnWindowHeight.getPreferredSize( ).height * menuScaling ) ) );
        txtBackgroundColour.setPreferredSize( new Dimension( (int)( txtBackgroundColour.getPreferredSize( ).width * menuScaling ), (int)( txtBackgroundColour.getPreferredSize( ).height * menuScaling ) ) );
        pnlBackgroundPreviewContainer.setPreferredSize( new Dimension( (int)( pnlBackgroundPreviewContainer.getPreferredSize( ).width * menuScaling ), (int)( pnlBackgroundPreviewContainer.getPreferredSize( ).height * menuScaling ) ) );
        pnlBackgroundPreview.setPreferredSize( new Dimension( (int)( pnlBackgroundPreview.getPreferredSize( ).width * menuScaling ), (int)( pnlBackgroundPreview.getPreferredSize( ).height * menuScaling ) ) );
        btnBackgroundColourChange.setPreferredSize( new Dimension( (int)( btnBackgroundColourChange.getPreferredSize( ).width * menuScaling ), (int)( btnBackgroundColourChange.getPreferredSize( ).height * menuScaling ) ) );
        btnBackgroundImageChange.setPreferredSize( new Dimension( (int)( btnBackgroundImageChange.getPreferredSize( ).width * menuScaling ), (int)( btnBackgroundImageChange.getPreferredSize( ).height * menuScaling ) ) );
        btnBackgroundImageRemove.setPreferredSize( new Dimension( (int)( btnBackgroundImageRemove.getPreferredSize( ).width * menuScaling ), (int)( btnBackgroundImageRemove.getPreferredSize( ).height * menuScaling ) ) );
        cmbBackgroundImageMode.setPreferredSize( btnBackgroundImageRemove.getPreferredSize( ) );
        pnlBackgroundImage.setPreferredSize( new Dimension( (int)( pnlBackgroundImage.getPreferredSize( ).width * menuScaling ), (int)( pnlBackgroundImage.getPreferredSize( ).height * menuScaling ) ) );
        pnlBackgroundImage.setMaximumSize( pnlBackgroundImage.getPreferredSize( ) );
        // About uses the same bundled cat-bot art as the sidebar, independent of the launch directory.
        final int iconSide = (int)( 112 * menuScaling );
        lblIcon.setPreferredSize( new Dimension( iconSide, iconSide ) );
        lblIcon.setMinimumSize( lblIcon.getPreferredSize( ) );
        lblIcon.setMaximumSize( lblIcon.getPreferredSize( ) );
        final java.awt.Image aboutImage = WindowSupport.brandImage();
        if( aboutImage != null ) lblIcon.setIcon( WindowSupport.scaledIcon( aboutImage, iconSide ) );
        btnWebsite.setPreferredSize( new Dimension( (int)( btnWebsite.getPreferredSize( ).width * menuScaling ), (int)( btnWebsite.getPreferredSize( ).height * menuScaling ) ) );
        btnDiscord.setPreferredSize( new Dimension( (int)( btnDiscord.getPreferredSize( ).width * menuScaling ), (int)( btnDiscord.getPreferredSize( ).height * menuScaling ) ) );
        btnPatreon.setPreferredSize( new Dimension( (int)( btnPatreon.getPreferredSize( ).width * menuScaling ), (int)( btnPatreon.getPreferredSize( ).height * menuScaling ) ) );
        pnlAboutButtons.setPreferredSize( new Dimension( pnlAboutButtons.getPreferredSize( ).width, btnWebsite.getPreferredSize( ).height + 6 ) );
        btnDone.setPreferredSize( new Dimension( (int)( btnDone.getPreferredSize( ).width * menuScaling ), (int)( btnDone.getPreferredSize( ).height * menuScaling ) ) );
        btnCancel.setPreferredSize( new Dimension( (int)( btnCancel.getPreferredSize( ).width * menuScaling ), (int)( btnCancel.getPreferredSize( ).height * menuScaling ) ) );
        pnlFooter.setPreferredSize( new Dimension( pnlFooter.getPreferredSize( ).width, btnDone.getPreferredSize( ).height + 6 ) );
        pack( );
        setLocationRelativeTo( null );
        suppressTextChanged = false;
        setVisible( true );   // non-blocking: Settings, Library and Build windows coexist
        
        return true;
    }
    
    private void browseToUrl( String url )
    {
        try
        {
            Desktop desktop = Desktop.isDesktopSupported( ) ? Desktop.getDesktop( ) : null;
            if( desktop != null && desktop.isSupported( Desktop.Action.BROWSE ) )
                desktop.browse( new URI( url ) );
            else
                throw new UnsupportedOperationException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedOpenWebBrowserErrorMessage" ) + " " + url );
        }
        catch( Exception e )
        {
            JOptionPane.showMessageDialog( this, e.toString( ), "Error", JOptionPane.PLAIN_MESSAGE );
        }
    }
    
    public boolean getEnvironmentReloadRequired( )
    {
        return environmentReloadRequired;
    }
    
    public boolean getImageReloadRequired( )
    {
        return imageReloadRequired;
    }
    
    public boolean getInteractiveWindowReloadRequired( )
    {
        return interactiveWindowReloadRequired;
    }

    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings( "unchecked" )
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents()
    {

        grpFilter = new javax.swing.ButtonGroup();
        jScrollPane1 = new javax.swing.JScrollPane();
        jTextArea1 = new javax.swing.JTextArea();
        pnlTabs = new javax.swing.JTabbedPane();
        pnlGeneral = new javax.swing.JPanel();
        chkAlwaysShowShimejiChooser = new javax.swing.JCheckBox();
        lblScaling = new javax.swing.JLabel();
        sldScaling = new javax.swing.JSlider();
        lblFilter = new javax.swing.JLabel();
        radFilterNearest = new javax.swing.JRadioButton();
        radFilterBicubic = new javax.swing.JRadioButton();
        radFilterHqx = new javax.swing.JRadioButton();
        sldOpacity = new javax.swing.JSlider();
        lblOpacity = new javax.swing.JLabel();
        chkAlwaysShowInformationScreen = new javax.swing.JCheckBox();
        chkAlwaysOnTopDebugWindow = new javax.swing.JCheckBox();
        chkAlwaysOnTop = new javax.swing.JCheckBox();
        pnlInteractiveWindows = new javax.swing.JPanel();
        pnlInteractiveTabs = new javax.swing.JTabbedPane();
        pnlWhitelistTab = new javax.swing.JPanel();
        jScrollPane2 = new javax.swing.JScrollPane();
        lstInteractiveWindows = new javax.swing.JList();
        pnlBlacklistTab = new javax.swing.JPanel();
        jScrollPane3 = new javax.swing.JScrollPane();
        lstInteractiveWindowsBlacklist = new javax.swing.JList();
        pnlInteractiveButtons = new javax.swing.JPanel();
        btnAddInteractiveWindow = new javax.swing.JButton();
        btnRemoveInteractiveWindow = new javax.swing.JButton();
        pnlTheme = new javax.swing.JPanel();
        pnlThemeButtons = new javax.swing.JPanel();
        btnChangeFont = new javax.swing.JButton();
        btnReset = new javax.swing.JButton();
        lblPrimaryColour1 = new javax.swing.JLabel();
        txtPrimaryColour1 = new javax.swing.JTextField();
        pnlPrimaryColour1PreviewContainer = new javax.swing.JPanel();
        gluePrimaryColour1a = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlPrimaryColour1Preview = new javax.swing.JPanel();
        gluePrimaryColour1b = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnPrimaryColour1Change = new javax.swing.JButton();
        lblPrimaryColour2 = new javax.swing.JLabel();
        txtPrimaryColour2 = new javax.swing.JTextField();
        pnlPrimaryColour2PreviewContainer = new javax.swing.JPanel();
        gluePrimaryColour2a = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlPrimaryColour2Preview = new javax.swing.JPanel();
        gluePrimaryColour2b = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnPrimaryColour2Change = new javax.swing.JButton();
        lblSecondaryColour1 = new javax.swing.JLabel();
        txtSecondaryColour1 = new javax.swing.JTextField();
        pnlSecondaryColour1PreviewContainer = new javax.swing.JPanel();
        glueSecondaryColour1a = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlSecondaryColour1Preview = new javax.swing.JPanel();
        glueSecondaryColour1b = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnSecondaryColour1Change = new javax.swing.JButton();
        lblSecondaryColour2 = new javax.swing.JLabel();
        txtSecondaryColour2 = new javax.swing.JTextField();
        pnlSecondaryColour2PreviewContainer = new javax.swing.JPanel();
        glueSecondaryColour2a = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlSecondaryColour2Preview = new javax.swing.JPanel();
        glueSecondaryColour2b = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnSecondaryColour2Change = new javax.swing.JButton();
        lblSecondaryColour3 = new javax.swing.JLabel();
        txtSecondaryColour3 = new javax.swing.JTextField();
        pnlSecondaryColour3PreviewContainer = new javax.swing.JPanel();
        glueSecondaryColour3a = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlSecondaryColour3Preview = new javax.swing.JPanel();
        glueSecondaryColour3b = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnSecondaryColour3Change = new javax.swing.JButton();
        lblMenuOpacity = new javax.swing.JLabel();
        sldMenuOpacity = new javax.swing.JSlider();
        lblBlackColour = new javax.swing.JLabel();
        txtBlackColour = new javax.swing.JTextField();
        pnlBlackColourPreviewContainer = new javax.swing.JPanel();
        glueBlackColoura = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlBlackColourPreview = new javax.swing.JPanel();
        glueBlackColourb = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnBlackColourChange = new javax.swing.JButton();
        lblWhiteColour = new javax.swing.JLabel();
        txtWhiteColour = new javax.swing.JTextField();
        pnlWhiteColourPreviewContainer = new javax.swing.JPanel();
        glueWhiteColoura = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlWhiteColourPreview = new javax.swing.JPanel();
        glueWhiteColourb = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        btnWhiteColourChange = new javax.swing.JButton();
        pnlScrollPane = new javax.swing.JScrollPane();
        pnlEditorPane = new javax.swing.JEditorPane();
        pnlWindowMode = new javax.swing.JPanel();
        chkWindowModeEnabled = new javax.swing.JCheckBox();
        lblDimensions = new javax.swing.JLabel();
        lblDimensionsX = new javax.swing.JLabel();
        lblBackground = new javax.swing.JLabel();
        txtBackgroundColour = new javax.swing.JTextField();
        btnBackgroundColourChange = new javax.swing.JButton();
        spnWindowWidth = new javax.swing.JSpinner();
        spnWindowHeight = new javax.swing.JSpinner();
        lblBackgroundColour = new javax.swing.JLabel();
        pnlBackgroundPreviewContainer = new javax.swing.JPanel();
        glueBackground = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlBackgroundPreview = new javax.swing.JPanel();
        glueBackground2 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0));
        lblBackgroundImageCaption = new javax.swing.JLabel();
        pnlBackgroundImage = new javax.swing.JPanel();
        lblBackgroundImage = new javax.swing.JLabel();
        btnBackgroundImageChange = new javax.swing.JButton();
        btnBackgroundImageRemove = new javax.swing.JButton();
        cmbBackgroundImageMode = new javax.swing.JComboBox<String>();
        pnlAbout = new javax.swing.JPanel();
        glue1 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        lblIcon = new javax.swing.JLabel();
        rigid1 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 15), new java.awt.Dimension(0, 15), new java.awt.Dimension(0, 15));
        lblShimejiEE = new javax.swing.JLabel();
        rigid2 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 10), new java.awt.Dimension(0, 5), new java.awt.Dimension(0, 10));
        lblVersion = new javax.swing.JLabel();
        rigid3 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 15), new java.awt.Dimension(0, 15), new java.awt.Dimension(0, 15));
        lblDevelopedBy = new javax.swing.JLabel();
        lblKilkakon = new javax.swing.JLabel();
        lblBasedOn = new javax.swing.JLabel();
        rigid4 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 30), new java.awt.Dimension(0, 30), new java.awt.Dimension(0, 30));
        pnlAboutButtons = new javax.swing.JPanel();
        btnWebsite = new javax.swing.JButton();
        btnDiscord = new javax.swing.JButton();
        btnPatreon = new javax.swing.JButton();
        glue2 = new javax.swing.Box.Filler(new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 0), new java.awt.Dimension(0, 32767));
        pnlFooter = new javax.swing.JPanel();
        btnDone = new javax.swing.JButton();
        btnCancel = new javax.swing.JButton();

        jTextArea1.setColumns(20);
        jTextArea1.setRows(5);
        jScrollPane1.setViewportView(jTextArea1);

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

        chkAlwaysShowShimejiChooser.setText("Always Show Choose Mascot");
        chkAlwaysShowShimejiChooser.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                chkAlwaysShowShimejiChooserItemStateChanged(evt);
            }
        });

        lblScaling.setText("Scaling");

        sldScaling.setMajorTickSpacing(10);
        sldScaling.setMaximum(80);
        sldScaling.setMinorTickSpacing(5);
        sldScaling.setPaintLabels(true);
        sldScaling.setPaintTicks(true);
        sldScaling.setSnapToTicks(true);
        sldScaling.setValue(10);
        sldScaling.setPreferredSize(new java.awt.Dimension(300, 45));
        sldScaling.addChangeListener(new javax.swing.event.ChangeListener()
        {
            public void stateChanged(javax.swing.event.ChangeEvent evt)
            {
                sldScalingStateChanged(evt);
            }
        });

        lblFilter.setText("Filter");

        radFilterNearest.setText("Nearest");
        radFilterNearest.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                radFilterItemStateChanged(evt);
            }
        });

        radFilterBicubic.setText("Bicubic");
        radFilterBicubic.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                radFilterItemStateChanged(evt);
            }
        });

        radFilterHqx.setText("hqx");
        radFilterHqx.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                radFilterItemStateChanged(evt);
            }
        });

        sldOpacity.setMajorTickSpacing(10);
        sldOpacity.setMinorTickSpacing(5);
        sldOpacity.setPaintLabels(true);
        sldOpacity.setPaintTicks(true);
        sldOpacity.setSnapToTicks(true);
        sldOpacity.setValue(10);
        sldOpacity.setPreferredSize(new java.awt.Dimension(300, 45));
        sldOpacity.addChangeListener(new javax.swing.event.ChangeListener()
        {
            public void stateChanged(javax.swing.event.ChangeEvent evt)
            {
                sldOpacityStateChanged(evt);
            }
        });

        lblOpacity.setText("Opacity");

        chkAlwaysShowInformationScreen.setText("Always Show Information Screen");
        chkAlwaysShowInformationScreen.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                chkAlwaysShowInformationScreenItemStateChanged(evt);
            }
        });

        chkAlwaysOnTopDebugWindow.setText("Always On Top Debug Window");
        chkAlwaysOnTopDebugWindow.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                chkAlwaysOnTopDebugWindowItemStateChanged(evt);
            }
        });
        chkAlwaysOnTop.setText("Always On Top");
        chkAlwaysOnTop.addItemListener(new java.awt.event.ItemListener()
        {
            public void itemStateChanged(java.awt.event.ItemEvent evt)
            {
                chkAlwaysOnTopItemStateChanged(evt);
            }
        });

        javax.swing.GroupLayout pnlGeneralLayout = new javax.swing.GroupLayout(pnlGeneral);
        pnlGeneral.setLayout(pnlGeneralLayout);
        pnlGeneralLayout.setHorizontalGroup(
            pnlGeneralLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlGeneralLayout.createSequentialGroup()
                .addContainerGap()
                .addGroup(pnlGeneralLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(chkAlwaysShowShimejiChooser)
                    .addComponent(lblFilter)
                    .addComponent(lblScaling)
                    .addGroup(pnlGeneralLayout.createSequentialGroup()
                        .addGap(10, 10, 10)
                        .addGroup(pnlGeneralLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                            .addComponent(sldOpacity, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addGroup(pnlGeneralLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                .addComponent(radFilterNearest)
                                .addComponent(sldScaling, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addComponent(radFilterBicubic)
                                .addComponent(radFilterHqx))))
                    .addComponent(lblOpacity)
                    .addComponent(chkAlwaysShowInformationScreen)
                    .addComponent(chkAlwaysOnTopDebugWindow)
                    .addComponent(chkAlwaysOnTop))
                .addContainerGap(26, Short.MAX_VALUE))
        );
        pnlGeneralLayout.setVerticalGroup(
            pnlGeneralLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlGeneralLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(chkAlwaysShowShimejiChooser)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(chkAlwaysShowInformationScreen)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(chkAlwaysOnTopDebugWindow)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(chkAlwaysOnTop)
                .addGap(18, 18, 18)
                .addComponent(lblOpacity)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(sldOpacity, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(lblScaling)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(sldScaling, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(lblFilter)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(radFilterNearest)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(radFilterBicubic)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(radFilterHqx)
                .addContainerGap(40, Short.MAX_VALUE))
        );

        pnlTabs.addTab("General", pnlGeneral);

        lstInteractiveWindows.setModel(new javax.swing.AbstractListModel()
        {
            String[] strings = { "Item 1", "Item 2", "Item 3", "Item 4", "Item 5" };
            public int getSize() { return strings.length; }
            public Object getElementAt(int i) { return strings[i]; }
        });
        jScrollPane2.setViewportView(lstInteractiveWindows);

        javax.swing.GroupLayout pnlWhitelistTabLayout = new javax.swing.GroupLayout(pnlWhitelistTab);
        pnlWhitelistTab.setLayout(pnlWhitelistTabLayout);
        pnlWhitelistTabLayout.setHorizontalGroup(
            pnlWhitelistTabLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlWhitelistTabLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 301, Short.MAX_VALUE)
                .addContainerGap())
        );
        pnlWhitelistTabLayout.setVerticalGroup(
            pnlWhitelistTabLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlWhitelistTabLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 237, Short.MAX_VALUE)
                .addContainerGap())
        );

        pnlInteractiveTabs.addTab("Whitelist", pnlWhitelistTab);

        lstInteractiveWindowsBlacklist.setModel(new javax.swing.AbstractListModel()
        {
            String[] strings = { "Item 1", "Item 2", "Item 3", "Item 4", "Item 5" };
            public int getSize() { return strings.length; }
            public Object getElementAt(int i) { return strings[i]; }
        });
        jScrollPane3.setViewportView(lstInteractiveWindowsBlacklist);

        javax.swing.GroupLayout pnlBlacklistTabLayout = new javax.swing.GroupLayout(pnlBlacklistTab);
        pnlBlacklistTab.setLayout(pnlBlacklistTabLayout);
        pnlBlacklistTabLayout.setHorizontalGroup(
            pnlBlacklistTabLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlBlacklistTabLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane3, javax.swing.GroupLayout.DEFAULT_SIZE, 301, Short.MAX_VALUE)
                .addContainerGap())
        );
        pnlBlacklistTabLayout.setVerticalGroup(
            pnlBlacklistTabLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlBlacklistTabLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane3, javax.swing.GroupLayout.DEFAULT_SIZE, 237, Short.MAX_VALUE)
                .addContainerGap())
        );

        pnlInteractiveTabs.addTab("Blacklist", pnlBlacklistTab);

        pnlInteractiveButtons.setPreferredSize(new java.awt.Dimension(380, 36));
        pnlInteractiveButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 10, 5));

        btnAddInteractiveWindow.setText("Add");
        btnAddInteractiveWindow.setMaximumSize(new java.awt.Dimension(130, 26));
        btnAddInteractiveWindow.setMinimumSize(new java.awt.Dimension(95, 23));
        btnAddInteractiveWindow.setName(""); // NOI18N
        btnAddInteractiveWindow.setPreferredSize(new java.awt.Dimension(130, 26));
        btnAddInteractiveWindow.addActionListener(new java.awt.event.ActionListener()
        {
            public void actionPerformed(java.awt.event.ActionEvent evt)
            {
                btnAddInteractiveWindowActionPerformed(evt);
            }
        });
        pnlInteractiveButtons.add(btnAddInteractiveWindow);

        btnRemoveInteractiveWindow.setText("Remove");
        btnRemoveInteractiveWindow.setMaximumSize(new java.awt.Dimension(130, 26));
        btnRemoveInteractiveWindow.setMinimumSize(new java.awt.Dimension(95, 23));
        btnRemoveInteractiveWindow.setPreferredSize(new java.awt.Dimension(130, 26));
        btnRemoveInteractiveWindow.addActionListener(new java.awt.event.ActionListener()
        {
            public void actionPerformed(java.awt.event.ActionEvent evt)
            {
                btnRemoveInteractiveWindowActionPerformed(evt);
            }
        });
        pnlInteractiveButtons.add(btnRemoveInteractiveWindow);

        javax.swing.GroupLayout pnlInteractiveWindowsLayout = new javax.swing.GroupLayout(pnlInteractiveWindows);
        pnlInteractiveWindows.setLayout(pnlInteractiveWindowsLayout);
        pnlInteractiveWindowsLayout.setHorizontalGroup(
            pnlInteractiveWindowsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(pnlInteractiveWindowsLayout.createSequentialGroup()
                .addContainerGap()
                .addGroup(pnlInteractiveWindowsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(pnlInteractiveButtons, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)
                    .addComponent(pnlInteractiveTabs))
                .addContainerGap())
        );
        pnlInteractiveWindowsLayout.setVerticalGroup(
            pnlInteractiveWindowsLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, pnlInteractiveWindowsLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(pnlInteractiveTabs)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(pnlInteractiveButtons, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap())
        );

        pnlTabs.addTab("InteractiveWindows", pnlInteractiveWindows);

        pnlThemeButtons.setPreferredSize(new java.awt.Dimension(380, 36));
        pnlThemeButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 10, 5));

        btnChangeFont.setText("Change Font");
        btnChangeFont.setMaximumSize(new java.awt.Dimension(130, 26));
        btnChangeFont.setName(""); // NOI18N
        btnChangeFont.setPreferredSize(new java.awt.Dimension(130, 26));
        btnChangeFont.addActionListener(new java.awt.event.ActionListener()
        {
            public void actionPerformed(java.awt.event.ActionEvent evt)
            {
                btnChangeFontActionPerformed(evt);
            }
        });
        pnlThemeButtons.add(btnChangeFont);

        btnReset.setText("Reset");
        btnReset.setMaximumSize(new java.awt.Dimension(130, 26));
        btnReset.setMinimumSize(new java.awt.Dimension(95, 23));
        btnReset.setPreferredSize(new java.awt.Dimension(130, 26));
        btnReset.addActionListener(new java.awt.event.ActionListener()
        {
            public void actionPerformed(java.awt.event.ActionEvent evt)
            {
                btnResetActionPerformed(evt);
            }
        });
        pnlThemeButtons.add(btnReset);

        lblPrimaryColour1.setText("Primary 1");

        txtPrimaryColour1.setText("#00FF00");
        txtPrimaryColour1.setPreferredSize(new java.awt.Dimension(70, 24));
        txtPrimaryColour1.getDocument( ).addDocumentListener( new DocumentListener( )
            {
                @Override
                public void insertUpdate( DocumentEvent e )
                {
                    colourTextChanged( txtPrimaryColour1 );
                }
                @Override
                public void removeUpdate( DocumentEvent e )
                {
                    colourTextChanged( txtPrimaryColour1 );
                }
                @Override
                public void changedUpdate( DocumentEvent e )
                {
                    colourTextChanged( txtPrimaryColour1 );
                }
            } );
            ( (AbstractDocument)txtPrimaryColour1.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                {
                    public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                    {
                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                        super.insertString( filterBypass, offset, text, attributes );
                    }

                    public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                    {
                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                        super.replace( filterBypass, offset, length, text, attributes );
                    }
                } );
                txtPrimaryColour1.addFocusListener(new java.awt.event.FocusAdapter()
                {
                    public void focusGained(java.awt.event.FocusEvent evt)
                    {
                        txtPrimaryColour1FocusGained(evt);
                    }
                    public void focusLost(java.awt.event.FocusEvent evt)
                    {
                        txtPrimaryColour1FocusLost(evt);
                    }
                });

                pnlPrimaryColour1PreviewContainer.setLayout(new javax.swing.BoxLayout(pnlPrimaryColour1PreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                pnlPrimaryColour1PreviewContainer.add(gluePrimaryColour1a);

                pnlPrimaryColour1Preview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                pnlPrimaryColour1Preview.setPreferredSize(new java.awt.Dimension(20, 20));

                javax.swing.GroupLayout pnlPrimaryColour1PreviewLayout = new javax.swing.GroupLayout(pnlPrimaryColour1Preview);
                pnlPrimaryColour1Preview.setLayout(pnlPrimaryColour1PreviewLayout);
                pnlPrimaryColour1PreviewLayout.setHorizontalGroup(
                    pnlPrimaryColour1PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGap(0, 0, Short.MAX_VALUE)
                );
                pnlPrimaryColour1PreviewLayout.setVerticalGroup(
                    pnlPrimaryColour1PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGap(0, 0, Short.MAX_VALUE)
                );

                pnlPrimaryColour1PreviewContainer.add(pnlPrimaryColour1Preview);
                pnlPrimaryColour1PreviewContainer.add(gluePrimaryColour1b);

                btnPrimaryColour1Change.setText("Change");
                btnPrimaryColour1Change.addActionListener(new java.awt.event.ActionListener()
                {
                    public void actionPerformed(java.awt.event.ActionEvent evt)
                    {
                        btnPrimaryColour1ChangeActionPerformed(evt);
                    }
                });

                lblPrimaryColour2.setText("Primary 2");

                txtPrimaryColour2.setText("#00FF00");
                txtPrimaryColour2.setPreferredSize(new java.awt.Dimension(70, 24));
                txtPrimaryColour2.getDocument( ).addDocumentListener( new DocumentListener( )
                    {
                        @Override
                        public void insertUpdate( DocumentEvent e )
                        {
                            colourTextChanged( txtPrimaryColour2 );
                        }
                        @Override
                        public void removeUpdate( DocumentEvent e )
                        {
                            colourTextChanged( txtPrimaryColour2 );
                        }
                        @Override
                        public void changedUpdate( DocumentEvent e )
                        {
                            colourTextChanged( txtPrimaryColour2 );
                        }
                    } );
                    ( (AbstractDocument)txtPrimaryColour2.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                        {
                            public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                            {
                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                super.insertString( filterBypass, offset, text, attributes );
                            }

                            public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                            {
                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                super.replace( filterBypass, offset, length, text, attributes );
                            }
                        } );
                        txtPrimaryColour2.addFocusListener(new java.awt.event.FocusAdapter()
                        {
                            public void focusGained(java.awt.event.FocusEvent evt)
                            {
                                txtPrimaryColour2FocusGained(evt);
                            }
                            public void focusLost(java.awt.event.FocusEvent evt)
                            {
                                txtPrimaryColour2FocusLost(evt);
                            }
                        });

                        pnlPrimaryColour2PreviewContainer.setLayout(new javax.swing.BoxLayout(pnlPrimaryColour2PreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                        pnlPrimaryColour2PreviewContainer.add(gluePrimaryColour2a);

                        pnlPrimaryColour2Preview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                        pnlPrimaryColour2Preview.setPreferredSize(new java.awt.Dimension(20, 20));

                        javax.swing.GroupLayout pnlPrimaryColour2PreviewLayout = new javax.swing.GroupLayout(pnlPrimaryColour2Preview);
                        pnlPrimaryColour2Preview.setLayout(pnlPrimaryColour2PreviewLayout);
                        pnlPrimaryColour2PreviewLayout.setHorizontalGroup(
                            pnlPrimaryColour2PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGap(0, 0, Short.MAX_VALUE)
                        );
                        pnlPrimaryColour2PreviewLayout.setVerticalGroup(
                            pnlPrimaryColour2PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGap(0, 0, Short.MAX_VALUE)
                        );

                        pnlPrimaryColour2PreviewContainer.add(pnlPrimaryColour2Preview);
                        pnlPrimaryColour2PreviewContainer.add(gluePrimaryColour2b);

                        btnPrimaryColour2Change.setText("Change");
                        btnPrimaryColour2Change.addActionListener(new java.awt.event.ActionListener()
                        {
                            public void actionPerformed(java.awt.event.ActionEvent evt)
                            {
                                btnPrimaryColour2ChangeActionPerformed(evt);
                            }
                        });

                        lblSecondaryColour1.setText("Secondary 1");

                        txtSecondaryColour1.setText("#00FF00");
                        txtSecondaryColour1.setPreferredSize(new java.awt.Dimension(70, 24));
                        txtSecondaryColour1.getDocument( ).addDocumentListener( new DocumentListener( )
                            {
                                @Override
                                public void insertUpdate( DocumentEvent e )
                                {
                                    colourTextChanged( txtSecondaryColour1 );
                                }
                                @Override
                                public void removeUpdate( DocumentEvent e )
                                {
                                    colourTextChanged( txtSecondaryColour1 );
                                }
                                @Override
                                public void changedUpdate( DocumentEvent e )
                                {
                                    colourTextChanged( txtSecondaryColour1 );
                                }
                            } );
                            ( (AbstractDocument)txtSecondaryColour1.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                {
                                    public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                    {
                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                        super.insertString( filterBypass, offset, text, attributes );
                                    }

                                    public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                    {
                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                        super.replace( filterBypass, offset, length, text, attributes );
                                    }
                                } );
                                txtSecondaryColour1.addFocusListener(new java.awt.event.FocusAdapter()
                                {
                                    public void focusGained(java.awt.event.FocusEvent evt)
                                    {
                                        txtSecondaryColour1FocusGained(evt);
                                    }
                                    public void focusLost(java.awt.event.FocusEvent evt)
                                    {
                                        txtSecondaryColour1FocusLost(evt);
                                    }
                                });

                                pnlSecondaryColour1PreviewContainer.setLayout(new javax.swing.BoxLayout(pnlSecondaryColour1PreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                pnlSecondaryColour1PreviewContainer.add(glueSecondaryColour1a);

                                pnlSecondaryColour1Preview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                pnlSecondaryColour1Preview.setPreferredSize(new java.awt.Dimension(20, 20));

                                javax.swing.GroupLayout pnlSecondaryColour1PreviewLayout = new javax.swing.GroupLayout(pnlSecondaryColour1Preview);
                                pnlSecondaryColour1Preview.setLayout(pnlSecondaryColour1PreviewLayout);
                                pnlSecondaryColour1PreviewLayout.setHorizontalGroup(
                                    pnlSecondaryColour1PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addGap(0, 0, Short.MAX_VALUE)
                                );
                                pnlSecondaryColour1PreviewLayout.setVerticalGroup(
                                    pnlSecondaryColour1PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addGap(0, 0, Short.MAX_VALUE)
                                );

                                pnlSecondaryColour1PreviewContainer.add(pnlSecondaryColour1Preview);
                                pnlSecondaryColour1PreviewContainer.add(glueSecondaryColour1b);

                                btnSecondaryColour1Change.setText("Change");
                                btnSecondaryColour1Change.addActionListener(new java.awt.event.ActionListener()
                                {
                                    public void actionPerformed(java.awt.event.ActionEvent evt)
                                    {
                                        btnSecondaryColour1ChangeActionPerformed(evt);
                                    }
                                });

                                lblSecondaryColour2.setText("Secondary 2");

                                txtSecondaryColour2.setText("#00FF00");
                                txtSecondaryColour2.setPreferredSize(new java.awt.Dimension(70, 24));
                                txtSecondaryColour2.getDocument( ).addDocumentListener( new DocumentListener( )
                                    {
                                        @Override
                                        public void insertUpdate( DocumentEvent e )
                                        {
                                            colourTextChanged( txtSecondaryColour2 );
                                        }
                                        @Override
                                        public void removeUpdate( DocumentEvent e )
                                        {
                                            colourTextChanged( txtSecondaryColour2 );
                                        }
                                        @Override
                                        public void changedUpdate( DocumentEvent e )
                                        {
                                            colourTextChanged( txtSecondaryColour2 );
                                        }
                                    } );
                                    ( (AbstractDocument)txtSecondaryColour2.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                        {
                                            public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                            {
                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                                super.insertString( filterBypass, offset, text, attributes );
                                            }

                                            public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                            {
                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                                super.replace( filterBypass, offset, length, text, attributes );
                                            }
                                        } );
                                        txtSecondaryColour2.addFocusListener(new java.awt.event.FocusAdapter()
                                        {
                                            public void focusGained(java.awt.event.FocusEvent evt)
                                            {
                                                txtSecondaryColour2FocusGained(evt);
                                            }
                                            public void focusLost(java.awt.event.FocusEvent evt)
                                            {
                                                txtSecondaryColour2FocusLost(evt);
                                            }
                                        });

                                        pnlSecondaryColour2PreviewContainer.setLayout(new javax.swing.BoxLayout(pnlSecondaryColour2PreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                        pnlSecondaryColour2PreviewContainer.add(glueSecondaryColour2a);

                                        pnlSecondaryColour2Preview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                        pnlSecondaryColour2Preview.setPreferredSize(new java.awt.Dimension(20, 20));

                                        javax.swing.GroupLayout pnlSecondaryColour2PreviewLayout = new javax.swing.GroupLayout(pnlSecondaryColour2Preview);
                                        pnlSecondaryColour2Preview.setLayout(pnlSecondaryColour2PreviewLayout);
                                        pnlSecondaryColour2PreviewLayout.setHorizontalGroup(
                                            pnlSecondaryColour2PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                            .addGap(0, 0, Short.MAX_VALUE)
                                        );
                                        pnlSecondaryColour2PreviewLayout.setVerticalGroup(
                                            pnlSecondaryColour2PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                            .addGap(0, 0, Short.MAX_VALUE)
                                        );

                                        pnlSecondaryColour2PreviewContainer.add(pnlSecondaryColour2Preview);
                                        pnlSecondaryColour2PreviewContainer.add(glueSecondaryColour2b);

                                        btnSecondaryColour2Change.setText("Change");
                                        btnSecondaryColour2Change.addActionListener(new java.awt.event.ActionListener()
                                        {
                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                            {
                                                btnSecondaryColour2ChangeActionPerformed(evt);
                                            }
                                        });

                                        lblSecondaryColour3.setText("Secondary 3");

                                        txtSecondaryColour3.setText("#00FF00");
                                        txtSecondaryColour3.setPreferredSize(new java.awt.Dimension(70, 24));
                                        txtSecondaryColour3.getDocument( ).addDocumentListener( new DocumentListener( )
                                            {
                                                @Override
                                                public void insertUpdate( DocumentEvent e )
                                                {
                                                    colourTextChanged( txtSecondaryColour3 );
                                                }
                                                @Override
                                                public void removeUpdate( DocumentEvent e )
                                                {
                                                    colourTextChanged( txtSecondaryColour3 );
                                                }
                                                @Override
                                                public void changedUpdate( DocumentEvent e )
                                                {
                                                    colourTextChanged( txtSecondaryColour3 );
                                                }
                                            } );
                                            ( (AbstractDocument)txtSecondaryColour3.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                                {
                                                    public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                                    {
                                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                                        super.insertString( filterBypass, offset, text, attributes );
                                                    }

                                                    public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                                    {
                                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                                        super.replace( filterBypass, offset, length, text, attributes );
                                                    }
                                                } );
                                                txtSecondaryColour3.addFocusListener(new java.awt.event.FocusAdapter()
                                                {
                                                    public void focusGained(java.awt.event.FocusEvent evt)
                                                    {
                                                        txtSecondaryColour3FocusGained(evt);
                                                    }
                                                    public void focusLost(java.awt.event.FocusEvent evt)
                                                    {
                                                        txtSecondaryColour3FocusLost(evt);
                                                    }
                                                });

                                                pnlSecondaryColour3PreviewContainer.setLayout(new javax.swing.BoxLayout(pnlSecondaryColour3PreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                                pnlSecondaryColour3PreviewContainer.add(glueSecondaryColour3a);

                                                pnlSecondaryColour3Preview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                                pnlSecondaryColour3Preview.setPreferredSize(new java.awt.Dimension(20, 20));

                                                javax.swing.GroupLayout pnlSecondaryColour3PreviewLayout = new javax.swing.GroupLayout(pnlSecondaryColour3Preview);
                                                pnlSecondaryColour3Preview.setLayout(pnlSecondaryColour3PreviewLayout);
                                                pnlSecondaryColour3PreviewLayout.setHorizontalGroup(
                                                    pnlSecondaryColour3PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                    .addGap(0, 0, Short.MAX_VALUE)
                                                );
                                                pnlSecondaryColour3PreviewLayout.setVerticalGroup(
                                                    pnlSecondaryColour3PreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                    .addGap(0, 0, Short.MAX_VALUE)
                                                );

                                                pnlSecondaryColour3PreviewContainer.add(pnlSecondaryColour3Preview);
                                                pnlSecondaryColour3PreviewContainer.add(glueSecondaryColour3b);

                                                btnSecondaryColour3Change.setText("Change");
                                                btnSecondaryColour3Change.addActionListener(new java.awt.event.ActionListener()
                                                {
                                                    public void actionPerformed(java.awt.event.ActionEvent evt)
                                                    {
                                                        btnSecondaryColour3ChangeActionPerformed(evt);
                                                    }
                                                });

                                                lblMenuOpacity.setText("Menu Opacity");

                                                sldMenuOpacity.setMajorTickSpacing(10);
                                                sldMenuOpacity.setMinorTickSpacing(5);
                                                sldMenuOpacity.setPaintLabels(true);
                                                sldMenuOpacity.setPaintTicks(true);
                                                sldMenuOpacity.setSnapToTicks(true);
                                                sldMenuOpacity.setValue(10);
                                                sldMenuOpacity.setPreferredSize(new java.awt.Dimension(300, 45));
                                                sldMenuOpacity.addChangeListener(new javax.swing.event.ChangeListener()
                                                {
                                                    public void stateChanged(javax.swing.event.ChangeEvent evt)
                                                    {
                                                        sldMenuOpacityStateChanged(evt);
                                                    }
                                                });

                                                lblBlackColour.setText("Text");

                                                txtBlackColour.setText("#00FF00");
                                                txtBlackColour.setPreferredSize(new java.awt.Dimension(70, 24));
                                                txtBlackColour.getDocument( ).addDocumentListener( new DocumentListener( )
                                                    {
                                                        @Override
                                                        public void insertUpdate( DocumentEvent e )
                                                        {
                                                            colourTextChanged( txtBlackColour );
                                                        }
                                                        @Override
                                                        public void removeUpdate( DocumentEvent e )
                                                        {
                                                            colourTextChanged( txtBlackColour );
                                                        }
                                                        @Override
                                                        public void changedUpdate( DocumentEvent e )
                                                        {
                                                            colourTextChanged( txtBlackColour );
                                                        }
                                                    } );
                                                    ( (AbstractDocument)txtBlackColour.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                                        {
                                                            public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                                            {
                                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                                                super.insertString( filterBypass, offset, text, attributes );
                                                            }

                                                            public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                                            {
                                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                                                super.replace( filterBypass, offset, length, text, attributes );
                                                            }
                                                        } );
                                                        txtBlackColour.addFocusListener(new java.awt.event.FocusAdapter()
                                                        {
                                                            public void focusGained(java.awt.event.FocusEvent evt)
                                                            {
                                                                txtBlackColourFocusGained(evt);
                                                            }
                                                            public void focusLost(java.awt.event.FocusEvent evt)
                                                            {
                                                                txtBlackColourFocusLost(evt);
                                                            }
                                                        });

                                                        pnlBlackColourPreviewContainer.setLayout(new javax.swing.BoxLayout(pnlBlackColourPreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                                        pnlBlackColourPreviewContainer.add(glueBlackColoura);

                                                        pnlBlackColourPreview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                                        pnlBlackColourPreview.setPreferredSize(new java.awt.Dimension(20, 20));

                                                        javax.swing.GroupLayout pnlBlackColourPreviewLayout = new javax.swing.GroupLayout(pnlBlackColourPreview);
                                                        pnlBlackColourPreview.setLayout(pnlBlackColourPreviewLayout);
                                                        pnlBlackColourPreviewLayout.setHorizontalGroup(
                                                            pnlBlackColourPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                            .addGap(0, 0, Short.MAX_VALUE)
                                                        );
                                                        pnlBlackColourPreviewLayout.setVerticalGroup(
                                                            pnlBlackColourPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                            .addGap(0, 0, Short.MAX_VALUE)
                                                        );

                                                        pnlBlackColourPreviewContainer.add(pnlBlackColourPreview);
                                                        pnlBlackColourPreviewContainer.add(glueBlackColourb);

                                                        btnBlackColourChange.setText("Change");
                                                        btnBlackColourChange.addActionListener(new java.awt.event.ActionListener()
                                                        {
                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                            {
                                                                btnBlackColourChangeActionPerformed(evt);
                                                            }
                                                        });

                                                        lblWhiteColour.setText("Background");
                                                        lblWhiteColour.setToolTipText("");

                                                        txtWhiteColour.setText("#00FF00");
                                                        txtWhiteColour.setPreferredSize(new java.awt.Dimension(70, 24));
                                                        txtWhiteColour.getDocument( ).addDocumentListener( new DocumentListener( )
                                                            {
                                                                @Override
                                                                public void insertUpdate( DocumentEvent e )
                                                                {
                                                                    colourTextChanged( txtWhiteColour );
                                                                }
                                                                @Override
                                                                public void removeUpdate( DocumentEvent e )
                                                                {
                                                                    colourTextChanged( txtWhiteColour );
                                                                }
                                                                @Override
                                                                public void changedUpdate( DocumentEvent e )
                                                                {
                                                                    colourTextChanged( txtWhiteColour );
                                                                }
                                                            } );
                                                            ( (AbstractDocument)txtWhiteColour.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                                                {
                                                                    public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                                                    {
                                                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                                                        super.insertString( filterBypass, offset, text, attributes );
                                                                    }

                                                                    public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                                                    {
                                                                        if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                                                        super.replace( filterBypass, offset, length, text, attributes );
                                                                    }
                                                                } );
                                                                txtWhiteColour.addFocusListener(new java.awt.event.FocusAdapter()
                                                                {
                                                                    public void focusGained(java.awt.event.FocusEvent evt)
                                                                    {
                                                                        txtWhiteColourFocusGained(evt);
                                                                    }
                                                                    public void focusLost(java.awt.event.FocusEvent evt)
                                                                    {
                                                                        txtWhiteColourFocusLost(evt);
                                                                    }
                                                                });

                                                                pnlWhiteColourPreviewContainer.setLayout(new javax.swing.BoxLayout(pnlWhiteColourPreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                                                pnlWhiteColourPreviewContainer.add(glueWhiteColoura);

                                                                pnlWhiteColourPreview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                                                pnlWhiteColourPreview.setPreferredSize(new java.awt.Dimension(20, 20));

                                                                javax.swing.GroupLayout pnlWhiteColourPreviewLayout = new javax.swing.GroupLayout(pnlWhiteColourPreview);
                                                                pnlWhiteColourPreview.setLayout(pnlWhiteColourPreviewLayout);
                                                                pnlWhiteColourPreviewLayout.setHorizontalGroup(
                                                                    pnlWhiteColourPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                    .addGap(0, 0, Short.MAX_VALUE)
                                                                );
                                                                pnlWhiteColourPreviewLayout.setVerticalGroup(
                                                                    pnlWhiteColourPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                    .addGap(0, 0, Short.MAX_VALUE)
                                                                );

                                                                pnlWhiteColourPreviewContainer.add(pnlWhiteColourPreview);
                                                                pnlWhiteColourPreviewContainer.add(glueWhiteColourb);

                                                                btnWhiteColourChange.setText("Change");
                                                                btnWhiteColourChange.addActionListener(new java.awt.event.ActionListener()
                                                                {
                                                                    public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                    {
                                                                        btnWhiteColourChangeActionPerformed(evt);
                                                                    }
                                                                });

                                                                pnlScrollPane.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

                                                                pnlEditorPane.setEditable(false);
                                                                pnlEditorPane.setContentType("text/html"); // NOI18N
                                                                pnlEditorPane.setRequestFocusEnabled(false);
                                                                pnlScrollPane.setViewportView(pnlEditorPane);

                                                                javax.swing.GroupLayout pnlThemeLayout = new javax.swing.GroupLayout(pnlTheme);
                                                                pnlTheme.setLayout(pnlThemeLayout);
                                                                pnlThemeLayout.setHorizontalGroup(
                                                                    pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                    .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                        .addContainerGap()
                                                                        .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                                                                                    .addComponent(pnlThemeButtons, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)
                                                                                    .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                        .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                            .addComponent(lblPrimaryColour1)
                                                                                            .addComponent(lblPrimaryColour2)
                                                                                            .addComponent(lblSecondaryColour1)
                                                                                            .addComponent(lblSecondaryColour2)
                                                                                            .addComponent(lblSecondaryColour3)
                                                                                            .addComponent(lblBlackColour)
                                                                                            .addComponent(lblWhiteColour))
                                                                                        .addGap(18, 18, 18)
                                                                                        .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addComponent(txtSecondaryColour3, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlSecondaryColour3PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnSecondaryColour3Change))
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING, false)
                                                                                                    .addGroup(javax.swing.GroupLayout.Alignment.LEADING, pnlThemeLayout.createSequentialGroup()
                                                                                                        .addComponent(txtWhiteColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                        .addComponent(pnlWhiteColourPreviewContainer, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                                    .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                        .addComponent(txtBlackColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                        .addComponent(pnlBlackColourPreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                                    .addComponent(btnBlackColourChange)
                                                                                                    .addComponent(btnWhiteColourChange, javax.swing.GroupLayout.Alignment.TRAILING)))
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addComponent(txtPrimaryColour2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlPrimaryColour2PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnPrimaryColour2Change))
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addComponent(txtSecondaryColour1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlSecondaryColour1PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnSecondaryColour1Change))
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addComponent(txtSecondaryColour2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlSecondaryColour2PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnSecondaryColour2Change))
                                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                                .addComponent(txtPrimaryColour1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlPrimaryColour1PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnPrimaryColour1Change)))
                                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                        .addComponent(pnlScrollPane, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)))
                                                                                .addContainerGap())
                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addComponent(lblMenuOpacity)
                                                                                    .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                        .addGap(10, 10, 10)
                                                                                        .addComponent(sldMenuOpacity, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                                                                                .addGap(0, 26, Short.MAX_VALUE))))
                                                                );
                                                                pnlThemeLayout.setVerticalGroup(
                                                                    pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                    .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, pnlThemeLayout.createSequentialGroup()
                                                                        .addContainerGap()
                                                                        .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                                                                            .addGroup(pnlThemeLayout.createSequentialGroup()
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblPrimaryColour1)
                                                                                        .addComponent(txtPrimaryColour1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnPrimaryColour1Change))
                                                                                    .addComponent(pnlPrimaryColour1PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblPrimaryColour2)
                                                                                        .addComponent(txtPrimaryColour2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnPrimaryColour2Change))
                                                                                    .addComponent(pnlPrimaryColour2PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblSecondaryColour1)
                                                                                        .addComponent(txtSecondaryColour1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnSecondaryColour1Change))
                                                                                    .addComponent(pnlSecondaryColour1PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblSecondaryColour2)
                                                                                        .addComponent(txtSecondaryColour2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnSecondaryColour2Change))
                                                                                    .addComponent(pnlSecondaryColour2PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblSecondaryColour3)
                                                                                        .addComponent(txtSecondaryColour3, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnSecondaryColour3Change))
                                                                                    .addComponent(pnlSecondaryColour3PreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblBlackColour)
                                                                                        .addComponent(txtBlackColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnBlackColourChange))
                                                                                    .addComponent(pnlBlackColourPreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                                                                                    .addGroup(pnlThemeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblWhiteColour)
                                                                                        .addComponent(txtWhiteColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnWhiteColourChange))
                                                                                    .addComponent(pnlWhiteColourPreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE)))
                                                                            .addComponent(pnlScrollPane))
                                                                        .addGap(18, 18, 18)
                                                                        .addComponent(lblMenuOpacity)
                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                        .addComponent(sldMenuOpacity, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                                                                        .addComponent(pnlThemeButtons, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                        .addContainerGap())
                                                                );

                                                                pnlTabs.addTab("Theme", pnlTheme);

                                                                chkWindowModeEnabled.setText("Enable Windowed Mode");
                                                                chkWindowModeEnabled.addItemListener(new java.awt.event.ItemListener()
                                                                {
                                                                    public void itemStateChanged(java.awt.event.ItemEvent evt)
                                                                    {
                                                                        chkWindowModeEnabledItemStateChanged(evt);
                                                                    }
                                                                });

                                                                lblDimensions.setText("Dimensions");

                                                                lblDimensionsX.setText("x");

                                                                lblBackground.setText("Background");

                                                                txtBackgroundColour.setText("#00FF00");
                                                                txtBackgroundColour.setPreferredSize(new java.awt.Dimension(70, 24));
                                                                txtBackgroundColour.getDocument( ).addDocumentListener( new DocumentListener( )
                                                                    {
                                                                        @Override
                                                                        public void insertUpdate( DocumentEvent e )
                                                                        {
                                                                            colourTextChanged( txtBackgroundColour );
                                                                        }
                                                                        @Override
                                                                        public void removeUpdate( DocumentEvent e )
                                                                        {
                                                                            colourTextChanged( txtBackgroundColour );
                                                                        }
                                                                        @Override
                                                                        public void changedUpdate( DocumentEvent e )
                                                                        {
                                                                            colourTextChanged( txtBackgroundColour );
                                                                        }
                                                                    } );
                                                                    ( (AbstractDocument)txtBackgroundColour.getDocument( ) ).setDocumentFilter( new DocumentFilter( )
                                                                        {
                                                                            public void insertString( FilterBypass filterBypass, int offset, String text, AttributeSet attributes ) throws BadLocationException
                                                                            {
                                                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) + text.length( ) <= 7 )
                                                                                super.insertString( filterBypass, offset, text, attributes );
                                                                            }

                                                                            public void replace( FilterBypass filterBypass, int offset, int length, String text, AttributeSet attributes ) throws BadLocationException
                                                                            {
                                                                                if( text != null && text.matches( "[#0-9a-fA-F]*" ) && filterBypass.getDocument( ).getLength( ) - length + text.length( ) <= 7 )
                                                                                super.replace( filterBypass, offset, length, text, attributes );
                                                                            }
                                                                        } );

                                                                        btnBackgroundColourChange.setText("Change");
                                                                        btnBackgroundColourChange.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnBackgroundColourChangeActionPerformed(evt);
                                                                            }
                                                                        });

                                                                        spnWindowWidth.setModel(new javax.swing.SpinnerNumberModel(0, 0, 10000, 1));
                                                                        spnWindowWidth.setPreferredSize(new java.awt.Dimension(60, 24));
                                                                        spnWindowWidth.addChangeListener(new javax.swing.event.ChangeListener()
                                                                        {
                                                                            public void stateChanged(javax.swing.event.ChangeEvent evt)
                                                                            {
                                                                                spnWindowWidthStateChanged(evt);
                                                                            }
                                                                        });

                                                                        spnWindowHeight.setModel(new javax.swing.SpinnerNumberModel(0, 0, 10000, 1));
                                                                        spnWindowHeight.setMinimumSize(new java.awt.Dimension(30, 20));
                                                                        spnWindowHeight.setPreferredSize(new java.awt.Dimension(60, 24));
                                                                        spnWindowHeight.addChangeListener(new javax.swing.event.ChangeListener()
                                                                        {
                                                                            public void stateChanged(javax.swing.event.ChangeEvent evt)
                                                                            {
                                                                                spnWindowHeightStateChanged(evt);
                                                                            }
                                                                        });

                                                                        lblBackgroundColour.setText("Colour");

                                                                        pnlBackgroundPreviewContainer.setLayout(new javax.swing.BoxLayout(pnlBackgroundPreviewContainer, javax.swing.BoxLayout.Y_AXIS));
                                                                        pnlBackgroundPreviewContainer.add(glueBackground);

                                                                        pnlBackgroundPreview.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                                                        pnlBackgroundPreview.setPreferredSize(new java.awt.Dimension(20, 20));

                                                                        javax.swing.GroupLayout pnlBackgroundPreviewLayout = new javax.swing.GroupLayout(pnlBackgroundPreview);
                                                                        pnlBackgroundPreview.setLayout(pnlBackgroundPreviewLayout);
                                                                        pnlBackgroundPreviewLayout.setHorizontalGroup(
                                                                            pnlBackgroundPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGap(0, 0, Short.MAX_VALUE)
                                                                        );
                                                                        pnlBackgroundPreviewLayout.setVerticalGroup(
                                                                            pnlBackgroundPreviewLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGap(0, 0, Short.MAX_VALUE)
                                                                        );

                                                                        pnlBackgroundPreviewContainer.add(pnlBackgroundPreview);
                                                                        pnlBackgroundPreviewContainer.add(glueBackground2);

                                                                        lblBackgroundImageCaption.setText("Image");

                                                                        pnlBackgroundImage.setBorder(new javax.swing.border.SoftBevelBorder(javax.swing.border.BevelBorder.LOWERED));
                                                                        pnlBackgroundImage.setPreferredSize(new java.awt.Dimension(96, 96));
                                                                        pnlBackgroundImage.setLayout(new java.awt.BorderLayout());

                                                                        lblBackgroundImage.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
                                                                        pnlBackgroundImage.add(lblBackgroundImage, java.awt.BorderLayout.CENTER);

                                                                        btnBackgroundImageChange.setText("Change");
                                                                        btnBackgroundImageChange.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnBackgroundImageChangeActionPerformed(evt);
                                                                            }
                                                                        });

                                                                        btnBackgroundImageRemove.setText("Remove");
                                                                        btnBackgroundImageRemove.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnBackgroundImageRemoveActionPerformed(evt);
                                                                            }
                                                                        });

                                                                        cmbBackgroundImageMode.setModel(new javax.swing.DefaultComboBoxModel<String>());
                                                                        cmbBackgroundImageMode.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                cmbBackgroundImageModeActionPerformed(evt);
                                                                            }
                                                                        });

                                                                        javax.swing.GroupLayout pnlWindowModeLayout = new javax.swing.GroupLayout(pnlWindowMode);
                                                                        pnlWindowMode.setLayout(pnlWindowModeLayout);
                                                                        pnlWindowModeLayout.setHorizontalGroup(
                                                                            pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                .addContainerGap()
                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addComponent(chkWindowModeEnabled)
                                                                                    .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                        .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                            .addComponent(lblDimensions)
                                                                                            .addComponent(lblBackground)
                                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                                .addGap(10, 10, 10)
                                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                                    .addComponent(lblBackgroundImageCaption)
                                                                                                    .addComponent(lblBackgroundColour))))
                                                                                        .addGap(18, 18, 18)
                                                                                        .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                                .addComponent(spnWindowWidth, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(lblDimensionsX)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(spnWindowHeight, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                                .addComponent(txtBackgroundColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                                .addComponent(pnlBackgroundPreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addComponent(btnBackgroundColourChange, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                                .addComponent(pnlBackgroundImage, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                                                                                                    .addComponent(btnBackgroundImageRemove, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                                                                                                    .addComponent(btnBackgroundImageChange, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                                                                                                    .addComponent(cmbBackgroundImageMode, 0, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))))))
                                                                                .addContainerGap(85, Short.MAX_VALUE))
                                                                        );
                                                                        pnlWindowModeLayout.setVerticalGroup(
                                                                            pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                .addContainerGap()
                                                                                .addComponent(chkWindowModeEnabled)
                                                                                .addGap(18, 18, 18)
                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                    .addComponent(lblDimensions)
                                                                                    .addComponent(lblDimensionsX)
                                                                                    .addComponent(spnWindowWidth, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                    .addComponent(spnWindowHeight, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addGap(18, 18, 18)
                                                                                .addComponent(lblBackground)
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                                                                                        .addComponent(lblBackgroundColour)
                                                                                        .addComponent(txtBackgroundColour, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addComponent(btnBackgroundColourChange))
                                                                                    .addComponent(pnlBackgroundPreviewContainer, javax.swing.GroupLayout.PREFERRED_SIZE, 24, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addGroup(pnlWindowModeLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                        .addComponent(btnBackgroundImageChange)
                                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                        .addComponent(cmbBackgroundImageMode, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                        .addComponent(btnBackgroundImageRemove))
                                                                                    .addGroup(pnlWindowModeLayout.createSequentialGroup()
                                                                                        .addGap(4, 4, 4)
                                                                                        .addComponent(lblBackgroundImageCaption))
                                                                                    .addComponent(pnlBackgroundImage, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                                                                                .addContainerGap(115, Short.MAX_VALUE))
                                                                        );

                                                                        pnlTabs.addTab("WindowMode", pnlWindowMode);

                                                                        pnlAbout.setLayout(new javax.swing.BoxLayout(pnlAbout, javax.swing.BoxLayout.Y_AXIS));
                                                                        pnlAbout.add(glue1);

                                                                        lblIcon.setAlignmentX(0.5F);
                                                                        lblIcon.setMinimumSize(new java.awt.Dimension(64, 64));
                                                                        lblIcon.setPreferredSize(new java.awt.Dimension(64, 64));
                                                                        pnlAbout.add(lblIcon);
                                                                        pnlAbout.add(rigid1);

                                                                        lblShimejiEE.setFont(lblShimejiEE.getFont().deriveFont(lblShimejiEE.getFont().getStyle() | java.awt.Font.BOLD, lblShimejiEE.getFont().getSize()+10));
                                                                        lblShimejiEE.setText("koaibo");
                                                                        lblShimejiEE.setAlignmentX(0.5F);
                                                                        pnlAbout.add(lblShimejiEE);
                                                                        pnlAbout.add(rigid2);

                                                                        lblVersion.setFont(lblVersion.getFont().deriveFont(lblVersion.getFont().getSize()+4f));
                                                                        lblVersion.setText(ReleaseUpdater.VERSION == null ? "Development build" : ReleaseUpdater.VERSION);
                                                                        lblVersion.setAlignmentX(0.5F);
                                                                        pnlAbout.add(lblVersion);
                                                                        pnlAbout.add(rigid3);

                                                                        lblDevelopedBy.setText("developed by");
                                                                        lblDevelopedBy.setAlignmentX(0.5F);
                                                                        pnlAbout.add(lblDevelopedBy);

                                                                        lblKilkakon.setText("Hermes integration by mkpka");
                                                                        lblKilkakon.setAlignmentX(0.5F);
                                                                        pnlAbout.add(lblKilkakon);
                                                                        lblBasedOn.setText("based on Shimeji-ee 1.0.23 by Kilkakon");
                                                                        lblBasedOn.setAlignmentX(0.5F);
                                                                        pnlAbout.add(lblBasedOn);
                                                                        pnlAbout.add(rigid4);

                                                                        pnlAboutButtons.setMaximumSize(new java.awt.Dimension(32767, 36));
                                                                        pnlAboutButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 10, 5));

                                                                        btnWebsite.setText("Website");
                                                                        btnWebsite.setAlignmentX(0.5F);
                                                                        btnWebsite.setMaximumSize(new java.awt.Dimension(130, 26));
                                                                        btnWebsite.setPreferredSize(new java.awt.Dimension(100, 26));
                                                                        btnWebsite.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnWebsiteActionPerformed(evt);
                                                                            }
                                                                        });
                                                                        pnlAboutButtons.add(btnWebsite);

                                                                        btnDiscord.setText("Discord");
                                                                        btnDiscord.setAlignmentX(0.5F);
                                                                        btnDiscord.setMaximumSize(new java.awt.Dimension(130, 26));
                                                                        btnDiscord.setPreferredSize(new java.awt.Dimension(100, 26));
                                                                        btnDiscord.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnDiscordActionPerformed(evt);
                                                                            }
                                                                        });
                                                                        pnlAboutButtons.add(btnDiscord);

                                                                        btnPatreon.setText("Patreon");
                                                                        btnPatreon.setAlignmentX(0.5F);
                                                                        btnPatreon.setMaximumSize(new java.awt.Dimension(130, 26));
                                                                        btnPatreon.setPreferredSize(new java.awt.Dimension(100, 26));
                                                                        btnPatreon.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnPatreonActionPerformed(evt);
                                                                            }
                                                                        });
                                                                        pnlAboutButtons.add(btnPatreon);

                                                                        pnlAbout.add(pnlAboutButtons);
                                                                        pnlAbout.add(glue2);


                                                                        pnlTabs.addTab("About", pnlAbout);

                                                                        pnlFooter.setPreferredSize(new java.awt.Dimension(380, 36));
                                                                        pnlFooter.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 10, 5));

                                                                        btnDone.setText("Done");
                                                                        btnDone.setMaximumSize(new java.awt.Dimension(130, 26));
                                                                        btnDone.setMinimumSize(new java.awt.Dimension(95, 23));
                                                                        btnDone.setName(""); // NOI18N
                                                                        btnDone.setPreferredSize(new java.awt.Dimension(130, 26));
                                                                        btnDone.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnDoneActionPerformed(evt);
                                                                            }
                                                                        });
                                                                        pnlFooter.add(btnDone);

                                                                        btnCancel.setText("Cancel");
                                                                        btnCancel.setMaximumSize(new java.awt.Dimension(130, 26));
                                                                        btnCancel.setMinimumSize(new java.awt.Dimension(95, 23));
                                                                        btnCancel.setPreferredSize(new java.awt.Dimension(130, 26));
                                                                        btnCancel.addActionListener(new java.awt.event.ActionListener()
                                                                        {
                                                                            public void actionPerformed(java.awt.event.ActionEvent evt)
                                                                            {
                                                                                btnCancelActionPerformed(evt);
                                                                            }
                                                                        });
                                                                        pnlFooter.add(btnCancel);

                                                                        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
                                                                        getContentPane().setLayout(layout);
                                                                        layout.setHorizontalGroup(
                                                                            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGroup(layout.createSequentialGroup()
                                                                                .addContainerGap()
                                                                                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                                    .addComponent(pnlFooter, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)
                                                                                    .addComponent(pnlTabs))
                                                                                .addContainerGap())
                                                                        );
                                                                        layout.setVerticalGroup(
                                                                            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                                                            .addGroup(layout.createSequentialGroup()
                                                                                .addContainerGap()
                                                                                .addComponent(pnlTabs)
                                                                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                                                                .addComponent(pnlFooter, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                                                                .addContainerGap())
                                                                        );

                                                                        pack();
                                                                    }// </editor-fold>//GEN-END:initComponents

    private void btnDoneActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnDoneActionPerformed
    {//GEN-HEADEREND:event_btnDoneActionPerformed
        // done button
        try
        {
            Properties properties = Main.getInstance( ).getProperties( );
            // Commit numeric editor text before saving anything. Invalid text
            // must leave the window open, just like an uncommitted form field.
            try
            {
                if( keepAliveControl != null ) keepAliveControl.commitEdit();
                if( resourceCapControl != null ) resourceCapControl.commitEdit();
            }
            catch( final java.text.ParseException | IllegalArgumentException invalid )
            {
                JOptionPane.showMessageDialog( this, "Check the advanced numeric values.",
                        "Invalid setting", JOptionPane.WARNING_MESSAGE );
                return;
            }
            final int keepAliveSeconds = keepAliveControl == null ? 45
                    : ( (Number)keepAliveControl.getValue() ).intValue();
            final double cpuCapValue = resourceCapControl == null ? 0.5
                    : ( (Number)resourceCapControl.getValue() ).doubleValue();
            if( keepAliveSeconds < 0 || keepAliveSeconds > 86400
                    || !Double.isFinite( cpuCapValue ) || cpuCapValue < 0.1 || cpuCapValue > 1.0 )
            {
                JOptionPane.showMessageDialog( this, "Keep-alive must be 0-86400 seconds and CPU cap 0.10-1.00.",
                        "Setting out of range", JOptionPane.WARNING_MESSAGE );
                return;
            }
            String interactiveWindows = String.join("/", listData);
            String interactiveWindowsBlacklist = String.join("/", blacklistData);
            var mode = (Mode) windowInteractionMode.getSelectedItem();
            String[ ] windowArray = properties.getProperty( "WindowSize", "600x500" ).split( "x" );
            Dimension window = new Dimension( Integer.parseInt( windowArray[ 0 ] ), Integer.parseInt( windowArray[ 1 ] ) );
            environmentReloadRequired = properties.getProperty( "Environment", "generic" ).equals( "virtual" ) != windowedMode ||
                                        !window.equals( windowSize ) ||
                                        !Color.decode( properties.getProperty( "Background", "#00FF00" ) ).equals( backgroundColour ) ||
                                        !properties.getProperty( "BackgroundMode", "centre" ).equals( backgroundMode ) ||
                                        !properties.getProperty( "BackgroundImage", "" ).equalsIgnoreCase( backgroundImage == null ? "" : backgroundImage );
            imageReloadRequired = !properties.getProperty( "Filter", "false" ).equalsIgnoreCase( filter ) || 
                                  Double.parseDouble( properties.getProperty( "Scaling", "1.0" ) ) != scaling || 
                                  Double.parseDouble( properties.getProperty( "Opacity", "1.0" ) ) != opacity;
            interactiveWindowReloadRequired = mode != WindowInteractionRules.read(properties).mode() ||
                                              !properties.getProperty( "InteractiveWindows", "" ).equals( interactiveWindows ) ||
                                              !properties.getProperty( "InteractiveWindowsBlacklist", "" ).equals( interactiveWindowsBlacklist );
            if (integrations != null) integrations.store(properties);
            FileOutputStream output = new FileOutputStream( configPath.toFile( ) );
            
            try
            {
                properties.setProperty( "AlwaysShowShimejiChooser", alwaysShowShimejiChooser.toString( ) );
                properties.setProperty( "AlwaysShowInformationScreen", alwaysShowInformationScreen.toString( ) );
                properties.setProperty( "AlwaysOnTopDebugWindow", alwaysOnTopDebugWindow.toString( ) );
                properties.setProperty( "AlwaysOnTop", alwaysOnTop.toString( ) );
                final javax.swing.JCheckBox collisionOption = additionalOptions.get( "Collision" );
                if( collisionOption != null && collisionOption.isSelected()
                        != Boolean.parseBoolean( properties.getProperty( "Collision", "false" ) ) )
                    properties.keySet().removeIf( key -> String.valueOf( key ).startsWith( "Collision.imageset." ) );
                for( final Map.Entry<String, javax.swing.JCheckBox> option : additionalOptions.entrySet() )
                    properties.setProperty( option.getKey(), String.valueOf( option.getValue().isSelected() ) );
                if( additionalOptions.containsKey( "Sounds" ) )
                    com.group_finity.mascot.sound.Sounds.setMuted(
                            !additionalOptions.get( "Sounds" ).isSelected() );
                if( keepAliveControl != null )
                    properties.setProperty( "OllamaKeepAliveSec",
                            String.valueOf( keepAliveSeconds ) );
                if( resourceCapControl != null )
                    properties.setProperty( "OllamaResourceCap", String.format( java.util.Locale.ROOT,
                            "%.3f", cpuCapValue ) );
                // Apply to all running mascots
                for( com.group_finity.mascot.Mascot m : Main.getInstance( ).getManager( ).getMascotList( ) )
                    m.applyAlwaysOnTop( );
                properties.setProperty( "Opacity", Double.toString( opacity ) );
                properties.setProperty( "Scaling", Double.toString( scaling ) );
                properties.setProperty( "Filter", filter );
                settingsCommitted = true;
                emission.save( properties );
                properties.setProperty(ScreenLight.CAPTURE_KEY, lightingCapture);
                properties.setProperty( LightingProfiles.ACTIVE_KEY, lightingProfile );
                properties.setProperty( "AmbientLightingStrength", String.format( java.util.Locale.ROOT, "%.2f", lightingStrength ) );
                properties.setProperty( "AmbientLightingBrightness", String.format( java.util.Locale.ROOT, "%.2f", lightingBrightness ) );
                properties.setProperty(WindowInteractionRules.MODE_PROPERTY, mode.name());
                properties.setProperty( "InteractiveWindows", interactiveWindows );
                properties.setProperty( "InteractiveWindowsBlacklist", interactiveWindowsBlacklist );
                properties.setProperty( "Environment", windowedMode ? "virtual" : "generic" );
                if( windowedMode )
                {
                    properties.setProperty( "WindowSize", windowSize.width + "x" + windowSize.height );
                    properties.setProperty( "Background", String.format( "#%02X%02X%02X", backgroundColour.getRed( ), backgroundColour.getGreen( ), backgroundColour.getBlue( ) ) );
                    properties.setProperty( "BackgroundMode", backgroundMode );
                    properties.setProperty( "BackgroundImage", backgroundImage == null ? "" : backgroundImage );
                }
                
                properties.setProperty( "BubbleWidth",    String.valueOf( bubbleWidth ) );
                properties.setProperty( "BubbleFontSize", String.valueOf( bubbleFontSize ) );
                properties.setProperty( "BubbleOffset",   String.valueOf( bubbleOffset ) );
                properties.setProperty( "BubbleFontName", bubbleFontName );
                properties.setProperty( "BubbleBackground", String.valueOf( bubbleBg ) );
                properties.setProperty( "AiEnabled", String.valueOf( aiEnabled ) );
                properties.setProperty( "WhisperVoiceEnabled", String.valueOf( whisperVoiceEnabled ) );
                properties.setProperty( "OllamaModel",  ollamaModel );
                properties.setProperty( "VisionModel",  visionModel );
                if( "openai".equals( aiProvider ) && !"true".equals( properties.getProperty( "AiRemoteAcknowledged" ) ) )
                {
                    final int answer = JOptionPane.showConfirmDialog( this,
                        "API mode sends data to the provider you chose (and its logs may keep it):\n"
                        + "  - what you type and say to a mascot, and its memory of you\n"
                        + "  - screenshots when a mascot looks at your screen\n"
                        + "  - transcripts of your microphone and of audio playing on this computer\n"
                        + "  - window titles, what you are working on, and your recent-days activity summary\n"
                        + "  - file names from your drives when you ask about files\n\n"
                        + "Speech-to-text, window and file actions, and sensors stay on this computer.\n"
                        + "Use API mode anyway? (No keeps the local Ollama setup.)",
                        "Use a cloud / API provider?", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE );
                    if( answer == JOptionPane.YES_OPTION )
                        properties.setProperty( "AiRemoteAcknowledged", "true" );
                    else
                        aiProvider = "ollama";
                }
                properties.setProperty( "AiProvider",   aiProvider );
                properties.setProperty( "EmbeddedModelPath", embeddedModelPath );
                properties.setProperty( "EmbeddedProjectorPath", embeddedProjectorPath );
                properties.setProperty( "EmbeddedEmbeddingPath", embeddedEmbeddingPath );
                properties.setProperty( "EmbeddedGpuLayers", "" + embeddedGpuLayers );
                properties.setProperty( "EmbeddedThreads", "" + embeddedThreads );
                properties.setProperty( "EmbeddedContext", "" + embeddedContext );
                properties.setProperty( "EmbeddedDesktopPacing", Boolean.toString( embeddedDesktopPacing ) );
                properties.setProperty( "AiBaseUrl",    aiBaseUrl );
                // The key is deliberately NOT written to settings.properties (tracked in
                // git). Linux uses Secret Service, Windows uses conf/api.properties.
                if (com.sun.jna.Platform.isLinux()) {
                    try {
                        com.group_finity.mascot.assistant.AiSettings.storeApiKey(aiApiKey);
                        properties.remove("AiApiKey");
                    } catch (java.io.IOException unavailable) {
                        JOptionPane.showMessageDialog(this, "API key not saved. Install libsecret-tools and unlock your keyring.");
                    }
                } else properties.remove("AiApiKey");
                properties.setProperty( "AiTextModel",  aiTextModel );
                properties.setProperty( "AiVisionModel", aiVisionModel );
                properties.setProperty( "AiEmbeddingModel", aiEmbeddingModel );
                properties.setProperty( "WhisperModel",   whisperModel );
                properties.setProperty( "WhisperThreads", String.valueOf( whisperThreads ) );
                properties.setProperty( "VoicePollMs",    String.valueOf( voicePollMs ) );
                // Apply to all live bubbles immediately
                for( com.group_finity.mascot.Mascot m : Main.getInstance().getManager().getMascotList() )
                    m.applyBubbleSettings();
                if( selectedAppearancePalette != null )
                    AppearancePalettes.store( properties, selectedAppearancePalette, customAppearancePalette );
                properties.store( output, "koaibo Configuration Options" );
            }
            finally
            {
                output.close( );
            }

            // Persist the API key separately in the gitignored conf/api.properties.
            // Keep a write failure from aborting the rest of the settings save.
            if (!com.sun.jna.Platform.isLinux()) try { com.group_finity.mascot.assistant.AiSettings.storeApiKey( aiApiKey ); }
            catch( final Exception ignored ) {}

            // AI provider/credentials may have changed — drop cached clients so the
            // next request uses the new settings without requiring a restart.
            com.group_finity.mascot.assistant.AssistantShared.ollamaClient = null;
            final Thread releaseEmbedded = new Thread(
                com.group_finity.mascot.assistant.EmbeddedLlm::close, "embedded-llm-release" );
            releaseEmbedded.setDaemon( true );
            releaseEmbedded.start( );
            com.group_finity.mascot.assistant.SituationModel.resetConfig( );
            com.group_finity.mascot.assistant.AssistantShared.setAiEnabled( aiEnabled );

        }
        catch( Exception e )
        {
        }
        dispose( );
    }//GEN-LAST:event_btnDoneActionPerformed

    private void btnCancelActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnCancelActionPerformed
    {//GEN-HEADEREND:event_btnCancelActionPerformed
        if( initialAppearancePalette != null ) SettingsLook.applyPalette( initialAppearancePalette );
        AppLookAndFeel.applyPalette();
        dispose( );
    }//GEN-LAST:event_btnCancelActionPerformed

    private void btnAddInteractiveWindowActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnAddInteractiveWindowActionPerformed
    {//GEN-HEADEREND:event_btnAddInteractiveWindowActionPerformed
        // add button
        boolean allowed = pnlInteractiveTabs.getSelectedComponent() == pnlWhitelistTab;
        String inputValue = JOptionPane.showInputDialog(rootPane, "Enter part of the window title. Leave out the / character.",
            allowed ? "Add Allowed Window" : "Add Ignored Window", JOptionPane.QUESTION_MESSAGE);
        if( inputValue != null && !inputValue.trim( ).isEmpty( ) && !inputValue.contains( "/" ) )
        {
            if( allowed )
            {
                listData.add( inputValue.trim( ) );
                lstInteractiveWindows.setListData( listData.toArray( ) );
            }
            else
            {
                blacklistData.add( inputValue.trim( ) );
                lstInteractiveWindowsBlacklist.setListData( blacklistData.toArray( ) );
            }
        }
    }//GEN-LAST:event_btnAddInteractiveWindowActionPerformed

    private void btnRemoveInteractiveWindowActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnRemoveInteractiveWindowActionPerformed
    {//GEN-HEADEREND:event_btnRemoveInteractiveWindowActionPerformed
        // delete button
        if( pnlInteractiveTabs.getSelectedComponent() == pnlWhitelistTab )
        {
            if( lstInteractiveWindows.getSelectedIndex( ) != -1 )
            {
                listData.remove( lstInteractiveWindows.getSelectedIndex( ) );
                lstInteractiveWindows.setListData( listData.toArray( ) );
            }
        }
        else
        {
            if( lstInteractiveWindowsBlacklist.getSelectedIndex( ) != -1 )
            {
                blacklistData.remove( lstInteractiveWindowsBlacklist.getSelectedIndex( ) );
                lstInteractiveWindowsBlacklist.setListData( blacklistData.toArray( ) );
            }
        }
    }//GEN-LAST:event_btnRemoveInteractiveWindowActionPerformed

    private void chkAlwaysShowShimejiChooserItemStateChanged(java.awt.event.ItemEvent evt)//GEN-FIRST:event_chkAlwaysShowShimejiChooserItemStateChanged
    {//GEN-HEADEREND:event_chkAlwaysShowShimejiChooserItemStateChanged
        alwaysShowShimejiChooser = evt.getStateChange( ) == ItemEvent.SELECTED;
    }//GEN-LAST:event_chkAlwaysShowShimejiChooserItemStateChanged

    private void radFilterItemStateChanged(java.awt.event.ItemEvent evt)//GEN-FIRST:event_radFilterItemStateChanged
    {//GEN-HEADEREND:event_radFilterItemStateChanged
        if( evt.getStateChange( ) == ItemEvent.SELECTED )
        {
            Object source = evt.getItemSelectable( );
            
            if( source == radFilterNearest )
                filter = "nearest";
            else if( source == radFilterHqx )
                filter = "hqx";
            else
                filter = "bicubic";
        }
    }//GEN-LAST:event_radFilterItemStateChanged

    private void sldScalingStateChanged(javax.swing.event.ChangeEvent evt)//GEN-FIRST:event_sldScalingStateChanged
    {//GEN-HEADEREND:event_sldScalingStateChanged
        if( !sldScaling.getValueIsAdjusting( ) )
        {
            if( sldScaling.getValue( ) == 0 )
                sldScaling.setValue( 5 );
            else
            {
                scaling = sldScaling.getValue( ) / 10.0;
                if( scaling == 2 || scaling == 3 || scaling == 4 || scaling == 6 || scaling == 8 )
                {
                    radFilterHqx.setEnabled( true );
                }
                else
                {
                    radFilterHqx.setEnabled( false );
                    if( filter.equals( "hqx" ) )
                    {
                        radFilterNearest.setSelected( true );
                    }
                }
            }
        }
    }//GEN-LAST:event_sldScalingStateChanged

    private void btnWebsiteActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnWebsiteActionPerformed
    {//GEN-HEADEREND:event_btnWebsiteActionPerformed
        browseToUrl( ReleaseUpdater.HOME );
    }//GEN-LAST:event_btnWebsiteActionPerformed

    private void btnDiscordActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnDiscordActionPerformed
    {//GEN-HEADEREND:event_btnDiscordActionPerformed
        browseToUrl( "https://kilkakon.com/shimeji/" );
    }//GEN-LAST:event_btnDiscordActionPerformed

    private void btnPatreonActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnPatreonActionPerformed
    {//GEN-HEADEREND:event_btnPatreonActionPerformed
        browseToUrl( "https://patreon.com/kilkakon" );
    }//GEN-LAST:event_btnPatreonActionPerformed

    private void sldOpacityStateChanged(javax.swing.event.ChangeEvent evt)//GEN-FIRST:event_sldOpacityStateChanged
    {//GEN-HEADEREND:event_sldOpacityStateChanged
        if( !sldOpacity.getValueIsAdjusting( ) )
        {
            if( sldOpacity.getValue( ) == 0 )
                sldOpacity.setValue( 5 );
            else
                opacity = sldOpacity.getValue( ) / 100.0;
        }
    }//GEN-LAST:event_sldOpacityStateChanged

    private void spnWindowHeightStateChanged(javax.swing.event.ChangeEvent evt)//GEN-FIRST:event_spnWindowHeightStateChanged
    {//GEN-HEADEREND:event_spnWindowHeightStateChanged
        windowSize.height = ( (SpinnerNumberModel)spnWindowHeight.getModel( ) ).getNumber( ).intValue( );
    }//GEN-LAST:event_spnWindowHeightStateChanged

    private void spnWindowWidthStateChanged(javax.swing.event.ChangeEvent evt)//GEN-FIRST:event_spnWindowWidthStateChanged
    {//GEN-HEADEREND:event_spnWindowWidthStateChanged
        windowSize.width = ( (SpinnerNumberModel)spnWindowWidth.getModel( ) ).getNumber( ).intValue( );
    }//GEN-LAST:event_spnWindowWidthStateChanged

    private void btnBackgroundColourChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnBackgroundColourChangeActionPerformed
    {//GEN-HEADEREND:event_btnBackgroundColourChangeActionPerformed
        backgroundColour = chooseColour( backgroundColour, txtBackgroundColour, pnlBackgroundPreview, "ChooseBackgroundColour" );
    }//GEN-LAST:event_btnBackgroundColourChangeActionPerformed

    private void chkWindowModeEnabledItemStateChanged(java.awt.event.ItemEvent evt)//GEN-FIRST:event_chkWindowModeEnabledItemStateChanged
    {//GEN-HEADEREND:event_chkWindowModeEnabledItemStateChanged
        windowedMode = evt.getStateChange( ) == ItemEvent.SELECTED;
        spnWindowWidth.setEnabled( windowedMode );
        spnWindowHeight.setEnabled( windowedMode );
        btnBackgroundColourChange.setEnabled( windowedMode );
        btnBackgroundImageChange.setEnabled( windowedMode );
        cmbBackgroundImageMode.setEnabled( windowedMode && backgroundImage != null );
        btnBackgroundImageRemove.setEnabled( windowedMode && backgroundImage != null );
    }//GEN-LAST:event_chkWindowModeEnabledItemStateChanged

    private void btnBackgroundImageChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnBackgroundImageChangeActionPerformed
    {//GEN-HEADEREND:event_btnBackgroundImageChangeActionPerformed
        final JFileChooser dialog = new JFileChooser( );
        dialog.setDialogTitle( Main.getInstance( ).getLanguageBundle( ).getString( "ChooseBackgroundImage" ) );
        //dialog.setFileFilter(  );
                
        if( dialog.showOpenDialog( this ) == JFileChooser.APPROVE_OPTION )
        {
            try
            {
                backgroundImage = dialog.getSelectedFile( ).getCanonicalPath( );
                refreshBackgroundImage( );
            }
            catch( Exception e )
            {
                backgroundImage = null;
                lblBackgroundImage.setIcon( null );
            }
            cmbBackgroundImageMode.setEnabled( windowedMode && backgroundImage != null );
            btnBackgroundImageRemove.setEnabled( windowedMode && backgroundImage != null );
        }
    }//GEN-LAST:event_btnBackgroundImageChangeActionPerformed

    private void btnBackgroundImageRemoveActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnBackgroundImageRemoveActionPerformed
    {//GEN-HEADEREND:event_btnBackgroundImageRemoveActionPerformed
        backgroundImage = null;
        lblBackgroundImage.setIcon( null );
        cmbBackgroundImageMode.setEnabled( false );
        btnBackgroundImageRemove.setEnabled( false );
    }//GEN-LAST:event_btnBackgroundImageRemoveActionPerformed

    private void cmbBackgroundImageModeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_cmbBackgroundImageModeActionPerformed
    {//GEN-HEADEREND:event_cmbBackgroundImageModeActionPerformed
        if( cmbBackgroundImageMode.getSelectedIndex( ) > -1 )
            backgroundMode = backgroundModes[ cmbBackgroundImageMode.getSelectedIndex( ) ];
        refreshBackgroundImage( );
    }//GEN-LAST:event_cmbBackgroundImageModeActionPerformed

    private void chkAlwaysShowInformationScreenItemStateChanged(java.awt.event.ItemEvent evt)//GEN-FIRST:event_chkAlwaysShowInformationScreenItemStateChanged
    {//GEN-HEADEREND:event_chkAlwaysShowInformationScreenItemStateChanged
        alwaysShowInformationScreen = evt.getStateChange( ) == ItemEvent.SELECTED;
    }//GEN-LAST:event_chkAlwaysShowInformationScreenItemStateChanged

    private void chkAlwaysOnTopItemStateChanged(java.awt.event.ItemEvent evt)
    {
        alwaysOnTop = evt.getStateChange( ) == ItemEvent.SELECTED;
    }

    private void chkAlwaysOnTopDebugWindowItemStateChanged(java.awt.event.ItemEvent evt)//GEN-FIRST:event_chkAlwaysOnTopDebugWindowItemStateChanged
    {//GEN-HEADEREND:event_chkAlwaysOnTopDebugWindowItemStateChanged
        alwaysOnTopDebugWindow = evt.getStateChange( ) == ItemEvent.SELECTED;
    }//GEN-LAST:event_chkAlwaysOnTopDebugWindowItemStateChanged

    private void btnWhiteColourChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnWhiteColourChangeActionPerformed
    {//GEN-HEADEREND:event_btnWhiteColourChangeActionPerformed
        updateThemeHelpText( "WhiteColourHelpText" );
        whiteColour = chooseColour( whiteColour, txtWhiteColour, pnlWhiteColourPreview, "ChooseColour" );
    }//GEN-LAST:event_btnWhiteColourChangeActionPerformed

    private void btnBlackColourChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnBlackColourChangeActionPerformed
    {//GEN-HEADEREND:event_btnBlackColourChangeActionPerformed
        updateThemeHelpText( "BlackColourHelpText" );
        blackColour = chooseColour( blackColour, txtBlackColour, pnlBlackColourPreview, "ChooseColour" );
    }//GEN-LAST:event_btnBlackColourChangeActionPerformed

    private void sldMenuOpacityStateChanged(javax.swing.event.ChangeEvent evt)//GEN-FIRST:event_sldMenuOpacityStateChanged
    {//GEN-HEADEREND:event_sldMenuOpacityStateChanged
        if( !sldMenuOpacity.getValueIsAdjusting( ) )
        {
            if( sldMenuOpacity.getValue( ) == 0 )
            sldMenuOpacity.setValue( 1 );
            else
            {
                menuOpacity = sldMenuOpacity.getValue( ) / 100.0;
            }
        }
    }//GEN-LAST:event_sldMenuOpacityStateChanged

    private void btnSecondaryColour3ChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnSecondaryColour3ChangeActionPerformed
    {//GEN-HEADEREND:event_btnSecondaryColour3ChangeActionPerformed
        updateThemeHelpText( "SecondaryColour3HelpText" );
        secondaryColour3 = chooseColour( secondaryColour3, txtSecondaryColour3, pnlSecondaryColour3Preview, "ChooseColour" );
    }//GEN-LAST:event_btnSecondaryColour3ChangeActionPerformed

    private void txtSecondaryColour3FocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour3FocusLost
    {//GEN-HEADEREND:event_txtSecondaryColour3FocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtSecondaryColour3FocusLost

    private void btnSecondaryColour2ChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnSecondaryColour2ChangeActionPerformed
    {//GEN-HEADEREND:event_btnSecondaryColour2ChangeActionPerformed
        updateThemeHelpText( "SecondaryColour2HelpText" );
        secondaryColour2 = chooseColour( secondaryColour2, txtSecondaryColour2, pnlSecondaryColour2Preview, "ChooseColour" );
    }//GEN-LAST:event_btnSecondaryColour2ChangeActionPerformed

    private void txtSecondaryColour2FocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour2FocusLost
    {//GEN-HEADEREND:event_txtSecondaryColour2FocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtSecondaryColour2FocusLost

    private void btnSecondaryColour1ChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnSecondaryColour1ChangeActionPerformed
    {//GEN-HEADEREND:event_btnSecondaryColour1ChangeActionPerformed
        updateThemeHelpText( "SecondaryColour1HelpText" );
        secondaryColour1 = chooseColour( secondaryColour1, txtSecondaryColour1, pnlSecondaryColour1Preview, "ChooseColour" );
    }//GEN-LAST:event_btnSecondaryColour1ChangeActionPerformed

    private void txtSecondaryColour1FocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour1FocusLost
    {//GEN-HEADEREND:event_txtSecondaryColour1FocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtSecondaryColour1FocusLost

    private void btnPrimaryColour2ChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnPrimaryColour2ChangeActionPerformed
    {//GEN-HEADEREND:event_btnPrimaryColour2ChangeActionPerformed
        updateThemeHelpText( "PrimaryColour2HelpText" );
        primaryColour2 = chooseColour( primaryColour2, txtPrimaryColour2, pnlPrimaryColour2Preview, "ChooseColour" );
    }//GEN-LAST:event_btnPrimaryColour2ChangeActionPerformed

    private void txtPrimaryColour2FocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtPrimaryColour2FocusLost
    {//GEN-HEADEREND:event_txtPrimaryColour2FocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtPrimaryColour2FocusLost

    private void btnPrimaryColour1ChangeActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnPrimaryColour1ChangeActionPerformed
    {//GEN-HEADEREND:event_btnPrimaryColour1ChangeActionPerformed
        updateThemeHelpText( "PrimaryColour1HelpText" );
        primaryColour1 = chooseColour( primaryColour1, txtPrimaryColour1, pnlPrimaryColour1Preview, "ChooseColour" );
    }//GEN-LAST:event_btnPrimaryColour1ChangeActionPerformed
    
    private void btnResetActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnResetActionPerformed
    {//GEN-HEADEREND:event_btnResetActionPerformed
        suppressTextChanged = true;
        float menuScaling = Float.parseFloat( Main.getInstance( ).getProperties( ).getProperty( "MenuDPI", "96" ) ) / 96;
        primaryColour1 = Color.decode( "#1EA6EB" );
        primaryColour2 = Color.decode( "#28B0F5" );
        primaryColour3 = Color.decode( "#32BAFF" );
        secondaryColour1 = Color.decode( "#BCBCBE" );
        secondaryColour2 = Color.decode( "#C6C6C8" );
        secondaryColour3 = Color.decode( "#D0D0D2" );
        blackColour = Color.decode( "#000000" );
        whiteColour = Color.decode( "#FFFFFF" );
        font = Font.decode( "SansSerif-PLAIN-12" );
        font = font.deriveFont( font.getSize( ) * menuScaling );
        pnlPrimaryColour1Preview.setBackground( primaryColour1 );
        txtPrimaryColour1.setText( String.format( "#%02X%02X%02X", primaryColour1.getRed( ), primaryColour1.getGreen( ), primaryColour1.getBlue( ) ) );
        pnlPrimaryColour2Preview.setBackground( primaryColour2 );
        txtPrimaryColour2.setText( String.format( "#%02X%02X%02X", primaryColour2.getRed( ), primaryColour2.getGreen( ), primaryColour2.getBlue( ) ) );
        pnlSecondaryColour1Preview.setBackground( secondaryColour1 );
        txtSecondaryColour1.setText( String.format( "#%02X%02X%02X", secondaryColour1.getRed( ), secondaryColour1.getGreen( ), secondaryColour1.getBlue( ) ) );
        pnlSecondaryColour2Preview.setBackground( secondaryColour2 );
        txtSecondaryColour2.setText( String.format( "#%02X%02X%02X", secondaryColour2.getRed( ), secondaryColour2.getGreen( ), secondaryColour2.getBlue( ) ) );
        pnlSecondaryColour3Preview.setBackground( secondaryColour3 );
        txtSecondaryColour3.setText( String.format( "#%02X%02X%02X", secondaryColour3.getRed( ), secondaryColour3.getGreen( ), secondaryColour3.getBlue( ) ) );
        pnlBlackColourPreview.setBackground( blackColour );
        txtBlackColour.setText( String.format( "#%02X%02X%02X", blackColour.getRed( ), blackColour.getGreen( ), blackColour.getBlue( ) ) );
        pnlWhiteColourPreview.setBackground( whiteColour );
        txtWhiteColour.setText( String.format( "#%02X%02X%02X", whiteColour.getRed( ), whiteColour.getGreen( ), whiteColour.getBlue( ) ) );
        menuOpacity = 1.0;
        sldMenuOpacity.setValue( (int)( menuOpacity * 100 ) );
        pnlEditorPane.setText( "" );
        colourWasChanged = false;
        suppressTextChanged = false;
    }//GEN-LAST:event_btnResetActionPerformed

    private void btnChangeFontActionPerformed(java.awt.event.ActionEvent evt)//GEN-FIRST:event_btnChangeFontActionPerformed
    {//GEN-HEADEREND:event_btnChangeFontActionPerformed
        // The legacy theme form is no longer exposed. Fonts for the app are
        // configured at startup using MenuDPI and the bundled Ubuntu face.
    }//GEN-LAST:event_btnChangeFontActionPerformed

    private void txtPrimaryColour1FocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtPrimaryColour1FocusLost
    {//GEN-HEADEREND:event_txtPrimaryColour1FocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtPrimaryColour1FocusLost

    private void txtBlackColourFocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtBlackColourFocusLost
    {//GEN-HEADEREND:event_txtBlackColourFocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtBlackColourFocusLost

    private void txtWhiteColourFocusLost(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtWhiteColourFocusLost
    {//GEN-HEADEREND:event_txtWhiteColourFocusLost
        SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    if( colourWasChanged )
                    {
                        colourWasChanged = false;
                    }
                }
            } );
    }//GEN-LAST:event_txtWhiteColourFocusLost

    private void txtPrimaryColour1FocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtPrimaryColour1FocusGained
    {//GEN-HEADEREND:event_txtPrimaryColour1FocusGained
        updateThemeHelpText( "PrimaryColour1HelpText" );
    }//GEN-LAST:event_txtPrimaryColour1FocusGained

    private void txtPrimaryColour2FocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtPrimaryColour2FocusGained
    {//GEN-HEADEREND:event_txtPrimaryColour2FocusGained
        updateThemeHelpText( "PrimaryColour2HelpText" );
    }//GEN-LAST:event_txtPrimaryColour2FocusGained

    private void txtSecondaryColour1FocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour1FocusGained
    {//GEN-HEADEREND:event_txtSecondaryColour1FocusGained
        updateThemeHelpText( "SecondaryColour1HelpText" );
    }//GEN-LAST:event_txtSecondaryColour1FocusGained

    private void txtSecondaryColour2FocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour2FocusGained
    {//GEN-HEADEREND:event_txtSecondaryColour2FocusGained
        updateThemeHelpText( "SecondaryColour2HelpText" );
    }//GEN-LAST:event_txtSecondaryColour2FocusGained

    private void txtSecondaryColour3FocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtSecondaryColour3FocusGained
    {//GEN-HEADEREND:event_txtSecondaryColour3FocusGained
        updateThemeHelpText( "SecondaryColour3HelpText" );
    }//GEN-LAST:event_txtSecondaryColour3FocusGained

    private void txtBlackColourFocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtBlackColourFocusGained
    {//GEN-HEADEREND:event_txtBlackColourFocusGained
        updateThemeHelpText( "BlackColourHelpText" );
    }//GEN-LAST:event_txtBlackColourFocusGained

    private void txtWhiteColourFocusGained(java.awt.event.FocusEvent evt)//GEN-FIRST:event_txtWhiteColourFocusGained
    {//GEN-HEADEREND:event_txtWhiteColourFocusGained
        updateThemeHelpText( "WhiteColourHelpText" );
    }//GEN-LAST:event_txtWhiteColourFocusGained
    
    private void colourTextChanged( JTextField field )
    {
        if( suppressTextChanged || !isVisible( ) )
            return;
        
        String text = field.getText( );
        if( text == null )
            return;
        if( text.length( ) != 7 || !text.matches( "#[0-9a-fA-F]{6}" ) )
            return;
        
        Color newColour = Color.decode( text );
        
        if( field.equals( txtPrimaryColour1 ) )
        {
            if( !newColour.equals( primaryColour1 ) )
            {
                colourWasChanged = true;
                primaryColour1 = newColour;
                pnlPrimaryColour1Preview.setBackground( primaryColour1 );
            }
        }
        else if( field.equals( txtPrimaryColour2 ) )
        {
            if( !newColour.equals( primaryColour2 ) )
            {
                colourWasChanged = true;
                primaryColour2 = Color.decode( text );
                pnlPrimaryColour2Preview.setBackground( primaryColour2 );
            }
        }
        else if( field.equals( txtSecondaryColour1 ) )
        {
            if( !newColour.equals( secondaryColour1 ) )
            {
                colourWasChanged = true;
                secondaryColour1 = Color.decode( text );
                pnlSecondaryColour1Preview.setBackground( secondaryColour1 );
            }
        }
        else if( field.equals( txtSecondaryColour2 ) )
        {
            if( !newColour.equals( secondaryColour2 ) )
            {
                colourWasChanged = true;
                secondaryColour2 = Color.decode( text );
                pnlSecondaryColour2Preview.setBackground( secondaryColour2 );
            }
        }
        else if( field.equals( txtSecondaryColour3 ) )
        {
            if( !newColour.equals( secondaryColour3 ) )
            {
                colourWasChanged = true;
                secondaryColour3 = Color.decode( text );
                pnlSecondaryColour3Preview.setBackground( secondaryColour3 );
            }
        }
        else if( field.equals( txtBlackColour ) )
        {
            if( !newColour.equals( blackColour ) )
            {
                colourWasChanged = true;
                blackColour = Color.decode( text );
                pnlBlackColourPreview.setBackground( blackColour );
            }
        }
        else if( field.equals( txtWhiteColour ) )
        {
            if( !newColour.equals( whiteColour ) )
            {
                colourWasChanged = true;
                whiteColour = Color.decode( text );
                pnlWhiteColourPreview.setBackground( whiteColour );
            }
        }
        else if( field.equals( txtBackgroundColour ) )
        {
            if( !newColour.equals( backgroundColour ) )
            {
                backgroundColour = Color.decode( text );
                pnlBackgroundPreview.setBackground( backgroundColour );
            }
        }
    }
    
    private Color chooseColour( Color colour, JTextField field, JPanel preview, String title )
    {
        Color newColour = JColorChooser.showDialog( this, Main.getInstance( ).getLanguageBundle( ).getString( title ), colour );

        if( newColour != null )
        {
            suppressTextChanged = true;
            colour = newColour;
            field.setText( String.format( "#%02X%02X%02X", colour.getRed( ), colour.getGreen( ), colour.getBlue( ) ) );
            preview.setBackground( colour );
            suppressTextChanged = false;
        }
        
        return colour;
    }
    
    private void showThemeIntro()
    {
        themeHelpKey = null;
        pnlEditorPane.setBackground( SettingsLook.CARD );
        pnlEditorPane.setText( "" );
        pnlEditorPane.setCaretPosition( 0 );
    }

    private void updateThemeHelpText( String languageEntry )
    {
        themeHelpKey = languageEntry;
        pnlEditorPane.setBackground( SettingsLook.CARD );
        StringBuilder html = new StringBuilder( "<font style=\"font:" );
        if( font.getStyle( ) == Font.BOLD )
            html.append( "bold " );
        if( font.getStyle( ) == Font.ITALIC )
            html.append( "italic " );
        if( font.getStyle( ) == Font.BOLD + Font.ITALIC )
            html.append( "italic bold " );
        html.append( font.getSize( ) );
        html.append( "pt " );
        html.append( font.getFontName( ) );
        html.append( "; color:" );
        // The help pane now uses a dark surface, so keep its explanatory text
        // readable even when the custom theme's text color is black.
        html.append( String.format( "#%02X%02X%02X", SettingsLook.TEXT.getRed( ),
                SettingsLook.TEXT.getGreen( ), SettingsLook.TEXT.getBlue( ) ) );
        html.append( "\">" );
        html.append( Main.getInstance( ).getLanguageBundle( ).getString( languageEntry ) );
        html.append( "</font>" );
        
        pnlEditorPane.setText( html.toString( ) );
        pnlEditorPane.setCaretPosition( 0 );
    }
    
    private void refreshBackgroundImage( )
    {
        Dimension size = pnlBackgroundImage.getPreferredSize( );
        Image image = new ImageIcon( backgroundImage ).getImage( );
        
        if( backgroundMode.equals( "stretch" ) )
        {
            image = image.getScaledInstance( size.width, 
                                             size.height,
                                             java.awt.Image.SCALE_SMOOTH );
            
        }
        else if( !backgroundMode.equals( "centre" ) )
        {
            double factor = backgroundMode.equals( "fit" ) ?
                            Math.min( size.width / (double)image.getWidth( null ), size.height / (double)image.getHeight( null ) ) :
                            Math.max( size.width / (double)image.getWidth( null ), size.height / (double)image.getHeight( null ) );
            image = image.getScaledInstance( (int)( factor * image.getWidth( null ) ), 
                                             (int)( factor * image.getHeight( null ) ),
                                             java.awt.Image.SCALE_SMOOTH );
        }
        
        lblBackgroundImage.setIcon( new ImageIcon( image ) );
        lblBackgroundImage.setPreferredSize( new Dimension( image.getWidth( null ), image.getHeight( null ) ) );
    }
    
    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnAddInteractiveWindow;
    private javax.swing.JButton btnBackgroundColourChange;
    private javax.swing.JButton btnBackgroundImageChange;
    private javax.swing.JButton btnBackgroundImageRemove;
    private javax.swing.JButton btnBlackColourChange;
    private javax.swing.JButton btnCancel;
    private javax.swing.JButton btnChangeFont;
    private javax.swing.JButton btnDiscord;
    private javax.swing.JButton btnDone;
    private javax.swing.JButton btnPatreon;
    private javax.swing.JButton btnPrimaryColour1Change;
    private javax.swing.JButton btnPrimaryColour2Change;
    private javax.swing.JButton btnRemoveInteractiveWindow;
    private javax.swing.JButton btnReset;
    private javax.swing.JButton btnSecondaryColour1Change;
    private javax.swing.JButton btnSecondaryColour2Change;
    private javax.swing.JButton btnSecondaryColour3Change;
    private javax.swing.JButton btnWebsite;
    private javax.swing.JButton btnWhiteColourChange;
    private javax.swing.JCheckBox chkAlwaysShowInformationScreen;
    private javax.swing.JCheckBox chkAlwaysOnTopDebugWindow;
    private javax.swing.JCheckBox chkAlwaysOnTop;
    private javax.swing.JCheckBox chkAlwaysShowShimejiChooser;
    private javax.swing.JCheckBox chkWindowModeEnabled;
    private javax.swing.JComboBox<String> cmbBackgroundImageMode;
    private javax.swing.Box.Filler glue1;
    private javax.swing.Box.Filler glue2;
    private javax.swing.Box.Filler glueBackground;
    private javax.swing.Box.Filler glueBackground2;
    private javax.swing.Box.Filler glueBlackColoura;
    private javax.swing.Box.Filler glueBlackColourb;
    private javax.swing.Box.Filler gluePrimaryColour1a;
    private javax.swing.Box.Filler gluePrimaryColour1b;
    private javax.swing.Box.Filler gluePrimaryColour2a;
    private javax.swing.Box.Filler gluePrimaryColour2b;
    private javax.swing.Box.Filler glueSecondaryColour1a;
    private javax.swing.Box.Filler glueSecondaryColour1b;
    private javax.swing.Box.Filler glueSecondaryColour2a;
    private javax.swing.Box.Filler glueSecondaryColour2b;
    private javax.swing.Box.Filler glueSecondaryColour3a;
    private javax.swing.Box.Filler glueSecondaryColour3b;
    private javax.swing.Box.Filler glueWhiteColoura;
    private javax.swing.Box.Filler glueWhiteColourb;
    private javax.swing.ButtonGroup grpFilter;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JScrollPane jScrollPane3;
    private javax.swing.JTextArea jTextArea1;
    private javax.swing.JLabel lblBackground;
    private javax.swing.JLabel lblBackgroundColour;
    private javax.swing.JLabel lblBackgroundImage;
    private javax.swing.JLabel lblBackgroundImageCaption;
    private javax.swing.JLabel lblBlackColour;
    private javax.swing.JLabel lblDevelopedBy;
    private javax.swing.JLabel lblDimensions;
    private javax.swing.JLabel lblDimensionsX;
    private javax.swing.JLabel lblFilter;
    private javax.swing.JLabel lblIcon;
    private javax.swing.JLabel lblKilkakon;
    private javax.swing.JLabel lblBasedOn;
    private javax.swing.JLabel lblMenuOpacity;
    private javax.swing.JLabel lblOpacity;
    private javax.swing.JLabel lblPrimaryColour1;
    private javax.swing.JLabel lblPrimaryColour2;
    private javax.swing.JLabel lblScaling;
    private javax.swing.JLabel lblSecondaryColour1;
    private javax.swing.JLabel lblSecondaryColour2;
    private javax.swing.JLabel lblSecondaryColour3;
    private javax.swing.JLabel lblShimejiEE;
    private javax.swing.JLabel lblVersion;
    private javax.swing.JLabel lblWhiteColour;
    private javax.swing.JList lstInteractiveWindows;
    private javax.swing.JList lstInteractiveWindowsBlacklist;
    private javax.swing.JPanel pnlAbout;
    private javax.swing.JPanel pnlAboutButtons;
    private javax.swing.JPanel pnlBackgroundImage;
    private javax.swing.JPanel pnlBackgroundPreview;
    private javax.swing.JPanel pnlBackgroundPreviewContainer;
    private javax.swing.JPanel pnlBlackColourPreview;
    private javax.swing.JPanel pnlBlackColourPreviewContainer;
    private javax.swing.JPanel pnlBlacklistTab;
    private javax.swing.JEditorPane pnlEditorPane;
    private javax.swing.JPanel pnlFooter;
    private javax.swing.JPanel pnlGeneral;
    private javax.swing.JPanel pnlInteractiveButtons;
    private javax.swing.JTabbedPane pnlInteractiveTabs;
    private javax.swing.JPanel pnlInteractiveWindows;
    private javax.swing.JPanel pnlPrimaryColour1Preview;
    private javax.swing.JPanel pnlPrimaryColour1PreviewContainer;
    private javax.swing.JPanel pnlPrimaryColour2Preview;
    private javax.swing.JPanel pnlPrimaryColour2PreviewContainer;
    private javax.swing.JScrollPane pnlScrollPane;
    private javax.swing.JPanel pnlSecondaryColour1Preview;
    private javax.swing.JPanel pnlSecondaryColour1PreviewContainer;
    private javax.swing.JPanel pnlSecondaryColour2Preview;
    private javax.swing.JPanel pnlSecondaryColour2PreviewContainer;
    private javax.swing.JPanel pnlSecondaryColour3Preview;
    private javax.swing.JPanel pnlSecondaryColour3PreviewContainer;
    private javax.swing.JTabbedPane pnlTabs;
    private javax.swing.JPanel pnlTheme;
    private javax.swing.JPanel pnlThemeButtons;
    private javax.swing.JPanel pnlWhiteColourPreview;
    private javax.swing.JPanel pnlWhiteColourPreviewContainer;
    private javax.swing.JPanel pnlWhitelistTab;
    private javax.swing.JPanel pnlWindowMode;
    private javax.swing.JRadioButton radFilterBicubic;
    private javax.swing.JRadioButton radFilterHqx;
    private javax.swing.JRadioButton radFilterNearest;
    private javax.swing.Box.Filler rigid1;
    private javax.swing.Box.Filler rigid2;
    private javax.swing.Box.Filler rigid3;
    private javax.swing.Box.Filler rigid4;
    private javax.swing.JSlider sldMenuOpacity;
    private javax.swing.JSlider sldOpacity;
    private javax.swing.JSlider sldScaling;
    private javax.swing.JSpinner spnWindowHeight;
    private javax.swing.JSpinner spnWindowWidth;
    private javax.swing.JTextField txtBackgroundColour;
    private javax.swing.JTextField txtBlackColour;
    private javax.swing.JTextField txtPrimaryColour1;
    private javax.swing.JTextField txtPrimaryColour2;
    private javax.swing.JTextField txtSecondaryColour1;
    private javax.swing.JTextField txtSecondaryColour2;
    private javax.swing.JTextField txtSecondaryColour3;
    private javax.swing.JTextField txtWhiteColour;
    // End of variables declaration//GEN-END:variables
}

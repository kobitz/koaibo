package com.group_finity.mascot;

import static com.group_finity.mascot.assistant.ReplyText.isAudioTranscriptDuplicate;
import static com.group_finity.mascot.assistant.ReplyText.stripActionTag;
import static com.group_finity.mascot.assistant.ReplyText.rewriteFirstPerson;
import static com.group_finity.mascot.assistant.ReplyText.extractTimerTag;
import static com.group_finity.mascot.assistant.ReplyText.parseTimerDurationMs;
import static com.group_finity.mascot.assistant.ReplyText.sanitizeResponse;
import static com.group_finity.mascot.assistant.ReplyText.editDistance;
import static com.group_finity.mascot.assistant.ReplyText.trimToFirstSentence;
import static com.group_finity.mascot.assistant.ReplyText.isTrivialAcknowledgement;
import static com.group_finity.mascot.assistant.ReplyText.polishUtterance;
import static com.group_finity.mascot.assistant.ReplyText.isIncompleteUtterance;
import static com.group_finity.mascot.assistant.ReplyText.isEphemeralQuery;
import static com.group_finity.mascot.assistant.ReplyText.isScreenQuery;
import static com.group_finity.mascot.assistant.ReplyText.isWeatherQuery;
import static com.group_finity.mascot.assistant.ReplyText.isValidTone;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionListener;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.ResourceBundle;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.sound.sampled.Clip;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.MascotEnvironment;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.image.ImagePairs;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.image.NativeImage;
import com.group_finity.mascot.image.TranslucentWindow;
import com.group_finity.mascot.menu.JLongMenu;
import com.group_finity.mascot.assistant.AssistantBubble;
import com.group_finity.mascot.assistant.AssistantInputDialog;
import com.group_finity.mascot.assistant.OllamaClient;
import com.group_finity.mascot.script.VariableMap;
import com.group_finity.mascot.sound.Sounds;
import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.mouse.NativeMouseEvent;
import com.github.kwhat.jnativehook.mouse.NativeMouseListener;

/**
 * The right-click context menu for a {@link Mascot}. Extracted from {@code Mascot.showPopup}.
 *
 * <p>Builds the menu and shows it. It reads and writes the mascot's state through package-visible
 * members, exactly as the original in-class code did, so behavior is unchanged.
 */
final class MascotPopupMenu
{
    private static void addTransformChoice(JMenu menu, Mascot mascot,
        com.group_finity.mascot.config.Configuration config, String label, String form)
    {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e ->
        {
            if (!mascot.isCurrentActionInterruptable()) return;
            try
            {
                var behavior = config.buildBehavior("Transform");
                mascot.requestTransform(behavior, form);
            }
            catch (Exception failure)
            {
                log.log(Level.WARNING, "Could not start mascot transformation", failure);
            }
        });
        menu.add(item);
    }

    private static final Logger log = Logger.getLogger( Mascot.class.getName( ) );

    private final Mascot m;

    MascotPopupMenu( final Mascot m )
    {
        this.m = m;
    }

    void show( final int x, final int y )
    {
        final JPopupMenu popup = new JPopupMenu( );
        final ResourceBundle languageBundle = Main.getInstance( ).getLanguageBundle( );

        popup.addPopupMenuListener( new PopupMenuListener( )
        {
            @Override
            public void popupMenuCanceled( final PopupMenuEvent e )
            {
            }

            @Override
            public void popupMenuWillBecomeInvisible( final PopupMenuEvent e )
            {
                m.setAnimating( true );
                m.activePopup = null;
                m.activePopupBounds = null;
                if( m.popupDismissListener != null )
                {
                    GlobalScreen.removeNativeMouseListener( m.popupDismissListener );
                    m.popupDismissListener = null;
                }
            }

            @Override
            public void popupMenuWillBecomeVisible( final PopupMenuEvent e )
            {
                m.setAnimating( false );
            }
        } );

        // "Bye Bye!" menu item
        final JMenuItem disposeMenu = new JMenuItem( languageBundle.getString( "Dismiss" ) );
        disposeMenu.addActionListener( new ActionListener( )
        {
            @Override
            public void actionPerformed( final ActionEvent e )
            {
                // Disposal removes the location; checkpoint excludes the dismissed instance.
                m.dispose( );
                Main.getInstance().updateConfigFile();
            }
        } );

        // "Reduce to One!" menu item
        final JMenuItem oneMenu = new JMenuItem( Main.getInstance().getLanguageString("KeepOneOfThisSet", "Keep One of This Set") );
        oneMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent event )
            {
                m.getManager( ).remainOne( m.imageSet );
            }
        } );

        // "Reduce to One!" menu item
        final JMenuItem onlyOneMenu = new JMenuItem( Main.getInstance().getLanguageString("KeepOnlyThisMascot", "Keep Only This Mascot") );
        onlyOneMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent event )
            {
                m.getManager( ).remainOne( m );
            }
        } );

        // "Restore IE!" menu item
        final JMenuItem restoreMenu = new JMenuItem( languageBundle.getString( "RestoreWindows" ) );
        restoreMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent event )
            {
                NativeFactory.getInstance( ).getEnvironment( ).restoreIE( );
            }
        } );

        // Debug menu item
        final JMenuItem debugMenu = new JMenuItem( languageBundle.getString( "RevealStatistics" ) );
        debugMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent event )
            {
                if( m.debugWindow == null )
                {
                    m.debugWindow = new DebugWindow( );
                    //debugWindow.setIcon
                }
                m.debugWindow.setAlwaysOnTop( Boolean.parseBoolean( Main.getInstance( ).getProperties( ).getProperty( "AlwaysOnTopDebugWindow", "false" ) ) );
                m.debugWindow.setTitle( m.getImageSet() + " — Mascot #" + m.getId() );
                m.debugWindow.setVariables( m.debugVariables() );
                m.debugWindow.setVisible( true );
            }
        } );
        
        // "Bye Everyone!" menu item
        final JMenuItem closeMenu = new JMenuItem( languageBundle.getString( "DismissAll" ) );
        closeMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent e )
            {
                Main.getInstance( ).exit( );
            }
        } );

        // "Save Location" checkbox — pins this mascot's current position and behavior
        // so it is restored at the same spot on next launch.
        final JCheckBoxMenuItem saveLocationMenu = new JCheckBoxMenuItem(
            Main.getInstance().getLanguageString("PinMascotLocation", "Pin This Mascot’s Location"), m.pinnedLocation );
        saveLocationMenu.setToolTipText("Restore this mascot at its pinned position, with the same behavior and facing");
        saveLocationMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                m.pinnedLocation = saveLocationMenu.isSelected( );
                if( m.pinnedLocation )
                    m.savePinnedLocation( );
                else
                    m.removePinnedLocation( );
            }
        } );

        // "Manual Only" checkbox — restricts autonomous behavior to Stand/Fall/Dragged/Thrown/GrabWall.
        // All other behaviors can still be triggered manually via hotkey or right-click menu.
        final JCheckBoxMenuItem manualOnlyMenu = new JCheckBoxMenuItem( "Manual Only", m.manualOnly );
        manualOnlyMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                m.manualOnly = manualOnlyMenu.isSelected( );
                Main.getInstance( ).getProperties( ).setProperty( "ManualOnly.mascot" + m.id, String.valueOf( m.manualOnly ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        // "Paused" Menu item
        final JMenuItem pauseMenu = new JMenuItem( m.isAnimating( ) ? languageBundle.getString( "PauseAnimations" ) : languageBundle.getString( "ResumeAnimations" ) );
        pauseMenu.addActionListener( new ActionListener( )
        {
            public void actionPerformed( final ActionEvent event )
            {
                m.setPaused( !m.isPaused( ) );
            }
        } );

        // Add the Behaviors submenu.  Currently slightly buggy, sometimes the menu ghosts.
        // Keep long menus navigable at 720p after enlarging the hit areas.
        // Overflow remains accessible through the existing "More" submenu.
        JLongMenu submenu = new JLongMenu( Main.getInstance().getLanguageString("RunBehavior", "Run Behavior"), 20 );
        JLongMenu allowedSubmenu = new JLongMenu( Main.getInstance().getLanguageString("AllowedBehaviors", "Allowed Behaviors"), 20 );
        // The MenuScroller would look better than the JLongMenu, but the initial positioning is not working correctly.
        //MenuScroller.setScrollerFor(submenu, 30, 125);
        submenu.setAutoscrolls( true );
        JMenuItem item;
        JCheckBoxMenuItem toggleItem;
        final com.group_finity.mascot.config.Configuration config = Main.getInstance( ).getConfiguration( m.getImageSet( ) );
        if (m.getTransformOrigin() != null)
        {
            JMenuItem returnItem = new JMenuItem("Transform Back");
            returnItem.addActionListener(e ->
            {
                try
                {
                    var behavior = m.buildTransformReturn(false);
                    m.requestTransform(behavior, null);
                }
                catch (Exception failure)
                {
                    log.log(Level.WARNING, "Could not return mascot to its original form", failure);
                }
            });
            submenu.add(returnItem);
        }
        for( String behaviorName : config.getBehaviorNames( ) )
        {
            final String command = behaviorName;
            if (config.hasBehavior("CastMove") && (command.equals("CastMove") || command.equals("CastEmber"))) continue;
            try
            {
                final String caption = behaviorName.replaceAll( "([a-z])(IE)?([A-Z])", "$1 $2 $3" ).replaceAll( "  ", " " );
                if ("TransformBack".equals(command) && config.hasBehavior("Transform")) continue;
                if ("Transform".equals(command) && config.hasBehavior("TransformBack"))
                {
                    if (!config.isBehaviorEnabled(command, m)) continue;
                    JMenu forms = new JMenu("Transform");
                    addTransformChoice(forms, m, config, "Random", null);
                    for (String form : Main.getInstance().transformForms(m.getImageSet()))
                        addTransformChoice(forms, m, config, form, form);
                    submenu.add(forms);
                    continue;
                }
                if( !config.isBehaviorHidden( command ) )
                {
                    if( config.isBehaviorEnabled( command, m ) && !command.contains( "/" ) )
                    {
                        item = new JMenuItem( languageBundle.containsKey( behaviorName ) ? 
                                              languageBundle.getString( behaviorName ) : 
                                              caption );
                        item.addActionListener( new ActionListener( )
                        {
                            @Override
                            public void actionPerformed( final ActionEvent e )
                            {
                                try
                                {	
                                    if( m.isCurrentActionInterruptable( ) )
                                        m.setBehavior( config.buildBehavior( command ) );
                                }
                                catch( Exception err )
                                {
                                    log.log( Level.SEVERE, "Error ({0})", this );
                                    Main.showError( languageBundle.getString( "CouldNotSetBehaviourErrorMessage" ), err );
                                }
                            }
                        } );
                        submenu.add( item );
                    }
                }

                // Toggleable behaviours always get a checkbox, even when marked Hidden (Hidden only keeps them out of Set Behaviour; being toggleable does not)
                {
                    if( config.isBehaviorToggleable( command ) && !command.contains( "/" ) )
                    {
                        toggleItem = new JCheckBoxMenuItem( caption, config.isBehaviorEnabled( command, m ) );
                        toggleItem.addItemListener( new ItemListener( )
                        {
                            public void itemStateChanged( final ItemEvent e )
                            {
                                final boolean nowEnabled = !config.isBehaviorEnabled( command, m );
                                Main.getInstance( ).setMascotBehaviorEnabled( command, m, nowEnabled );
                                if( config.isBehaviorClearTintOnDisable( command ) )
                                {
                                    if( nowEnabled )
                                    {
                                        try { m.setBehavior( config.buildBehavior( command ) ); }
                                        catch( Exception ignored ) {}
                                    }
                                    else
                                    {
                                        m.snapClearTint( );
                                        // Break out of the running Loop=true behavior so it cannot
                                        // re-call Tint.init() and re-register the color expression.
                                        try
                                        {
                                            m.setBehavior( config.buildNextBehavior( command, m ) );
                                        }
                                        catch( Exception ignored ) {}
                                    }
                                }
                            }
                        } );
                        allowedSubmenu.add( toggleItem );
                    }
                }
            }
            catch( Exception err )
            {
                // just skip if something goes wrong
            }
        }

        // Per-mascot universal behavior toggles
        final String mascotKey = "mascot" + m.id;
        final java.util.Properties props = Main.getInstance( ).getProperties( );

        final JCheckBoxMenuItem breedingMenu = new JCheckBoxMenuItem( languageBundle.getString( "BreedingCloning" ),
            ( props.getProperty( "Breeding.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Breeding.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Breeding", "true" ) ) ) );
        breedingMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Breeding.imageset." + m.getImageSet( ), String.valueOf( breedingMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem transientMenu = new JCheckBoxMenuItem( languageBundle.getString( "BreedingTransient" ),
            ( props.getProperty( "Transients.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Transients.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Transients", "true" ) ) ) );
        transientMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Transients.imageset." + m.getImageSet( ), String.valueOf( transientMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem transformationMenu = new JCheckBoxMenuItem( languageBundle.getString( "Transformation" ),
            ( props.getProperty( "Transformation.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Transformation.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Transformation", "true" ) ) ) );
        transformationMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Transformation.imageset." + m.getImageSet( ), String.valueOf( transformationMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem throwingMenu = new JCheckBoxMenuItem( languageBundle.getString( "ThrowingWindows" ),
            ( props.getProperty( "Throwing.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Throwing.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Throwing", "true" ) ) ) );
        throwingMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Throwing.imageset." + m.getImageSet( ), String.valueOf( throwingMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem soundsMenu = new JCheckBoxMenuItem( languageBundle.getString( "SoundEffects" ),
            ( props.getProperty( "Sounds.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Sounds.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Sounds", "true" ) ) ) );
        soundsMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Sounds.imageset." + m.getImageSet( ), String.valueOf( soundsMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem multiscreenMenu = new JCheckBoxMenuItem( languageBundle.getString( "Multiscreen" ),
            ( props.getProperty( "Multiscreen.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Multiscreen.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Multiscreen", "true" ) ) ) );
        multiscreenMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Multiscreen.imageset." + m.getImageSet( ), String.valueOf( multiscreenMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem screenLoopMenu = new JCheckBoxMenuItem( languageBundle.getString( "ScreenLoop" ),
            ( props.getProperty( "ScreenLoop.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "ScreenLoop.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "ScreenLoop", "false" ) ) ) );
        screenLoopMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "ScreenLoop.imageset." + m.getImageSet( ), String.valueOf( screenLoopMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem collisionMenu = new JCheckBoxMenuItem( Main.getInstance( ).getLanguageString( "MascotCollision", "Mascot Collision" ),
            ( props.getProperty( "Collision.imageset." + m.getImageSet( ) ) != null ? Boolean.parseBoolean( props.getProperty( "Collision.imageset." + m.getImageSet( ) ) ) : Boolean.parseBoolean( props.getProperty( "Collision", "false" ) ) ) );
        collisionMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "Collision.imageset." + m.getImageSet( ), String.valueOf( collisionMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        // Ambient Lighting for this image set. Switched on here it OVERRIDES the set's own tints; the
        // global switch in Allowed Behaviours leaves them alone (see Mascot.tickAmbientLighting).
        final JCheckBoxMenuItem lightingMenu = new JCheckBoxMenuItem( Main.getInstance( ).getLanguageString( "AmbientLighting", "Ambient Lighting" ),
            Main.getInstance( ).getAmbientLightingFor( m ) );
        lightingMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                props.setProperty( "AmbientLighting.imageset." + m.getImageSet( ), String.valueOf( lightingMenu.isSelected( ) ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem emitLightMenu = new JCheckBoxMenuItem(
            Main.getInstance().getLanguageString("EmitLight", "Emit Light"),
            Boolean.parseBoolean(props.getProperty(LocalLighting.EMITTER_PREFIX + m.getImageSet(), "false")));
        emitLightMenu.addItemListener(e -> {
            props.setProperty(LocalLighting.EMITTER_PREFIX + m.getImageSet(), String.valueOf(emitLightMenu.isSelected()));
            Main.getInstance().updateConfigFile();
        });

        final JCheckBoxMenuItem floorMenu = new JCheckBoxMenuItem( "Floor Collision", m.floorEnabled );
        floorMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                m.floorEnabled = floorMenu.isSelected( );
                Main.getInstance( ).getProperties( ).setProperty( "FloorEnabled.mascot" + m.id, String.valueOf( m.floorEnabled ) );
                Main.getInstance( ).updateConfigFile( );
            }
        } );

        final JCheckBoxMenuItem tooltipMenu = new JCheckBoxMenuItem( "Tooltip", m.tooltipEnabled );
        tooltipMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                m.tooltipEnabled = tooltipMenu.isSelected( );
                Main.getInstance( ).getProperties( ).setProperty( "Tooltip.mascot" + m.id, String.valueOf( m.tooltipEnabled ) );
                Main.getInstance( ).updateConfigFile( );
                if( !m.tooltipEnabled && m.mascotTooltip != null )
                {
                    m.mascotTooltip.dispose( );
                    m.mascotTooltip = null;
                }
            }
        } );

        JMenu movementMenu = new JMenu("Movement & Interaction");
        JMenu appearanceMenu = new JMenu("Appearance & Sound");
        JMenu soundMenu = new JMenu("Sound");
        soundMenu.add(soundsMenu);
        movementMenu.add(breedingMenu);
        movementMenu.add(transientMenu);
        movementMenu.add(transformationMenu);
        movementMenu.add(throwingMenu);
        movementMenu.add(multiscreenMenu);
        movementMenu.add(screenLoopMenu);
        movementMenu.add(floorMenu);
        movementMenu.add(collisionMenu);
        movementMenu.add(manualOnlyMenu);
        appearanceMenu.add(lightingMenu);
        appearanceMenu.add(emitLightMenu);
        appearanceMenu.add(tooltipMenu);
        String faceSet = m.getTransformOrigin() == null ? m.getImageSet() : m.getTransformOrigin();
        if(com.group_finity.mascot.image.FaceDefinition.forSet(faceSet)!=null) {
            final JMenu trackingMenu=new JMenu("Default eye tracking");
            final javax.swing.ButtonGroup trackingGroup=new javax.swing.ButtonGroup();
            final String selected=m.getFaceTrackingOverride();
            final javax.swing.JRadioButtonMenuItem authored=new javax.swing.JRadioButtonMenuItem(
                "Mascot default",selected==null);
            authored.addActionListener(e -> m.selectFaceTracking(null));
            trackingGroup.add(authored);
            trackingMenu.add(authored);
            trackingMenu.addSeparator();
            for(Mascot.FaceColorSource source:Mascot.FaceColorSource.values()) {
                String label=switch(source) {
                    case BLUE -> "Base palette color";
                    case CPU_TEMP -> "CPU temperature";
                    case CPU_LOAD -> "CPU usage";
                    case GPU_LOAD -> "GPU usage";
                    case RAM_LOAD -> "RAM usage";
                };
                final javax.swing.JRadioButtonMenuItem option=new javax.swing.JRadioButtonMenuItem(
                    label,source.name().equals(selected));
                option.addActionListener(e -> m.selectFaceTracking(source.name()));
                trackingGroup.add(option);
                trackingMenu.add(option);
            }
            appearanceMenu.add(trackingMenu);
        }
        if(m.hasFaceReactions()) {
            javax.swing.JCheckBoxMenuItem reactionsMenu=new javax.swing.JCheckBoxMenuItem(
                "Automatic face reactions",m.isFaceReactionsEnabled());
            reactionsMenu.addActionListener(e -> m.selectFaceReactionsEnabled(reactionsMenu.isSelected()));
            appearanceMenu.add(reactionsMenu);
        }

        // Personal Filter submenu — lets users override the global filter for this imageSet
        final String imageSetFilterKey = "Filter.imageset." + m.getImageSet( );
        final String globalFilter = props.getProperty( "Filter", "false" );
        final String currentFilter = props.getProperty( imageSetFilterKey, globalFilter );

        final JCheckBoxMenuItem filterNearestMenu = new JCheckBoxMenuItem(
            languageBundle.getString( "PersonalFilterNearest" ),
            currentFilter.equalsIgnoreCase( "false" ) || currentFilter.equalsIgnoreCase( "nearest" ) );
        final JCheckBoxMenuItem filterBicubicMenu = new JCheckBoxMenuItem(
            languageBundle.getString( "PersonalFilterBicubic" ),
            currentFilter.equalsIgnoreCase( "bicubic" ) );
        final JCheckBoxMenuItem filterHqxMenu = new JCheckBoxMenuItem(
            languageBundle.getString( "PersonalFilterHqx" ),
            currentFilter.equalsIgnoreCase( "true" ) || currentFilter.equalsIgnoreCase( "hqx" ) );

        final Runnable applyPersonalFilter = new Runnable( )
        {
            public void run( )
            {
                // Determine which filter is now selected
                String chosen;
                if( filterBicubicMenu.isSelected( ) )
                    chosen = "bicubic";
                else if( filterHqxMenu.isSelected( ) )
                    chosen = "hqx";
                else
                    chosen = "false";

                props.setProperty( imageSetFilterKey, chosen );

                // Clear cached images for this imageSet so they reload with the new filter
                ImagePairs.removeAll( m.getImageSet( ) );

                // Reload configuration and replace this instance without discarding its settings.
                final boolean isExit = Main.getInstance( ).getManager( ).isExitOnLastRemoved( );
                Main.getInstance( ).getManager( ).setExitOnLastRemoved( false );
                try { Main.getInstance().reloadMascotForFilter(m); }
                finally { Main.getInstance( ).getManager( ).setExitOnLastRemoved( isExit ); }
            }
        };

        filterNearestMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                if( filterNearestMenu.isSelected( ) )
                {
                    filterBicubicMenu.setSelected( false );
                    filterHqxMenu.setSelected( false );
                    applyPersonalFilter.run( );
                }
                else if( !filterBicubicMenu.isSelected( ) && !filterHqxMenu.isSelected( ) )
                    filterNearestMenu.setSelected( true );
            }
        } );
        filterBicubicMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                if( filterBicubicMenu.isSelected( ) )
                {
                    filterNearestMenu.setSelected( false );
                    filterHqxMenu.setSelected( false );
                    applyPersonalFilter.run( );
                }
                else if( !filterNearestMenu.isSelected( ) && !filterHqxMenu.isSelected( ) )
                    filterBicubicMenu.setSelected( true );
            }
        } );
        filterHqxMenu.addItemListener( new ItemListener( )
        {
            public void itemStateChanged( final ItemEvent e )
            {
                if( filterHqxMenu.isSelected( ) )
                {
                    filterNearestMenu.setSelected( false );
                    filterBicubicMenu.setSelected( false );
                    applyPersonalFilter.run( );
                }
                else if( !filterNearestMenu.isSelected( ) && !filterBicubicMenu.isSelected( ) )
                    filterHqxMenu.setSelected( true );
            }
        } );

        JLongMenu personalFilterSubmenu = new JLongMenu( languageBundle.getString( "PersonalFilter" ), 20 );
        personalFilterSubmenu.add( filterNearestMenu );
        personalFilterSubmenu.add( filterBicubicMenu );
        personalFilterSubmenu.add( filterHqxMenu );

        final JMenu toolsMenu = new JMenu( "Desktop & Tools" );
        toolsMenu.add( restoreMenu );
        toolsMenu.add( debugMenu );
        toolsMenu.addSeparator();
        toolsMenu.add( saveLocationMenu );
        final JCheckBoxMenuItem saveDataMenu = new JCheckBoxMenuItem(
            Main.getInstance().getLanguageString("SaveSetInstances", "Save This Set’s Instances"),
            Main.getInstance().isSaveDataEnabled(m.getImageSet()));
        saveDataMenu.setToolTipText("Restore this set’s copies and their individual builds and settings");
        saveDataMenu.addItemListener(e->Main.getInstance().setSaveDataEnabled(m.getImageSet(),saveDataMenu.isSelected()));
        toolsMenu.add(saveDataMenu);
        // Apply sound volume live, then write it when the slider settles.
        int initVolPct;
        try { initVolPct = Math.max( 0, Math.min( 100, Integer.parseInt(
            props.getProperty( "Volume.imageset." + m.getImageSet( ), "100" ).trim( ) ) ) ); }
        catch( final Exception ex ) { initVolPct = 100; }
        final javax.swing.JSlider volumeSlider = new javax.swing.JSlider( 0, 100, initVolPct );
        MenuStyle.slider( volumeSlider );
        // The "Volume: X%" label is a real (non-activating) menu item — LabelMenuItem — so the L&F
        // positions its text in EXACTLY the same column as every other item, with no hand-computed
        // gutter offset to get wrong. The slider sits on its own row below (SliderMenuItem). A titled
        // border was avoided earlier because a framed box reads as a nested sub-category.
        final LabelMenuItem volumeLabel = new LabelMenuItem( "Volume: " + initVolPct + "%" );
        volumeSlider.setOpaque( false );
        volumeSlider.setToolTipText( "Sound effect volume for " + m.getImageSet( ) );
        final java.awt.Dimension volPref = volumeSlider.getPreferredSize( );
        volumeSlider.setPreferredSize( new java.awt.Dimension( 130, volPref.height ) );
        volumeSlider.addChangeListener( new javax.swing.event.ChangeListener( )
        {
            @Override
            public void stateChanged( final javax.swing.event.ChangeEvent e )
            {
                final int v = volumeSlider.getValue( );
                volumeLabel.setText( "Volume: " + v + "%" );
                props.setProperty( "Volume.imageset." + m.getImageSet( ), String.valueOf( v ) );
                if( !volumeSlider.getValueIsAdjusting( ) )
                    Main.getInstance( ).updateConfigFile( );
            }
        } );
        soundMenu.addSeparator();
        soundMenu.add(volumeLabel);
        soundMenu.add(new SliderMenuItem(volumeSlider));
        appearanceMenu.add(personalFilterSubmenu);
        appearanceMenu.add(soundMenu);
        if (m.getOwnerId() < 0)
        {

            JMenu moves = new JMenu("Moves");
            String locked = m.choiceLockedMove();
            for (String move : m.moveSlots())
            {
                if (move.isEmpty()) continue;
                JMenuItem choice = new JMenuItem(move);
                if (!locked.isEmpty() && !locked.equals(move)) choice.setEnabled(false);
                if (m.isAsleep()) { choice.setEnabled(false); choice.setToolTipText("Asleep."); }
                if (m.itemBlocksMove(move)) { choice.setEnabled(false); choice.setToolTipText("Its held item stops it using moves that do no direct damage."); }
                choice.addActionListener(e -> SwingUtilities.invokeLater(() -> {
                    m.noteMoveCast(move);
                    if (m.isSelfMove(move)) m.requestSelfMove(move);
                    else MoveTargeting.arm(m, move);
                }));
                moves.add(choice);
            }
            if (moves.getItemCount() == 0)
            {
                JMenuItem none = new JMenuItem("No moves assigned");
                none.setEnabled(false);
                moves.add(none);
            }
            popup.add(moves);
        }
        if (submenu.getMenuComponentCount() > 0) popup.add(submenu);
        if (allowedSubmenu.getMenuComponentCount() > 0) popup.add(allowedSubmenu);
        popup.addSeparator();
        popup.add(movementMenu);
        popup.add(appearanceMenu);
        popup.add(toolsMenu);
        popup.add( new JSeparator( ) );
        // Assistant mode toggle — lets the mascot respond to left-clicks via local LLM
        final JCheckBoxMenuItem assistantModeMenu = new JCheckBoxMenuItem( "Assistant Mode", m.assistantMode );
        assistantModeMenu.addItemListener( new ItemListener( )
        {
            @Override
            public void itemStateChanged( final ItemEvent e )
            {
                final boolean enabled = assistantModeMenu.isSelected( );
                if( m.assistantMode == enabled ) return;
                m.assistantMode = enabled;
                com.group_finity.mascot.assistant.AssistantShared.setMascotActive( m.getId(), enabled );
                Main.getInstance( ).getProperties( ).setProperty(
                    "AssistantMode." + m.getImageSet(), String.valueOf( m.assistantMode ) );
                if( m.assistantMode )
                {
                    m.registerVoiceCommand();
                    m.registerPeerListener();
                    com.group_finity.mascot.assistant.DriveIndexTool.ensureStarted();
                    com.group_finity.mascot.assistant.SituationModel.ensureStarted();
                    com.group_finity.mascot.assistant.AgentTools.startup( Main.getInstance().getProperties() );
                    com.group_finity.mascot.assistant.AgentTools.forHost( m ).bindScheduler();
                }
                else
                {
                    m.unregisterVoiceCommand();
                    m.rebindAssistantListenersAfterDisable();
                }
                // Dismiss all open bubbles when turning off
                if( !m.assistantMode )
                {
                    for( final com.group_finity.mascot.assistant.AssistantBubble b : m.activeBubbles )
                        b.dismiss();
                    m.assistantBubble = null;
                    m.timerBubble     = null;
                }
                // The console readout follows assistant mode on/off (for any mascot
                // that wants one — see wantsConsoleReadout()).
                if( !m.assistantMode )
                {
                    if( m.consoleReadout != null ) { m.consoleReadout.dispose(); m.consoleReadout = null; }
                }
                else if( m.consoleReadout == null && m.wantsConsoleReadout() )
                {
                    m.consoleReadout = new com.group_finity.mascot.assistant.ConsoleReadout( m );
                }
                if( !m.assistantMode && m.activeDialog != null )
                {
                    m.activeDialog.close( );
                    m.activeDialog = null;
                }
            }
        } );
        toolsMenu.add( assistantModeMenu );
        popup.add( pauseMenu );

        final boolean currentAlwaysOnTop = Boolean.parseBoolean(
            props.getProperty( "AlwaysOnTop.imageset." + m.getImageSet( ), "true" ) );
        final JCheckBoxMenuItem alwaysOnTopMenu = new JCheckBoxMenuItem(
            ( languageBundle.containsKey( "AlwaysOnTop" ) ? languageBundle.getString( "AlwaysOnTop" ) : "Always On Top" ), currentAlwaysOnTop );
        alwaysOnTopMenu.addItemListener( new ItemListener( )
        {
            @Override
            public void itemStateChanged( final ItemEvent e )
            {
                final boolean onTop = alwaysOnTopMenu.isSelected( );
                props.setProperty( "AlwaysOnTop.imageset." + m.getImageSet( ), String.valueOf( onTop ) );
                m.applyAlwaysOnTop( );
            }
        } );
        toolsMenu.add( alwaysOnTopMenu );
        popup.add( new JSeparator( ) );
        popup.add( disposeMenu );
        final JMenu dismissOptions = new JMenu( "More Dismiss Options" );
        dismissOptions.add( oneMenu );
        dismissOptions.add( onlyOneMenu );
        dismissOptions.addSeparator();
        dismissOptions.add( closeMenu );
        popup.add( dismissOptions );

        // Use a regular menu action so mouse and keyboard activate the badge consistently.
        final String mascotName = m.getImageSet();
        popup.insert( MenuStyle.mascotHeaderAction( mascotName, mascotName,
                "Open Build", 36, m.battleHealth(), m.menuBattleBadge(), () ->
        {
            popup.setVisible( false );
            SwingUtilities.invokeLater(() -> BattleBuildWindow.open(m));
        } ), 0 );
        MenuStyle.mascotPopup( popup );

        m.getWindow( ).asComponent( ).requestFocus( );

        // lightweight popups expect the shimeji window to draw them if they fall inside the shimeji window boundary
        // as the shimeji window can't support this we need to set them to heavyweight
        popup.setLightWeightPopupEnabled( false );
        m.activePopup = popup;

        // jnativehook intercepts native mouse events OS-wide, so this fires for clicks
        // on the desktop or other windows where Java's AWTEventListener cannot reach.
        // The Timer delay lets Swing process any menu-item ActionListener first before
        // we force-close the popup, ensuring menu actions are never swallowed.
        m.popupDismissListener = new NativeMouseListener( )
        {
            @Override
            public void nativeMousePressed( final NativeMouseEvent e )
            {
                // Ignore presses INSIDE the popup — Swing handles those (menu-item clicks
                // close it; the volume slider interacts with it). Only outside presses
                // (desktop / other windows) should force-close the menu.
                final java.awt.Rectangle b = m.activePopupBounds;
                if( b != null && b.contains( e.getX( ), e.getY( ) ) )
                    return;

                if( m.activePopup != null )
                {
                    SwingUtilities.invokeLater( new Runnable( )
                    {
                        @Override
                        public void run( )
                        {
                            if (m.activePopup != popup || openSubmenuContains(e.getX(), e.getY())) return;
                            javax.swing.Timer t = new javax.swing.Timer( 150, new ActionListener( )
                            {
                                @Override
                                public void actionPerformed( ActionEvent ae )
                                {
                                    if (m.activePopup == popup)
                                    {
                                        try
                                        {
                                            m.activePopup.setVisible( false );
                                        }
                                        catch( final java.awt.IllegalComponentStateException ex )
                                        {
                                            // The popup was already closing (e.g. a menu item was just
                                            // clicked); the popup peer may then ask for the screen
                                            // position of a component that is no longer showing. Harmless.
                                            log.log( java.util.logging.Level.FINE, "Popup already hidden", ex );
                                        }
                                    }
                                }
                            } );
                            t.setRepeats( false );
                            t.start( );
                        }
                    } );
                }
            }
            @Override public void nativeMouseReleased( NativeMouseEvent e ) { }
            @Override public void nativeMouseClicked( NativeMouseEvent e )  { }
        };
        HotkeyManager.ensureHook( );
        GlobalScreen.addNativeMouseListener( m.popupDismissListener );

        final java.awt.Component invoker = m.getWindow().asComponent();
        final Point clicked = new Point( x, y );
        SwingUtilities.convertPointToScreen( clicked, invoker );
        java.awt.Rectangle monitor = invoker.getGraphicsConfiguration().getBounds();
        for( final java.awt.GraphicsDevice device : java.awt.GraphicsEnvironment
                .getLocalGraphicsEnvironment().getScreenDevices() )
            if( device.getDefaultConfiguration().getBounds().contains( clicked ) )
            {
                monitor = device.getDefaultConfiguration().getBounds();
                break;
            }
        final java.awt.Dimension menuSize = popup.getPreferredSize();
        final Point location = MenuStyle.mascotPopupLocation( clicked, menuSize, monitor );
        MenuStyle.setPointerCorner( popup, MenuStyle.closestCorner( clicked, location, menuSize ) );
        SwingUtilities.convertPointFromScreen( location, invoker );
        popup.show( invoker, location.x, location.y );
        // Capture the popup's screen rectangle so the native dismiss listener can tell
        // inside-clicks (slider/menu items, handled by Swing) from outside-clicks.
        try
        {
            if( popup.isShowing( ) )
                m.activePopupBounds = new java.awt.Rectangle( popup.getLocationOnScreen( ), popup.getSize( ) );
        }
        catch( final Exception ex ) { m.activePopupBounds = null; }
    }

    private static boolean openSubmenuContains(int screenX, int screenY) {
        for (var selected : javax.swing.MenuSelectionManager.defaultManager().getSelectedPath()) {
            if (!(selected instanceof JPopupMenu menu) || !menu.isShowing()) continue;
            var bounds = new java.awt.Rectangle(menu.getLocationOnScreen(), menu.getSize());
            if (bounds.contains(screenX, screenY)) return true;
        }
        return false;
    }

    /**
     * Hosts a JSlider inside a JPopupMenu without the popup closing on click. A JMenuItem is
     * fully recognized by the popup's mouse grabber as part of the menu (so the grabber won't
     * cancel the popup), while we override its event handling to (a) forward every mouse event
     * to the embedded slider so the thumb tracks, and (b) never arm/activate the item, since
     * activation is what calls clearSelectedPath() and closes the menu. menuSelectionChanged is
     * a no-op so the item never highlights or auto-closes.
     */
    private static final class SliderMenuItem extends javax.swing.JMenuItem
    {
        private final javax.swing.JSlider slider;

        SliderMenuItem( final javax.swing.JSlider slider )
        {
            this.slider = slider;

            // The redesigned menu no longer has a leading checkbox gutter.
            // Line the slider up with the left-aligned command labels instead.
            setBorder( javax.swing.BorderFactory.createEmptyBorder( 0, 15, 3, 15 ) );

            setLayout( new java.awt.BorderLayout( ) );
            add( slider, java.awt.BorderLayout.CENTER );
            setOpaque( false );

            // JMenuItem's UI sizes from text/icon, ignoring our child layout, so set it explicitly.
            final java.awt.Dimension sp = slider.getPreferredSize( );
            setPreferredSize( new java.awt.Dimension(
                30 + sp.width, sp.height + 3 ) );
        }

        @Override protected void paintComponent( final java.awt.Graphics graphics )
        {
            // This row has no text or icon. A default JMenuItem UI can still
            // draw its reserved leading-icon/check gutter as a tiny square.
            // Paint only the surface; Swing paints the child slider afterward.
            graphics.setColor( SettingsLook.RAIL );
            graphics.fillRect( 0, 0, getWidth(), getHeight() );
        }

        @Override
        public void processMouseEvent( final java.awt.event.MouseEvent e,
                                       final javax.swing.MenuElement[] path,
                                       final javax.swing.MenuSelectionManager manager )
        {
            // Redirect the interaction to the slider (with coordinates converted into the
            // slider's space); deliberately do NOT call super, so the item never activates/closes.
            final java.awt.Point p = javax.swing.SwingUtilities.convertPoint( this, e.getPoint( ), slider );
            slider.dispatchEvent( new java.awt.event.MouseEvent(
                slider, e.getID( ), e.getWhen( ), e.getModifiersEx( ),
                p.x, p.y, e.getClickCount( ), e.isPopupTrigger( ), e.getButton( ) ) );
        }

        @Override
        public void processKeyEvent( final java.awt.event.KeyEvent e,
                                     final javax.swing.MenuElement[] path,
                                     final javax.swing.MenuSelectionManager manager ) { }

        @Override
        public void menuSelectionChanged( final boolean isIncluded ) { }
    }

    /**
     * A non-interactive text row inside a JPopupMenu. It is a real JMenuItem, so the L&F renders
     * its text in the exact same column as every other menu item — no hand-computed gutter offset
     * to get wrong (that guesswork is what kept the volume label misaligned). Event handling is
     * overridden so it never activates/highlights/closes the popup; it's purely a label.
     */
    private static final class LabelMenuItem extends javax.swing.JMenuItem
    {
        LabelMenuItem( final String text )
        {
            super( text );
            setOpaque( false );
            // The inherited Metal menu-item border is drawn AFTER paintComponent;
            // it produces a tiny pale vertical mark beside this custom label.
            setBorderPainted( false );
            setBorder( javax.swing.BorderFactory.createEmptyBorder() );
        }

        @Override protected void paintComponent( final java.awt.Graphics graphics )
        {
            final java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
            try
            {
                g.setColor( SettingsLook.RAIL );
                g.fillRect( 0, 0, getWidth(), getHeight() );
                g.setFont( getFont() );
                g.setColor( SettingsLook.MUTED );
                final java.awt.FontMetrics fm = g.getFontMetrics();
                g.drawString( getText(), 15, ( getHeight() - fm.getHeight() ) / 2 + fm.getAscent() );
            }
            finally { g.dispose(); }
        }

        @Override
        public void processMouseEvent( final java.awt.event.MouseEvent e,
                                       final javax.swing.MenuElement[] path,
                                       final javax.swing.MenuSelectionManager manager ) { }

        @Override
        public void processKeyEvent( final java.awt.event.KeyEvent e,
                                     final javax.swing.MenuElement[] path,
                                     final javax.swing.MenuSelectionManager manager ) { }

        @Override
        public void menuSelectionChanged( final boolean isIncluded ) { }
    }
}

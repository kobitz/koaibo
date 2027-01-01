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
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.event.KeyEvent;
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
import java.util.Properties;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JSlider;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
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

    void show( final MouseEvent mouseEvent )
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
        final JMenuItem onlyOneMenu = new JMenuItem( Main.getInstance().getLanguageString("KeepThisMascotOnly", "Keep Only This Mascot") );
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
        if (config.legacyPack()!=null) {
            for (String event : new String[]{"JUMP","IDLE"}) {
                JMenuItem trigger = new JMenuItem(event.equals("JUMP") ? "Jump" : "Idle");
                trigger.addActionListener(e -> com.group_finity.mascot.action.LegacyMotion.event(m,event));
                submenu.add(trigger);
            }
        }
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
                    if( config.isBehaviorEnabled( command, m ) && !command.contains( "/" ) && config.canStartBehavior(command, m) )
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
                                    if( m.isCurrentActionInterruptable( ) && config.canStartBehavior(command, m) )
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
        JMenu appearanceMenu = new JMenu("Appearance");
        movementMenu.add(breedingMenu);
        movementMenu.add(transientMenu);
        movementMenu.add(transformationMenu);
        movementMenu.add(throwingMenu);
        movementMenu.add(multiscreenMenu);
        movementMenu.add(screenLoopMenu);
        movementMenu.add(floorMenu);
        movementMenu.add(collisionMenu);
        if (m.isItemMascot()) {
            var gravityMenu = new JCheckBoxMenuItem("Item Z Gravity", m.usesItemZGravity());
            gravityMenu.addActionListener(e -> {
                props.setProperty(Mascot.itemZGravityKey(m.getImageSet()), Boolean.toString(gravityMenu.isSelected()));
                Main.getInstance().updateConfigFile();
            });
            movementMenu.add(gravityMenu);
        }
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
        appearanceMenu.add(personalFilterSubmenu);
        if (DiceRollGroup.canRoll(m)) {
            JMenu dice = new JMenu(Main.getInstance().getLanguageString("DiceRollMenu", "Dice"));
            for (int count = 1; count <= DiceRollGroup.MAX_DICE; count++) {
                int rolls = count;
                String label = count == 1 ? Main.getInstance().getLanguageString("DiceRollOne", "Roll")
                    : Main.getInstance().getLanguageString("DiceRollMany", "Roll {0}").replace("{0}", Integer.toString(count));
                JMenuItem choice = new JMenuItem(label);
                choice.addActionListener(e -> {
                    var manager = m.getManager();
                    if (manager != null) manager.requestDiceRoll(m, rolls, DiceScore.Mode.SUM);
                });
                dice.add(choice);
            }
            addDiceScoring(dice);
            DiceThemeMenu.addTo(dice, m);
            popup.add(dice);
        }
        popup.add(com.group_finity.mascot.invent.InventMenu.build(m));
        if (ManualMoves.hasMenu(m))
        {
            JMenu moves = new JMenu("Moves");
            for (String move : ManualMoves.assigned(m))
            {
                JMenuItem choice = new JMenuItem(move);
                String reason = ManualMoves.unavailable(m, move);
                choice.setEnabled(reason == null);
                choice.setToolTipText(reason);
                choice.addActionListener(e -> ManualMoves.select(m, move));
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
        var capsule = m.getCapsule();
        if (capsule != null) {
            submenu = new JLongMenu(Main.getInstance().getLanguageString("ReleaseCaptures", "Release"), 20);
            var captures = capsule.contents();
            var totals = new java.util.HashMap<String, Integer>();
            var copies = new java.util.HashMap<String, Integer>();
            for (var stored : captures) totals.merge(stored.imageSet(), 1, Integer::sum);
            for (var stored : captures) {
                String label = stored.imageSet();
                if (totals.get(label) > 1) label += " #" + copies.merge(label, 1, Integer::sum);
                JMenuItem release = new JMenuItem(label);
                String reason = capsule.unavailable(stored);
                release.setEnabled(reason == null);
                release.setToolTipText(reason);
                release.addActionListener(e -> capsule.requestRelease(stored.id()));
                submenu.add(release);
            }
            if (submenu.getMenuComponentCount() == 0) {
                JMenuItem empty = new JMenuItem("No captured mascots");
                empty.setEnabled(false);
                submenu.add(empty);
            }
        }
        if (submenu.getMenuComponentCount() > 0) popup.add(submenu);
        if (allowedSubmenu.getMenuComponentCount() > 0) popup.add(allowedSubmenu);
        popup.addSeparator();
        popup.add(movementMenu);
        popup.add(appearanceMenu);
        var crests = m.attackCrests();
        if (!crests.isEmpty()) {
            JMenu crestMenu = new JMenu("Crest");
            var group = new javax.swing.ButtonGroup();
            String selected = m.getAttackCrest();
            for (String crest : crests) {
                var crestOption = new javax.swing.JRadioButtonMenuItem(crest, crest.equals(selected));
                crestOption.addActionListener(event -> m.selectAttackCrest(crest));
                group.add(crestOption);
                crestMenu.add(crestOption);
            }
            popup.add(crestMenu);
        }
        popup.add(toolsMenu);
        popup.add(m.liveChat.menu(LiveChat.Service.TWITCH));
        popup.add(m.liveChat.menu(LiveChat.Service.YOUTUBE));
        popup.add(m.liveChat.voiceMenu());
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
        popup.addSeparator();
        popup.add(new VolumeMenuItem(props, m.getImageSet(), Main.getInstance()::updateConfigFile));

        // Use a regular menu action so mouse and keyboard activate the badge consistently.
        final String mascotName = m.getImageSet();
        String badgeAction = capsule != null ? "Storage" : m.isItemMascot() ? "Mascot Library" : "Open Build";
        popup.insert(MenuStyle.mascotHeaderAction(mascotName, mascotName, badgeAction, 36,
                m.isItemMascot() ? null : m.battleHealth(), m.isItemMascot() ? null : m.menuBattleBadge(), () -> {
            popup.setVisible(false);
            SwingUtilities.invokeLater(() -> {
                if (capsule != null) CapsuleStorageWindow.open(m);
                else if (m.isItemMascot()) MascotLibraryWindow.showLibrary(null, false);
                else BattleBuildWindow.open(m);
            });
        }), 0);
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
        if (HotkeyManager.ensureHook())
            GlobalScreen.addNativeMouseListener(m.popupDismissListener);
        else
            m.popupDismissListener = null;

        // GTK owns the native mascot. Swing popups require a mapped Swing parent on Wayland,
        // but the popup location must still come from the mascot's actual click coordinates.
        final java.awt.Component mascotInvoker = m.getWindow().asComponent();
        final Point clicked = mouseEvent.getLocationOnScreen( );
        java.awt.Rectangle monitor = mascotInvoker.getGraphicsConfiguration().getBounds();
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

        final java.awt.Component popupParent = Boolean.getBoolean("koaibo.wl")
                ? Main.waylandMenuParent() : null;
        final java.awt.Component invoker = popupParent != null ? popupParent : mascotInvoker;
        SwingUtilities.convertPointFromScreen( location, invoker );
        popup.show( invoker, location.x, location.y );
        // Capture the popup's screen rectangle so the native dismiss listener can tell
        // inside-clicks (slider/menu items, handled by Swing) from outside-clicks.
        try
        {
            if (popup.isShowing()) {
                m.activePopupBounds = new java.awt.Rectangle(popup.getLocationOnScreen(), popup.getSize());
                m.hideFloatingBattleBadge();
            }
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

    /** Keep both sound controls in the popup when Swing routes a mouse gesture through the menu row. */
    static final class VolumeMenuItem extends JMenuItem {
        private final JSlider slider;
        private final JButton mute = new JButton();
        private Component pressed;

        VolumeMenuItem(Properties settings, String set, Runnable save) {
            super("Sound volume");
            String volumeKey = "Volume.imageset." + set;
            String soundKey = "Sounds.imageset." + set;
            String restoreKey = "VolumeBeforeMute.imageset." + set;
            int savedVolume = readVolume(settings, volumeKey, 100);
            int initialVolume = Sounds.isEnabledForSet(settings, set) ? savedVolume : 0;
            slider = new JSlider(0, 100, initialVolume);
            MenuStyle.slider(slider);
            slider.setPreferredSize(new Dimension(130, slider.getPreferredSize().height));
            slider.getAccessibleContext().setAccessibleName("Sound effects volume for " + set);
            updateVolumeDisplay(initialVolume);
            slider.addChangeListener(e -> {
                int volume = slider.getValue();
                updateVolumeDisplay(volume);
                settings.setProperty(volumeKey, Integer.toString(volume));
                settings.setProperty(soundKey, Boolean.toString(volume > 0));
                if (!slider.getValueIsAdjusting()) {
                    if (volume > 0) settings.setProperty(restoreKey, Integer.toString(volume));
                    save.run();
                }
            });

            SettingsLook.styleButton(mute, false);
            mute.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            mute.setPreferredSize(new Dimension(36, 34));
            mute.addActionListener(e -> {
                int volume = slider.getValue();
                if (volume > 0) {
                    settings.setProperty(restoreKey, Integer.toString(volume));
                    slider.setValue(0);
                } else {
                    int fallback = savedVolume > 0 ? savedVolume : 100;
                    int restored = readVolume(settings, restoreKey, fallback);
                    slider.setValue(restored > 0 ? restored : fallback);
                }
            });

            setBorder(BorderFactory.createEmptyBorder(3, 15, 5, 15));
            setLayout(new BorderLayout(8, 0));
            add(slider, BorderLayout.CENTER);
            add(mute, BorderLayout.EAST);
        }

        private static int readVolume(Properties settings, String key, int fallback) {
            try {
                return Math.max(0, Math.min(100, Integer.parseInt(settings.getProperty(key, Integer.toString(fallback)).trim())));
            } catch (NumberFormatException invalid) {
                return fallback;
            }
        }

        private void updateVolumeDisplay(int volume) {
            slider.setToolTipText("Volume: " + volume + "%");
            int waves = volume == 0 ? 0 : volume <= 33 ? 1 : volume <= 66 ? 2 : 3;
            mute.setIcon(new SpeakerIcon(waves));
            String action = volume == 0 ? "Unmute sound effects" : "Mute sound effects";
            mute.getAccessibleContext().setAccessibleName(action);
            mute.setToolTipText(action + " (" + volume + "%)");
        }

        record SpeakerIcon(int waves) implements Icon {
            @Override public int getIconWidth() { return 22; }
            @Override public int getIconHeight() { return 22; }

            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.translate(x, y);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(component.getForeground());
                    var speaker = new Path2D.Double();
                    speaker.moveTo(1.5, 8);
                    speaker.lineTo(5, 8);
                    speaker.lineTo(9.5, 4.5);
                    speaker.lineTo(9.5, 17.5);
                    speaker.lineTo(5, 14);
                    speaker.lineTo(1.5, 14);
                    speaker.closePath();
                    g.fill(speaker);
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    if (waves == 0) {
                        g.drawLine(13, 8, 19, 14);
                        g.drawLine(13, 14, 19, 8);
                    } else {
                        for (int wave = 0; wave < waves; wave++) {
                            int radius = 5 + 3 * wave;
                            g.draw(new Arc2D.Double(9.5 - radius, 11 - radius,
                                2 * radius, 2 * radius, -38, 76, Arc2D.OPEN));
                        }
                    }
                } finally {
                    g.dispose();
                }
            }
        }

        @Override public Dimension getPreferredSize() {
            return getLayout().preferredLayoutSize(this);
        }

        @Override protected void paintComponent(java.awt.Graphics g) {
            g.setColor(getModel().isArmed() ? SettingsLook.SELECTED : SettingsLook.RAIL);
            g.fillRect(0, 0, getWidth(), getHeight());
        }

        @Override public void processMouseEvent(MouseEvent event, MenuElement[] path, MenuSelectionManager manager) {
            Component target = getComponentAt(event.getPoint());
            if (event.getID() == MouseEvent.MOUSE_PRESSED) pressed = target;
            else if ((event.getID() == MouseEvent.MOUSE_DRAGGED || event.getID() == MouseEvent.MOUSE_RELEASED)
                    && pressed != null) target = pressed;
            if (event.getID() == MouseEvent.MOUSE_RELEASED) pressed = null;
            if (target == slider || target == mute)
                target.dispatchEvent(SwingUtilities.convertMouseEvent(this, event, target));
        }

        @Override public void processKeyEvent(KeyEvent event, MenuElement[] path, MenuSelectionManager manager) {
            if (event.getID() != KeyEvent.KEY_PRESSED || path.length == 0
                    || path[path.length - 1] != this) return;
            switch (event.getKeyCode()) {
                case KeyEvent.VK_LEFT -> slider.setValue(slider.getValue() - 5);
                case KeyEvent.VK_RIGHT -> slider.setValue(slider.getValue() + 5);
                case KeyEvent.VK_SPACE, KeyEvent.VK_ENTER -> mute.doClick(0);
                default -> { return; }
            }
            event.consume();
        }
    }

    /** Advantage and disadvantage for a d20, and the bonus saved for this kind of die. */
    private void addDiceScoring(JMenu dice) {
        var main = Main.getInstance();
        if (!(m.getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior user
            && user.getAction() instanceof com.group_finity.mascot.action.RollingDie die)) return;
        dice.addSeparator();
        if (die.sides() == 20) {
            for (DiceScore.Mode mode : new DiceScore.Mode[] {DiceScore.Mode.ADVANTAGE, DiceScore.Mode.DISADVANTAGE}) {
                JMenuItem choice = new JMenuItem(mode == DiceScore.Mode.ADVANTAGE
                    ? main.getLanguageString("DiceRollAdvantage", "Roll with Advantage")
                    : main.getLanguageString("DiceRollDisadvantage", "Roll with Disadvantage"));
                choice.addActionListener(e -> {
                    var manager = m.getManager();
                    if (manager != null) manager.requestDiceRoll(m, 2, mode);
                });
                dice.add(choice);
            }
        }
        int current = DiceScore.bonus(main.getProperties(), m.getImageSet());
        String title = main.getLanguageString("DiceRollBonus", "Bonus");
        JMenu bonus = new JLongMenu(current == 0 ? title : title + " (" + DiceScore.signed(current) + ")",
            2 * DiceScore.MAX_BONUS + 1);
        for (int value = DiceScore.MAX_BONUS; value >= -DiceScore.MAX_BONUS; value--) {
            int chosen = value;
            JCheckBoxMenuItem item = new JCheckBoxMenuItem(value == 0
                ? main.getLanguageString("DiceRollNoBonus", "None") : DiceScore.signed(value), value == current);
            item.addActionListener(e -> {
                String key = DiceScore.bonusKey(m.getImageSet());
                if (chosen == 0) main.getProperties().remove(key);
                else main.getProperties().setProperty(key, Integer.toString(chosen));
                main.updateConfigFile();
            });
            bonus.add(item);
        }
        dice.add(bonus);
    }
}

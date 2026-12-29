package com.group_finity.mascot.invent;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.action.Sequence;
import com.group_finity.mascot.assistant.AssistantHost;
import com.group_finity.mascot.assistant.OllamaClient;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.config.ActionBuilder;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.script.VariableMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;

/**
 * Asks the model for a new behavior, checks it and plays it. Inventions last only in memory until
 * the user keeps one ({@code conf/inventions/<imageset>/<name>.txt}).
 */
public final class Inventor
{
    /** Behavior names with this prefix are temporary and never resolve from a pack or a save. */
    public static final String PREFIX = "Invented:";
    public static final String SETTING = "InventBehaviors";

    private static final Logger log = Logger.getLogger( Inventor.class.getName() );
    private static final Map<Integer, Recipe> LAST = new ConcurrentHashMap<>();
    private static final Pattern REQUEST = Pattern.compile(
        "(?i)^\\W*((hey|ok|okay|please|can you|could you)\\W+)*(invent|make up|improvise|come up with)\\b.*"
        + "\\b(behaviou?r|action|move|trick|dance|something new)\\b.*|^\\W*invent\\b.*" );
    private static final int MAX_POSES = 30;

    private Inventor() { }

    public static boolean isRequest( final String text ) { return text != null && REQUEST.matcher( text.trim() ).matches(); }

    public static boolean enabled()
    {
        final Main main = Main.getInstance();
        return main == null || Boolean.parseBoolean( main.getProperties().getProperty( SETTING, "true" ) );
    }

    /** Floor poses of this pack that hold still or animate in place. */
    public static Set<String> poses( final Configuration cfg )
    {
        final Set<String> poses = new TreeSet<>();
        if( cfg == null ) return poses;
        final var schema = cfg.getSchema();
        for( final Map.Entry<String, ActionBuilder> e : cfg.getActionBuilders().entrySet() )
        {
            final ActionBuilder a = e.getValue();
            if( !( schema.getString( "Stay" ).equals( a.getType() ) || schema.getString( "Animate" ).equals( a.getType() ) ) ) continue;
            if( !schema.getString( "Floor" ).equals( a.getParameter( schema.getString( "BorderType" ) ) ) ) continue;
            if( e.getKey().matches( "[A-Za-z0-9_]+" ) && a.isSelfContained() ) poses.add( e.getKey() );
        }
        return poses;
    }

    private static String walkAction( final Configuration cfg )
    {
        // "Walk" is the pack's own action name, not a schema keyword.
        final ActionBuilder walk = cfg.getActionBuilders().get( "Walk" );
        return walk != null && cfg.getSchema().getString( "Move" ).equals( walk.getType() ) ? "Walk" : null;
    }

    /** Builds and starts a recipe on the mascot. Call on the event thread. */
    public static boolean play( final AssistantHost host, final Recipe recipe )
    {
        final Configuration cfg = host.getConfiguration();
        if( cfg == null || recipe == null || host.isDisposed() || host.isDragging() ) return false;
        try
        {
            final var schema = cfg.getSchema();
            final Map<String, Prop> props = new Toolbag().props();
            final List<Action> actions = new ArrayList<>();
            int x = host.getAnchorX();
            // Poses need a floor, so get down first. These are the pack's own action names.
            if( !host.isOnFloor() )
            {
                final String down = host.isOnWall() && cfg.getActionBuilders().containsKey( "FallFromWall" )
                    ? "FallFromWall" : "Fall";
                if( !cfg.getActionBuilders().containsKey( down ) ) return false;
                actions.add( cfg.buildAction( down, new LinkedHashMap<>() ) );
            }
            final int drop = actions.size();
            for( final Recipe.Step step : recipe.steps() )
            {
                final Map<String, String> params = new LinkedHashMap<>();
                if( step.action() == null )
                {
                    final String walk = walkAction( cfg );
                    if( walk == null ) continue;
                    x = host.clampToWorkArea( x + step.walk() );
                    params.put( schema.getString( "TargetX" ), String.valueOf( x ) );
                    actions.add( cfg.buildAction( walk, params ) );
                    continue;
                }
                if( !poses( cfg ).contains( step.action() ) ) continue;
                params.put( schema.getString( "Duration" ), String.valueOf( step.seconds() * Recipe.TICKS_PER_SECOND ) );
                final Action pose = cfg.buildAction( step.action(), params );
                final Prop prop = step.prop() == null ? null : props.get( step.prop() );
                actions.add( prop == null ? pose
                    : new PropAction( schema, pose, new HeldProp( prop, step.motion(), step.words() ) ) );
            }
            if( actions.size() == drop ) return false;
            host.setBehavior( new UserBehavior( PREFIX + recipe.name(),
                new Sequence( schema, new VariableMap(), actions.toArray( new Action[ 0 ] ) ), cfg ) );
            LAST.put( host.getId(), recipe );
            // A worker may have disposed this mascot during playback setup.
            if( host.isDisposed() ) forget( host.getId() );
            return true;
        }
        catch( final Exception e )
        {
            log.log( Level.WARNING, "[Invent] Could not play " + recipe.name(), e );
            return false;
        }
    }

    /** The screen-glance routine: no model needed. */
    public static boolean lookClosely( final AssistantHost host )
    {
        if( !enabled() ) return false;
        final Set<String> poses = poses( host.getConfiguration() );
        final String pose = Stream.of( "SitAndLookUp", "SitAndLookAtMouse", "Sit", "Stand" )
            .filter( poses::contains ).findFirst().orElse( null );
        return pose != null && play( host, Recipe.parse( "name: look_closely\nstep: pose " + pose
            + " 6 magnifying_glass sweep", poses, new Toolbag().props().keySet() ) );
    }

    public static String systemPrompt( final Set<String> poses, final Map<String, Prop> props )
    {
        final StringBuilder s = new StringBuilder( """
            You choreograph a small desktop mascot. Invent ONE short new behavior.
            Reply with only these lines, no explanation:
            name: <short_name>
            step: pose <Pose> <seconds 1-8> [<prop>] [still|bob|sweep] ["up to 12 letters, only for sign"]
            step: walk <pixels, negative is left>
            Use 2 to 5 steps.
            """ );
        s.append( "Poses: " ).append( String.join( ", ", poses.stream().limit( MAX_POSES ).toList() ) ).append( "\nProps:\n" );
        for( final Prop p : props.values() ) s.append( "- " ).append( p.name() ).append( ": " ).append( p.use() ).append( '\n' );
        s.append( """
            Only if no prop fits, you may first draw ONE new one, then use it in a step:
            prop: <new_name>
            use: <what it is for>
            grip: <x> <y>
            at: <x> <y from the feet; negative y is up, negative x is in front>
            rect <x> <y> <w> <h> <#fill> <#outline> <width>
            oval <x> <y> <w> <h> <#fill> <#outline> <width>
            line <x1> <y1> <x2> <y2> <#colour> <width>
            polygon <x> <y> <x> <y> <x> <y> <#fill> <#outline> <width>
            end
            The drawing must fit in 80 by 80. The mascot is 128 tall.
            """ );
        return s.toString();
    }

    /** Splits an optional {@code prop: ... end} block from a reply, saves it and parses the recipe. */
    public static Recipe read( final String reply, final Set<String> poses, final Toolbag bag )
    {
        if( reply == null ) return null;
        final StringBuilder prop = new StringBuilder(), rest = new StringBuilder();
        boolean inProp = false;
        for( final String line : reply.split( "\\R" ) )
        {
            final String t = line.trim().toLowerCase( Locale.ROOT );
            if( t.startsWith( "prop:" ) ) inProp = true;
            else if( inProp && ( t.equals( "end" ) || t.startsWith( "name:" ) || t.startsWith( "step:" ) ) ) inProp = false;
            ( inProp ? prop : rest ).append( line ).append( '\n' );
        }
        bag.add( Prop.parse( prop.toString() ) );
        return Recipe.parse( rest.toString(), poses, bag.props().keySet() );
    }

    /**
     * Asks the model and plays the result. {@code done} gets the behavior name, or null on failure,
     * on the event thread. {@code background} requests yield to a busy CPU.
     */
    public static void invent( final AssistantHost host, final OllamaClient client, final String wish,
                               final boolean background, final Consumer<String> done )
    {
        final Set<String> poses = poses( host.getConfiguration() );
        final Toolbag bag = new Toolbag();
        if( poses.isEmpty() || client == null ) { SwingUtilities.invokeLater( () -> done.accept( null ) ); return; }
        client.generate( systemPrompt( poses, bag.props() ),
            wish == null || wish.isBlank() ? "Surprise me." : wish, 400, background, new OllamaClient.Callback()
            {
                @Override public void onResponse( final String text )
                {
                    final Recipe recipe = read( text, poses, bag );
                    log.info( "[Invent] " + ( recipe == null ? "Unusable reply: " + text : recipe.toText() ) );
                    SwingUtilities.invokeLater( () -> done.accept( play( host, recipe ) ? recipe.name() : null ) );
                }
                @Override public void onError( final String error )
                {
                    log.info( "[Invent] " + error );
                    SwingUtilities.invokeLater( () -> done.accept( null ) );
                }
            } );
    }

    public static void forget(int id) { LAST.remove(id); }

    public static Recipe last( final int mascotId ) { return LAST.get( mascotId ); }

    private static Path folder( final String imageSet ) { return Paths.get( "conf", "inventions", imageSet ); }

    /** Keeps the mascot's last invention; a taken name gets a number. */
    public static boolean keep( final AssistantHost host )
    {
        final Recipe recipe = LAST.get( host.getId() );
        if( recipe == null ) return false;
        try
        {
            final Path dir = folder( host.getImageSet() );
            Files.createDirectories( dir );
            Path file = dir.resolve( recipe.name() + ".txt" );
            for( int i = 2; Files.exists( file ); i++ ) file = dir.resolve( recipe.name() + "_" + i + ".txt" );
            Files.writeString( file, recipe.toText(), StandardCharsets.UTF_8 );
            return true;
        }
        catch( final IOException e ) { log.log( Level.WARNING, "[Invent] Could not keep", e ); return false; }
    }

    public static Map<String, Recipe> kept( final String imageSet, final Configuration cfg )
    {
        return kept(folder(imageSet), cfg);
    }

    static Map<String, Recipe> kept(Path dir, Configuration cfg)
    {
        final Map<String, Recipe> kept = new LinkedHashMap<>();
        if( !Files.isDirectory( dir ) ) return kept;
        final Set<String> poses = poses( cfg ), props = new Toolbag().props().keySet();
        try( Stream<Path> files = Files.list( dir ) )
        {
            for( final Path file : files.filter( f -> f.toString().endsWith( ".txt" ) ).sorted().toList() )
            {
                try {
                    if (!Files.isRegularFile(file) || Files.size(file) > 65536) continue;
                    Recipe r = Recipe.parse(Files.readString(file, StandardCharsets.UTF_8), poses, props);
                    if (r != null) kept.put(file.getFileName().toString().replaceAll("\\.txt$", ""), r);
                } catch (IOException | IllegalArgumentException invalid) {
                    log.log(Level.FINE, "Skipping unreadable invention " + file.getFileName(), invalid);
                }
            }
        }
        catch( final IOException e ) { log.log( Level.WARNING, "[Invent] Could not list", e ); }
        return kept;
    }
}

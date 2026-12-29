package com.group_finity.mascot.config;

import com.group_finity.mascot.BattleData;
import com.group_finity.mascot.BattleMath;
import com.group_finity.mascot.Main;
import com.group_finity.mascot.image.ImagePairLoader;
import java.awt.Point;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.action.Animate;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.behavior.TransitionBehavior;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.exception.ActionInstantiationException;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.ConfigurationException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.Variable;
import com.group_finity.mascot.script.VariableMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import com.joconner.i18n.Utf8ResourceBundleControl;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

public class Configuration
{
    private static final Logger log = Logger.getLogger( Configuration.class.getName( ) );
    private final Map<String, String> constants = new LinkedHashMap<String, String>( 2 );
    private final Map<String, ActionBuilder> actionBuilders = new LinkedHashMap<String, ActionBuilder>( );
    private final Map<String, BehaviorBuilder> behaviorBuilders = new LinkedHashMap<String, BehaviorBuilder>( );
    /** Separates page filenames in the {@code SplashImages} information value. */
    public static final char SPLASH_PAGE_SEPARATOR = '\n';

    private final Map<String, String> information = new LinkedHashMap<String, String>( 8 );
    private final Map<String, java.util.List<Entry>> animationTemplates = new LinkedHashMap<String, java.util.List<Entry>>( );
    private final List<TransitionEntry> transitions = new ArrayList<TransitionEntry>( );
    private ResourceBundle schema;
    private List<String> attackCrests = List.of();

    public List<String> getAttackCrests() { return attackCrests; }
    private int hitPoints = BattleMath.DEFAULT_HP;
    /** Stats the pack XML sets itself; the roster fills in the others. */
    private final java.util.Set<String> declared = new java.util.HashSet<>();
    private String faintBehavior = "";
    private int attack = BattleMath.DEFAULT_STAT, defense = BattleMath.DEFAULT_STAT;
    private int speed = BattleMath.DEFAULT_SPEED;
    private int specialAttack = BattleMath.DEFAULT_STAT, specialDefense = BattleMath.DEFAULT_STAT;
    private String declaredType = "", secondaryType = "", ability = "";
    private volatile BattleMath.Stats battleStats;
    private final java.util.LinkedHashSet<String> abilities = new java.util.LinkedHashSet<>();
    private final java.util.LinkedHashSet<String> learnableMoves = new java.util.LinkedHashSet<>();
    private boolean restrictedMoves;
    private final Map<String, String> personalMoves = new LinkedHashMap<>();

    public Map<String, String> getPersonalMoves() { return java.util.Map.copyOf(personalMoves); }

    public String getPersonalMoveBehavior(String name) { return personalMoves.get(name); }

    private final Map<String, String> moveAnimations = new LinkedHashMap<>();

    /** Behavior this pack plays when it casts a move of the style (orb, contact, beam, area, self), or when it is hurt (hurt), or null for none. */
    public String getMoveAnimation(String style) { return moveAnimations.get(style.toLowerCase(java.util.Locale.ROOT)); }

    public int moveOriginCount() { return moveOrigins.size(); }

    private record Origin(String condition, String x, String y) { }
    private final List<Origin> moveOrigins = new ArrayList<>();

    /**
     * Where a cast leaves this pack's mascot, as a screen offset from its anchor, or null for the middle of the sprite. Taken from the
     * first {@code <MoveOrigin Condition= X= Y=/>} whose condition holds; the expressions see {@code mascot} and {@code target}, so a pack
     * can place the staff tip differently on the floor, on a wall or on the ceiling. The offset is scaled by the mascot's size.
     */
    public java.awt.Point getMoveOrigin(Mascot mascot, java.awt.Point target)
    {
        if (moveOrigins.isEmpty()) return null;
        var context = new VariableMap();
        context.putAll(getConstants());
        context.put("mascot", mascot);
        context.put("target", target);
        try
        {
            for (Origin origin : moveOrigins)
            {
                if (origin.condition() != null && !origin.condition().isBlank()
                    && !Boolean.TRUE.equals(Variable.parse(origin.condition()).get(context))) continue;
                double scale = mascot.statScale();
                double x = ((Number) Variable.parse(origin.x()).get(context)).doubleValue() * scale;
                double y = ((Number) Variable.parse(origin.y()).get(context)).doubleValue() * scale;
                return new java.awt.Point((int) Math.round(x), (int) Math.round(y));
            }
        }
        catch (VariableException | ClassCastException | NullPointerException failure)
        {
            log.log(Level.WARNING, "Bad MoveOrigin", failure);
        }
        return null;
    }

    private final Map<String, String> personalLikes = new LinkedHashMap<>();
    private boolean likesApplied;

    /** The shared move a personal move copies its type, power, accuracy, category and effects from, or null. */
    public String getPersonalLike(String name) { return personalLikes.get(name); }

    /**
     * Gives each personal move declared with {@code Like="Shared Move"} that move's numbers, so it deals the same damage
     * with the same type and effects while playing the pack's own animation. Safe to call repeatedly.
     */
    public void applyPersonalLikes()
    {
        if (!likesApplied && !personalLikes.isEmpty()) applyPersonalLikes(Main.getInstance().getConfiguration("moves"));
    }

    public synchronized void applyPersonalLikes(Configuration shared)
    {
        if (likesApplied || shared == null || personalLikes.isEmpty()) return;
        likesApplied = true;
        personalLikes.forEach((move, like) -> {
            if (!shared.hasBehavior(like)) return;
            var info = com.group_finity.mascot.MoveInfo.from(like, shared.getMoveParams(like));
            var params = shared.getMoveParams(like);
            String effects = params.getOrDefault("ForceEffects", params.getOrDefault("BeamHitEffects", ""));
            var stats = new HashMap<>(Map.of("Power", Integer.toString(info.power()), "Type", info.type(), "Category", info.category(),
                "Accuracy", Integer.toString(info.accuracy()), "Effects", effects));
            for (String key : List.of("KnockbackX", "KnockbackY", "KBDamage")) {
                String value = params.getOrDefault("Force" + key, params.get("BeamHit" + key));
                if (value != null) stats.put(key, value);
            }
            var behavior = behaviorBuilders.get(personalMoves.get(move));
            var action = actionBuilders.get(behavior == null ? personalMoves.get(move) : behavior.actionName());
            if (action != null) action.overlayMove(stats, new java.util.HashSet<>());
        });
    }

    /** Ability choices: the pack's own list, else the roster's for this image set. */
    public List<String> getBattleAbilities()
    {
        var profile = com.group_finity.mascot.BattleProfile.forSet(spriteSet);
        String own = profile.get("Abilities");
        var listed = BattleData.roster().find(spriteSet);
        var names = new ArrayList<String>(own != null && !own.isEmpty() ? profile.list("Abilities")
            : !abilities.isEmpty() ? abilities : listed == null ? List.<String>of() : listed.abilities());
        names.removeIf(String::isEmpty);
        // A chosen ability is always offered, even when the list does not mention it.
        String chosen = profile.get("Ability");
        if (chosen != null && !chosen.isEmpty() && !names.contains(chosen)) names.add(chosen);
        return List.copyOf(names);
    }

    /** The action attributes of a move's behavior, for showing its power, type and effects. Empty when unknown. */
    public Map<String, String> getMoveParams(String behavior)
    {
        applyPersonalLikes(Main.getInstance().getConfiguration("moves"));
        var builder = behaviorBuilders.get(behavior);
        var action = actionBuilders.get(builder == null ? behavior : builder.actionName());
        return action == null ? Map.of() : Map.copyOf(action.getParams());
    }

    public boolean canLearnMove(String name)
    {
        var profile = com.group_finity.mascot.BattleProfile.forSet(spriteSet);
        String own = profile.get("Learnset");
        if (own != null && !own.isEmpty()) return profile.list("Learnset").stream().anyMatch(name::equalsIgnoreCase);
        if (restrictedMoves) return learnableMoves.contains(name);
        var listed = BattleData.roster().find(spriteSet);
        if (listed == null || listed.moves().isEmpty()) return true;
        return personalMoves.containsKey(name) || listed.moves().stream().anyMatch(name::equalsIgnoreCase);
    }
    private String spriteSet = "";

    /** Maximum HP before any stat points, from the profile, the pack or the roster. */
    public int getBaseHitPoints()
    {
        var profile = com.group_finity.mascot.BattleProfile.forSet(spriteSet);
        return Math.max(1, profile.number("HP", base("HP", hitPoints)));
    }

    /** Maximum HP with the profile's default stat points. */
    public int getHitPoints()
    {
        return Math.max(1, getBaseHitPoints() + getTrainingDefaults().get(0));
    }

    /** The profile's default stat points (its HPChange, AttackChange and so on): HP, Attack, Defense, Sp. Atk, Sp. Def, Speed. */
    public List<Integer> getTrainingDefaults()
    {
        var profile = com.group_finity.mascot.BattleProfile.forSet(spriteSet);
        var points = new ArrayList<Integer>();
        for (String stat : new String[] { "HP", "Attack", "Defense", "SpecialAttack", "SpecialDefense", "Speed" })
            points.add(profile.number(stat + "Change", 0));
        return List.copyOf(points);
    }

    /** A stat before the profile: the pack's own value, else the roster's, else the default. */
    private int base(String stat, int value)
    {
        if (declared.contains(stat)) return value;
        var listed = BattleData.roster().find(spriteSet);
        int fromRoster = listed == null ? -1 : listed.stat(stat);
        return fromRoster > 0 ? fromRoster : value;
    }

    /** Behavior that plays when a forced action or beam takes the last hit point, or empty to remove at once. */
    public String getFaintBehavior() { return faintBehavior; }

    /**
     * Battle stats from the pack root. A pack with no Type gets one from the average colour of its
     * shime1.png, read once and kept.
     */
    public BattleMath.Stats getBattleStats()
    {
        BattleMath.Stats stats = battleStats;
        if (stats == null)
        {
            String type = declaredType;
            String second = secondaryType;
            var listed = BattleData.roster().find(spriteSet);
            if (type.isEmpty() && listed != null)
            {
                type = listed.type();
                if (second.isBlank()) second = listed.secondaryType();
            }
            if (type.isEmpty())
            {
                try
                {
                    var sprite = javax.imageio.ImageIO.read(java.nio.file.Paths.get("img", spriteSet, "shime1.png").toFile());
                    type = BattleMath.typeFromColor(sprite == null ? -1 : ImagePairLoader.averageLightRgb(sprite));
                }
                catch (java.io.IOException | RuntimeException e)
                {
                    type = BattleMath.DEFAULT_TYPE;
                }
            }
            var profile = com.group_finity.mascot.BattleProfile.forSet(spriteSet);
            String ownType = profile.get("Type");
            if (ownType != null && !ownType.isEmpty()) type = ownType;
            if (profile.get("SecondType") != null) second = profile.get("SecondType");
            var names = getBattleAbilities();
            battleStats = stats = new BattleMath.Stats(changed(profile, "Attack", base("Attack", attack)),
                changed(profile, "Defense", base("Defense", defense)), type,
                changed(profile, "SpecialAttack", base("SpecialAttack", specialAttack)),
                changed(profile, "SpecialDefense", base("SpecialDefense", specialDefense)),
                changed(profile, "Speed", base("Speed", speed)), second, names.isEmpty() ? "" : names.get(0));
        }
        return stats;
    }

    private static int changed(com.group_finity.mascot.BattleProfile profile, String stat, int base)
    {
        return profile.number(stat, base);
    }

    private static void addBattleName(java.util.Set<String> names, Entry entry)
    {
        String name = entry.getAttribute("Name");
        if (name != null && !name.isBlank()) names.add(name.trim());
    }

    private static int stat(String text, int fallback, String name, String imageSet)
    {
        if (text == null || text.isBlank()) return fallback;
        try
        {
            return Integer.parseInt(text.trim());
        }
        catch (NumberFormatException e)
        {
            log.log(Level.WARNING, "Invalid {0} on {1}; expected a whole number", new Object[] { name, imageSet });
            return fallback;
        }
    }
    private final ScaleRenderPolicy scaleRenderPolicy = new ScaleRenderPolicy( );
    private boolean itemMascot;

    public boolean isItemMascot() { return itemMascot; }

    /** Pack default; explicit user settings are resolved when a mascot selects this configuration. */
    public boolean isScaleRenderExact( )
    {
        return scaleRenderPolicy.isExact( );
    }

    private com.group_finity.mascot.shop.LegacyPack legacyPack;
    public com.group_finity.mascot.shop.LegacyPack legacyPack() { return legacyPack; }

    public void load( final Entry configurationNode, final String imageSet ) throws IOException, ConfigurationException
    {
        log.log( Level.INFO, "Start Reading Configuration File..." );
        
        String level = configurationNode.getAttribute("LegacyLevel");
        if (level != null && legacyPack == null)
            legacyPack = new com.group_finity.mascot.shop.LegacyPack(
                java.nio.file.Path.of("img", imageSet, "conf", "animation.json"), Integer.parseInt(level));

        // Actions, behaviors and information are loaded into the same configuration.
        // An omitted root attribute must not erase an earlier explicit setting.
        scaleRenderPolicy.read( configurationNode );

        // prepare schema
        ResourceBundle.Control utf8Control = new Utf8ResourceBundleControl( false );
        Locale locale;

        // check for Japanese XML tag and adapt locale accordingly
        if( configurationNode.hasChild( "\u52D5\u4F5C\u30EA\u30B9\u30C8" ) ||
            configurationNode.hasChild( "\u884C\u52D5\u30EA\u30B9\u30C8" ) )
        {
            log.log( Level.INFO, "Using ja-JP schema" );
            locale = Locale.forLanguageTag( "ja-JP" );
        }
        else
        {
            log.log( Level.INFO, "Using en-US schema" );
            locale = Locale.forLanguageTag( "en-US" );
        }
        
        schema = new SchemaBundle( ResourceBundle.getBundle( "schema", locale, utf8Control ) );
        String item = configurationNode.getAttribute(schema.getString("ItemMascot"));
        if (item != null) itemMascot = Boolean.parseBoolean(item.trim());
        final String hp = configurationNode.getAttribute( schema.getString( "HP" ) );
        if (hp != null)
        {
            try
            {
                final int value = Integer.parseInt(hp.trim());
                if (value < 1) throw new NumberFormatException("HP must be positive");
                hitPoints = value;
                declared.add("HP");
            }
            catch (NumberFormatException e)
            {
                log.log(Level.WARNING, "Invalid HP on {0}; expected a positive integer", imageSet);
            }
        }
        
        final String faint = configurationNode.getAttribute( schema.getString( "FaintBehavior" ) );
        if( faint != null ) faintBehavior = faint.trim( );
        final String atk = configurationNode.getAttribute( schema.getString( "Attack" ) );
        if( atk != null ) { attack = stat( atk, attack, "Attack", imageSet ); declared.add( "Attack" ); }
        final String def = configurationNode.getAttribute( schema.getString( "Defense" ) );
        if( def != null ) { defense = stat( def, defense, "Defense", imageSet ); declared.add( "Defense" ); }
        final String type = configurationNode.getAttribute( schema.getString( "Type" ) );
        if( type != null ) declaredType = type.trim( );
        speed = stat(configurationNode.getAttribute("Speed"), speed, "Speed", imageSet);
        specialAttack = stat(configurationNode.getAttribute("SpecialAttack"), attack, "SpecialAttack", imageSet);
        specialDefense = stat(configurationNode.getAttribute("SpecialDefense"), defense, "SpecialDefense", imageSet);
        for (String name : new String[] { "Speed", "SpecialAttack", "SpecialDefense" })
        {
            String set = configurationNode.getAttribute(name);
            if (set != null && !set.isBlank()) declared.add(name);
        }
        String type2 = configurationNode.getAttribute("SecondaryType");
        if (type2 != null) secondaryType = type2;
        String declaredAbility = configurationNode.getAttribute("Ability");
        if (declaredAbility != null && !declaredAbility.isBlank()) abilities.add(declaredAbility.trim());
        for (Entry list : configurationNode.selectChildren("Abilities"))
            for (Entry entry : list.selectChildren("Ability")) addBattleName(abilities, entry);
        ability = abilities.isEmpty() ? "" : abilities.iterator().next();
        for (Entry list : configurationNode.selectChildren("Moveset"))
        {
            restrictedMoves = true;
            for (Entry entry : list.selectChildren("Move")) addBattleName(learnableMoves, entry);
        }
        for (Entry list : configurationNode.selectChildren("PersonalMoves"))
            for (Entry entry : list.selectChildren("Move"))
            {
                String name = entry.getAttribute("Name");
                String behavior = entry.getAttribute("Behavior");
                if (name != null && !name.isBlank() && behavior != null && !behavior.isBlank())
                {
                    personalMoves.put(name.trim(), behavior.trim());
                    String like = entry.getAttribute("Like");
                    if (like != null && !like.isBlank()) personalLikes.put(name.trim(), like.trim());
                }
            }

        for (Entry list : configurationNode.selectChildren("MoveAnimations"))
            for (String style : new String[] { "Orb", "Contact", "Beam", "Area", "Self", "Hurt" })
            {
                String behavior = list.getAttribute(style);
                if (behavior != null && !behavior.isBlank()) moveAnimations.put(style.toLowerCase(java.util.Locale.ROOT), behavior.trim());
            }

        // Not cleared: a pack's actions.xml and behaviors.xml are loaded one after the other into this configuration.
        for (Entry entry : configurationNode.selectChildren("MoveOrigin"))
        {
            String x = entry.getAttribute("X"), y = entry.getAttribute("Y");
            if (x != null && y != null) moveOrigins.add(new Origin(entry.getAttribute("Condition"), x, y));
        }

        battleStats = null;
        spriteSet = imageSet;

        for( Entry constant : configurationNode.selectChildren( schema.getString( "Constant" ) ) )
        {
            getConstants( ).put( constant.getAttribute( schema.getString( "Name" ) ),
                                 constant.getAttribute( schema.getString( "Value" ) ) );
        }

        for( final Entry list : configurationNode.selectChildren( schema.getString( "ActionList" ) ) )
        {
            for( final Entry tmpl : list.selectChildren( schema.getString( "AnimationTemplate" ) ) )
            {
                final String tmplName = tmpl.getAttribute( schema.getString( "Name" ) );
                if( tmplName != null )
                    animationTemplates.put( tmplName,
                        tmpl.selectChildren( schema.getString( "Pose" ) ) );
            }
        }

        for( final Entry list : configurationNode.selectChildren( schema.getString( "ActionList" ) ) )
        {
            log.log( Level.INFO, "Action List..." );

            for( final Entry node : list.selectChildren( schema.getString( "Action" ) ) )
            {
                final ActionBuilder action = new ActionBuilder( this, node, imageSet );

                if( getActionBuilders( ).containsKey( action.getName( ) ) )
                {
                    // Per-image-set actions override global ones — skip duplicates silently
                    // rather than throwing, so additive loading works correctly.
                    log.log( Level.INFO, "Action already defined, overriding: " + action.getName( ) );
                }

                getActionBuilders( ).put( action.getName( ), action );
            }
        }

        for( final Entry list : configurationNode.selectChildren( schema.getString( "BehaviourList" ) ) )
        {
            log.log( Level.INFO, "Behavior List..." );

            loadBehaviors( list, new ArrayList<String>( ) );
        }

        for( final Entry list : configurationNode.selectChildren( schema.getString( "TransitionList" ) ) )
        {
            log.log( Level.INFO, "Transition List..." );

            loadTransitions( list, imageSet );
        }

        for( final Entry list : configurationNode.selectChildren( schema.getString( "Information" ) ) )
        {
            log.log( Level.INFO, "Information List..." );
            
            loadInformation( list );
        }

        log.log( Level.INFO, "Configuration loaded successfully" );
    }

	private void loadBehaviors( final Entry list, final List<String> conditions )
        {
            for( final Entry node : list.getChildren( ) )
            {
                if( node.getName( ).equals( schema.getString( "Condition" ) ) )
                {
                    final List<String> newConditions = new ArrayList<String>( conditions );
                    newConditions.add( node.getAttribute( schema.getString( "Condition" ) ) );

                    loadBehaviors(node, newConditions);
                }
                else if( node.getName( ).equals( schema.getString( "Behaviour" ) ) )
                {
                    final BehaviorBuilder behavior = new BehaviorBuilder( this, node, conditions );
                    this.getBehaviorBuilders( ).put( behavior.getName( ), behavior );
                }
            }
	}

    /**
     * Parses a {@code <TransitionList>} of {@code <Transition>} elements. Each transition
     * names a set of {@code Before} behaviors and {@code After} behaviors (comma-separated);
     * when the mascot naturally moves from a Before behavior into an After behavior, a short
     * tween behavior is inserted first (see {@link #maybeTransition}). The tween's frames come
     * either from inline {@code <Animation>} children (built as an Animate action) or from a
     * named {@code Action="..."}. {@code Bidirectional="true"} also matches the reverse direction.
     */
    private void loadTransitions( final Entry list, final String imageSet ) throws ConfigurationException
    {
        for( final Entry node : list.selectChildren( schema.getString( "Transition" ) ) )
        {
            final String beforeRaw = node.getAttribute( schema.getString( "Before" ) );
            final String afterRaw  = node.getAttribute( schema.getString( "After" ) );
            if( beforeRaw == null || afterRaw == null )
            {
                log.log( Level.WARNING, "Transition missing Before/After attribute — skipping" );
                continue;
            }

            final Set<String> before = splitNames( beforeRaw );
            final Set<String> after  = splitNames( afterRaw );
            final boolean bidirectional = Boolean.parseBoolean( node.getAttribute( schema.getString( "Bidirectional" ) ) );
            final String actionName = node.getAttribute( schema.getString( "Action" ) );

            List<AnimationBuilder> animationBuilders = null;
            Map<String, String> params = null;

            if( actionName == null )
            {
                animationBuilders = new ArrayList<AnimationBuilder>( );
                for( final Entry anim : node.selectChildren( schema.getString( "Animation" ) ) )
                    animationBuilders.add( new AnimationBuilder( schema, anim, imageSet, animationTemplates ) );

                if( animationBuilders.isEmpty( ) )
                {
                    log.log( Level.WARNING, "Transition {0} -> {1} has neither Action nor Animation — skipping",
                             new Object[ ] { beforeRaw, afterRaw } );
                    continue;
                }

                // Remaining attributes become Animate params (BorderType, Draggable, Condition, etc.).
                params = new LinkedHashMap<String, String>( node.getAttributes( ) );
                params.remove( schema.getString( "Before" ) );
                params.remove( schema.getString( "After" ) );
                params.remove( schema.getString( "Bidirectional" ) );
            }

            transitions.add( new TransitionEntry( before, after, bidirectional, actionName, animationBuilders, params ) );
            log.log( Level.INFO, "Loaded transition {0} -> {1}{2}",
                     new Object[ ] { beforeRaw, afterRaw, bidirectional ? " (bidirectional)" : "" } );
        }
    }

    private Set<String> splitNames( final String raw )
    {
        final Set<String> set = new LinkedHashSet<String>( );
        for( final String s : raw.split( "," ) )
        {
            final String trimmed = s.trim( );
            if( !trimmed.isEmpty( ) )
                set.add( trimmed );
        }
        return set;
    }

    /**
     * If a registered transition matches the move from {@code previousName} into
     * {@code nextName}, returns a {@link TransitionBehavior} that plays the tween and then
     * advances to {@code nextName}. Returns null when nothing matches (or building the tween
     * fails), so the caller falls back to the directly-chosen behavior.
     */
    private Behavior maybeTransition( final String previousName, final String nextName, final Mascot mascot )
    {
        if( transitions.isEmpty( ) || previousName == null || nextName == null )
            return null;

        for( final TransitionEntry t : transitions )
        {
            if( t.matches( previousName, nextName ) )
            {
                try
                {
                    return buildTransitionBehavior( t, nextName );
                }
                catch( final BehaviorInstantiationException e )
                {
                    log.log( Level.WARNING, "Failed to build transition " + previousName + " -> " + nextName
                                          + "; using direct behavior instead", e );
                    return null;
                }
            }
        }
        return null;
    }

    private Behavior buildTransitionBehavior( final TransitionEntry t, final String targetName )
        throws BehaviorInstantiationException
    {
        try
        {
            return new TransitionBehavior( targetName, buildTweenAction( t ), this, targetName );
        }
        catch( final Exception e )
        {
            throw new BehaviorInstantiationException( "Failed to build transition to " + targetName, e );
        }
    }

    /**
     * Action-boundary counterpart to {@link #maybeTransition}: if a registered transition matches
     * the step from action {@code previousName} into action {@code nextName} (as named by their
     * {@code <ActionReference>}s inside a Sequence), returns the tween Action to splice between
     * them; otherwise null. Called by {@link ActionBuilder} when building a Sequence's children, so
     * one {@code <TransitionList>} drives both behavior-level and action-level (intra-sequence) tweens.
     */
    Action buildActionTween( final String previousName, final String nextName )
    {
        if( transitions.isEmpty( ) || previousName == null || nextName == null )
            return null;

        for( final TransitionEntry t : transitions )
        {
            if( t.matches( previousName, nextName ) )
            {
                try
                {
                    return buildTweenAction( t );
                }
                catch( final Exception e )
                {
                    log.log( Level.WARNING, "Failed to build action tween " + previousName + " -> " + nextName
                                          + "; leaving sequence unchanged", e );
                    return null;
                }
            }
        }
        return null;
    }

    /** Builds the tween's Action from a transition rule (named Action, or inline Animate). */
    private Action buildTweenAction( final TransitionEntry t ) throws Exception
    {
        if( t.actionName != null )
            return buildAction( t.actionName, new HashMap<String, String>( ) );

        final List<Animation> animations = new ArrayList<Animation>( );
        for( final AnimationBuilder ab : t.animationBuilders )
            animations.add( ab.buildAnimation( ) );

        final VariableMap variables = new VariableMap( );
        for( final Map.Entry<String, String> param : t.params.entrySet( ) )
            variables.put( param.getKey( ), Variable.parse( param.getValue( ) ) );

        return new Animate( schema, animations, variables );
    }

    /** A single before/after transition rule plus the tween it plays. */
    private static final class TransitionEntry
    {
        private final Set<String> before;
        private final Set<String> after;
        private final boolean bidirectional;
        private final String actionName;                       // null -> use inline animations
        private final List<AnimationBuilder> animationBuilders; // used when actionName == null
        private final Map<String, String> params;              // inline Animate params

        TransitionEntry( final Set<String> before, final Set<String> after, final boolean bidirectional,
                         final String actionName, final List<AnimationBuilder> animationBuilders,
                         final Map<String, String> params )
        {
            this.before = before;
            this.after = after;
            this.bidirectional = bidirectional;
            this.actionName = actionName;
            this.animationBuilders = animationBuilders;
            this.params = params;
        }

        boolean matches( final String previousName, final String nextName )
        {
            if( before.contains( previousName ) && after.contains( nextName ) )
                return true;
            return bidirectional && after.contains( previousName ) && before.contains( nextName );
        }
    }

	public Action buildAction(final String name, final Map<String, String> params) throws ActionInstantiationException {

		applyPersonalLikes();
		final ActionBuilder factory = this.actionBuilders.get(name);
		if (factory == null) {
			throw new ActionInstantiationException( Main.getInstance( ).getLanguageBundle( ).getString( "NoCorrespondingActionFoundErrorMessage" ) + ": " + name);
		}

		return factory.buildAction( params );
	}
        
    private void loadInformation( final Entry list )
    {
        for( final Entry node : list.getChildren( ) )
        {
            if( node.getName( ).equals( schema.getString( "Name" ) ) ||
                node.getName( ).equals( schema.getString( "PreviewImage" ) ) ||
                node.getName( ).equals( schema.getString( "SplashImage" ) ) ||
                node.getName( ).equals( schema.getString( "Personality" ) ) ||
                node.getName( ).equals( schema.getString( "VoiceTrigger" ) ) ||
                node.getName( ).equals( schema.getString( "SpeechRule" ) ) ||
                node.getName( ).equals( schema.getString( "ThirdPersonRewrite" ) ) ||
                node.getName( ).equals( schema.getString( "ConsoleReadout" ) ) ||
                node.getName( ).equals( schema.getString( "PersonalityBrief" ) ) )
            {
                information.put( node.getName( ), node.getText( ) );
            }
            else if( node.getName().equals(schema.containsKey("AttackCrests")
                ? schema.getString("AttackCrests") : "AttackCrests") )
            {
                attackCrests = java.util.Arrays.stream(node.getText().split(","))
                    .map(String::strip).filter(name -> !name.isEmpty()).distinct().toList();
            }
            else if( node.getName( ).equals( schema.getString( "SplashImages" ) ) )
            {
                // Multipage splash: <SplashImages><SplashImage>a.png</SplashImage>...</SplashImages>.
                // Stored as newline-joined filenames (see SPLASH_PAGE_SEPARATOR) so the String-valued information map stays as is.
                final StringBuilder pages = new StringBuilder( );
                for( final Entry imageNode : node.getChildren( ) )
                {
                    if( imageNode.getName( ).equals( schema.getString( "SplashImage" ) ) && imageNode.getText( ) != null && !imageNode.getText( ).trim( ).isEmpty( ) )
                    {
                        if( pages.length( ) > 0 ) pages.append( SPLASH_PAGE_SEPARATOR );
                        pages.append( imageNode.getText( ).trim( ) );
                    }
                }
                if( pages.length( ) > 0 )
                    information.put( node.getName( ), pages.toString( ) );
            }
            else if( node.getName( ).equals( schema.getString( "Artist" ) ) ||
                     node.getName( ).equals( schema.getString( "Scripter" ) ) || 
                     node.getName( ).equals( schema.getString( "Commissioner" ) ) ||
                     node.getName( ).equals( schema.getString( "Support" ) ) )
            {
                String nameText = node.getAttribute( schema.getString( "Name" ) ) != null ? node.getAttribute( schema.getString( "Name" ) ) : null;
                String linkText = node.getAttribute( schema.getString( "URL" ) ) != null ? node.getAttribute( schema.getString( "URL" ) ) : null;
                
                if( nameText != null )
                {
                    information.put( node.getName( ) + schema.getString( "Name" ), nameText );
                    if( linkText != null )
                        information.put( node.getName( ) + schema.getString( "URL" ), linkText );
                }
            }
        }
    }

	public void validate() throws ConfigurationException{

		for(final ActionBuilder builder : getActionBuilders().values()) {
			builder.validate();
		}
		for(final BehaviorBuilder builder : getBehaviorBuilders().values()) {
			builder.validate();
		}
	}

    /**
     * Returns true if the behavior is allowed to run when the mascot is in manualOnly mode.
     * Allowed set: Fall, Dragged, Thrown, behaviors containing "Stand" or "GrabWall",
     * and transition/utility behaviors used as successors of hotkey actions
     * (DashBrake, Move* variants, etc.).
     */
    private boolean isManualOnlyAllowed( final String behaviorName )
    {
        String n = behaviorName.toLowerCase( );
        return n.equals( schema.getString( UserBehavior.BEHAVIOURNAME_FALL    ).toLowerCase( ) )
            || n.equals( schema.getString( UserBehavior.BEHAVIOURNAME_DRAGGED ).toLowerCase( ) )
            || n.equals( schema.getString( UserBehavior.BEHAVIOURNAME_THROWN  ).toLowerCase( ) )
            || n.contains( "stand" )
            || n.contains( "grabwall" )
            || n.contains( "wall" )
            || n.contains( "ceiling" )
            || n.contains( "fall" )
            || n.contains( "slide" )
            || n.contains( "dashbrake" )
            || n.contains( "dash" )
            || n.contains( "moveleft" )
            || n.contains( "moveright" );
    }

    public Behavior buildNextBehavior( final String previousName, final Mascot mascot ) throws BehaviorInstantiationException
    {
        // A made-up behavior has no pack entry: carry on as if from a fresh start.
        final boolean invented = previousName != null
            && previousName.startsWith( com.group_finity.mascot.invent.Inventor.PREFIX );
        if( invented ) return buildNextBehavior( null, mascot );
        if (legacyPack != null) {
            if (previousName == null) return buildBehavior(com.group_finity.mascot.shop.LegacyPack.name(legacyPack.initial));
            if (mascot.getBehavior() instanceof UserBehavior user &&
                user.getAction() instanceof com.group_finity.mascot.action.LegacyMotion motion &&
                motion.nextName() != null && hasBehavior(motion.nextName()))
                return buildBehavior(motion.nextName());
        }
        if (previousName != null)
        {
            Behavior transformReturn = mascot.buildTransformReturn(true);
            if (transformReturn != null) return transformReturn;
        }
        final VariableMap context = new VariableMap( );
        context.putAll( getConstants( ) ); // put first so they can't override mascot
        context.put( "mascot", mascot );
        context.put( "scaling", Double.parseDouble( Main.getInstance( ).getProperties( ).getProperty( "Scaling", "1.0" ) ) );

        final List<BehaviorBuilder> candidates = new ArrayList<BehaviorBuilder>( );
        long totalFrequency = 0;

        // In ManualOnly mode, skip the global random pool entirely — the mascot should
        // only follow explicitly defined NextBehaviorList entries.  The global pool is
        // still used in normal mode.
        if( !mascot.isManualOnly( ) )
        {
            for( final BehaviorBuilder behaviorFactory : this.getBehaviorBuilders( ).values( ) )
            {
                try
                {
                    if( behaviorFactory.isEffective( context ) && isBehaviorEnabled( behaviorFactory, mascot )
                        && canStartBehavior(behaviorFactory, mascot) )
                    {
                        candidates.add( behaviorFactory );
                        totalFrequency += behaviorFactory.getFrequency( );
                    }
                }
                catch( final VariableException e )
                {
                    log.log( Level.WARNING, "An error occurred calculating the frequency of the action", e );
                }
            }
        }

        if( previousName != null )
        {
            final BehaviorBuilder previousBehaviorFactory = this.getBehaviorBuilders( ).get( previousName );
            if( previousBehaviorFactory == null )
            {
                // previousName not in this config (e.g. synthetic hold-loop behavior) —
                // return null so the mascot disposes cleanly (e.g. after SelfDestruct).
                return null;
            }
            else if( !previousBehaviorFactory.isNextAdditive( ) )
            {
                totalFrequency = 0;
                candidates.clear( );
            }
            for( final BehaviorBuilder behaviorFactory : previousBehaviorFactory.getNextBehaviorBuilders( ) )
            {
                try
                {
                    if( behaviorFactory.isEffective( context ) && isBehaviorEnabled( behaviorFactory, mascot )
                        && canStartBehavior(behaviorFactory, mascot) )
                    {
                        candidates.add( behaviorFactory );
                        totalFrequency += behaviorFactory.getFrequency( );
                    }
                }
                catch( final VariableException e )
                {
                    log.log( Level.WARNING, "An error occurred calculating the frequency of the behavior", e );
                }
            }
        }

        // In ManualOnly mode with no NextBehaviorList candidates, fall back to StandUp
        // so the mascot waits for input rather than teleporting to the top of the screen.
        if( mascot.isManualOnly( ) && totalFrequency == 0 )
        {
            // Try common stand behavior names
            for( String standName : new String[]{ "StandUp", "Stand", "Idle" } )
            {
                if( getBehaviorBuilders( ).containsKey( standName ) )
                    return getBehaviorBuilders( ).get( standName ).buildBehavior( );
            }
            // No stand behavior found — return null and let the mascot idle in place
            return null;
        }

        if( totalFrequency == 0 )
        {
            if( previousName != null )
            {
                var environment = mascot.getEnvironment();
                Point anchor = mascot.getAnchor();
                var screen = environment.isMultiscreen() ? environment.getScreen() : environment.getWorkArea();
                // A ground-only behavior can finish after a moving surface has left.
                // Start the pack's Fall here instead of using the fresh-spawn position.
                if( anchor.y >= screen.getTop() && anchor.y < screen.getBottom()
                    && screen.horizontalExit(mascot.getBounds(), anchor) == 0
                    && !environment.getFloor().isOn(anchor) && !environment.getWall().isOn(anchor) )
                    return buildBehavior( schema.getString( UserBehavior.BEHAVIOURNAME_FALL ) );
            }
            mascot.resetAboveScreen();
            return buildBehavior( schema.getString( UserBehavior.BEHAVIOURNAME_FALL ) );
        }

        double random = Math.random( ) * totalFrequency;

        for( final BehaviorBuilder behaviorFactory : candidates )
        {
            random -= behaviorFactory.getFrequency( );
            if( random < 0 )
            {
                final Behavior transition = maybeTransition( previousName, behaviorFactory.getName( ), mascot );
                if( transition != null )
                    return transition;
                return behaviorFactory.buildBehavior( );
            }
        }

        return null;
    }

    /** Enter at an explicit point using the pack's Fall behavior. The caller owns placement. */
    public Behavior buildArrivalBehavior(Mascot mascot) throws BehaviorInstantiationException {
        String fall = schema.getString(UserBehavior.BEHAVIOURNAME_FALL);
        if (hasBehavior(fall)) return buildBehavior(fall);
        return buildNextBehavior(null, mascot);
    }

    public Behavior buildBehavior( final String name, final Mascot mascot ) throws BehaviorInstantiationException
    {
        // A restored save can name an invention that no longer exists.
        if( name != null && name.startsWith( com.group_finity.mascot.invent.Inventor.PREFIX ) )
            return buildBehavior( schema.getString( UserBehavior.BEHAVIOURNAME_FALL ) );
        if( behaviorBuilders.containsKey( name ) )
        {
            if( isBehaviorEnabled( name, mascot ) )
            {
                return getBehaviorBuilders( ).get( name ).buildBehavior( );
            }
            else
            {
                final java.awt.Point recovery = mascot.getSavedAnchor( );
                if( recovery != null )
                {
                    mascot.setAnchor( new java.awt.Point( recovery.x, recovery.y ) );
                    final String savedBehavior = mascot.getSavedBehaviorName( );
                    if( savedBehavior != null && behaviorBuilders.containsKey( savedBehavior ) )
                        return buildBehavior( savedBehavior );
                }
                else mascot.resetAboveScreen();
                return buildBehavior( schema.getString( UserBehavior.BEHAVIOURNAME_FALL ) );
            }
        }
        else
            throw new BehaviorInstantiationException( Main.getInstance( ).getLanguageBundle( ).getString( "NoBehaviourFoundErrorMessage" ) + " (" + name + ")" );
    }

    public Behavior buildBehavior( final String name ) throws BehaviorInstantiationException
    {
        if( behaviorBuilders.containsKey( name ) )
            return getBehaviorBuilders( ).get( name ).buildBehavior( );
        else
            throw new BehaviorInstantiationException( Main.getInstance( ).getLanguageBundle( ).getString( "NoBehaviourFoundErrorMessage" ) + " (" + name + ")" );
    }
    
    public boolean hasBehavior( final String name )
    {
        return behaviorBuilders.containsKey( name );
    }

    private boolean canStartBehavior(BehaviorBuilder builder, Mascot mascot)
    {
        ActionBuilder action = getActionBuilderFor(builder.actionName());
        return action == null || !action.requiresMovableWindow()
            || !mascot.getEnvironment().hasSyntheticTarget();
    }

    public boolean canStartBehavior(String name, Mascot mascot)
    {
        BehaviorBuilder builder = behaviorBuilders.get(name);
        return builder != null && canStartBehavior(builder, mascot);
    }

    public boolean isBehaviorEnabled( final BehaviorBuilder builder, final Mascot mascot )
    {
        if( builder.isToggleable( ) )
        {
            // Check per-mascot disabled list first
            String perMascotRaw = Main.getInstance( ).getProperties( ).getProperty( "DisabledBehaviours.mascot" + mascot.getId( ), null );
            String raw = perMascotRaw != null ? perMascotRaw
                : Main.getInstance( ).getProperties( ).getProperty( "DisabledBehaviours.imageset." + mascot.getImageSet( ), "" );
            for( String behaviour : raw.split( "/" ) )
            {
                if( behaviour.equals( builder.getName( ) ) )
                    return false;
            }
        }
        return true;
    }
    
    public boolean isBehaviorEnabled( final String name, final Mascot mascot )
    {
        if( behaviorBuilders.containsKey( name ) )
            return isBehaviorEnabled( getBehaviorBuilders( ).get( name ), mascot );
        else
            return false;
    }
    
    public boolean isBehaviorHidden( final String name )
    {
        if( behaviorBuilders.containsKey( name ) )
            return getBehaviorBuilders( ).get( name ).isHidden( );
        else
            return false;
    }
    
    public boolean isBehaviorToggleable( final String name )
    {
        if( behaviorBuilders.containsKey( name ) )
            return getBehaviorBuilders( ).get( name ).isToggleable( );
        else
            return false;
    }

    public boolean isBehaviorClearTintOnDisable( final String name )
    {
        if( behaviorBuilders.containsKey( name ) )
            return getBehaviorBuilders( ).get( name ).isClearTintOnDisable( );
        else
            return false;
    }
    
    private Map<String, String> getConstants( )
    {
        return constants;
    }

    public Map<String, ActionBuilder> getActionBuilders( )
    {
        return actionBuilders;
    }

    /** Returns the ActionBuilder for the named action, or null if not found. */
    public ActionBuilder getActionBuilderFor( final String name )
    {
        return actionBuilders.get( name );
    }

    public Map<String, BehaviorBuilder> getBehaviorBuilders( )
    {
        return behaviorBuilders;
    }

    public java.util.Set<String> getBehaviorNames( )
    {
        return behaviorBuilders.keySet( );
    }

    public Map<String, java.util.List<Entry>> getAnimationTemplates()
    {
        return animationTemplates;
    }

    public boolean containsInformationKey( String key )
    {
        return information.containsKey( key );
    }

    public String getInformation( String key )
    {
        return information.get( key );
    }
        
    public java.util.ResourceBundle getSchema( )
    {
        return schema;
    }
}

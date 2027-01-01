package com.group_finity.mascot;

import com.group_finity.mascot.assistant.WindowControl;
import com.group_finity.mascot.environment.WindowActionTarget;
import static com.group_finity.mascot.assistant.AssistantShared.ollamaClient;
import static com.group_finity.mascot.assistant.AssistantShared.audioBuffer;
import static com.group_finity.mascot.assistant.AssistantShared.lastAudioTranscriptText;
import static com.group_finity.mascot.assistant.AssistantShared.DEFAULT_VISION_MODEL;
import static com.group_finity.mascot.assistant.AssistantShared.QUICK_REACTION_STYLE_RULES;
import static com.group_finity.mascot.assistant.AssistantShared.situationContext;
import static com.group_finity.mascot.assistant.AssistantShared.isKnownImageSet;
import static com.group_finity.mascot.assistant.ReactionCooldowns.GLOBAL_SPONTANEOUS_COOLDOWN_MS;
import static com.group_finity.mascot.assistant.ReactionCooldowns.GLOBAL_AUDIO_COOLDOWN_MS;
import static com.group_finity.mascot.assistant.ReactionCooldowns.GLOBAL_VISION_COOLDOWN_MS;
import static com.group_finity.mascot.assistant.ReactionCooldowns.GLOBAL_USER_SPEECH_COOLDOWN_MS;
import static com.group_finity.mascot.assistant.ReactionCooldowns.globalSpontaneousLastFiredMs;
import static com.group_finity.mascot.assistant.ReactionCooldowns.globalAudioLastFiredMs;
import static com.group_finity.mascot.assistant.ReactionCooldowns.globalVisionLastFiredMs;
import static com.group_finity.mascot.assistant.ReactionCooldowns.globalUserSpeechLastFiredMs;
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
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.sound.sampled.Clip;

import com.group_finity.mascot.action.Dragged;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.MascotEnvironment;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.image.ImagePairs;
import com.group_finity.mascot.image.DynamicFace;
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
 * Mascot object.
 *
 * The mascot represents the long-term, complex behavior and (@link Behavior),
 * Represents a short-term movements in the monotonous work with (@link Action).
 *
 * The mascot they have an internal timer, at a constant interval to call (@link Action).
 * (@link Action) is (@link #animate (Point, MascotImage, boolean)) method or by calling
 * To animate the mascot.
 *
 * (@link Action) or exits, the other at a certain time is called (@link Behavior), the next move to (@link Action).
 *
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public class Mascot implements com.group_finity.mascot.assistant.AssistantHost
{
    private static final long serialVersionUID = 1L;

    private static final Logger log = Logger.getLogger( Mascot.class.getName( ) );

    private static AtomicInteger lastId = new AtomicInteger( );

    final int id;

    String imageSet = "";
    private final MascotHealth health;
    final Knockback knockback = new Knockback();
    public int getKnockbackPercent() { return knockback.percent(); }

    /** Re-enter through the same top edge as the pack's out-of-bounds fallback. */
    public void resetAboveScreen() {
        var area = environment.isMultiscreen() ? environment.getScreen() : environment.getWorkArea();
        setAnchor(new Point(area.getLeft() + (int) (Math.random() * area.getWidth()), area.getTop() - 256));
        knockback.reset();
    }
    /** Longest a fainting mascot may play its pack's faint behavior before it is removed anyway. */
    private static final int FAINT_MAX_TICKS = 750;
    private volatile boolean fainted;
    private static final long MOVE_FAINT_NS = java.util.concurrent.TimeUnit.MINUTES.toNanos(1);
    private volatile long moveFaintUntil;
    private volatile boolean wakeFromMoveFaint;
    private boolean swallowFaintRelease, moveFaintPainted;
    private Behavior faintBehavior;
    private int faintTicks;
    /**
     * A window that displays the mascot.
     */
    private final TranslucentWindow window = NativeFactory.getInstance( ).newTransparentWindow( );

    /**
     * Managers are managing the mascot.
     */
    private Manager manager = null;

    /**
     * Mascot ground coordinates.
     * Or feet, for example, when part of the hand is hanging.
     */
    private Point anchor = new Point( 0, 0 );

    /**
     * Last known good on-screen anchor position. Updated every tick after a
     * successful behavior step while the mascot is within screen bounds.
     * Used as the recovery position instead of a random off-screen drop when
     * the engine would otherwise teleport the mascot to a random location.
     */
    private Point savedAnchor = null;

    /**
     * Behavior name recorded at the same time as savedAnchor, so recovery
     * can restart the correct behavior rather than defaulting to Fall.
     */
    private String savedBehaviorName = null;

    /**
     * Image to display.
     */
    private MascotImage image = null;

    // Face shape and LED color are independent per mascot. The body animation
    // remains authoritative; clones can have distinct faces and sensor colors.
    enum FaceColorSource { BLUE, CPU_TEMP, CPU_LOAD, RAM_LOAD, GPU_LOAD }
    private record TransformRequest(String source, Behavior behavior, String form) { }
    private final java.util.concurrent.atomic.AtomicReference<TransformRequest> requestedTransform =
        new java.util.concurrent.atomic.AtomicReference<>();
    private volatile String transformOrigin;
    private volatile String battleImageSet;
    private long transformReturnAfter;
    private com.group_finity.mascot.image.FaceControl.Defaults faceDefaults=com.group_finity.mascot.image.FaceControl.DEFAULTS;
    // Null follows the pack's authored default. This is per mascot, not per set.
    private volatile String faceTrackingOverride;
    private volatile com.group_finity.mascot.image.FaceReactionEngine faceReactionEngine;
    private String faceReactionExpression;
    // Last face policy resolved by apply(); debug UI does not re-evaluate action scripts.
    private String lastDebugFaceExpression;
    private String lastDebugFaceTrigger;
    // The palette step actually selected for the last rendered LED face.
    private volatile int lastRenderedFaceColorStep;
    public int getLastRenderedFaceColorStep() { return lastRenderedFaceColorStep; }
    private volatile java.awt.Color lastRenderedFaceColor=DynamicFace.heatColor(0);
    public java.awt.Color getLastRenderedFaceColor() { return lastRenderedFaceColor; }

    /** A cast may explicitly select a source; sample it once before locking its color. */
    public java.awt.Color resolveFaceColorForCast(com.group_finity.mascot.image.FaceControl.ColorChoice choice) {
        if(choice.fixed()!=null) return choice.fixed();
        String faceSet = transformOrigin == null ? imageSet : transformOrigin;
        var definition=com.group_finity.mascot.image.FaceDefinition.forSet(faceSet);
        var colors=definition==null ? com.group_finity.mascot.image.FaceColorProfile.DEFAULT : definition.colorProfile();
        return switch(FaceColorSource.valueOf(choice.source())) {
            case CPU_TEMP -> colors.colorAt(colors.temperatureStep(getEnvironment().getCpuTemp()));
            case CPU_LOAD -> colors.colorAt(colors.usageStep(getEnvironment().getCpuLoad()));
            case GPU_LOAD -> colors.colorAt(colors.usageStep(getEnvironment().getGpuLoad()));
            case RAM_LOAD -> colors.colorAt(colors.usageStep(getEnvironment().getRamLoad()));
            case BLUE -> colors.colorAt(0);
        };
    }

    /** Last composited anchor and scale, independent of sprite dimensions. */
    private double beamAnchorX, beamAnchorY, beamScaleX=Double.NaN, beamScaleY=Double.NaN;
    private volatile com.group_finity.mascot.effect.BeamOverlay beamOverlay;

    public void setBeamOverlay(com.group_finity.mascot.effect.BeamOverlay overlay) {
        beamOverlay = overlay;
    }

    public com.group_finity.mascot.effect.BeamProfile.RenderPose getLastRenderedBeamPose() {
        if(Double.isFinite(beamScaleX) && beamScaleX>0 && Double.isFinite(beamScaleY) && beamScaleY>0)
            return new com.group_finity.mascot.effect.BeamProfile.RenderPose(beamAnchorX,beamAnchorY,beamScaleX,beamScaleY);
        return new com.group_finity.mascot.effect.BeamProfile.RenderPose(getAnchor().x,getAnchor().y,statScale(),statScale());
    }

    /** Snapshot of the actual drawn sprite bounds, including cached render scale. */
    public java.awt.Rectangle getLastRenderedBeamBounds() {
        java.awt.Rectangle b=lastAppliedBounds;
        return b==null ? getBounds() : new java.awt.Rectangle(b);
    }

    private com.group_finity.mascot.action.BeamAttack getActiveVisorBeam() {
        com.group_finity.mascot.action.Action active=activeFaceAction();
        while(active!=null) {
            if(active instanceof com.group_finity.mascot.action.BeamAttack beam) {
                if(beam.getVisorFaceColorOverride()!=null) return beam;
            }
            active=active instanceof com.group_finity.mascot.action.ComplexAction complex
                ? complex.getCurrentChildAction() : null;
        }
        return null;
    }

    private double smoothedFaceSensor = Double.NaN;
    private long nextFaceSensorSample;
    private FaceColorSource lastFaceColorSource = FaceColorSource.CPU_TEMP;

    private double currentScale = 1.0;
    private boolean exactScale;
    private MascotImage lastScaledImage = null;
    private MascotImage lastScaledSource = null;
    private int lastScaledAnchorX;
    private int lastScaledAnchorY;
    private double lastDisplayScale = 0.0;
    // SHARED across every mascot instance, not per-clone — a scaled bitmap for a given
    // source frame is identical no matter which mascot is displaying it, so clones of
    // the same character (or any two mascots reusing a frame) reuse one built
    // ScalableNativeImage instead of each clone rebuilding and holding its own copy.
    // Bounded LRU; always accessed from the tick thread today (scale building isn't
    // offloaded to a pool), so a synchronized wrapper is enough — no need for a full
    // concurrent map. Cap raised from the old per-instance 16 to 128 since this now
    // covers every scaled frame across the whole mascot population, not just one clone's.
    private static final java.util.Map<MascotImage, com.group_finity.mascot.image.ScalableNativeImage> scalables =
        java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<MascotImage, com.group_finity.mascot.image.ScalableNativeImage>( 128, 0.75f, true )
            {
                protected boolean removeEldestEntry( java.util.Map.Entry<MascotImage, com.group_finity.mascot.image.ScalableNativeImage> eldest )
                { return size() > 128; }
            } );
    // Frames still waiting to be rebuilt for the current roundedScale — drained a few
    // per tick instead of all at once, so one scale-bucket change can't spike apply().
    // Stays per-instance: different mascots can be mid-transition on different frames
    // even though the built ScalableNativeImage objects themselves are now shared.
    private java.util.ArrayDeque<MascotImage> pendingScaleBuild = null;
    // Every frame THIS mascot instance has displayed while scaled — small, bounded by
    // the character's own animation set. Used only to scope pendingScaleBuild to this
    // mascot's own frames now that scalables itself is a shared, population-wide map.
    private final java.util.LinkedHashSet<MascotImage> myScaledFrames = new java.util.LinkedHashSet<>();
    // Warm only a recent window of animation frames, and give the currently
    // visible frame the first chance to enter the shared scale worker queue.
    private static final int SCALE_WARM_FRAME_LIMIT = 24;
    private static final int SCALE_BUILDS_PER_TICK = 1;
    // Render dirty-check: the image + bounds last composited to the layered window.
    // apply() skips the UpdateLayeredWindow/setBounds when nothing changed, so a mascot
    // standing still doesn't re-composite its window 25x/sec (the per-tick render is the
    // dominant TickWatch cost and what balloons under LLM GPU/CPU contention).
    private MascotImage    lastAppliedImage  = null;
    private java.awt.Rectangle lastAppliedBounds = null;

    // Raw (unscaled) anchor from the current pose's ImageAnchor attribute.
    // Set by Pose.next() each frame. Used by apply() and getBounds() to compute
    // screen-pixel cx/cy without baking the anchor into the ImagePair cache.
    private int renderAnchorX = 0;
    private int renderAnchorY = 0;

    // Tint overlay — color/current opacity rendered every frame. Persists until snap-cleared.
    private java.awt.Color tintColor = null;
    private float tintCurrentOpacity = 0f;
    // Target opacity and lerp speed — updated by Tint action or by dynamic expression each tick.
    private float tintTargetOpacity = 0f;
    private float tintLerpFactor    = 0.1f;
    // Dynamic expressions: re-evaluated every tick in Mascot.tick() independent of active behavior.
    // Set by Tint.init() when Target/Color are script expressions; persist after the action ends.
    private com.group_finity.mascot.script.Variable  tintTargetVar = null;
    private com.group_finity.mascot.script.Variable  tintColorVar  = null;
    private com.group_finity.mascot.script.VariableMap tintVarMap  = null;
    private boolean lightingTintActive = false;
    // Keep the most recent monitor colour through temporary capture gaps.
    private int lastScreenLight = -1;
    private int lastRawScreenLight = -1;
    private boolean receivingAmbientLight;
    private int     lastTintRgb = 0;
    private float   lastTintOpacity = 0f;
    // Lerped color channels for dynamic color expressions — current lerps toward target each tick.
    private float tintCurrentR = 255f; private float tintTargetR = 255f;
    private float tintCurrentG = 0f;   private float tintTargetG = 0f;
    private float tintCurrentB = 0f;   private float tintTargetB = 0f;

    // Tint compositing (Java2D draw+fill) is the expensive part of a tinted mascot's
    // apply() — not the native blit, which is already off-thread. Composited results
    // are now cached SHARED across every mascot instance (see tintCache below), not
    // held per-instance — clones reacting to the same sensor-driven tint (e.g. every
    // campfire clone tracking the same CPU-load value) converge on nearly identical
    // color/opacity, so the composite is computed once and reused instead of every
    // clone separately re-running Java2D each tick.

    // Tint compositing is the expensive part of a tinted mascot's apply() — not the
    // native blit, which is already off-thread. Moved here for the same reason: don't
    // let one CPU-reactive mascot's re-composite stall the shared tick loop. Single-
    // flight per mascot; stale requests are dropped, never queued, so a slow composite
    // can't build a backlog.
    // Sized off the cores actually reserved for this process (see
    // ProcessPriorityUtil), not the system-wide core count. Once
    // reserveCoresForSelf() pins the whole JVM to N cores, every thread in
    // this process — including this pool — is confined there too; sizing
    // against availableProcessors() would oversubscribe the real budget and
    // cause exactly the self-contention this pool was meant to avoid.
    private static int tintPoolSize()
    {
        final int reserved = com.group_finity.mascot.environment.ProcessPriorityUtil.reservedCoreCount();
        if( reserved <= 0 )
            return Math.max( 2, Math.min( 4, Runtime.getRuntime().availableProcessors() / 2 ) );
        // Leave headroom for the tick thread + EDT + GC sharing the same reserved cores.
        return Math.max( 1, reserved - 1 );
    }

    private static final ExecutorService TINT_POOL = Executors.newFixedThreadPool(
        tintPoolSize(),
        r -> { Thread t = new Thread( r, "mascot-tint" ); t.setDaemon( true ); return t; }
    );

    // Cache key for a composited tint result: source frame identity + quantized
    // color/opacity. Color and opacity are lerped independently per mascot instance,
    // so two clones converging on "the same" sensor-driven tint will rarely land on
    // bit-identical floats — quantizing (nearest 8 per color channel, nearest 4 alpha
    // step out of 255) trades an imperceptible banding risk for a much higher cache-hit
    // rate across clones. Composites cached this way are immutable once built — never
    // mutated in place — which is what makes sharing them across mascots safe.
    private static final class TintKey
    {
        final java.awt.image.BufferedImage src;
        final int colorBucket;
        final int alphaBucket;

        TintKey( java.awt.image.BufferedImage s, java.awt.Color c, float opacity )
        {
            src = s;
            colorBucket = TintBucket.color( c.getRGB( ) );
            alphaBucket = TintBucket.alpha( opacity );
        }

        @Override
        public boolean equals( Object o )
        {
            if( !( o instanceof TintKey ) ) return false;
            TintKey k = (TintKey) o;
            return src == k.src && colorBucket == k.colorBucket && alphaBucket == k.alphaBucket;
        }

        @Override
        public int hashCode( )
        {
            return ( System.identityHashCode( src ) * 31 + colorBucket ) * 31 + alphaBucket;
        }
    }

    // SHARED across every mascot instance. ConcurrentHashMap because, unlike scalables,
    // this IS touched from multiple TINT_POOL worker threads concurrently — computeIfAbsent
    // is atomic per-key here, so two clones racing on the same quantized tint state build
    // it once, not twice. Bounded with a crude full-clear instead of true LRU: simpler to
    // keep correct under concurrent writers, and a clear only costs one recompute cycle
    // for whatever was evicted, not a correctness problem.
    private static final int TINT_CACHE_CAP = 200;
    private static final java.util.concurrent.ConcurrentHashMap<TintKey, com.group_finity.mascot.image.NativeImage> tintCache =
        new java.util.concurrent.ConcurrentHashMap<>( );

    /**
     * Tint composite. The pixels handed to the layered window are what getRGB() returns for the
     * sprite (that is what an untinted mascot sends, and the window treats them as premultiplied),
     * so the tint is applied to exactly those values per pixel: the tint colour is scaled by the
     * pixel's alpha. Drawing the colour with Java2D instead added it at full strength to
     * semi-transparent edge pixels (colour > alpha), which showed as white fringes, worst with
     * bicubic at small scales.
     */
    private static com.group_finity.mascot.image.NativeImage buildTintComposite(
        final java.awt.image.BufferedImage src, final java.awt.Color color, final float opacity, boolean straightAlpha )
    {
        final int w = src.getWidth( );
        final int h = src.getHeight( );
        final int[] px = src.getRGB( 0, 0, w, h, null, 0, w );
        final float o = Math.max( 0f, Math.min( 1f, opacity ) );
        final float keep = 1f - o;
        final float tr = color.getRed( ) * o, tg = color.getGreen( ) * o, tb = color.getBlue( ) * o;
        for( int i = 0; i < px.length; i++ )
        {
            final int p = px[ i ];
            final int a = p >>> 24;
            if( a == 0 ) { px[ i ] = 0; continue; }
            final float af = a / 255f;
            final float weight = straightAlpha ? keep * af : keep;
            final int r = Math.min( a, Math.round( ( ( p >> 16 ) & 255 ) * weight + tr * af ) );
            final int g = Math.min( a, Math.round( ( ( p >> 8 ) & 255 ) * weight + tg * af ) );
            final int b = Math.min( a, Math.round( ( p & 255 ) * weight + tb * af ) );
            px[ i ] = ( a << 24 ) | ( r << 16 ) | ( g << 8 ) | b;
        }
        // Non-premultiplied ARGB holder so getRGB() returns these values unchanged.
        final java.awt.image.BufferedImage buf =
            new java.awt.image.BufferedImage( w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB );
        buf.setRGB( 0, 0, w, h, px, 0, w );
        // newNativeImage already uploads all pixels to its Windows DIB. Calling
        // updatePixels again copies the full bitmap twice and allocates two more
        // pixel arrays for every uncached tint composite.
        return NativeFactory.getInstance( ).newNativeImage( buf );
    }

    private static final class TintRequest {
        final java.awt.image.BufferedImage src;
        final java.awt.Color color;
        final float opacity;
        final java.awt.Rectangle bounds;
        final boolean straightAlpha;
        TintRequest( java.awt.image.BufferedImage s, java.awt.Color c, float o, java.awt.Rectangle b, boolean straightAlpha ) {
            src = s; color = c; opacity = o; bounds = b; this.straightAlpha = straightAlpha;
        }
    }

    // Source frame and quantized tint of the composite the window was last asked to show. A repaint
    // for the same pair would display the identical shared composite, so it is skipped.
    private java.awt.image.BufferedImage lastQueuedTintSource;
    private long lastQueuedTintBucket;
    private final AtomicBoolean tintRenderInFlight = new AtomicBoolean( false );
    private final AtomicReference<TintRequest> pendingTintRequest = new AtomicReference<>();

    // Cached global Scaling setting — mirrors ActionBase.scalingConstant but as a double.
    private static double cachedGlobalScaling = Double.NaN;

    public static double getGlobalScaling( )
    {
        if( Double.isNaN( cachedGlobalScaling ) )
            cachedGlobalScaling = Double.parseDouble(
                Main.getInstance( ).getProperties( ).getProperty( "Scaling", "1.0" ) );
        return cachedGlobalScaling;
    }

    /** Call when the Scaling setting changes so the cached value is refreshed. */
    public static void invalidateGlobalScaling( ) { cachedGlobalScaling = Double.NaN; }

    /**
     * Whether looking right or left.
     * The original image is treated as left, true means picture must be inverted.
     */
    private boolean lookRight = false;

    /**
     * Object representing the long-term behavior.
     */
    private Behavior behavior = null;

    /**
     * Whether this mascot's location (and behavior) is pinned and will be
     * restored on the next program launch.
     */
    boolean pinnedLocation = false;

    // ── General-purpose script scratchpad ────────────────────────────────────────
    // Allows XML/JS scripts to store transient per-mascot values (e.g. jump target block X).
    private final java.util.Map<String, Object> userData = new java.util.HashMap<>( );

    // ── Movement velocity tracking ───────────────────────────────────────────────
    // Net pixels moved this tick, computed once in tick() around the behavior step so XML
    // can read movement speed (e.g. horizontal speed at jump time). Robust to physics
    // sub-stepping and trailing 0-velocity poses; not tracked by individual setAnchor* calls.
    private int lastDeltaX = 0;
    private int lastDeltaY = 0;

    // ── Jump air-steer ────────────────────────────────────────────────────────
    // Written by HotkeyManager on a directional key-press, consumed once by
    // Jump.getTargetX() each tick. Volatile so the JNH thread and tick thread
    // see it without locking.
    private volatile int jumpTargetXOffset = 0;
    final SteeringInput steeringInput = new SteeringInput();
    private int steeringDirection;
    private final SteeringInput aimInput = new SteeringInput();
    private volatile int aimDirection;

    public int getAimDirection() { return aimDirection; }

    public boolean isBehaviorTriggerHeld()
    {
        if (!(getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior user)) return false;
        var trigger = user.getTriggerHeld();
        return trigger != null && trigger.getAsBoolean();
    }

    public boolean hasHopTargetInBox( final int x, final int y, final int width, final int height )
    {
        return getManager() != null && ForcedInteractions.hasHopTarget( this, getManager().getMascotList(),
            new ForcedInteractions.HitBox( x, y, width, height ) );
    }
    private volatile String previousActionName = "";
    private volatile boolean previousActionGliding;
    private volatile boolean previousGlideCancelled;

    public String getPreviousActionName() { return previousActionName; }
    public boolean isPreviousActionGliding() { return previousActionGliding; }
    public boolean isPreviousGlideCancelled() { return previousGlideCancelled; }

    synchronized void pressAim( final String key, final int direction )
    {
        aimInput.press( key, direction, SteeringInput.Movement.RUN );
        aimDirection = aimInput.sample().direction();
    }

    synchronized void releaseAim( final String key )
    {
        aimInput.release( key );
        aimDirection = aimInput.sample().direction();
    }

    /** Current direction sampled once per mascot tick, or zero with no steering input. */
    public int getSteeringDirection() { return steeringDirection; }

    SteeringInput.Movement sampleSteeringInput()
    {
        final SteeringInput.Sample sample = steeringInput.sample();
        steeringDirection = sample.direction();
        return sample.movement();
    }

    // ── Manual-only mode ──────────────────────────────────────────────────────
    // When true, buildNextBehavior only allows Fall/Dragged/Thrown/Stand/GrabWall.
    boolean manualOnly = false;
    private volatile String attackCrest = "";

    public String getAttackCrest()
    {
        var options = attackCrests();
        String selected = attackCrest;
        return options.contains(selected) ? selected : options.isEmpty() ? "" : options.get(0);
    }

    java.util.List<String> attackCrests()
    {
        var configuration = Main.getInstance().getConfiguration(getImageSet());
        return configuration == null ? java.util.List.of() : configuration.getAttackCrests();
    }

    void selectAttackCrest(String crest)
    {
        if (attackCrests().contains(crest)) attackCrest = crest;
    }

    // ── Assistant mode ─────────────────────────────────────────────────────────
    // When true, left-clicking the mascot opens a chat input box instead of
    // triggering the normal drag behavior. Responses come from a local Ollama LLM.
    volatile boolean assistantMode = false;
    com.group_finity.mascot.assistant.AssistantBubble assistantBubble = null;
    // 2B-only live system readout (console/log stream projected ahead of her).
    // Null for every other image set and whenever assistant mode is off.
    com.group_finity.mascot.assistant.ConsoleReadout consoleReadout = null;
    // Dedicated bubble for the active countdown timer / fired reminder. Separate from
    // assistantBubble so it can maintain its fixed stacking position independently.
    volatile com.group_finity.mascot.assistant.AssistantBubble timerBubble = null;
    // All bubbles this mascot has ever created — each AI response gets its own entry so
    // the chronological stacking system can weave them between other mascots' messages.
    // CopyOnWriteArrayList: Manager thread iterates for reposition, EDT adds entries.
    final java.util.concurrent.CopyOnWriteArrayList<com.group_finity.mascot.assistant.AssistantBubble>
        activeBubbles = new java.util.concurrent.CopyOnWriteArrayList<>();
    volatile com.group_finity.mascot.assistant.AssistantInputDialog activeDialog = null;
    // Strong reference — the registry only holds a WeakReference, so without this the listener gets GC'd
    private com.group_finity.mascot.assistant.MascotSpeechRegistry.PeerListener peerListener = null;
    // Ollama request rate-limiting is handled inside OllamaClient (queue-based).

    // Click-vs-hold detection: a press shorter than CLICK_MAX_MS with movement
    // under CLICK_MAX_MOVE_PX is treated as a click (opens chat); longer = drag.
    private Point clickPressPoint;

    /** Foreground window title captured just before the input dialog opens,
     *  so the mascot knows what the user was looking at when they spoke to it. */
    String lastActiveWindowTitle = "";
    private volatile WindowControl.Selection lastActiveWindow;

    // ── Spontaneous window-aware comments ─────────────────────────────────────
    /** Minimum ticks between spontaneous comments (~40 ticks/sec, so 1800 = ~45s). */
    // Window comment cadence: anywhere from ~30s to ~3min, biased toward longer
    private static final int SPONTANEOUS_MIN_TICKS  = 1_200; // ~30s floor
    private static final int SPONTANEOUS_MAX_TICKS  = 7_200; // ~3min ceiling
    private int  spontaneousTickCounter = 0;
    private int  spontaneousNextTrigger = -1; // -1 = randomize on first tick
    private final java.util.Random spontaneousRng = new java.util.Random();
    private static final int SALIENCE_CHECK_TICKS = 50; // ~2s: salience-mode poll for a fresh salient event
    private long lastReactedSalientStamp = 0;           // last SituationModel salient stamp we acted on
    /** Title that triggered the last spontaneous comment - avoid repeating. */
    private volatile String lastSpontaneousTitle = "";

    // Audio reaction cadence: anywhere from ~45s to ~4min, biased toward longer
    private static final int AUDIO_MIN_TICKS  = 1_800; // ~45s floor
    private static final int AUDIO_MAX_TICKS  = 9_600; // ~4min ceiling
    private int  audioTickCounter  = 0;
    private int  audioNextTrigger  = -1; // -1 = randomize on first tick

    // Vision screen-glance cadence: anywhere from ~2min to ~7.5min, biased toward longer
    private static final int VISION_MIN_TICKS  = 4_800; // ~2min floor
    private static final int VISION_MAX_TICKS  = 18_000; // ~7.5min ceiling
    private int  visionTickCounter  = 0;
    private int  visionNextTrigger  = -1; // -1 = randomize on first tick


    private static final int CLICK_MAX_MS      = 100;
    private static final int CLICK_MAX_MOVE_PX = 8;

    // Drag delay: mousePressed is not forwarded to the behavior immediately.
    // Instead a timer fires after DRAG_DELAY_MS; only then is drag initiated.
    // This prevents the mascot from jumping on a quick click.
    // Shared threshold with assistant-mode click detection.
    private javax.swing.Timer dragDelayTimer    = null;
    private MouseEvent        pendingPressEvent = null;

    // ── Floor collision ────────────────────────────────────────────────────────
    // When false, workarea bottom is not treated as a floor for this mascot.
    boolean floorEnabled = true;

    // ── Behavior tooltip overlay ──────────────────────────────────────────────
    // When true, a small floating label above this mascot shows its current
    // behavior name and remaining action timer ticks.
    boolean tooltipEnabled = false;
    MascotTooltip mascotTooltip = null;
    // The property key under which this mascot's location is saved.
    // Set at save time and carried across restarts so removePinnedLocation()
    // always deletes the right key regardless of the current runtime id.
    private String pinnedKey = null;
    private String persistentInstanceId = com.group_finity.mascot.config.SavedMascotData.newId();
    private volatile DiceRollGroup diceRoll;
    private volatile boolean diceRollCopy;
    private volatile com.group_finity.mascot.effect.StatusBadge diceResultBadge;
    private volatile com.group_finity.mascot.effect.StatusBadge.Model lastDiceResult;

    /**
     * Increases with each tick of the timer.
     */
    private int time = 0;

    /**
     * Whether the animation is running.
     */
    private boolean animating = true;

    private boolean paused = false;
    
    /**
     * Set by behaviours when the shimeji is being dragged by the mouse cursor, 
     * as opposed to hotspots or the like.
     */
    private boolean dragging = false;

    private MascotEnvironment environment = new MascotEnvironment( this );

    private String sound = null;
    
    protected DebugWindow debugWindow = null;

    JPopupMenu activePopup = null;
    // Screen bounds of the open popup, captured on show. The global native-mouse dismiss
    // listener uses this to ignore presses INSIDE the popup (so the volume slider and menu
    // items work) and only force-close on presses outside it.
    volatile java.awt.Rectangle activePopupBounds = null;
    NativeMouseListener popupDismissListener = null;
    
    private ArrayList<String> affordances = new ArrayList( 5 );
    
    private ArrayList<Hotspot> hotspots = new ArrayList( 5 );
    
    /**
     * Set by behaviours when the user has triggered a hotspot on this shimeji, 
     * so that the shimeji knows to check for any new hotspots that emerge while 
     * the mouse is held down.
     */
    private Point cursor = null;
    
    private VariableMap variables = null;

    public Mascot( final String imageSet )
    {
        this(imageSet,null);
    }

    private final Capsule capsule;
    private volatile boolean itemMascot;
    private final boolean releasedFromCapsule;

    public Capsule getCapsule() { return capsule; }

    public static final String ITEM_Z_GRAVITY = "ItemZGravity";

    public boolean isItemMascot() { return itemMascot; }

    static String itemZGravityKey(String imageSet) {
        return ITEM_Z_GRAVITY + ".imageset." + imageSet;
    }

    public boolean usesItemZGravity() {
        if (!isItemMascot()) return false;
        var properties = Main.getInstance().getProperties();
        String override = properties.getProperty(itemZGravityKey(getImageSet()));
        return Boolean.parseBoolean(override == null ? properties.getProperty(ITEM_Z_GRAVITY) : override);
    }

    boolean supportsBattleMoves() { return !isItemMascot(); }

    String savedInstanceId() { return persistentInstanceId; }

    boolean retainsCapsuleData() { return capsule != null || releasedFromCapsule; }

    public Mascot( final String imageSet, final com.group_finity.mascot.config.SavedMascotData.Entry saved )
    {
        id = lastId.incrementAndGet( );
        this.imageSet = imageSet;
        battleImageSet = Main.getInstance().battleSetFor(imageSet);
        var initialConfig = Main.getInstance().getConfiguration(imageSet);
        capsule = Capsule.supported(initialConfig)
            ? new Capsule(this, saved == null ? null : saved.get(com.group_finity.mascot.config.SavedMascotData.CAPSULE_CONTENTS)) : null;
        itemMascot = capsule != null || initialConfig != null && initialConfig.isItemMascot();
        releasedFromCapsule = saved != null && saved.flag(com.group_finity.mascot.config.SavedMascotData.RELEASED_FROM_CAPSULE, false);
        health = new MascotHealth(configuredHitPoints(battleImageSet), null);
        if(saved!=null) {
            persistentInstanceId=saved.id();
            if (!isItemMascot()) battleStatus.restore(saved.get("status"),System.nanoTime());
            restoreTransformOrigin(saved.get("transformOrigin"));
            String slots = saved.get("battleMoves");
            if (slots != null) setBattleBuild(saved.get("battleAbility"), saved.get("battleItem"), java.util.Arrays.asList(slots.split("\\n", -1)),
                savedPoints(saved.get("battlePoints")));
            if (!isItemMascot()) {
                health.restoreDamage(saved.get("damage"));
                knockback.restore(saved.get("knockback"));
            }
        }
        refreshScaleRenderMode( );

        refreshFaceConfiguration();

        // Restore persisted dynamic scale for this image set, if any.
        try
        {
            String savedScale = Main.getInstance( ).getProperties( )
                .getProperty( "Scale." + imageSet );
            if( savedScale != null && com.group_finity.mascot.config.SavedMascotData.usesPersonalScale(imageSet, ownerId) )
                currentScale = Double.parseDouble( savedScale );
        }
        catch( NumberFormatException ignored ) { }

        // Restore per-mascot manualOnly flag if it was persisted
        String savedManualOnly = Main.getInstance( ).getProperties( ).getProperty( "ManualOnly.mascot" + id );
        if( savedManualOnly != null )
            manualOnly = Boolean.parseBoolean( savedManualOnly );

        String savedFloorEnabled = Main.getInstance( ).getProperties( ).getProperty( "FloorEnabled.mascot" + id );
        if( savedFloorEnabled != null )
            floorEnabled = Boolean.parseBoolean( savedFloorEnabled );
        else
            floorEnabled = Boolean.parseBoolean( Main.getInstance( ).getProperties( ).getProperty( "FloorCollision", "true" ) );

        String savedTooltip = Main.getInstance( ).getProperties( ).getProperty( "Tooltip.mascot" + id );
        if( savedTooltip != null )
            tooltipEnabled = Boolean.parseBoolean( savedTooltip );

        String savedAssistantMode = Main.getInstance( ).getProperties( ).getProperty( "AssistantMode." + imageSet );
        if( savedAssistantMode != null )
        {
            assistantMode = Boolean.parseBoolean( savedAssistantMode );
        }
        else
        {
            // Default to on if this mascot has a <Personality> defined
            final com.group_finity.mascot.config.Configuration cfg =
                Main.getInstance( ).getConfiguration( imageSet );
            if( cfg != null )
            {
                final String p = cfg.getInformation( "Personality" );
                assistantMode = ( p != null && !p.trim( ).isEmpty( ) );
            }
        }

        if(saved!=null) {
            currentScale=saved.scale(currentScale);
            manualOnly=saved.flag("manual",manualOnly);
            floorEnabled=saved.flag("floor",floorEnabled);
            tooltipEnabled=saved.flag("tooltip",tooltipEnabled);
            assistantMode=saved.flag("assistant",assistantMode);
            String savedCrest = saved.get("attackCrest");
            if (savedCrest != null) attackCrest = savedCrest;
            faceTrackingOverride=com.group_finity.mascot.image.FaceControl.source(saved.get("tracking"));
        }
        log.log( Level.INFO, "Created a mascot ({0})", this );

        if( assistantMode ) com.group_finity.mascot.assistant.AssistantShared.setMascotActive( id, true );

        // Register with voice command listener if assistant mode is on
        if( assistantMode ) registerVoiceCommand();

        // Register as a peer listener so this mascot hears what other mascots say
        if( assistantMode ) registerPeerListener();

        // Start the background drive indexer (idempotent across mascots)
        if( assistantMode ) com.group_finity.mascot.assistant.DriveIndexTool.ensureStarted();

        // Start the situational synthesis model -- Layer A, rule-based, one shared
        // instance across all mascots (idempotent). LLM-free: only samples + logs.
        if( assistantMode ) com.group_finity.mascot.assistant.SituationModel.ensureStarted();

        // Agent: repair a file left parked by an interrupted visible move (once per run).
        if( assistantMode && Main.getInstance( ) != null ) com.group_finity.mascot.assistant.AgentTools.startup( Main.getInstance( ).getProperties( ) );
        if( assistantMode && Main.getInstance( ) != null ) com.group_finity.mascot.assistant.AgentTools.forHost( this ).bindScheduler( );

        // Mascots flagged for it get a live console/log readout projected ahead of
        // them (2B by default; opt-in for any via <ConsoleReadout>true</ConsoleReadout>).
        if( assistantMode && wantsConsoleReadout() )
            consoleReadout = new com.group_finity.mascot.assistant.ConsoleReadout( this );

        // Always on top — global setting AND per-imageset override, both default true
        applyAlwaysOnTop( );

        // Register the mouse handler
        getWindow( ).asComponent( ).addMouseListener( new MouseAdapter( )
        {
            @Override
            public void mousePressed( final MouseEvent e )
            {
                Mascot.this.mousePressed( e );
            }

            @Override
            public void mouseReleased( final MouseEvent e )
            {
                Mascot.this.mouseReleased( e );
            }
        } );
        getWindow( ).asComponent( ).addMouseMotionListener( new MouseMotionListener( )
        {
            @Override
            public void mouseMoved( final MouseEvent e )
            {
                if( paused )
                    refreshCursor( false );
                else
                {
                    if( isHotspotClicked( ) )
                        setCursorPosition( e.getPoint( ) );
                    else
                        refreshCursor( e.getPoint( ) );
                }
            }

            @Override
            public void mouseDragged( final MouseEvent e )
            {
                if (!paused && moveDraggedSubstitute(e)) return;
                if( paused )
                    refreshCursor( false );
                else
                {
                    if( isHotspotClicked( ) )
                        setCursorPosition( e.getPoint( ) );
                    else
                        refreshCursor( e.getPoint( ) );
                }
            }
        } );
        liveChat.restoreSettings(saved);
    }

    @Override
    public String toString( )
    {
        return "mascot" + id;
    }

    public int getId( )
    {
        return id;
    }

    private void mousePressed( final MouseEvent event )
    {
        if (MoveTargeting.isActive()) return;
        if (isMoveFainted()) {
            swallowFaintRelease = true;
            wakeFromMoveFaint = true;
            return;
        }
        // Linux/GTK reports popup triggers on mouse-down; Windows commonly
        // reports them on mouse-up. Reuse the existing popup handling.
        if (event.isPopupTrigger()) {
            mouseReleased(event);
            return;
        }
        // Left-click dismisses any open right-click popup
        if( SwingUtilities.isLeftMouseButton( event ) && activePopup != null && activePopup.isVisible( ) )
        {
            activePopup.setVisible( false );
            activePopup = null;
            return;
        }

        if( SwingUtilities.isLeftMouseButton( event ) )
        {
            keepOnlyThisDie();
            if (isDisposed()) return;
            closeInputPanel();
            clickPressPoint = event.getLocationOnScreen();
            // Snapshot the foreground window NOW — before any Swing window
            // gets focus. By the time the click resolves or the dialog opens
            // the previous window will already have lost foreground status.
            if( assistantMode )
            {
                WindowControl windows = WindowControl.get();
                lastActiveWindow = windows == null ? null : windows.focusedSelection();
                lastActiveWindowTitle = lastActiveWindow == null ? getActiveWindowTitle() : lastActiveWindow.window().title;
                log.info( "[Assistant] window snapshot at press: \"" + lastActiveWindowTitle + "\"" );
            }

            // Don't forward to behavior immediately — wait CLICK_MAX_MS before
            // initiating drag so a quick click never moves the mascot.
            // Exception: if dragging is already active (e.g. re-press mid-drag)
            // pass through instantly so it doesn't interrupt an ongoing drag.
            if( isDragging( ) )
            {
                forwardMousePressed( event );
                return;
            }

            // Cancel any previous pending timer (shouldn't normally be one)
            if( dragDelayTimer != null )
            {
                dragDelayTimer.stop( );
                dragDelayTimer = null;
            }

            // A hotspot wins over the short click: act on the press, so a quick tap still pets
            // the mascot instead of opening the panel.
            if( isOnHotspot( event.getPoint( ) ) )
            {
                clickPressPoint = null;
                forwardMousePressed( event );
                return;
            }

            pendingPressEvent = event;
            dragDelayTimer = new javax.swing.Timer( CLICK_MAX_MS, e ->
            {
                dragDelayTimer    = null;
                final MouseEvent pending = pendingPressEvent;
                pendingPressEvent = null;
                if( pending != null )
                    forwardMousePressed( pending );
            });
            dragDelayTimer.setRepeats( false );
            dragDelayTimer.start( );
        }
        else
        {
            // Non-left button (shouldn't normally reach here but handle cleanly)
            forwardMousePressed( event );
        }
    }

    /** Actually forward a mousePressed event to the current behavior. */
    private void forwardMousePressed( final MouseEvent event )
    {
        // Diagnostic for "stuck, can't be dragged" reports: the click arrived but nothing can act on it.
        if( SwingUtilities.isLeftMouseButton( event ) && ( !isAnimating( ) || getBehavior( ) == null ) )
            log.warning( "[Drag] press on a frozen mascot (" + this + "): paused=" + paused + " animating=" + animating
                + " menuOpen=" + ( activePopup != null && activePopup.isVisible( ) ) + " behavior=" + getBehavior( ) );
        if( !isPaused( ) && getBehavior( ) != null )
        {
            try
            {
                if (isSubstituteDoll() && SwingUtilities.isLeftMouseButton(event))
                {
                    Point press = event.getLocationOnScreen();
                    substituteGrabOffset = new Point(anchor.x - press.x, anchor.y - press.y);
                    setDragging(true);
                    return;
                }
                getBehavior( ).mousePressed( event );
            }
            catch( final CantBeAliveException e )
            {
                log.log( Level.SEVERE, "Fatal Error", e );
                Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "SevereShimejiErrorErrorMessage" ), e );
                recoverFromFatalBehavior();
            }
        }
    }

    private void mouseReleased( final MouseEvent event )
    {
        if (swallowFaintRelease) {
            swallowFaintRelease = false;
            return;
        }
        if (isMoveFainted()) {
            wakeFromMoveFaint = true;
            return;
        }
        if( event.isPopupTrigger( ) )
        {
            final long requestedNs = System.nanoTime( );
            SwingUtilities.invokeLater( new Runnable( )
            {
                @Override
                public void run( )
                {
                    // Anything thrown here used to vanish into the EDT's default handler (stderr),
                    // so a menu that "stopped working" left no trace in the log.
                    try
                    {
                        final long waitMs = ( System.nanoTime( ) - requestedNs ) / 1_000_000L;
                        if( waitMs > 500 )
                            log.warning( "[Menu] right-click menu waited " + waitMs + "ms for the event thread (" + Mascot.this + ")" );
                        // A previous popup that never reported closing must not block this one.
                        if( activePopup != null && !activePopup.isVisible( ) )
                            activePopup = null;
                        keepOnlyThisDie();
                        if (isDisposed()) return;
                        closeInputPanel();
                        new MascotPopupMenu( Mascot.this ).show( event );
                    }
                    catch( final Throwable t )
                    {
                        log.log( Level.SEVERE, "[Menu] failed to open right-click menu for " + Mascot.this, t );
                        setAnimating( true );   // the menu pauses animation while open; never leave it paused
                    }
                }
            } );
            return;
        }

        if( SwingUtilities.isLeftMouseButton( event ) )
        {
            // If the drag-delay timer is still pending, the hold wasn't long enough
            // to start a drag — cancel it. The mascot never moved.
            if( dragDelayTimer != null )
            {
                dragDelayTimer.stop( );
                dragDelayTimer    = null;
                pendingPressEvent = null;

                if (clickPressPoint != null && !isDragging()
                        && clickPressPoint.distance(event.getLocationOnScreen()) < CLICK_MAX_MOVE_PX)
                {
                    com.group_finity.mascot.action.LegacyMotion.event(this,"TAP");
                    SwingUtilities.invokeLater(liveChat.canCompose() ? liveChat::compose : this::openQuickBattlePanel);
                }
                clickPressPoint = null;
                return;
            }

            clickPressPoint = null;

            if (moveDraggedSubstitute(event))
            {
                substituteGrabOffset = null;
                setDragging(false);
                return;
            }

            // Drag is active (or hotspot was clicked) — forward release normally
            if( !isPaused( ) && getBehavior( ) != null )
            {
                try
                {
                    getBehavior( ).mouseReleased( event );
                }
                catch( final CantBeAliveException e )
                {
                    log.log( Level.SEVERE, "Fatal Error", e );
                    Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "SevereShimejiErrorErrorMessage" ), e );
                    recoverFromFatalBehavior();
                }
            }
        }
    }

    /**
     * Where speech text may go: the work area (so it stops at a side taskbar), cut off at the side of
     * a window the mascot is holding onto, on whichever side of that wall the mascot's body is.
     */
    private Rectangle bubbleWalls( final Rectangle body, final Rectangle workArea )
    {
        final var window = environment.getActiveIE( );
        final boolean onLeft = window.getLeftBorder( ).isOn( anchor );
        if( onLeft || window.getRightBorder( ).isOn( anchor ) )
        {
            final Rectangle walls = new Rectangle( workArea );
            final int wall = onLeft ? window.getLeft( ) : window.getRight( );
            if( body.x + body.width / 2 < wall )
                walls.width = Math.max( 0, Math.min( walls.width, wall - walls.x ) );
            else
            {
                final int left = Math.max( walls.x, wall );
                walls.width = Math.max( 0, walls.x + walls.width - left );
                walls.x = left;
            }
            return walls;
        }
        return workArea;
    }

    private boolean moveDraggedSubstitute(MouseEvent event)
    {
        if (substituteGrabOffset == null || !isDragging() || isDisposed()) return false;
        Point cursor = event.getLocationOnScreen();
        setAnchor(new Point(cursor.x + substituteGrabOffset.x, cursor.y + substituteGrabOffset.y));
        return true;
    }

    // ── Assistant mode ────────────────────────────────────────────────────────


    private void handleTextInput( final String userText, final String mascotName, final com.group_finity.mascot.config.Configuration cfg )
    {
        new com.group_finity.mascot.assistant.AssistantInput( this ).handleTextInput( userText, mascotName, cfg );
    }

    private void openQuickBattlePanel()
    {
        if (isDisposed() || isDragging() || isMoveFainted() || MoveTargeting.isActive()) return;
        var capsule = getCapsule();
        if (isItemMascot() && capsule == null && !assistantMode) return;
        closeInputPanel();
        javax.swing.JComponent panel = capsule == null ? new QuickBattlePanel(this, this::closeInputPanel)
            : CapsuleStorageWindow.quickPanel(capsule, this::closeInputPanel);
        if (assistantMode && capsule == null) {
            new com.group_finity.mascot.assistant.AssistantInput(this).openAssistantInput(panel);
        } else {
            setActiveDialog(new com.group_finity.mascot.assistant.AssistantInputDialog(
                getBounds(), panel, getImageSet(), null, this::inputPanelClosed));
            activeDialog().show();
        }
        hideFloatingBattleBadge();
    }

    void hideFloatingBattleBadge()
    {
        statusBadge.clear();
    }

    private void closeInputPanel()
    {
        var input = activeDialog;
        if (input != null) input.close();
    }

    private void inputPanelClosed(com.group_finity.mascot.assistant.AssistantInputDialog input)
    {
        if (activeDialog == input) activeDialog = null;
    }

    String applyPersonaRewrites( final String text )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).applyPersonaRewrites( text );
    }

    /**
     * Whether this mascot should get a live {@link com.group_finity.mascot.assistant.ConsoleReadout}
     * (the faint console/log stream projected ahead of it). Purely config-driven: opt in per
     * image set with {@code <ConsoleReadout>true</ConsoleReadout>} in the {@code <Information>}
     * block (2B carries this in its own XML). No mascot is hardcoded here — the rule lives with
     * the mascot, so adding the readout to any character is an XML edit, never a code change.
     */
    boolean wantsConsoleReadout( )
    {
        final com.group_finity.mascot.config.Configuration cfg =
            Main.getInstance( ).getConfiguration( getImageSet( ) );
        if( cfg == null ) return false;
        final String flag = cfg.getInformation( "ConsoleReadout" );
        return flag != null && "true".equalsIgnoreCase( flag.trim( ) );
    }


    private void setMascotTimer( final String timeValue, final String reminder )
    {
        new com.group_finity.mascot.assistant.AssistantActions( this ).setMascotTimer( timeValue, reminder );
    }

    String findActionByKeyword( final String userText, final com.group_finity.mascot.config.Configuration cfg )
    {
        return new com.group_finity.mascot.assistant.AssistantActions( this ).findActionByKeyword( userText, cfg );
    }

    private String extractActionTag( final String response )
    {
        return new com.group_finity.mascot.assistant.AssistantActions( this ).extractActionTag( response );
    }

    void fireActionFromResponse( final String raw )
    {
        new com.group_finity.mascot.assistant.AssistantActions( this ).fireActionFromResponse( raw );
    }

    String tryRunBehavior( final String name, final com.group_finity.mascot.config.Configuration cfg )
    {
        return new com.group_finity.mascot.assistant.AssistantActions( this ).tryRunBehavior( name, cfg );
    }

    String buildUserMessage( final String userText )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).buildUserMessage( userText );
    }

    /**
     * Build the system prompt sent to Ollama for every request.
     * Combines the mascot's <Personality> tag (if present) with live context:
     * current behavior, time of day, and the active foreground window title.
     */
    String buildSystemPrompt( final com.group_finity.mascot.config.Configuration cfg,
                                      final String mascotName )
    {
        return buildSystemPrompt( cfg, mascotName, null );
    }

    String buildSystemPrompt( final com.group_finity.mascot.config.Configuration cfg, final String mascotName, final String userText )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).buildSystemPrompt( cfg, mascotName, userText );
    }


    @Override
    public void handleReply( final String userText, final com.group_finity.mascot.assistant.AssistantBubble.Message message )
    {
        new com.group_finity.mascot.assistant.AssistantInput( this ).handleReply( userText, message );
    }

    private String getPersonalityName( )
    {
        final com.group_finity.mascot.config.Configuration cfg =
            Main.getInstance().getConfiguration( getImageSet() );
        final String n = cfg != null ? cfg.getInformation( "Name" ) : null;
        return ( n != null && !n.trim().isEmpty() ) ? n.trim() : getImageSet();
    }

    // ── Inter-mascot communication ────────────────────────────────────────────

    void registerPeerListener()
    {
        final Mascot self = this;
        peerListener = new com.group_finity.mascot.assistant.MascotSpeechRegistry.PeerListener()
        {
            @Override public String getImageSet() { return self.getImageSet(); }
            @Override public void onPeerSpeech( final String speakerName,
                                                final String speakerImageSet,
                                                final String text,
                                                final int chainDepth )
            {
                if( !assistantMode ) return;
                if( activeDialog != null ) return;
                firePeerReaction( speakerName, speakerImageSet, text, chainDepth );
            }
        };
        com.group_finity.mascot.assistant.MascotSpeechRegistry.register( peerListener );
    }

    private void firePeerReaction( final String speakerName, final String speakerImageSet, final String speakerText, final int chainDepth )
    {
        new com.group_finity.mascot.assistant.AssistantReplies( this ).firePeerReaction( speakerName, speakerImageSet, speakerText, chainDepth );
    }

    void registerVoiceCommand()
    {
        final com.group_finity.mascot.assistant.VoiceCommandListener vcl =
            com.group_finity.mascot.assistant.VoiceCommandListener.getInstance();
        vcl.registerTarget(this);
        vcl.register( getPersonalityName(), this::handleNameTrigger );
        final String alias = getVoiceTrigger();
        if( alias != null ) vcl.register( alias, this::handleNameTrigger );
        vcl.registerSpeechListener( getPersonalityName(), this::fireUserSpeechReaction );
    }

    void unregisterVoiceCommand()
    {
        final com.group_finity.mascot.assistant.VoiceCommandListener vcl =
            com.group_finity.mascot.assistant.VoiceCommandListener.getInstance();
        vcl.unregisterTarget(this);
        vcl.unregister( getPersonalityName() );
        final String alias = getVoiceTrigger();
        if( alias != null ) vcl.unregister( alias );
        vcl.unregisterSpeechListener( getPersonalityName() );
    }

    /** A clone may have owned the shared voice/peer registrations. Hand them to
     *  another enabled clone when this instance leaves Assistant Mode. */
    void rebindAssistantListenersAfterDisable()
    {
        if( getManager() != null )
        {
            for( final Mascot other : getManager().getMascotList() )
            {
                if( other != this && !other.isDisposed() && other.assistantMode && getImageSet().equals( other.getImageSet() ) )
                {
                    other.registerVoiceCommand();
                    other.registerPeerListener();
                    return;
                }
            }
        }
        com.group_finity.mascot.assistant.MascotSpeechRegistry.unregister( getImageSet() );
    }

    private String getVoiceTrigger()
    {
        final com.group_finity.mascot.config.Configuration cfg =
            Main.getInstance().getConfiguration( getImageSet() );
        final String v = cfg != null ? cfg.getInformation( "VoiceTrigger" ) : null;
        return ( v != null && !v.trim().isEmpty() ) ? v.trim() : null;
    }

    private void handleNameTrigger( final String vclTranscript )
    {
        new com.group_finity.mascot.assistant.AssistantReplies( this ).handleNameTrigger( vclTranscript );
    }

    private void fireAudioReaction( )
    {
        new com.group_finity.mascot.assistant.AssistantReactions( this ).fireAudioReaction( );
    }

    private void fireUserSpeechReaction( final String micText )
    {
        new com.group_finity.mascot.assistant.AssistantReactions( this ).fireUserSpeechReaction( micText );
    }

    private void fireSpontaneousComment( final String windowTitle )
    {
        new com.group_finity.mascot.assistant.AssistantReactions( this ).fireSpontaneousComment( windowTitle );
    }
    private void fireVisionReaction( )
    {
        new com.group_finity.mascot.assistant.AssistantReactions( this ).fireVisionReaction( );
    }

    /**
     * Returns the title of the current foreground window, or an empty string if unavailable.
     */
    private String getActiveWindowTitle( )
    {
        try
        {
            final com.group_finity.mascot.environment.Environment env =
                com.group_finity.mascot.NativeFactory.getInstance( ).getEnvironment( );
            if( env == null ) return "";
            final String title = env.getForegroundWindowTitle( );
            return title != null ? title.trim( ) : "";
        }
        catch( final Exception e )
        {
            return "";
        }
    }

    static String getSpeechRule( final com.group_finity.mascot.config.Configuration cfg )
    {
        return com.group_finity.mascot.assistant.AssistantPrompts.getSpeechRule( cfg );
    }


    static String withSpeechReminder( final String system, final String speechRule )
    {
        return com.group_finity.mascot.assistant.AssistantPrompts.withSpeechReminder( system, speechRule );
    }

    /**
     * Fused situational read (Layer C) — one line summarizing what the user is doing
     * (state/activity/audio/time + recent change), drawn from the shared SituationModel.
     * Empty when the model is inactive, so callers can append it unconditionally.
     */

    static String situationBackground( )
    {
        return com.group_finity.mascot.assistant.AssistantPrompts.situationBackground( );
    }

    String getPersonality( final com.group_finity.mascot.config.Configuration cfg, final String mascotName )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).getPersonality( cfg, mascotName );
    }

    String getPersonalityQuick( final com.group_finity.mascot.config.Configuration cfg, final String mascotName )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).getPersonalityQuick( cfg, mascotName );
    }

    /**
     * Bumps a behavior counter for this image set. No-op unless the set already keeps memory
     * (memory.json exists), so plain sets never get a file. Never throws into the tick.
     */
    public void recordStat( final String name, final double amount )
    {
        try
        {
            if( com.group_finity.mascot.assistant.MascotMemory.existsFor( getImageSet( ) ) )
                com.group_finity.mascot.assistant.MascotMemory.forImageSet( getImageSet( ) ).addStat( name, amount );
        }
        catch( final Throwable t ) { /* stats must never break a tick */ }
    }

    /** Global Scaling x current dynamic scale: divide screen px by this to get unscaled px. */
    public double statScale( )
    {
        return getGlobalScaling( ) * currentScale;
    }

    private static final java.util.regex.Pattern SIT_NAME = java.util.regex.Pattern.compile( "(?i)(^|[^a-z])sit" );
    private int sitTickAcc = 0;

    void tick( final LocalLighting localLighting )
    {
        if (isMoveFainted()) {
            if (badgeShown) { statusBadge.clear(); badgeShown = false; }
            if (wakeFromMoveFaint || System.nanoTime() - moveFaintUntil >= 0) recoverFromMoveFaint();
            return;
        }
        if( fainted && ++faintTicks > FAINT_MAX_TICKS )
        {
            dispose( );
            return;
        }
        startRequestedWindowAction();
        startRequestedTransform();
        startRequestedMove();
        enforceSleep();
        fireStreamShots();
        battleTick();
        if(faceReactionEngine!=null && !isFaceReactionsEnabled()) {
            faceReactionEngine.reset();
            faceReactionExpression=null;
        } else if(isAnimating() && faceReactionEngine!=null) {
            faceReactionExpression=faceReactionEngine.tick(System.currentTimeMillis(),()->
                com.group_finity.mascot.image.FaceReactionEngine.sharedSensors(
                    System.currentTimeMillis(),()->new com.group_finity.mascot.image.FaceReactionEngine.Sensors(
                        environment.getCpuTemp(),environment.getCpuLoad(),
                        environment.getGpuLoad(),environment.getRamLoad())));
        }
        if( isPreviewFrozen( ) && getBehavior( ) != null )
        {
            tickAmbientLighting( localLighting );
            easeTintOpacity( );
        }
        if( isAnimating( ) )
        {
            if( getBehavior( ) != null )
            {
                // Net displacement this tick, captured around the whole behavior step so it is
                // correct regardless of how the action moved: a single pose-velocity step (walk),
                // many physics sub-steps (Fall/Jump/Thrown), or a trailing 0-velocity pose that
                // would otherwise zero it. Individual setAnchor* calls no longer track delta.
                final int tickStartX = anchor.x;
                final int tickStartY = anchor.y;
                try
                {
                    if( faintPlayedOut( ) )
                    {
                        // The faint behavior has played out. Leave without choosing a follow-up behavior.
                        dispose( );
                        return;
                    }
                    // Advance the action clock with movement and pose steps.
                    for (int step = 0, steps = speedSteps(); step < steps && !isDisposed(); step++)
                    {
                        if (step > 0 && usesNormalBehaviorSpeed())
                        {
                            speedStepCarry = 0;
                            break;
                        }
                        if (script == null || !script.step(this))
                        {
                            script = null;
                            heldProp = null;
                            getBehavior( ).next( );
                        }
                        setTime( getTime( ) + 1 );
                    }
                }
                catch( final CantBeAliveException e )
                {
                    log.log( Level.SEVERE, "Fatal Error.", e );
                    Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "CouldNotGetNextBehaviourErrorMessage" ), e );
                    recoverFromFatalBehavior();
                }
                if (isDisposed()) return;
                if( getBehavior( ) instanceof com.group_finity.mascot.behavior.UserBehavior
                    && SIT_NAME.matcher( ( (com.group_finity.mascot.behavior.UserBehavior) getBehavior( ) ).getName( ) ).find( )
                    && ++sitTickAcc >= 25 )   // 25 ticks * 40 ms = 1 s
                {
                    sitTickAcc = 0;
                    recordStat( com.group_finity.mascot.assistant.MascotStats.SAT, 1 );
                }
                lastDeltaX = anchor.x - tickStartX;
                lastDeltaY = anchor.y - tickStartY;

                // Dynamic tint: re-evaluate expressions each tick so tint tracks sensors
                // even when the Tint action is no longer the active action.
                final boolean lightingForced = Main.getInstance( ) != null && Main.getInstance( ).isAmbientLightingForced( this );
                if( !lightingForced && tintVarMap != null && ( tintTargetVar != null || tintColorVar != null ) )
                {
                    if( tintTargetVar != null )
                    {
                        try
                        {
                            tintTargetVar.initFrame( );
                            double t = ( (Number) tintTargetVar.get( tintVarMap ) ).doubleValue( );
                            tintTargetOpacity = (float) Math.max( 0.0, Math.min( 1.0, t ) );
                        }
                        catch( Exception e ) { /* ignore */ }
                    }
                    if( tintColorVar != null )
                    {
                        try
                        {
                            tintColorVar.initFrame( );
                            Object hexObj = tintColorVar.get( tintVarMap );
                            if( hexObj == null ) throw new Exception( "null color" );
                            String hex = hexObj.toString( );
                            if( hex.startsWith( "#" ) ) hex = hex.substring( 1 );
                            if( hex.length( ) >= 6 )
                            {
                                tintTargetR = Math.max( 0, Math.min( 255, Integer.parseInt( hex.substring( 0, 2 ), 16 ) ) );
                                tintTargetG = Math.max( 0, Math.min( 255, Integer.parseInt( hex.substring( 2, 4 ), 16 ) ) );
                                tintTargetB = Math.max( 0, Math.min( 255, Integer.parseInt( hex.substring( 4, 6 ), 16 ) ) );
                            }
                        }
                        catch( Exception e ) { /* ignore */ }
                        // Lerp current channels toward target, then rebuild tintColor
                        tintCurrentR += ( tintTargetR - tintCurrentR ) * tintLerpFactor;
                        tintCurrentG += ( tintTargetG - tintCurrentG ) * tintLerpFactor;
                        tintCurrentB += ( tintTargetB - tintCurrentB ) * tintLerpFactor;
                        tintColor = new java.awt.Color( (int) tintCurrentR, (int) tintCurrentG, (int) tintCurrentB );
                    }
                }
                tickAmbientLighting( localLighting );
                easeTintOpacity( );

                // Track last known good on-screen position for recovery.
                final java.awt.Rectangle b = getBounds( );
                if( b != null && environment.getScreen( ).toRectangle( ).intersects( b ) )
                {
                    if( savedAnchor == null ) savedAnchor = new Point();
                    savedAnchor.x = anchor.x;
                    savedAnchor.y = anchor.y;
                    savedBehaviorName = getCurrentBehaviorName( );
                }

            }
            
            if( debugWindow != null && behavior != null )
            {
                debugWindow.setBehaviour( behavior.toString( ).substring( 9, behavior.toString( ).length( ) - 1 ).replaceAll( "([a-z])(IE)?([A-Z])", "$1 $2 $3" ).replaceAll( "  ", " " ) );
                debugWindow.setVariables( debugVariables( ) );
                debugWindow.setShimejiX( anchor.x );
                debugWindow.setShimejiY( anchor.y );
                debugWindow.setDeltaX( lastDeltaX );
                debugWindow.setDeltaY( lastDeltaY );
                
                Area activeWindow = environment.getActiveIE( );
                debugWindow.setWindowTitle( environment.getActiveIETitle( ) );
                debugWindow.setWindowX( activeWindow.getLeft( ) );
                debugWindow.setWindowY( activeWindow.getTop( ) );
                debugWindow.setWindowWidth( activeWindow.getWidth( ) );
                debugWindow.setWindowHeight( activeWindow.getHeight( ) );
                
                Area workArea = environment.getWorkArea( );
                debugWindow.setEnvironmentX( workArea.getLeft( ) );
                debugWindow.setEnvironmentY( workArea.getTop( ) );
                debugWindow.setEnvironmentWidth( workArea.getWidth( ) );
                debugWindow.setEnvironmentHeight( workArea.getHeight( ) );
                debugWindow.setCpuTemp( environment.getCpuTemp( ) );
                debugWindow.setCpuLoad( environment.getCpuLoad( ) );
                debugWindow.setGpuTemp( environment.getGpuTemp( ) );
                debugWindow.setGpuLoad( environment.getGpuLoad( ) );
                debugWindow.setRamLoad( environment.getRamLoad( ) );
                debugWindow.setBatteryLevel( environment.getBatteryLevel( ) );
                debugWindow.setPopulation( getTotalCount( ), getCount( ) );
                if( behavior instanceof com.group_finity.mascot.behavior.UserBehavior )
                {
                    com.group_finity.mascot.action.Action act = ( (com.group_finity.mascot.behavior.UserBehavior)behavior ).getAction( );
                    // Drill into ComplexAction (Sequence/Select) to get the active leaf action
                    while( act instanceof com.group_finity.mascot.action.ComplexAction )
                    {
                        com.group_finity.mascot.action.Action child = ( (com.group_finity.mascot.action.ComplexAction)act ).getCurrentChildAction( );
                        if( child == null ) break;
                        act = child;
                    }
                    if( act instanceof com.group_finity.mascot.action.ActionBase )
                    {
                        com.group_finity.mascot.action.ActionBase ab = (com.group_finity.mascot.action.ActionBase)act;
                        try
                        {
                            int remaining;
                            if( act instanceof com.group_finity.mascot.action.Move )
                            {
                                // For Move/Walk: live distance-to-target / velocity countdown
                                remaining = ( (com.group_finity.mascot.action.Move)act ).getEstimatedDuration( );
                            }
                            else
                            {
                                int duration = ab.getDuration( );
                                if( duration == Integer.MAX_VALUE )
                                {
                                    // No Duration attr: try animation pose sum (covers Animate type)
                                    try
                                    {
                                        com.group_finity.mascot.animation.Animation anim = ab.getAnimation( );
                                        duration = ( anim != null ) ? anim.getDuration( ) : Integer.MAX_VALUE;
                                    }
                                    catch( Exception ex2 ) { }
                                }
                                remaining = ( duration == Integer.MAX_VALUE )
                                    ? Integer.MAX_VALUE
                                    : duration - ab.getTime( );
                            }
                            debugWindow.setActionTimer( remaining );
                        }
                        catch( com.group_finity.mascot.exception.VariableException ex ) { }
                    }
                }
            }
        }

        // ── Behavior tooltip overlay ──────────────────────────────────────────
        if( tooltipEnabled && isAnimating( ) )
        {
            final String bname = getCurrentBehaviorName( );
            final java.awt.Rectangle bounds = getBounds( );
            if( bname != null && bounds != null )
            {
                // Compute the action timer the same way the debug window does
                int remaining = Integer.MAX_VALUE;
                if( behavior instanceof com.group_finity.mascot.behavior.UserBehavior )
                {
                    com.group_finity.mascot.action.Action act =
                        ( (com.group_finity.mascot.behavior.UserBehavior) behavior ).getAction( );
                    while( act instanceof com.group_finity.mascot.action.ComplexAction )
                    {
                        com.group_finity.mascot.action.Action child =
                            ( (com.group_finity.mascot.action.ComplexAction) act ).getCurrentChildAction( );
                        if( child == null ) break;
                        act = child;
                    }
                    if( act instanceof com.group_finity.mascot.action.ActionBase )
                    {
                        com.group_finity.mascot.action.ActionBase ab =
                            (com.group_finity.mascot.action.ActionBase) act;
                        try
                        {
                            if( act instanceof com.group_finity.mascot.action.Move )
                            {
                                remaining = ( (com.group_finity.mascot.action.Move) act ).getEstimatedDuration( );
                            }
                            else
                            {
                                int duration = ab.getDuration( );
                                if( duration == Integer.MAX_VALUE )
                                {
                                    try
                                    {
                                        com.group_finity.mascot.animation.Animation anim = ab.getAnimation( );
                                        duration = ( anim != null ) ? anim.getDuration( ) : Integer.MAX_VALUE;
                                    }
                                    catch( Exception ignored ) { }
                                }
                                remaining = ( duration == Integer.MAX_VALUE )
                                    ? Integer.MAX_VALUE
                                    : duration - ab.getTime( );
                            }
                        }
                        catch( com.group_finity.mascot.exception.VariableException ignored ) { }
                    }
                }
                if( mascotTooltip == null )
                    mascotTooltip = new MascotTooltip( );
                mascotTooltip.update( getBehaviorHistory( ), bname, remaining, bounds, anchor.x, anchor.y );
            }
        }
        else if( !tooltipEnabled && mascotTooltip != null )
        {
            mascotTooltip.dispose( );
            mascotTooltip = null;
        }

        // ── Assistant overlay repositioning + spontaneous comments ──────────────
        // Reposition runs unconditionally so Say-action bubbles follow the mascot
        // even when assistant mode is off.
        {
            final java.awt.Rectangle ab = getBounds( );
            if( ab != null )
            {
                // Prune fully despawned bubbles; reposition the live ones — single pass.
                java.util.List<com.group_finity.mascot.assistant.AssistantBubble> dead = null;
                Rectangle bubbleWorkArea = null;
                Rectangle bubbleWallArea = null;
                final var statusPlacement = statusBadge.visiblePlacement();
                for( final com.group_finity.mascot.assistant.AssistantBubble b : activeBubbles )
                {
                    if( b.isFullyDespawned() )
                    {
                        if( dead == null ) dead = new java.util.ArrayList<>();
                        dead.add( b );
                    }
                    else
                    {
                        b.setMascotRef( anchor.x, anchor.y, isLookRight( ) );
                        if( bubbleWorkArea == null )
                        {
                            bubbleWorkArea = environment.getWorkArea().toRectangle();
                            bubbleWallArea = bubbleWalls( ab, bubbleWorkArea );
                        }
                        b.setPlacementBounds( bubbleWorkArea, bubbleWallArea );
                        b.setStatusPlacement( statusPlacement );
                        b.setFadeHeld( isDragging( ) ); // covers bubbles created mid-drag
                        b.reposition( ab );
                    }
                }
                if( dead != null )
                {
                    activeBubbles.removeAll( dead );
                    if( dead.contains( assistantBubble ) ) assistantBubble = null;
                    if( dead.contains( timerBubble ) )     timerBubble     = null;
                    final java.util.List<com.group_finity.mascot.assistant.AssistantBubble> toDispose = dead;
                    javax.swing.SwingUtilities.invokeLater( () -> toDispose.forEach(
                        com.group_finity.mascot.assistant.AssistantBubble::dispose ) );
                }
                var input = activeDialog;
                if (input != null) input.reposition(ab);
            }
        }
        if( assistantMode && com.group_finity.mascot.assistant.AssistantShared.aiEnabled() )
        {

            // Spontaneous window comment — counter advances every tick regardless of bubble
            // visibility. AssistantBubble stacks messages so a visible bubble is not a blocker.
            // Only gate the actual fire on dialogFree to avoid interrupting active user input.
            final boolean dialogFree = activeDialog == null;
            if( com.group_finity.mascot.assistant.SituationModel.isActive() )
            {
                // ── Salience-triggered proactivity (activity-aware) ──
                // Speak when a FRESH salient signal lands — a real change (window switch,
                // audio start/stop, state flip) OR an ambient pulse during sustained
                // activity (incl. a long video — "focused" but audio playing). The 2-min
                // global cooldown is the spacing floor; only genuine idle and silent
                // deep-work produce no signal, so the companion goes quiet there.
                spontaneousTickCounter++;
                if( spontaneousTickCounter >= SALIENCE_CHECK_TICKS && dialogFree )
                {
                    spontaneousTickCounter = 0;
                    final long stamp = com.group_finity.mascot.assistant.SituationModel
                        .getInstance().salientStamp();
                    final boolean fresh = stamp > lastReactedSalientStamp;
                    if( fresh ) lastReactedSalientStamp = stamp;
                    if( fresh && ( !com.group_finity.mascot.assistant.AssistantShared.embeddedBackgroundDeferred()
                                    || !com.group_finity.mascot.assistant.AiSettings.isEmbedded() ) )
                    {
                        if( ollamaClient == null ) ollamaClient = createOllamaClient();
                        // Title fetch can block on a busy foreground app — off the tick thread.
                        new Thread( () ->
                        {
                            final String title = getActiveWindowTitle();
                            if( title == null || title.isEmpty() ) return;
                            final long now = System.currentTimeMillis();
                            final long last = globalSpontaneousLastFiredMs.get();
                            if( now - last >= GLOBAL_SPONTANEOUS_COOLDOWN_MS
                                    && globalSpontaneousLastFiredMs.compareAndSet( last, now ) )
                            {
                                lastSpontaneousTitle = title;
                                log.info( "[Spontaneous] salience-triggered (" + getImageSet() + ")" );
                                fireSpontaneousComment( title );
                            }
                            else
                            {
                                log.info( "[Spontaneous] salient event but global cooldown active — skipping for "
                                    + getImageSet() );
                            }
                        }, "spontaneous-title-fetch" ).start();
                    }
                }
            }
            else
            {
                // ── Legacy timer-driven fallback (SituationModel disabled) ──
                if( spontaneousNextTrigger < 0 )
                {
                    final int r = SPONTANEOUS_MAX_TICKS - SPONTANEOUS_MIN_TICKS;
                    spontaneousNextTrigger = SPONTANEOUS_MIN_TICKS
                        + Math.max( spontaneousRng.nextInt(r), spontaneousRng.nextInt(r) );
                }
                spontaneousTickCounter++;
                if( spontaneousTickCounter >= spontaneousNextTrigger && dialogFree )
                {
                    spontaneousTickCounter = 0;
                    final int range = SPONTANEOUS_MAX_TICKS - SPONTANEOUS_MIN_TICKS;
                    spontaneousNextTrigger = SPONTANEOUS_MIN_TICKS
                        + Math.max( spontaneousRng.nextInt( range ),
                                    spontaneousRng.nextInt( range ) );
                    if( ollamaClient == null ) ollamaClient = createOllamaClient();
                    new Thread( () ->
                    {
                        final String title = getActiveWindowTitle();
                        log.info( "[Spontaneous] tick fired — title=\"" + title
                            + "\" last=\"" + lastSpontaneousTitle + "\"" );
                        if( title != null && !title.isEmpty()
                                && !title.equals( lastSpontaneousTitle ) )
                        {
                            final long now = System.currentTimeMillis();
                            final long last = globalSpontaneousLastFiredMs.get();
                            if( now - last >= GLOBAL_SPONTANEOUS_COOLDOWN_MS
                                    && globalSpontaneousLastFiredMs.compareAndSet( last, now ) )
                            {
                                lastSpontaneousTitle = title;
                                fireSpontaneousComment( title );
                            }
                            else
                            {
                                log.info( "[Spontaneous] Global cooldown active — skipping for " + getImageSet() );
                            }
                        }
                    }, "spontaneous-title-fetch" ).start();
                }
            }

            // Audio transcript reaction — independent cadence, not gated on bubbleFree
            // (AssistantBubble stacks messages so a visible bubble is fine)
            // Start capture eagerly so the buffer is full before the first tick fires.
            if( audioBuffer == null )
                com.group_finity.mascot.assistant.AssistantShared.ensureAudioBuffer();
            if( audioNextTrigger < 0 )
            {
                final int ar = AUDIO_MAX_TICKS - AUDIO_MIN_TICKS;
                audioNextTrigger = AUDIO_MIN_TICKS
                    + Math.max( spontaneousRng.nextInt(ar), spontaneousRng.nextInt(ar) );
            }
            audioTickCounter++;
            if( audioTickCounter >= audioNextTrigger )
            {
                audioTickCounter = 0;
                // Max of two rolls: usually longer, occasionally short
                final int audioRange = AUDIO_MAX_TICKS - AUDIO_MIN_TICKS;
                audioNextTrigger = AUDIO_MIN_TICKS
                    + Math.max( spontaneousRng.nextInt( audioRange ),
                                spontaneousRng.nextInt( audioRange ) );
                log.info( "[Audio] Tick fired for " + getImageSet() );
                if( audioBuffer != null )
                {
                    final long nowA = System.currentTimeMillis();
                    if( nowA - globalAudioLastFiredMs.get() >= GLOBAL_AUDIO_COOLDOWN_MS )
                    {
                        globalAudioLastFiredMs.set( nowA );
                        fireAudioReaction();
                    }
                    else
                    {
                        log.info( "[Audio] Global cooldown active — skipping for " + getImageSet() );
                    }
                }
            }

            // Vision screen-glance reaction — gated on dialogFree (don't interrupt user)
            if( visionNextTrigger < 0 )
            {
                final int vr = VISION_MAX_TICKS - VISION_MIN_TICKS;
                visionNextTrigger = VISION_MIN_TICKS
                    + Math.max( spontaneousRng.nextInt(vr), spontaneousRng.nextInt(vr) );
            }
            visionTickCounter++;
            if( visionTickCounter >= visionNextTrigger && dialogFree )
            {
                visionTickCounter = 0;
                final int visionRange = VISION_MAX_TICKS - VISION_MIN_TICKS;
                visionNextTrigger = VISION_MIN_TICKS
                    + Math.max( spontaneousRng.nextInt( visionRange ),
                                spontaneousRng.nextInt( visionRange ) );
                log.info( "[Vision] Spontaneous tick fired for " + getImageSet() );
                final long nowV = System.currentTimeMillis();
                if( nowV - globalVisionLastFiredMs.get() >= GLOBAL_VISION_COOLDOWN_MS )
                {
                    globalVisionLastFiredMs.set( nowV );
                    fireVisionReaction();
                }
                else
                {
                    log.info( "[Vision] Global cooldown active — skipping for " + getImageSet() );
                }
            }
        }
    }

    // Drains queued tint-composite requests for this mascot, one at a time. Checks the
    // shared tintCache before doing any Java2D work — if another mascot (very often a
    // clone of this same character reacting to the same sensor value) already built a
    // composite for this quantized (frame, color, opacity) combination, this is just a
    // hashmap lookup, not a re-composite. Single-flight per mascot via tintRenderInFlight
    // so this mascot's own dispatch never overlaps itself; only the newest request
    // matters — if falling behind, in-between frames are dropped rather than queued.
    private void drainTintQueue()
    {
        try
        {
            TintRequest req;
            while ( ( req = pendingTintRequest.getAndSet( null ) ) != null )
            {
                final TintRequest r = req;
                if (r.color == null) {
                    if (isMoveFainted() && !isDisposed()) {
                        getWindow().updateImage( graySprite(r.src), r.bounds );
                    }
                    continue;
                }
                if (isMoveFainted() || isDisposed()) continue;
                if( tintCache.size() > TINT_CACHE_CAP ) tintCache.clear();
                com.group_finity.mascot.image.NativeImage composited = tintCache.computeIfAbsent(
                    new TintKey( r.src, r.color, r.opacity ),
                    k -> buildTintComposite( r.src, r.color, r.opacity, r.straightAlpha ) );
                getWindow().updateImage( composited, r.bounds );
            }
        }
        finally
        {
            tintRenderInFlight.set( false );
            // Catch the race where a new request landed after the loop's last check but
            // before tintRenderInFlight cleared.
            if ( pendingTintRequest.get() != null && tintRenderInFlight.compareAndSet( false, true ) )
            {
                TINT_POOL.submit( this::drainTintQueue );
            }
        }
    }

    private void queueTint(MascotImage frame, Rectangle bounds)
    {
        var source = frame.getBufferedImage();
        pendingTintRequest.set(new TintRequest(source, tintColor, tintCurrentOpacity, bounds, frame.usesStraightAlpha()));
        lastQueuedTintSource = source;
        lastQueuedTintBucket = TintBucket.of(tintColor.getRGB(), tintCurrentOpacity);
        if (tintRenderInFlight.compareAndSet(false, true)) TINT_POOL.submit(this::drainTintQueue);
    }

    /** True when the window is already set to show the composite for this frame and the current tint. */
    private boolean showsCurrentTintComposite(java.awt.image.BufferedImage source)
    {
        return source == lastQueuedTintSource
            && TintBucket.of(tintColor.getRGB(), tintCurrentOpacity) == lastQueuedTintBucket;
    }

    /** Repaint the already rendered frame without advancing movement, faces, or sounds. */
    void refreshAmbientTint(LocalLighting localLighting)
    {
        if (!receivingAmbientLight || isDisposed() || isMoveFainted() || (!isAnimating() && !isPreviewFrozen())
            || lastAppliedImage == null || lastAppliedBounds == null) return;
        Rectangle bounds = lastAppliedBounds;
        int x = bounds.x + bounds.width / 2, y = bounds.y + bounds.height / 2;
        int raw = com.group_finity.mascot.environment.ScreenLight.peekRgbAt(x, y);
        if (raw < 0 || raw == lastRawScreenLight || !getWindow().asComponent().isVisible()) return;
        Main main = Main.getInstance();
        if (main == null || !main.getAmbientLightingFor(this) || hasOwnTint(main)) return;
        var source = lastAppliedImage.getBufferedImage();
        if (source == null) return;
        boolean firstLight = !lightingTintActive;
        if (!updateAmbientTint(localLighting, LightingProfiles.current(main.getProperties()), x, y, raw)) return;
        if (firstLight) tintCurrentOpacity = tintTargetOpacity;
        if (tintCurrentOpacity > .001f
            && (tintColor.getRGB() != lastTintRgb || tintCurrentOpacity != lastTintOpacity))
        {
            if (!showsCurrentTintComposite(source)) queueTint(lastAppliedImage, bounds);
            lastTintRgb = tintColor.getRGB();
            lastTintOpacity = tintCurrentOpacity;
        }
    }

    public void apply( )
    {
        if (isMoveFainted()) {
            if (!moveFaintPainted) {
                var frame = lastAppliedImage == null ? getImage() : lastAppliedImage;
                if (frame != null && frame.getBufferedImage() != null) {
                    Rectangle bounds = lastAppliedBounds == null ? getBounds() : lastAppliedBounds;
                    pendingTintRequest.set(new TintRequest(frame.getBufferedImage(), null, 0, bounds, false));
                    moveFaintPainted = true;
                    if (tintRenderInFlight.compareAndSet(false, true)) TINT_POOL.submit(this::drainTintQueue);
                }
            }
            return;
        }
        if (isAnimating() || isPreviewFrozen())
        {
            // currentScale is updated directly by Scale.tick() — nothing to do here

            // Make sure there's an image
            if (getImage() != null)
            {
                MascotImage displayImage = getImage();
                Rectangle bounds;

                // A short-lived burst or substitute cannot show an unscaled placeholder
                // while waiting for the asynchronous size cache.
                final String imageSet = getImageSet();
                if( exactScale || (ownerId >= 0 && Math.abs(currentScale - 1.0) > .005) )
                {
                    final MascotImage frame = getImage();
                    final com.group_finity.mascot.image.ScalableNativeImage scalable =
                        scalables.computeIfAbsent( frame, img -> new com.group_finity.mascot.image.ScalableNativeImage( img, imageSet ) );
                    displayImage = scalable.getExact( currentScale );
                    bounds = rememberScaledFrame( frame, displayImage );
                    pendingScaleBuild = null;
                    myScaledFrames.clear();
                    lastDisplayScale = 0.0;
                }
                else if( Math.abs( currentScale - 1.0 ) > 0.005 )
                {
                    // Keep recently displayed animation frames, most recent last.
                    // Warming every frame ever encountered can clog the worker
                    // when size buckets change during a long-running animation.
                    myScaledFrames.remove( getImage() );
                    myScaledFrames.add( getImage() );
                    while( myScaledFrames.size() > SCALE_WARM_FRAME_LIMIT )
                        myScaledFrames.remove( myScaledFrames.iterator().next() );

                    com.group_finity.mascot.image.ScalableNativeImage scalable =
                        scalables.computeIfAbsent( getImage(), img -> new com.group_finity.mascot.image.ScalableNativeImage( img, getImageSet() ) );

                    // Prioritize the actual visible sprite over background warmups.
                    MascotImage scaled = scalable.get( currentScale );

                    // When the size bucket changes, queue only this mascot's recent
                    // frames for gradual background warming. The shared scalables map
                    // also contains other characters' frames, which must not be queued.
                    // Frames still building use the last good image below.
                    double roundedScale = com.group_finity.mascot.image.ScalableNativeImage.quantizeScale( currentScale );
                    if( roundedScale != lastDisplayScale )
                    {
                        pendingScaleBuild = new java.util.ArrayDeque<>();
                        // Prefer recent animation frames; the active one is
                        // already requested above and needs no warmup.
                        for( MascotImage frame : myScaledFrames )
                            if( frame != getImage() ) pendingScaleBuild.addFirst( frame );
                        lastDisplayScale = roundedScale;
                    }
                    // Don't let speculative warmups queue ahead of the frame
                    // the player can currently see. The worker can catch up
                    // with its current bucket first, then warm nearby frames.
                    if( pendingScaleBuild != null && scalable.hasScale( roundedScale ) )
                    {
                        for( int i = 0; i < SCALE_BUILDS_PER_TICK && !pendingScaleBuild.isEmpty(); i++ )
                        {
                            MascotImage frame = pendingScaleBuild.poll();
                            com.group_finity.mascot.image.ScalableNativeImage sni = scalables.get( frame );
                            if( sni != null ) sni.get( roundedScale );
                        }
                        if( pendingScaleBuild.isEmpty() ) pendingScaleBuild = null;
                    }

                    if( scaled != null )
                    {
                        displayImage = scaled;
                        bounds = rememberScaledFrame( scalable.getSource(), scaled );
                    }
                    else if( lastScaledImage != null )
                    {
                        // Keep the previous bitmap registered to its own pose while scaling catches up.
                        displayImage = lastScaledImage;
                        bounds = scaledFrameBounds();
                    }
                    else
                    {
                        bounds = getBounds();
                    }
                }
                else
                {
                    // scalables itself is shared now — do NOT null it here, other mascots
                    // (including other clones of this same character) may still be using
                    // the cached ScalableNativeImage entries it holds. Only this instance's
                    // own tracking state resets.
                    pendingScaleBuild = null;
                    myScaledFrames.clear();
                    lastScaledImage = lastScaledSource = null;
                    bounds = getBounds();
                    lastDisplayScale = 0.0;
                }

                final MascotImage displaySource = lastScaledSource == null ? getImage() : lastScaledSource;
                // Eye variants are prepared once for each frame/expression/color
                // bucket and shared across clones. Apply AFTER scaling to preserve
                // existing anchor positions and support dynamic resize.
                if( transformOrigin != null || DynamicFace.supports( getImageSet(), displaySource ) )
                {
                    final var faceDefinition = transformOrigin != null
                        ? com.group_finity.mascot.image.FaceDefinition.forSet(transformOrigin)
                        : com.group_finity.mascot.image.FaceDefinition.forImage(displaySource.getSourcePath());
                    final var colors=faceDefinition==null ? com.group_finity.mascot.image.FaceColorProfile.DEFAULT : faceDefinition.colorProfile();
                    int colorStep = 0;
                    final var actionFace=getXmlFaceOverrides();
                    final var reactionColor=faceReactionExpression!=null && faceReactionEngine!=null
                        ? faceReactionEngine.activeColor() : null;
                    final var choice=com.group_finity.mascot.image.FaceControl.color(faceDefaults,faceTrackingOverride,reactionColor,actionFace);
                    FaceColorSource source=choice.fixed()!=null ? FaceColorSource.BLUE : FaceColorSource.valueOf(choice.source());
                    if( source != lastFaceColorSource )
                    {
                        lastFaceColorSource = source;
                        smoothedFaceSensor = Double.NaN;
                        nextFaceSensorSample = 0;
                    }
                    if( source != FaceColorSource.BLUE )
                    {
                        long now = System.currentTimeMillis();
                        if( now >= nextFaceSensorSample )
                        {
                            double observed = switch(source) {
                                case CPU_TEMP -> getEnvironment().getCpuTemp();
                                case CPU_LOAD -> getEnvironment().getCpuLoad();
                                case RAM_LOAD -> getEnvironment().getRamLoad();
                                case GPU_LOAD -> getEnvironment().getGpuLoad();
                                case BLUE -> -1;
                            };
                            if( observed >= 0 && Double.isFinite(observed) )
                                smoothedFaceSensor = Double.isNaN(smoothedFaceSensor) ? observed
                                    : smoothedFaceSensor * .8 + observed * .2;
                            else smoothedFaceSensor = Double.NaN;
                            nextFaceSensorSample = now + 500;
                        }
                        colorStep = source == FaceColorSource.CPU_TEMP
                            ? colors.temperatureStep(smoothedFaceSensor)
                            : colors.usageStep(smoothedFaceSensor);
                    }
                    java.awt.Color explicitColor=choice.fixed();
                    var cast=getActiveVisorBeam();
                    if(cast!=null) {
                        colorStep=cast.getVisorColorStepOverride();
                        explicitColor=cast.getVisorFaceColorOverride();
                    }
                    lastRenderedFaceColorStep=colorStep;
                    lastRenderedFaceColor=explicitColor!=null ? explicitColor : colors.colorAt(colorStep);
                    final String expression=com.group_finity.mascot.image.FaceControl.expression(faceDefaults,faceReactionExpression,actionFace);
                    displayImage = transformOrigin == null
                        ? DynamicFace.variant(displayImage, displaySource, expression, colorStep,
                            DynamicFace.orientationHint(displaySource), explicitColor)
                        : DynamicFace.disguise(displayImage, displaySource, transformOrigin, expression, lastRenderedFaceColor);
                    lastDebugFaceExpression=expression;
                    lastDebugFaceTrigger=com.group_finity.mascot.image.FaceControl.expressionTrigger(
                        faceReactionExpression,faceReactionEngine==null ? null : faceReactionEngine.activeTrigger(),actionFace);
                }
                else
                {
                    lastDebugFaceExpression=null;
                    lastDebugFaceTrigger=null;
                }

                final var prop = heldProp;
                if( prop != null && getBehavior( ) instanceof com.group_finity.mascot.behavior.UserBehavior user
                        && user.getName( ).startsWith( com.group_finity.mascot.invent.Inventor.PREFIX ) )
                    propOverlay.show( prop, getAnchor( ), getGlobalScaling( ) * currentScale, isLookRight( ) );
                else propOverlay.hide( );

                publishCollision( displayImage, bounds );

                final boolean tintActive = tintColor != null && tintCurrentOpacity > 0.001f;
                final boolean visible    = getWindow().asComponent().isVisible();

                // Dirty-check: when this is the SAME frame at the SAME position as last apply
                // (and no animated tint is overlaying it), the layered window already shows
                // exactly this — re-running UpdateLayeredWindow/setBounds is pure waste. Skipping
                // it for the many static mascots is what removes the per-tick render pile-up.
                // (Tint is sensor-animated, so a tinted mascot must always re-composite.)
                final int tintRgbNow = tintActive ? tintColor.getRGB( ) : 0;
                final float tintOpNow = tintActive ? tintCurrentOpacity : 0f;
                final boolean unchanged = visible
                    && tintRgbNow == lastTintRgb && tintOpNow == lastTintOpacity
                    && displayImage == lastAppliedImage
                    && bounds.equals( lastAppliedBounds );

                if( !unchanged )
                {
                    // Display visibility toggle stays synchronous — cheap, and shouldn't wait
                    // on either async path below.
                    if (!visible)
                    {
                        getWindow().asComponent().setVisible(true);
                    }

                    // Reposition immediately so hit-testing/collision (which reads the Swing
                    // component's bounds) stays live with the tick loop even though the pixel
                    // update for a tinted mascot may now lag by up to one composite cycle —
                    // the same one-cycle tradeoff already accepted for the async blit below.
                    // Only when needed. Component.setBounds is a SYNCHRONOUS native call that holds
                    // the AWT tree lock and waits on the AWT-Windows thread; with ~30 mascots a slow
                    // toolkit thread stalled the tick for seconds and blocked the Swing EDT (the
                    // "whole program freezes" thread dump, Nov 2026). UpdateLayeredWindow below
                    // already moves AND resizes the native window, and AWT picks the new bounds up
                    // from the resulting window messages, so steady-state frames skip it.
                    if( !visible || lastAppliedBounds == null || displayImage.getImage( ) == null )
                        getWindow().asComponent().setBounds(bounds);

                    // Set Images — apply tint overlay if active
                    if( tintActive )
                    {
                        java.awt.image.BufferedImage src = displayImage.getBufferedImage( );
                        if( src != null )
                        {
                            // Tint compositing (Java2D draw+fill) is expensive and was the
                            // actual bottleneck for CPU/sensor-reactive mascots — moved off
                            // the tick thread. Snapshot color/opacity now since they're
                            // mutated on the tick thread and would race if read later on
                            // the worker.
                            if( !( showsCurrentTintComposite( src ) && bounds.equals( lastAppliedBounds ) ) )
                                queueTint(displayImage, bounds);
                        }
                        else
                        {
                            lastQueuedTintSource = null;
                            getWindow( ).updateImage( displayImage.getImage( ), bounds );
                        }
                    }
                    else
                    {
                        lastQueuedTintSource = null;
                        // A pure translation preserves the X Shape mask and the existing pixels.
                        if (com.sun.jna.Platform.isLinux() && visible && displayImage == lastAppliedImage
                                && lastTintOpacity == 0f && lastAppliedBounds != null
                                && bounds.width == lastAppliedBounds.width && bounds.height == lastAppliedBounds.height
                                && getWindow().showingImage(displayImage.getImage()))
                            getWindow().asComponent().setLocation(bounds.x, bounds.y);
                        else
                            getWindow( ).updateImage( displayImage.getImage( ), bounds );
                    }

                    // Remember what we composited. A tinted frame is never cached (it animates
                    // every tick), so the next tick always re-composites it.
                    lastAppliedImage  = displayImage;
                    lastTintRgb       = tintRgbNow;
                    lastTintOpacity   = tintOpNow;
                    var resultBadge = diceResultBadge;
                    if (resultBadge != null && !bounds.equals(lastAppliedBounds))
                        resultBadge.moveTo(getAnchor().x - bounds.width / 2, bounds.y, bounds.width, bounds.height);
                    lastAppliedBounds = bounds;
                    final int beamBaseW = displaySource.getSize().width;
                    final int beamBaseH = displaySource.getSize().height;
                    beamAnchorX=getAnchor().x;
                    beamAnchorY=getAnchor().y;
                    beamScaleX=bounds.width*getGlobalScaling()/Math.max(1,beamBaseW);
                    beamScaleY=bounds.height*getGlobalScaling()/Math.max(1,beamBaseH);
                }
            }
            else
            {
                com.group_finity.mascot.environment.CollisionRegistry.remove( id );
                if( getWindow().asComponent().isVisible() )
                {
                    getWindow().asComponent().setVisible(false);
                }
            }
            
            // play sound if requested
            if( isAnimating( ) && !Sounds.isMuted( ) && sound != null && Sounds.contains( sound ) )
            {
                synchronized( log )
                {
                    Clip clip = Sounds.getSound( sound );
                    if( !clip.isRunning( ) )
                    {
                        final float vol = getImageSetVolume( );  // 0.0 (mute) .. 1.0 (full)
                        if( vol > 0f )
                        {
                            applyClipGain( clip, sound, vol );
                            clip.stop( );
                            clip.setMicrosecondPosition( 0 );
                            clip.start( );
                            // Tell the situational model we just made noise, so its audio
                            // signal (WASAPI loopback) doesn't read our own SFX as the user's.
                            com.group_finity.mascot.assistant.SituationModel.noteSelfAudio( );
                        }
                    }
                }
            }
        }
    }

    private void parsePeerToneLine( final String payload, final com.group_finity.mascot.assistant.MascotMemory memory )
    {
        new com.group_finity.mascot.assistant.AssistantMemory( this ).parsePeerToneLine( payload, memory );
    }

    /** True if {@code name} matches a real loaded image set (case-insensitive). Used to
     *  reject hallucinated / non-existent peer names before they enter peerTones. */

    void maybeSummarizeMemory( )
    {
        new com.group_finity.mascot.assistant.AssistantMemory( this ).maybeSummarizeMemory( );
    }

    public void applyBubbleSettings()
    {
        for( final com.group_finity.mascot.assistant.AssistantBubble b : activeBubbles )
            b.applySettings();
        // Reset client so next request uses the newly selected model
        ollamaClient = null;
    }

    void ensureFreshBubble( )
    {
        new com.group_finity.mascot.assistant.AssistantSupport( this ).ensureFreshBubble( );
    }

    String weatherContext( final String userText )
    {
        return new com.group_finity.mascot.assistant.AssistantPrompts( this ).weatherContext( userText );
    }

    static String captureScreenBase64( ) throws java.awt.AWTException, java.io.IOException
    {
        return com.group_finity.mascot.assistant.AssistantSupport.captureScreenBase64( );
    }

    void handleScreenQuery( final String userText, final String system, final OllamaClient client )
    {
        new com.group_finity.mascot.assistant.AssistantReplies( this ).handleScreenQuery( userText, system, client );
    }

    static String audioSnapshotContext( )
    {
        return com.group_finity.mascot.assistant.AssistantPrompts.audioSnapshotContext( );
    }

    static OllamaClient createOllamaClient( )
    {
        return com.group_finity.mascot.assistant.AssistantSupport.createOllamaClient( );
    }

    public void say( final String text )
    {
        javax.swing.SwingUtilities.invokeLater( ( ) ->
        {
            if (isDisposed()) return;
            if( assistantBubble == null )
            {
                assistantBubble = new com.group_finity.mascot.assistant.AssistantBubble( this::handleReply, getImageSet() );
                assistantBubble.setMascotRef( anchor.x, anchor.y, isLookRight( ) );
                assistantBubble.setStatusPlacement( statusBadge.visiblePlacement() );
                activeBubbles.add( assistantBubble );
            }
            final java.awt.Rectangle b = getBounds( );
            if( b != null )
                // showSay() replaces any previous Say bubble; leaves Ollama bubbles untouched
                assistantBubble.showSay( text, b );
        } );
    }

    final LiveChat liveChat = new LiveChat(this);

    private volatile boolean disposed = false;

    @Override
    public boolean isDisposed( )
    {
        return disposed;
    }

    private static java.util.List<Integer> savedPoints(String text)
    {
        if (text == null) return null;
        try
        {
            var points = new java.util.ArrayList<Integer>();
            for (String part : text.split(",")) points.add(Integer.parseInt(part.strip()));
            return points;
        }
        catch (NumberFormatException invalid) { return null; }
    }

    private static int configuredHitPoints(String imageSet)
    {
        final var config = Main.getInstance().getConfiguration(imageSet);
        return config == null ? BattleMath.DEFAULT_HP : config.getHitPoints();
    }

    private volatile int ownerId = -1;
    private volatile Mascot substitute;
    private Mascot substituteOwner;
    private Point substituteGrabOffset;
    private MoveScript script;

    boolean isSubstituteDoll() { return substituteOwner != null; }

    int battleTargetId() { return isSubstituteDoll() ? substituteOwner.getId() : getId(); }

    Mascot activeSubstitute()
    {
        Mascot doll = substitute;
        return doll != null && !doll.isDisposed() ? doll : null;
    }

    private void clearSubstitute()
    {
        script = null;
        Mascot doll = substitute;
        substitute = null;
        if (doll != null) doll.dispose();
    }
    private boolean ownedMenuMove;
    private Behavior menuMoveBehavior;
    private record BattleReaction(Behavior behavior, Runnable impact) {}
    private BattleReaction battleReaction;

    void setBattleReaction(Behavior reaction, Runnable impact) throws CantBeAliveException
    {
        if (battleReaction != null) return;
        battleReaction = new BattleReaction(reaction, impact);
        setBehavior(reaction);
    }

    public boolean resolveBattleReaction()
    {
        if (battleReaction == null || battleReaction.behavior() != getBehavior()) return false;
        Runnable impact = battleReaction.impact();
        battleReaction = null;
        impact.run();
        return true;
    }
    private Point menuMoveAim;
    private Mascot menuMoveTargetMascot;

    public boolean isMenuMoveCast()
    {
        return ownedMenuMove || (menuMoveBehavior != null && menuMoveBehavior == getBehavior());
    }

    public Point getMenuMoveTarget()
    {
        return menuMoveBehavior == getBehavior() && menuMoveAim != null ? new Point(menuMoveAim) : null;
    }

    public Mascot getMenuMoveTargetMascot()
    {
        return menuMoveBehavior == getBehavior() ? menuMoveTargetMascot : null;
    }

    private void beginMenuMove(Behavior cast, Point aim) throws CantBeAliveException
    {
        menuMoveBehavior = cast;
        menuMoveAim = new Point(aim);
        menuMoveTargetMascot = null;
        double nearest = Double.POSITIVE_INFINITY;
        if (getManager() != null) {
            for (Mascot candidate : getManager().getMascotList()) {
                if (!ForcedInteractions.canHit(this, candidate)) continue;
                var bounds = candidate.getInteractionBounds();
                if (bounds == null || !bounds.contains(aim)) continue;
                double distance = Point.distanceSq(aim.x, aim.y, bounds.getCenterX(), bounds.getCenterY());
                if (distance < nearest) {
                    nearest = distance;
                    menuMoveTargetMascot = candidate;
                }
            }
        }
        setBehavior(cast);
    }
    private volatile BattleMath.Stats ownerStats;

    /**
     * Marks this mascot as a move spawned by {@code owner}. It fights with the owner's stats from this
     * moment on, so the owner fainting or changing form does not change a move already in flight.
     */
    public void setOwner(Mascot owner)
    {
        ownerStats = owner.battleStats();
        ownedMenuMove = owner.isMenuMoveCast();
        ownerId = owner.getId();
    }

    /** Id of the mascot that spawned this one as a move, or -1. */
    int getOwnerId()
    {
        return ownerId;
    }

    private com.group_finity.mascot.config.Configuration battleConfiguration()
    {
        return Main.getInstance().getConfiguration(battleImageSet);
    }

    /** Attack, defense and type: the owner's for a spawned move, else the current image set's pack, else neutral. */
    BattleMath.Stats battleStats()
    {
        if (isItemMascot()) return BattleMath.Stats.DEFAULT;
        final var inherited = ownerStats;
        if (inherited != null) return inherited;
        final var config = battleConfiguration();
        if (config == null) return BattleMath.Stats.DEFAULT;
        var stats = config.getBattleStats();
        var build = build();
        if (!build.ability().isEmpty() && !stats.ability().equals(build.ability()) && config.getBattleAbilities().contains(build.ability()))
            stats = stats.withAbility(build.ability());
        var item = heldItem();
        stats = item == null ? stats : stats.holding(item.name(), item.stat());
        var points = build.points();
        return stats.withPoints(points.get(1), points.get(2), points.get(3), points.get(4), points.get(5));
    }

    /** Stat points spent in this mascot's build: HP, Attack, Defense, Sp. Atk, Sp. Def, Speed. */
    java.util.List<Integer> battlePoints() { return isItemMascot() ? java.util.List.of() : build().points(); }

    /** Maximum HP from the pack's base plus the build's HP points. */
    private int maximumHitPoints()
    {
        var config = battleConfiguration();
        return config == null ? BattleMath.DEFAULT_HP : Math.max(1, config.getBaseHitPoints() + build().points().get(0));
    }

    /** Nano time the held item was used up, 0 while it is in hand. It returns {@link ItemBook#RESTORE_SECONDS} seconds later. */
    private volatile long itemUsedAt;
    private long regenAt;
    private String choiceMove = "";
    private long choiceUntil;

    /** The move a Choice item holder is locked to, or empty when it can use any. */
    String choiceLockedMove()
    {
        var item = heldItem();
        if (item == null || !item.choice() || System.nanoTime() >= choiceUntil) return "";
        return choiceMove;
    }

    /** Call when a move is cast from the Moves menu, so a Choice item can lock it in. */
    void noteMoveCast(String move)
    {
        var item = heldItem();
        if (item == null || !item.choice()) return;
        choiceMove = move;
        choiceUntil = System.nanoTime() + ItemBook.CHOICE_SECONDS * BattleStatus.SECOND;
    }

    /** The item this mascot holds right now, or null when it has none or has used it up. */
    ItemBook.Item heldItem()
    {
        if (isItemMascot()) return null;
        var build = build();
        return build.item().isEmpty() || itemUsedAt != 0 ? null : BattleData.items().find(build.item());
    }

    /** Uses up a Focus Sash. True when this mascot held one. */
    boolean useSash()
    {
        var item = heldItem();
        if (item == null || !item.sash()) return false;
        itemUsedAt = System.nanoTime();
        return true;
    }

    /** Fires a berry-style item once its condition holds, applying its effects to this mascot and using it up. */
    void checkItemUse()
    {
        var item = heldItem();
        if (item == null || item.when() == null || isFainted() || isDisposed() || isMoveFainted()) return;
        var hp = health.snapshot();
        int percent = (int) Math.ceil(hp.remaining() * 100.0 / Math.max(1, hp.maximum()));
        if (!item.when().met(percent, battleStatus.major().name().toLowerCase(java.util.Locale.ROOT))) return;
        itemUsedAt = System.nanoTime();
        for (MoveEffect effect : item.use()) receiveEffect(effect, 0);
    }

    private int fieldScale(String key)
    {
        var item = heldItem();
        return item == null ? 100 : item.fieldExtend().getOrDefault(key, 100);
    }

    private final BattleStatus battleStatus = new BattleStatus();
    private long badgeChangedAt;
    private MascotHealth.Snapshot lastBadgeHealth;
    private int lastBadgeKnockback;
    private BattleStatus.Snapshot lastBadgeStatus;
    private com.group_finity.mascot.effect.StatusBadge.Model badgeModel;
    private final com.group_finity.mascot.effect.StatusBadge statusBadge = new com.group_finity.mascot.effect.StatusBadge();
    private boolean badgeShown;

    BattleStatus battleStatus() { return battleStatus; }

    /** The mascot that cast this one as a move, or this mascot when it is not a spawned move. */
    Mascot battleOwner()
    {
        if (ownerId < 0 || getManager() == null) return this;
        var found = getManager().getMascotById(ownerId);
        Mascot owner = found == null ? null : found.get();
        return owner == null ? this : owner;
    }

    /** Battle stats with this mascot's stat stages, burn and paralysis applied. */
    BattleMath.Stats stagedStats() { return battleOwner().battleStatus.apply(battleStats()); }

    /** Applies one move effect to this mascot: a status condition if its types allow it, or a stat stage change. */
    void receiveEffect(MoveEffect effect, int damageDealt)
    {
        if (isItemMascot()) return;
        long now = System.nanoTime();
        if (effect.isField())
        {
            if (BattleField.SHARED.set(effect.kind(), now, fieldScale(effect.kind()))) com.group_finity.mascot.effect.FieldOverlay.ensureStarted();
        }
        else if (effect.kind().equals("heal")) health.heal(effect.delta());
        else if (effect.kind().equals("drain")) { if (damageDealt > 0) health.healPoints(Math.max(1, damageDealt * effect.delta() / 100)); }
        else if (effect.isStat())
        {
            var book = BattleData.abilities();
            String own = battleStats().ability();
            int delta = effect.delta() * book.stageScale(own);
            if (delta < 0 && !effect.self() && book.dropImmune(own, effect.kind())) return;
            int moved = battleStatus.changeStage(effect.kind(), delta, now);
            if (moved < 0 && !effect.self())
                for (MoveEffect reaction : book.onDrop(own)) if (!reaction.isStat() || reaction.delta() > 0) receiveEffect(reaction, 0);
        }
        else {
            var stats = battleStats();
            if (!effect.kind().equals("cure") && !effect.kind().equals("protect") && BattleField.SHARED.blocks(effect.kind(), now)) return;
            if (BattleData.abilities().statusImmune(stats.ability(), effect.kind())) return;
            battleStatus.inflict(effect.kind(), java.util.List.of(stats.type(), stats.secondaryType()), now);
        }
    }

    private long abilityTickAt, fieldTickAt, fieldSetAt;

    private double speedStepCarry;

    private boolean usesNormalBehaviorSpeed()
    {
        return ownerId >= 0 || isDragging() || getBehavior() instanceof ForcedMotion || isMoveFainted()
            || (getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior ub && ub.isFreeFall());
    }

    /**
     * How many times the behavior advances this tick: 1 normally, 2 at double speed, none on some ticks at half speed.
     * Fractions carry over to the next tick.
     */
    private int speedSteps()
    {
        if (usesNormalBehaviorSpeed())
        {
            speedStepCarry = 0;
            return 1;
        }
        var stats = battleStats();
        double effectiveSpeed = battleStatus.effectiveSpeed(stats.speed())
            * BattleData.abilities().fieldSpeed(stats.ability(), BattleField.SHARED.keys(System.nanoTime()))
            * BattleData.items().speedScale(stats.item());
        speedStepCarry += effectiveSpeed / BattleMath.DEFAULT_SPEED;
        int steps = (int) speedStepCarry;
        speedStepCarry -= steps;
        return steps;
    }

    /** Burn and poison damage, thawing and the on-screen badge. Runs once per tick. */
    private void battleTick()
    {
        if (isItemMascot()) {
            if (badgeShown) { statusBadge.clear(); badgeShown = false; }
            return;
        }
        ensureBattleProfile();
        if (ownerId >= 0) return;
        long now = System.nanoTime();
        int percent = battleStatus.tick(now, java.util.concurrent.ThreadLocalRandom.current()::nextDouble);
        var ownAbility = battleStats().ability();
        int mend = percent > 0 && battleStatus.snapshot(now).major().name().equalsIgnoreCase("poison") ? BattleData.abilities().poisonHeal(ownAbility) : 0;
        if (mend > 0 && !isDisposed() && !isFainted()) health.heal(mend);
        if (mend > 0 || BattleData.abilities().noIndirectDamage(ownAbility)) percent = 0;
        if (percent > 0 && !isDisposed() && !isFainted() && !isMoveFainted())
            takeMoveHit(Math.max(1, health.snapshot().maximum() * percent / 100));
        if (itemUsedAt != 0 && now - itemUsedAt >= ItemBook.RESTORE_SECONDS * BattleStatus.SECOND) itemUsedAt = 0;
        checkItemUse();
        var held = heldItem();
        if (held != null && held.regen() != null && !isFainted() && !isMoveFainted() && !isDisposed())
        {
            if (regenAt == 0) regenAt = now + ItemBook.REGEN_SECONDS * BattleStatus.SECOND;
            else if (now >= regenAt)
            {
                regenAt = now + ItemBook.REGEN_SECONDS * BattleStatus.SECOND;
                var regen = held.regen();
                var stats = battleStats();
                boolean matches = regen.types().isEmpty() || regen.types().contains(TypeChart.key(stats.type()))
                    || regen.types().contains(TypeChart.key(stats.secondaryType()));
                if (matches) health.heal(regen.percent());
                else takeMoveHit(Math.max(1, health.snapshot().maximum() * regen.percent() / 100));
            }
        }
        else regenAt = 0;
        if (fieldTickAt == 0) fieldTickAt = now + FieldBook.CHIP_SECONDS * BattleStatus.SECOND;
        else if (now >= fieldTickAt)
        {
            fieldTickAt = now + FieldBook.CHIP_SECONDS * BattleStatus.SECOND;
            if (!isFainted() && !isMoveFainted() && !isDisposed() && !BattleField.SHARED.idle(now))
            {
                var stats = battleStats();
                var keys = BattleField.SHARED.keys(now);
                int chip = BattleField.SHARED.chipPercent(stats.type(), stats.secondaryType(), now,
                    key -> BattleData.abilities().fieldImmune(stats.ability(), key)
                        || (heldItem() != null && heldItem().fieldImmune().contains(key)));
                if (chip > 0 && !BattleData.abilities().noIndirectDamage(stats.ability())) takeMoveHit(Math.max(1, health.snapshot().maximum() * chip / 100));
                int heal = BattleField.SHARED.healPercent(now) + BattleData.abilities().fieldHeal(stats.ability(), keys);
                if (heal > 0 && !isFainted() && !isDisposed()) health.heal(heal);
                if (BattleData.abilities().fieldCures(stats.ability(), keys)) receiveEffect(new MoveEffect("cure", 0, 100, true), 0);
            }
        }
        String brings = BattleData.abilities().fieldSet(ownAbility);
        if (!brings.isEmpty() && !isFainted() && !isMoveFainted() && !isDisposed() && now >= fieldSetAt)
        {
            boolean first = fieldSetAt == 0;
            fieldSetAt = now + BattleData.abilities().fieldSetSeconds(ownAbility) * BattleStatus.SECOND;
            var slot = BattleData.field().get(brings);
            var running = slot == null ? null : slot.weather() ? BattleField.SHARED.weather(now) : BattleField.SHARED.terrain(now);
            // Brings it back when the slot is empty, and renews its own field so a long-lasting one never lapses.
            boolean empty = running == null || running.field().key().equals(brings);
            if (slot != null && (first || empty) && BattleField.SHARED.set(brings, now, fieldScale(brings)))
                com.group_finity.mascot.effect.FieldOverlay.ensureStarted();
        }
        var every = BattleData.abilities().every(ownAbility);
        if (every != null && !isFainted() && !isMoveFainted() && !isDisposed()) {
            if (abilityTickAt == 0) abilityTickAt = now + every.seconds() * BattleStatus.SECOND;
            else if (now >= abilityTickAt) {
                abilityTickAt = now + every.seconds() * BattleStatus.SECOND;
                receiveEffect(every.effect(), 0);
            }
        }
        var snapshot = battleStatus.snapshot(now);
        var hp = health.snapshot();
        if (isDisposed() || isMoveFainted() || !Boolean.parseBoolean(Main.getInstance().getProperties()
                .getProperty(com.group_finity.mascot.effect.StatusBadge.SHOW_SETTING, "true"))) {
            lastBadgeHealth = null;
            lastBadgeStatus = null;
            badgeModel = null;
        } else if (!hp.equals(lastBadgeHealth) || !snapshot.equals(lastBadgeStatus)
                || lastBadgeKnockback != knockback.percent()) {
            lastBadgeKnockback = knockback.percent();
            boolean healthChanged = lastBadgeHealth != null && !hp.equals(lastBadgeHealth);
            lastBadgeHealth = hp;
            lastBadgeStatus = snapshot;
            boolean showHealth = healthChanged || hp.damage() > 0;
            badgeModel = snapshot.empty() && !showHealth && lastBadgeKnockback == 0 ? null
                : battleBadge(snapshot, showHealth ? healthPercent(hp) : -1).withKnockback(lastBadgeKnockback);
            badgeChangedAt = now;
        }
        if (activeDialog != null || activePopupBounds != null || badgeModel == null
                || com.group_finity.mascot.effect.StatusBadge.opacity(now - badgeChangedAt) == 0f) {
            if (badgeShown) { statusBadge.clear(); badgeShown = false; }
            return;
        }
        badgeShown = true;
        statusBadge.offer(badgeModel, anchoredBounds(), badgeChangedAt);
    }

    static int healthPercent(MascotHealth.Snapshot hp) {
        return (int) Math.ceil(hp.remaining() * 100.0 / Math.max(1, hp.maximum()));
    }

    com.group_finity.mascot.effect.StatusBadge.Model menuBattleBadge() {
        return battleBadge(battleStatus.snapshot(System.nanoTime()), -1);
    }

    private static com.group_finity.mascot.effect.StatusBadge.Model battleBadge(BattleStatus.Snapshot snapshot, int hp) {
        return com.group_finity.mascot.effect.StatusBadge.Model.of(snapshot.major().name(), snapshot.confused(),
            snapshot.flinched(), snapshot.protecting(), snapshot.stages(), hp);
    }

    private boolean sleepEntered;
    private volatile boolean sleepOverride;

    /** True while the sleep status is active: no moves, no automatic behaviours beyond rest and falling. */
    public boolean isAsleep() { return !isItemMascot() && battleStatus.asleep(System.nanoTime()); }

    /** The user picked a behaviour from a menu: a sleeping mascot obeys it until it wakes. */
    public void userChoseBehavior() { if (isAsleep()) sleepOverride = true; }

    private static boolean restful(String name)
    {
        return name.startsWith("Sleep") || name.startsWith("Sit") || name.startsWith("Stand") || name.startsWith("Fall")
            || name.equals("Dragged") || name.startsWith("Pinched") || name.startsWith("Thrown");
    }

    /** Sleep replaces the animation: the pack's Sleep behaviour, else Sit, else Stand, and nothing else runs automatically. */
    private void enforceSleep()
    {
        if (!isAsleep()) { sleepEntered = false; sleepOverride = false; return; }
        var config = getConfiguration();
        if (config == null || isDisposed() || isFainted() || isDragging() || sleepOverride || getCurrentBehaviorName() == null) return;
        String name = getCurrentBehaviorName();
        if (sleepEntered && restful(name)) return;
        for (String wanted : new String[] { "Sleep", "Sleeping", "Sit", "SitDown", "Stand", "StandUp" })
        {
            if (!config.hasBehavior(wanted)) continue;
            if (wanted.equals(name) && sleepEntered) return;
            sleepEntered = true;
            try { setBehavior(config.buildBehavior(wanted)); } catch (Exception e) { log.log(Level.FINE, "Sleep rest failed", e); }
            return;
        }
        sleepEntered = true;
    }

    /** Bounds centred on the anchor, not the sprite's middle, so floating badges don't drift when the sprite width changes (as chat bubbles do). */
    private java.awt.Rectangle anchoredBounds()
    {
        java.awt.Rectangle b = getBounds();
        return new java.awt.Rectangle(getAnchor().x - b.width / 2, b.y, b.width, b.height);
    }

    /** Heal this percent of maximum HP, from an ability that absorbs a move. */
    void healPercent(int percent) { health.heal(percent); }

    /** Take one hit and use normal death cleanup on the final hit. */

    public boolean takeDamage()
    {
        if (isDisposed() || isMoveFainted()) return true;
        if (isItemMascot() || !health.hit()) return false;
        dispose();
        return true;
    }

    /**
     * Damage from a forced action or beam. When the last point goes, the pack's FaintBehavior plays
     * before removal; without one the mascot is removed at once. Returns true once the mascot is out.
     */
    public boolean takeHit(int amount)
    {
        if (isDisposed() || isFainted()) return true;
        if (isItemMascot() || !health.hit(amount)) return false;
        clearSubstitute();
        if (!startFaint()) dispose();
        return true;
    }

    boolean isMoveFainted() { return moveFaintUntil != 0; }

    void takeMoveHit(int amount)
    {
        if (isItemMascot() || isDisposed() || isFainted() || !health.hit(amount)) return;
        clearSubstitute();
        if (dragDelayTimer != null) { dragDelayTimer.stop(); dragDelayTimer = null; }
        if (getBehavior() instanceof ForcedMotion motion && motion.isCarried())
            motion.release();
        getAffordances().clear();
        lastDeltaX = lastDeltaY = 0;
        wakeFromMoveFaint = false;
        moveFaintPainted = false;
        moveFaintUntil = System.nanoTime() + MOVE_FAINT_NS;
        liveChat.knockedOut();
    }

    private void recoverFromMoveFaint()
    {
        health.restoreFull();
        knockback.reset();
        battleStatus.clear();
        wakeFromMoveFaint = false;
        moveFaintUntil = 0;
        lastAppliedImage = null;
        lastQueuedTintSource = null;
        var config = getConfiguration();
        if (config == null) return;
        try {
            setBehavior(config.buildBehavior(config.getSchema().getString("Fall")));
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException failure) {
            log.log(Level.WARNING, "Could not start recovery from fainting", failure);
        }
    }

    private static com.group_finity.mascot.image.NativeImage graySprite(java.awt.image.BufferedImage sprite)
    {
        int width = sprite.getWidth(), height = sprite.getHeight();
        int[] pixels = sprite.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int gray = (77 * ((pixel >>> 16) & 255) + 150 * ((pixel >>> 8) & 255) + 29 * (pixel & 255)) >>> 8;
            pixels[i] = (pixel & 0xff000000) | (gray * 0x010101);
        }
        var image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return NativeFactory.getInstance().newNativeImage(image);
    }

    /** True during a move faint or a legacy faint animation. */
    public boolean isFainted()
    {
        return fainted || isMoveFainted();
    }

    /** True once the faint behavior's action has no frames left. */
    private boolean faintPlayedOut()
    {
        if (!fainted || !(getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior playing)) return false;
        try
        {
            return !playing.getAction().hasNext();
        }
        catch (com.group_finity.mascot.exception.VariableException e)
        {
            return true;
        }
    }

    private boolean startFaint()
    {
        final var config = Main.getInstance().getConfiguration(getImageSet());
        final String name = config == null ? "" : config.getFaintBehavior();
        if (name.isEmpty()) return false;
        try
        {
            faintBehavior = config.buildBehavior(name);
            faintTicks = 0;
            fainted = true;
            setBehavior(faintBehavior);
            liveChat.knockedOut();
            return true;
        }
        catch (com.group_finity.mascot.exception.BehaviorInstantiationException | CantBeAliveException | RuntimeException e)
        {
            log.log(Level.WARNING, "Could not start faint behavior \"" + name + "\" for " + getImageSet(), e);
            fainted = false;
            faintBehavior = null;
            return false;
        }
    }

    /** A failed live behavior costs a hit. Resume through the pack's normal fallback. */
    void recoverFromFatalBehavior()
    {
        if (takeDamage()) return;
        var config = Main.getInstance().getConfiguration(getImageSet());
        try
        {
            setCursorPosition(null);
            setDragging(false);
            var fallback = config == null ? null : config.buildNextBehavior(null, this);
            if (fallback != null)
            {
                setBehavior(fallback);
                return;
            }
        }
        catch (com.group_finity.mascot.exception.BehaviorInstantiationException | CantBeAliveException | RuntimeException e)
        {
            log.log(Level.WARNING, "Could not recover a damaged mascot", e);
        }
        dispose();
    }

    public void dispose( )
    {
        synchronized (health)
        {
            if (disposed) return;
            disposed = true;
        }
        com.group_finity.mascot.invent.Inventor.forget(id);
        // Wake targets are instance-owned, even if a clone inherits the name callbacks.
        com.group_finity.mascot.assistant.VoiceCommandListener.getInstance().unregisterTarget(this);
        liveChat.close();
        DiceRollGroup roll = diceRoll;
        if (roll != null) roll.keep(roll.original());
        if (capsule != null) capsule.interruptTransfer();
        clearSubstitute();
        hideDiceRollResult();
        log.log( Level.INFO, "destroy mascot ({0})", this );
        statusBadge.clear();
        propOverlay.hide();
        if(getManager()!=null && !Main.getInstance().preservingSavedInstances()) clearSavedPin();
        com.group_finity.mascot.assistant.AssistantShared.setMascotActive( id, false );
        
        if( debugWindow != null )
        {
            debugWindow.setVisible( false );
            debugWindow = null;
        }

        if( mascotTooltip != null )
        {
            mascotTooltip.dispose( );
            mascotTooltip = null;
        }

        for( final com.group_finity.mascot.assistant.AssistantBubble b : activeBubbles )
            b.dispose();
        activeBubbles.clear();
        assistantBubble = null;

        if( consoleReadout != null ) { consoleReadout.dispose(); consoleReadout = null; }

        closeInputPanel();

        if( dragDelayTimer != null )
        {
            dragDelayTimer.stop( );
            dragDelayTimer    = null;
            pendingPressEvent = null;
        }

        // Persist the current dynamic scale so it's restored on next spawn.
        // Only write if scale differs meaningfully from 1.0 to keep the
        // properties file clean for mascots that were never scaled.
        // Temporary moves (including scaled bursts and substitutes) have no shared personal scale.
        if( !diceRollCopy && Math.abs( currentScale - 1.0 ) > 0.005 &&
            com.group_finity.mascot.config.SavedMascotData.usesPersonalScale(getImageSet(), ownerId) )
            Main.getInstance( ).getProperties( ).setProperty(
                "Scale." + getImageSet( ), String.valueOf( currentScale ) );

        animating = false;
        Main.getInstance( ).getProperties( ).remove( "DisabledBehaviours.mascot" + id );
        Main.getInstance( ).getProperties( ).remove( "ManualOnly.mascot" + id );
        Main.getInstance( ).getProperties( ).remove( "FloorEnabled.mascot" + id );
        Main.getInstance( ).getProperties( ).remove( "Tooltip.mascot" + id );

        // Voice and peer-speech registrations are keyed by image set / name, shared
        // by all mascots of this set. Only tear them down when this is the last one;
        // otherwise hand them to a surviving clone (its earlier registration may have
        // been overwritten by ours, so re-registering keeps reactions alive).
        Mascot survivor = null;
        if( getManager( ) != null )
        {
            for( final Mascot m : getManager( ).getMascotList( ) )
            {
                if( m != this && !m.isDisposed() && m.assistantMode && getImageSet( ).equals( m.getImageSet( ) ) )
                {
                    survivor = m;
                    break;
                }
            }
        }
        if( survivor == null )
        {
            unregisterVoiceCommand( );
            com.group_finity.mascot.assistant.MascotSpeechRegistry.unregister( getImageSet( ) );
        }
        else
        {
            survivor.registerPeerListener( );
            survivor.registerVoiceCommand( );
        }
        for( String key : new String[]{ "Breeding", "Transients", "Transformation", "Throwing", "Sounds", "Multiscreen", "ScreenLoop" } )
            Main.getInstance( ).getProperties( ).remove( key + ".mascot" + id );
        com.group_finity.mascot.environment.CollisionRegistry.remove( id );
        com.group_finity.mascot.environment.CollisionRegistry.setAirborne(id, false);
        getWindow( ).dispose( );
        affordances.clear( );
        if( getManager( ) != null )
        {
            getManager( ).remove( Mascot.this );
        }
    }
        
    private void refreshCursor( Point position )
    {
        refreshCursor( Boolean.valueOf( isOnHotspot( position ) ) );
    }

    /** True if the window-relative point is on a hotspot whose behavior is enabled. */
    private boolean isOnHotspot( final Point position )
    {
        for( final Hotspot hotspot : hotspots )
        {
            if( hotspot.contains( this, position ) &&
                Main.getInstance( ).getConfiguration( imageSet ).isBehaviorEnabled( hotspot.getBehaviour( ), this ) )
                return true;
        }
        return false;
    }
    
    private void refreshCursor( Boolean useHand )
    {
        getWindow( ).asComponent( ).setCursor( Cursor.getPredefinedCursor( useHand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR ) );
    }

    public void bringToFront( )
    {
        window.bringToFront( );
    }

    public Manager getManager( )
    {
        return manager;
    }

    public void setManager( final Manager manager )
    {
        this.manager = manager;
    }

    public Point getAnchor( )
    {
        return anchor;
    }

    public void setAnchor( Point anchor )
    {
        this.anchor = anchor;
    }

    public void setAnchorXY( final int x, final int y )
    {
        this.anchor.x = x;
        this.anchor.y = y;
    }

    public Point getSavedAnchor( )
    {
        return savedAnchor;
    }

    public String getSavedBehaviorName( )
    {
        return savedBehaviorName;
    }

    public MascotImage getImage( )
    {
        return image;
    }

    public void setImage( final MascotImage image )
    {
        this.image = image;
    }

    public boolean isLookRight( )
    {
        return lookRight;
    }

    public void setLookRight( final boolean lookRight )
    {
        this.lookRight = lookRight;
    }

    // Composite moves are already oriented in screen space. Their origin is the
    // head centre in rendered pixels, independent of facing or XML pose anchors.
    private Rectangle projectileHitBox;

    public void setProjectileImage(MascotImage frame, Rectangle head) {
        projectileHitBox = head;
        setImage(frame);
    }

    public void setRenderAnchor( final int x, final int y )
    {
        projectileHitBox = null;
        this.renderAnchorX = x;
        this.renderAnchorY = y;
    }

    /** Center the initial pose on a capsule beam tip without advancing its animation. */
    void placeArrivalPoseAt(Point center) {
        setAnchor(new Point(center));
        var action = activeFaceAction();
        while (action instanceof com.group_finity.mascot.action.ComplexAction complex)
            action = complex.getCurrentChildAction();
        if (!(action instanceof com.group_finity.mascot.action.ActionBase base)) return;
        try {
            var animation = base.getAnimation();
            if (animation == null) return;
            animation.getPoseAt(0).applyImage(this);
            if (getImage() == null) return;
            var size = getImage().getSize();
            int width = (int) Math.round(size.width * currentScale);
            int height = (int) Math.round(size.height * currentScale);
            setAnchorXY(center.x + renderCX(width) - width / 2, center.y + renderCY() - height / 2);
        } catch (com.group_finity.mascot.exception.VariableException e) {
            log.log(Level.FINE, "Could not preview the capsule arrival pose", e);
        }
    }

    private Rectangle rememberScaledFrame( final MascotImage source, final MascotImage scaled )
    {
        lastScaledImage = scaled;
        lastScaledSource = source;
        lastScaledAnchorX = renderCX( scaled.getSize().width );
        lastScaledAnchorY = renderCY();
        return scaledFrameBounds();
    }

    private Rectangle scaledFrameBounds()
    {
        final java.awt.Dimension size = lastScaledImage.getSize();
        return new Rectangle( anchor.x - lastScaledAnchorX, anchor.y - lastScaledAnchorY,
            size.width, size.height );
    }

    /** Compute the screen-pixel cx for the current image and facing direction.
     *  When a scaled image is active, derives cx from the actual displayed image width to
     *  avoid a mismatch with the stale-cache scale. */
    private int renderCX( final int imageWidth )
    {
        if (projectileHitBox != null) return getImage().getCenter().x;
        int base;
        if( lastScaledSource != null && lastScaledSource.getSize().width > 0 )
            base = (int) Math.round( (double) renderAnchorX * getGlobalScaling( ) * imageWidth / lastScaledSource.getSize().width );
        else
            base = (int) Math.round( renderAnchorX * getGlobalScaling( ) * currentScale );
        return isLookRight( ) ? ( imageWidth - base ) : base;
    }

    /** Compute the screen-pixel cy for the current render anchor.
     *  When a scaled image is active, derives cy from the actual displayed image height to
     *  avoid the mismatch between raw currentScale and ScalableNativeImage's rounded scale. */
    private int renderCY( )
    {
        if (projectileHitBox != null) return getImage().getCenter().y;
        if( lastScaledSource != null && lastScaledSource.getSize().height > 0 )
        {
            int h = lastScaledImage.getSize( ).height;
            return (int) Math.round( (double) renderAnchorY * getGlobalScaling( ) * h / lastScaledSource.getSize().height );
        }
        return (int) Math.round( renderAnchorY * getGlobalScaling( ) * currentScale );
    }

    @Override
    public Rectangle getBounds( )
    {
        if( getImage( ) != null )
        {
            final int w    = getImage( ).getSize( ).width;
            final int h    = getImage( ).getSize( ).height;
            final int left = getAnchor( ).x - renderCX( w );
            final int top  = getAnchor( ).y - renderCY( );

            return new Rectangle( left, top, w, h );
        }
        else
        {
            // as we have no image let's return what we were last frame
            return getWindow( ).asComponent( ).getBounds( );
        }
    }

    public int getTime( )
    {
        return time;
    }

    private void setTime( final int time )
    {
        this.time = time;
    }

    public Behavior getBehavior( )
    {
        return behavior;
    }

    private com.group_finity.mascot.action.Action activeFaceAction()
    {
        if(behavior instanceof com.group_finity.mascot.behavior.UserBehavior user) return user.getAction();
        if(behavior instanceof com.group_finity.mascot.behavior.HoldLastStepBehavior hold) return hold.getAction();
        if(behavior instanceof com.group_finity.mascot.behavior.TransitionBehavior transition) return transition.getAction();
        return null;
    }

    /** The running action and the actions it is currently playing, outermost first. */
    java.util.List<com.group_finity.mascot.action.ActionBase> activeActionChain() {
        var chain = new java.util.ArrayList<com.group_finity.mascot.action.ActionBase>();
        var active = activeFaceAction();
        while (active != null) {
            if (active instanceof com.group_finity.mascot.action.ActionBase base) chain.add(base);
            active = active instanceof com.group_finity.mascot.action.ComplexAction complex
                ? complex.getCurrentChildAction() : null;
        }
        return chain;
    }

    /** Pixels the body may travel toward a target before entering a forced-action zone; see Move's AvoidForcedZones. */
    public int clampTargetToForcedZones( final int target, final int margin )
    {
        if ( getManager() == null ) return target;
        var bounds = getInteractionBounds();
        if ( bounds == null ) return target;
        var zones = ForcedInteractions.hazardZones( this, getManager().getMascotList() );
        return ForcedInteractions.clampToZones( getAnchor().x, target, bounds, zones, margin );
    }

    boolean isRunningAction(com.group_finity.mascot.action.Action action) {
        var active = activeFaceAction();
        while (active != null) {
            if (active == action) return true;
            active = active instanceof com.group_finity.mascot.action.ComplexAction complex
                ? complex.getCurrentChildAction() : null;
        }
        return false;
    }

    /** Screen-space opaque bounds used by opt-in interactions, independently of Collision. */
    public Rectangle getInteractionBounds() {
        MascotImage frame = lastAppliedImage;
        Rectangle bounds = lastAppliedBounds;
        if (frame == null || bounds == null || !getWindow().asComponent().isVisible()) return null;
        Rectangle head = projectileHitBox;
        if (head != null) return new Rectangle(bounds.x + head.x, bounds.y + head.y, head.width, head.height);
        if (frame.getBufferedImage() == null) return new Rectangle(bounds);
        Rectangle opaque = com.group_finity.mascot.environment.CollisionRegistry.cachedOpaqueBounds(frame.getBufferedImage());
        return opaque == null ? null : new Rectangle(bounds.x + opaque.x, bounds.y + opaque.y, opaque.width, opaque.height);
    }

    /** Independent expression and color channels; deepest active override wins. */
    private com.group_finity.mascot.image.FaceControl.Overrides getXmlFaceOverrides()
    {
        var result=com.group_finity.mascot.image.FaceControl.Overrides.EMPTY;
        com.group_finity.mascot.action.Action active=activeFaceAction();
        while(active!=null) {
            if(active instanceof com.group_finity.mascot.action.ActionBase base)
                result=result.with(base.getFaceExpressionOverride(),base.getFaceColorOverride());
            active=active instanceof com.group_finity.mascot.action.ComplexAction complex
                ? complex.getCurrentChildAction() : null;
        }
        return result;
    }

    /**
     * Returns false if the current action has Draggable="false", meaning it
     * should not be interrupted by external triggers (hotkeys, right-click menu).
     * Internal transitions from UserBehavior (natural completion, fall, etc.) bypass this.
     */
    /**
     * Returns true if the mascot is currently running a jump behavior
     * (behavior name contains "jump", case-insensitive) AND a Jump action
     * is active somewhere in the action tree.
     * Excludes Fall/Thrown which run ManualJump internally as a stomp sub-action.
     * Safe to call from any thread.
     */
    public boolean isJumping( )
    {
        if( !( behavior instanceof com.group_finity.mascot.behavior.UserBehavior ) ) return false;
        String name = ( (com.group_finity.mascot.behavior.UserBehavior) behavior ).getName( );
        if( name == null || !name.toLowerCase( ).contains( "jump" ) ) return false;
        com.group_finity.mascot.action.Action root =
            ( (com.group_finity.mascot.behavior.UserBehavior) behavior ).getAction( );
        return isJumpAction( root );
    }

    private boolean isJumpAction( final com.group_finity.mascot.action.Action action )
    {
        if( action == null ) return false;
        if( action instanceof com.group_finity.mascot.action.Jump ) return true;
        if( action instanceof com.group_finity.mascot.action.ComplexAction )
        {
            com.group_finity.mascot.action.Action child =
                ( (com.group_finity.mascot.action.ComplexAction) action ).getCurrentChildAction( );
            return isJumpAction( child );
        }
        return false;
    }

    public boolean isCurrentActionInterruptable( )
    {
        if( behavior instanceof com.group_finity.mascot.behavior.UserBehavior )
        {
            com.group_finity.mascot.action.Action action =
                ( (com.group_finity.mascot.behavior.UserBehavior) behavior ).getAction( );
            if( action instanceof com.group_finity.mascot.action.ActionBase )
            {
                try
                {
                    return ( (com.group_finity.mascot.action.ActionBase) action ).isDraggable( );
                }
                catch( com.group_finity.mascot.exception.VariableException ignored ) { }
            }
        }
        return true;
    }

    /** Ring buffer of the last N behavior names, oldest-first. */
    private static final int BEHAVIOR_HISTORY_MAX = 5;
    private final java.util.ArrayDeque<String> behaviorHistory = new java.util.ArrayDeque<>( BEHAVIOR_HISTORY_MAX );

    /**
     * Returns the behavior history as an array, oldest first, newest last.
     * The current behavior is NOT included.
     */
    public String[] getBehaviorHistory()
    {
        return behaviorHistory.toArray( new String[0] );
    }

    /** Compatibility shim - returns the most recent history entry, or null. */
    public String getPreviousBehaviorName()
    {
        return behaviorHistory.isEmpty( ) ? null : behaviorHistory.peekLast( );
    }

    private record WindowActionBinding(Behavior behavior, WindowActionTarget target) { }
    private volatile WindowActionBinding windowAction;
    private final java.util.concurrent.atomic.AtomicReference<WindowActionBinding> requestedWindowAction =
        new java.util.concurrent.atomic.AtomicReference<>();

    @Override
    public boolean setWindowBehavior(Behavior behavior, WindowActionTarget target) throws CantBeAliveException
    {
        if (isDisposed() || isDragging() || !windowInteractionAllowed()) return false;
        requestedWindowAction.set(new WindowActionBinding(behavior, target));
        return true;
    }

    private void startRequestedWindowAction()
    {
        if (requestedWindowAction.get() == null) return;
        WindowActionBinding request = requestedWindowAction.getAndSet(null);
        if (isDisposed() || !isAnimating() || isDragging() || !isCurrentActionInterruptable()
            || !windowInteractionAllowed()) return;
        try
        {
            // Initialize at the same point as normal behavior transitions, after any previous tick.
            windowAction = request;
            setBehavior(request.behavior());
        }
        catch (CantBeAliveException e)
        {
            windowAction = null;
            log.log(Level.WARNING, "Could not start the requested window action", e);
            recoverFromFatalBehavior();
        }
    }

    private boolean windowInteractionAllowed()
    {
        Main main = Main.getInstance();
        return main != null && main.getProperties() != null
            && com.group_finity.mascot.assistant.AgentTools.windowInteractionAllowed(main.getProperties(), getImageSet())
            && !com.group_finity.mascot.assistant.AgentPolicy.isHalted();
    }

    public void prepareWindowAction(WindowActionTarget.Operation operation, String monitor)
    {
        Behavior owner = getBehavior();
        WindowActionBinding binding = windowAction;
        if (binding != null && binding.behavior() == owner) return;
        if (!windowInteractionAllowed()) return;
        WindowControl windows = WindowControl.get();
        if (windows == null) return;
        WindowActionTarget target = WindowActionTarget.create(windows, windows.focusedWindow(), operation, monitor);
        if (target != null) windowAction = new WindowActionBinding(owner, target);
    }

    /** Null when XML has no usable target for the current behavior. */
    public Point getWindowActionPoint()
    {
        WindowActionBinding binding = windowAction;
        return binding != null && binding.behavior() == getBehavior() ? binding.target().approach() : null;
    }

    public void applyWindowAction(WindowActionTarget.Operation operation)
    {
        WindowActionBinding binding = windowAction;
        if (binding == null || binding.behavior() != getBehavior() || binding.target().operation() != operation) return;
        windowAction = null;
        binding.target().submit(getAnchor(), () -> !isDisposed() && !isDragging() && windowInteractionAllowed());
    }

    @Override
    public void setBehavior( final Behavior behavior ) throws CantBeAliveException
    {
        if( behavior == null )
        {
            log.log( Level.WARNING, "setBehavior called with null for {0} — ignoring", this );
            return;
        }
        if (isMoveFainted()) return;
        if (behavior != this.behavior) keepOnlyThisDie();
        if( fainted && behavior != faintBehavior )
        {
            // The faint behavior finished or something took over: the mascot is already out.
            dispose( );
            return;
        }
        com.group_finity.mascot.action.Action active = this.behavior instanceof UserBehavior user
            ? user.getAction() : null;
        while( active instanceof com.group_finity.mascot.action.ComplexAction complex )
            active = complex.getCurrentChildAction();
        previousActionName = active instanceof com.group_finity.mascot.action.ActionBase action
            ? action.getConfiguredName() : "";
        previousActionGliding = active instanceof com.group_finity.mascot.action.Fall fall && fall.isGliding();
        previousGlideCancelled = active instanceof com.group_finity.mascot.action.Fall fall && fall.isGlideCancelled();

        final String current = getCurrentBehaviorName();
        if( current != null )
        {
            if( behaviorHistory.size( ) >= BEHAVIOR_HISTORY_MAX )
                behaviorHistory.pollFirst( );
            behaviorHistory.addLast( current );
        }
        WindowActionBinding binding = windowAction;
        if (binding != null && binding.behavior() != behavior) windowAction = null;
        if (!(behavior instanceof com.group_finity.mascot.behavior.UserBehavior user) || !user.getName().equals("CastMove"))
        {
            if (getUserData("MoveTarget") != null && getOwnerId() < 0) setUserData("MoveTarget", null);
            if (getUserData("SelectedMove") != null) setUserData("SelectedMove", null);
        }
        if (battleReaction != null && battleReaction.behavior() != behavior) battleReaction = null;
        if (behavior != menuMoveBehavior) {
            menuMoveBehavior = null;
            menuMoveAim = null;
            menuMoveTargetMascot = null;
        }
        if (behavior != this.behavior
            && this.behavior instanceof UserBehavior previous
            && behavior instanceof UserBehavior next)
        {
            if (next.getAction() instanceof Dragged drag) drag.holdRollingItem(previous.getAction(), this);
            if (previous.getAction() instanceof Dragged drag) drag.releaseRollingItem(next.getAction());
        }
        // Dragging or replacing a carry can bypass the final hasNext() cleanup.
        if (this.behavior != null && this.behavior != behavior) environment.unlockActiveIE();
        this.behavior = behavior;
        this.behavior.init( this );
    }

    Mascot copyForDiceRoll() {
        var saved = new com.group_finity.mascot.config.SavedMascotData.Entry(
            com.group_finity.mascot.config.SavedMascotData.newId(), imageSet, java.util.Map.of(
                "scale", Double.toString(currentScale), "floor", Boolean.toString(floorEnabled),
                "manual", Boolean.toString(manualOnly), "tooltip", Boolean.toString(tooltipEnabled),
                "assistant", "false"));
        Mascot copy = new Mascot(imageSet, saved);
        copy.diceRollCopy = true;
        copy.setLookRight(isLookRight());
        if (!lightingTintActive) {
            copy.tintColor = tintColor;
            copy.tintCurrentOpacity = tintCurrentOpacity;
            copy.tintTargetOpacity = tintTargetOpacity;
            copy.tintCurrentR = tintCurrentR;
            copy.tintCurrentG = tintCurrentG;
            copy.tintCurrentB = tintCurrentB;
            copy.tintTargetR = tintTargetR;
            copy.tintTargetG = tintTargetG;
            copy.tintTargetB = tintTargetB;
            copy.tintLerpFactor = tintLerpFactor;
        }
        return copy;
    }

    void attachDiceRoll(DiceRollGroup roll) {
        diceRoll = roll;
    }

    void keepOnlyThisDie() {
        DiceRollGroup roll = diceRoll;
        if (roll != null) roll.keep(this);
    }

    boolean isDiceRollCopy() { return diceRollCopy; }

    int diceSettingsId() {
        DiceRollGroup roll = diceRoll;
        return roll == null ? id : roll.original().id;
    }

    void keepDiceIdentity(Mascot original) {
        if (original != this) {
            persistentInstanceId = original.persistentInstanceId;
            pinnedKey = original.pinnedKey;
            pinnedLocation = original.pinnedLocation;
            original.pinnedKey = null;
            original.pinnedLocation = false;
            original.diceRollCopy = true;
            lastDiceResult = original.lastDiceResult;
            var props = Main.getInstance().getProperties();
            for (String key : new String[] {"Breeding", "Transients", "Transformation", "Throwing", "Sounds",
                "Multiscreen", "ScreenLoop", "AmbientLighting"}) {
                Object value = props.remove(key + ".mascot" + original.id);
                if (value != null) props.put(key + ".mascot" + id, value);
            }
        }
        diceRollCopy = false;
    }

    public boolean recordDiceRollResult(int face) {
        DiceRollGroup roll = diceRoll;
        if (roll == null) return diceRollCopy || isDisposed();
        roll.record(this, face);
        return true;
    }

    public void showOwnDiceRoll(int face, int sides) {
        int bonus = DiceScore.bonus(Main.getInstance().getProperties(), getImageSet());
        showDiceRollResult(DiceScore.text(new int[] {face}, DiceScore.Mode.SUM, bonus, sides));
    }

    public synchronized void showDiceRollResult(String text) {
        if (isDisposed()) return;
        lastDiceResult = com.group_finity.mascot.effect.StatusBadge.Model.message(text);
        offerDiceTooltip(lastDiceResult);
    }

    synchronized void showDiceRollNotice(String text) {
        if (!isDisposed()) offerDiceTooltip(com.group_finity.mascot.effect.StatusBadge.Model.message(text));
    }

    private synchronized void resetDiceRollResultFade() {
        if (!isDisposed() && lastDiceResult != null) offerDiceTooltip(lastDiceResult);
    }

    private void offerDiceTooltip(com.group_finity.mascot.effect.StatusBadge.Model result) {
        if (diceResultBadge == null) diceResultBadge = new com.group_finity.mascot.effect.StatusBadge();
        diceResultBadge.offer(result, anchoredBounds(), System.nanoTime());
    }

    private synchronized void hideDiceRollResult() {
        if (diceResultBadge != null) diceResultBadge.clear();
    }

    public void clearDiceRollResult() {
        DiceRollGroup roll = diceRoll;
        if (roll != null) roll.record(this, 0);
    }

    public int getCount( )
    {
        return manager != null ? getManager( ).getCount( imageSet ) : 0;
    }

    public int getTotalCount( )
    {
        return manager != null ? getManager( ).getCount( ) : 0;
    }

    /** While Settings is open, paused mascots stay on screen, frozen, so Ambient Lighting changes can be seen. */
    private static volatile boolean previewWhilePaused = false;

    static void setPreviewWhilePaused( final boolean preview )
    {
        previewWhilePaused = preview;
    }

    private boolean isPreviewFrozen( )
    {
        return previewWhilePaused && animating && paused;
    }

    private void easeTintOpacity( )
    {
        // Lerp current opacity toward target
        if( Math.abs( tintCurrentOpacity - tintTargetOpacity ) > 0.001f )
            tintCurrentOpacity += ( tintTargetOpacity - tintCurrentOpacity ) * tintLerpFactor;
        else
            tintCurrentOpacity = tintTargetOpacity;
    }

    public boolean isAnimating( )
    {
        return animating && !paused;
    }

    void setAnimating( final boolean animating )
    {
        this.animating = animating;
    }

    TranslucentWindow getWindow( )
    {
        return this.window;
    }

    public MascotEnvironment getEnvironment( )
    {
        return environment;
    }

    /**
     * Applies the always-on-top state based on the global setting AND the per-imageset override.
     * Global off overrides everything. Global on respects per-imageset opt-out.
     */
    public void applyAlwaysOnTop( )
    {
        final java.util.Properties props = Main.getInstance( ).getProperties( );
        final boolean globalOnTop = Boolean.parseBoolean( props.getProperty( "AlwaysOnTop", "true" ) );
        final boolean perImageSet = Boolean.parseBoolean(
            props.getProperty( "AlwaysOnTop.imageset." + getImageSet( ), "true" ) );
        final boolean onTop = globalOnTop && perImageSet;
        getWindow( ).setMascotLayer( onTop );
        // Java drops a window it takes off 'always on top' to the top of every normal window; put it back behind the one in use.
        if( !onTop && getWindow( ).asComponent( ) instanceof java.awt.Window w && w.isShowing( ) )
            com.group_finity.mascot.effect.ZOrder.placeBehindActive( w );
    }

    public ArrayList<String> getAffordances( )
    {
	return affordances;
    }

    public ArrayList<Hotspot> getHotspots( )
    {
	return hotspots;
    }

    public void setCurrentScale( double scale ) { this.currentScale = scale; }
    public double getCurrentScale( )            { return currentScale; }

    /** Called by Tint.tick() each tick to update the color and drive the target opacity.
     *  Lerp toward target is handled in Mascot.tick(), not here. */
    public void setTintTarget( java.awt.Color color, float target, float lerpFactor )
    {
        this.lightingTintActive  = false;
        this.tintColor        = color;
        this.tintTargetOpacity = Math.max( 0f, Math.min( 1f, target ) );
        this.tintLerpFactor   = Math.max( 0.001f, Math.min( 1f, lerpFactor ) );
    }

    /** Called by Tint.init() when Target and/or Color are script expressions.
     *  Either var may be null (static). Stores them so Mascot.tick() re-evaluates every tick. */
    public void setTintExpr( com.group_finity.mascot.script.Variable opacityVar,
                             com.group_finity.mascot.script.Variable colorVar,
                             com.group_finity.mascot.script.VariableMap varMap,
                             java.awt.Color initialColor, float lerpFactor )
    {
        this.lightingTintActive = false;
        this.tintTargetVar  = opacityVar;
        this.tintColorVar   = colorVar;
        this.tintVarMap     = varMap;
        this.tintColor      = initialColor;
        this.tintLerpFactor = Math.max( 0.001f, Math.min( 1f, lerpFactor ) );
        // Seed lerp channels to initial color so the first render has no jump
        this.tintCurrentR = this.tintTargetR = initialColor.getRed( );
        this.tintCurrentG = this.tintTargetG = initialColor.getGreen( );
        this.tintCurrentB = this.tintTargetB = initialColor.getBlue( );
    }

    public void snapClearTint( )
    {
        lightingTintActive    = false;
        tintColor          = null;
        tintCurrentOpacity = 0f;
        tintTargetOpacity  = 0f;
        tintTargetVar      = null;
        tintColorVar       = null;
        tintVarMap         = null;
        tintCurrentR = 255f; tintTargetR = 255f;
        tintCurrentG = 0f;   tintTargetG = 0f;
        tintCurrentB = 0f;   tintTargetB = 0f;
    }

    void collectLocalLights(LocalLighting lighting, java.util.Properties properties)
    {
        if (isDisposed() || isMoveFainted()) return;
        final var overlay = beamOverlay;
        final var beam = overlay == null ? null : overlay.getDisplayedFrame();
        if (beam != null) lighting.addBeam(beam);

        if (!Boolean.parseBoolean(properties.getProperty(LocalLighting.EMITTER_PREFIX + getImageSet(), "false")))
            return;
        final MascotImage frame = lastAppliedImage;
        final Rectangle bounds = lastAppliedBounds;
        if (frame == null || bounds == null || !getWindow().asComponent().isVisible()) return;
        int rgb = frame.getLightRgb();
        if (rgb < 0) return;
        if (!lightingTintActive && tintColor != null && tintCurrentOpacity > .001f)
            rgb = LocalLighting.tint(rgb, tintColor, tintCurrentOpacity);
        lighting.addSprite(getId(), bounds.getCenterX(), bounds.getCenterY(), statScale(), rgb);
    }

    /** Mix nearby lights into the monitor tint, while respecting the mascot's own tint. */
    private void tickAmbientLighting( final LocalLighting localLighting )
    {
        final Main main = Main.getInstance( );
        if( main == null ) return;
        final boolean on = main.getAmbientLightingFor( this );
        if( !on ) lastRawScreenLight = lastScreenLight = -1;
        // The global switch never overrides a tint the mascot owns; the per-mascot/per-set one does.
        final boolean ownTint = hasOwnTint(main);
        receivingAmbientLight = on && !ownTint;
        if( ownTint ) { lightingTintActive = false; return; }
        if( on )
        {
            final int x, y;
            if( lastScaledImage != null )
            {
                final var size = lastScaledImage.getSize();
                x = anchor.x - lastScaledAnchorX + size.width / 2;
                y = anchor.y - lastScaledAnchorY + size.height / 2;
            }
            else
            {
                final Rectangle bounds = getBounds( );
                x = bounds.x + bounds.width / 2;
                y = bounds.y + bounds.height / 2;
            }
            final int sampledRgb = com.group_finity.mascot.environment.ScreenLight.rgbAt( x, y );
            if (updateAmbientTint(localLighting, LightingProfiles.current(main.getProperties()), x, y, sampledRgb))
                return;
        }

        if( lightingTintActive )
        {
            tintTargetOpacity = 0f;
            tintLerpFactor = on ? 1f : .1f;
            if( tintCurrentOpacity <= .01f )
            {
                tintCurrentOpacity = 0f;
                tintColor = null;
                lightingTintActive = false;
            }
        }
    }

    private boolean hasOwnTint(Main main)
    {
        return !main.isAmbientLightingForced(this)
            && (tintVarMap != null || (!lightingTintActive && tintTargetOpacity > .001f));
    }

    private boolean updateAmbientTint(LocalLighting localLighting, LightingProfiles.Profile profile,
                                      int x, int y, int sampledRgb)
    {
        if (sampledRgb >= 0)
        {
            lastRawScreenLight = sampledRgb;
            // Brightness applies to the monitor layer before nearby lights enter the mix.
            float brightness = (float) profile.brightness;
            int r = Math.min(255, Math.round(((sampledRgb >> 16) & 255) * brightness));
            int g = Math.min(255, Math.round(((sampledRgb >> 8) & 255) * brightness));
            int b = Math.min(255, Math.round((sampledRgb & 255) * brightness));
            lastScreenLight = (r << 16) | (g << 8) | b;
        }
        int local = localLighting.sample(getId(), x, y, lastScreenLight);
        int coverage = local >>> 24;
        int rgb = local & 0xFFFFFF;
        float opacity = (float) profile.strength * (coverage / 255f);
        // Weather adds a small tint of its own (field.txt: tint, mascots) on top of the screen and nearby lights.
        final var weather = BattleField.SHARED.weather(System.nanoTime());
        if (weather != null && weather.field().mascots() > 0)
        {
            final float extra = (float) profile.strength * weather.field().mascots() / 100f;
            final int wrgb = weather.field().tint();
            final float total = opacity + extra;
            if (total > 0)
            {
                int mixed = 0;
                for (int shift = 16; shift >= 0; shift -= 8)
                {
                    final float channel = ( ((rgb >> shift) & 255) * opacity + ((wrgb >> shift) & 255) * extra ) / total;
                    mixed |= Math.round(Math.max(0f, Math.min(255f, channel))) << shift;
                }
                rgb = mixed;
                opacity = Math.min(1f, total);
                coverage = Math.max(coverage, 1);
            }
        }
        if (coverage == 0) return false;

        if (tintColor == null || (tintColor.getRGB() & 0xFFFFFF) != rgb)
            tintColor = new java.awt.Color(rgb);
        tintTargetOpacity = opacity;
        if (lastAppliedImage == null) tintCurrentOpacity = tintTargetOpacity;
        lightingTintActive = true;
        tintLerpFactor = .75f;
        return true;
    }

    public float getTintCurrentOpacity( ) { return tintCurrentOpacity; }

    /** Store a transient value in the per-mascot script scratchpad. */
    public void setUserData( final String key, final Object value )
    {
        if( value == null ) userData.remove( key );
        else userData.put( key, value );
    }
    /** Retrieve a value from the per-mascot script scratchpad, or null if absent. */
    public Object getUserData( final String key ) { return userData.get( key ); }

    /** Net horizontal pixels moved during the last tick (any movement: walk, fall, throw, drag). */
    public int getLastDeltaX( ) { return lastDeltaX; }
    /** Net vertical pixels moved during the last tick (any movement: walk, fall, throw, drag). */
    public int getLastDeltaY( ) { return lastDeltaY; }

    /** Consume the queued jump X nudge (returns offset and resets to 0). */
    public int consumeJumpTargetXOffset( )
    {
        int v = jumpTargetXOffset;
        jumpTargetXOffset = 0;
        return v;
    }
    /** Queue a one-shot nudge to the active Jump's targetX. Called from JNH thread. */
    public void addJumpTargetXOffset( int dx ) { jumpTargetXOffset += dx; }

    public boolean isManualOnly( )          { return manualOnly; }
    public boolean isFloorEnabled( )        { return floorEnabled; }

    // ── Collision (other mascots treat this one like a window) ────────────────
    private boolean collisionOn      = false;
    private int     collisionChecked = 0;

    /** True when Collision is enabled for this mascot's image set (per-set key, else global). */
    public boolean isCollisionEnabled( )
    {
        if (isSubstituteDoll()) return false;
        final java.util.Properties props = Main.getInstance( ).getProperties( );
        final String perImageSet = props.getProperty( "Collision.imageset." + getImageSet( ) );
        if( perImageSet != null )
            return Boolean.parseBoolean( perImageSet );
        return Boolean.parseBoolean( props.getProperty( "Collision", "false" ) );
    }

    /** Publish (or withdraw) this mascot's opaque-pixel rectangle in screen coordinates. */
    private void publishCollision( final MascotImage img, final java.awt.Rectangle bounds )
    {
        if( collisionChecked-- <= 0 )            // re-read the setting ~twice a second
        {
            collisionOn = isCollisionEnabled( );
            collisionChecked = 15;
        }
        boolean rollingCollision = behavior instanceof UserBehavior user
            && user.getAction() instanceof com.group_finity.mascot.action.RollingDie die && die.isMenuRoll();
        if( !(collisionOn || rollingCollision) || img == null || bounds == null )
        {
            com.group_finity.mascot.environment.CollisionRegistry.remove( id );
            return;
        }
        final java.awt.Rectangle ob =
            com.group_finity.mascot.environment.CollisionRegistry.cachedOpaqueBounds( img.getBufferedImage( ) );
        if( ob == null )
        {
            com.group_finity.mascot.environment.CollisionRegistry.remove( id );
            return;
        }
        final java.awt.Rectangle rect =
            new java.awt.Rectangle( bounds.x + ob.x, bounds.y + ob.y, ob.width, ob.height );
        // A mascot that is not always-on-top and is completely hidden behind another window
        // can't be touched, so it stops acting as a surface until it is uncovered.
        if( !isEffectivelyAlwaysOnTop( ) )
        {
            try
            {
                final com.group_finity.mascot.environment.Environment env =
                    com.group_finity.mascot.NativeFactory.getInstance( ).getEnvironment( );
                if( env != null && env.isObscuredByWindow( getWindow( ).asComponent( ), rect ) )
                {
                    com.group_finity.mascot.environment.CollisionRegistry.remove( id );
                    return;
                }
            }
            catch( RuntimeException | LinkageError ignored ) { }
        }
        var outline = isItemMascot()
            ? com.group_finity.mascot.environment.CollisionRegistry.cachedOutline(img.getBufferedImage(), ob) : null;
        com.group_finity.mascot.environment.CollisionRegistry.publish(id, rect, outline);
    }

    /** Global AlwaysOnTop && per-image-set AlwaysOnTop (same rule applyAlwaysOnTop uses). */
    private boolean isEffectivelyAlwaysOnTop( )
    {
        final java.util.Properties props = Main.getInstance( ).getProperties( );
        return Boolean.parseBoolean( props.getProperty( "AlwaysOnTop", "true" ) )
            && Boolean.parseBoolean( props.getProperty( "AlwaysOnTop.imageset." + getImageSet( ), "true" ) );
    }

    /** True when Screen Loop is enabled for this mascot's image set. */
    public boolean isScreenLoop( )
    {
        final java.util.Properties props = Main.getInstance( ).getProperties( );
        final String perImageSet = props.getProperty( "ScreenLoop.imageset." + getImageSet( ) );
        if( perImageSet != null )
            return Boolean.parseBoolean( perImageSet );
        return Boolean.parseBoolean( props.getProperty( "ScreenLoop", "false" ) );
    }
    public void setManualOnly( boolean v )  { manualOnly = v; }

    public boolean isPinnedLocation( )         { return pinnedLocation; }
    public void setPinnedLocation( boolean v ) { pinnedLocation = v; }
    public void setPinnedKey( String key )
    {
        pinnedKey = key;
        String restoredId=com.group_finity.mascot.config.SavedMascotData.idForPin(key);
        if(restoredId!=null) persistentInstanceId=restoredId;
    }

    com.group_finity.mascot.config.SavedMascotData.Entry savedData()
    {
        java.util.Map<String,String> settings=new java.util.HashMap<>();
        settings.put("scale",Double.toString(currentScale));
        settings.put("manual",Boolean.toString(manualOnly));
        settings.put("floor",Boolean.toString(floorEnabled));
        settings.put("tooltip",Boolean.toString(tooltipEnabled));
        settings.put("assistant",Boolean.toString(assistantMode));
        if (!attackCrest.isEmpty()) settings.put("attackCrest", attackCrest);
        if (!isItemMascot()) settings.put("damage",Integer.toString(isMoveFainted() ? 0 : health.snapshot().damage()));
        if (!isItemMascot() && !isMoveFainted() && knockback.percent() > 0)
            settings.put("knockback", Integer.toString(knockback.percent()));
        var build = battleBuild;
        if (!isItemMascot() && build != null) {
            settings.put("battleAbility", build.ability());
            settings.put("battleItem", build.item());
            settings.put("battleMoves", String.join("\n", build.slots()));
            settings.put("battlePoints", build.points().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
        }
        if (!isItemMascot()) settings.put("status",battleStatus.export(System.nanoTime()));
        if (capsule != null) settings.put(com.group_finity.mascot.config.SavedMascotData.CAPSULE_CONTENTS, capsule.save());
        if (releasedFromCapsule) settings.put(com.group_finity.mascot.config.SavedMascotData.RELEASED_FROM_CAPSULE, "true");
        settings.put("tracking",faceTrackingOverride==null?"":faceTrackingOverride);
        if (transformOrigin != null) settings.put("transformOrigin", transformOrigin);
        liveChat.saveSettings(settings);
        var props=Main.getInstance().getProperties();
        settings.put("disabled",props.getProperty("DisabledBehaviours.mascot"+id,
            props.getProperty("DisabledBehaviours.imageset."+imageSet,"")));
        return new com.group_finity.mascot.config.SavedMascotData.Entry(persistentInstanceId,imageSet,settings);
    }

    com.group_finity.mascot.config.SavedMascotData.Entry capsuleSnapshot() {
        var instance = savedData();
        var details = new java.util.HashMap<>(instance.settings());
        details.put("capturedMaxHp", Integer.toString(health.snapshot().maximum()));
        var held = heldItem();
        details.put("capturedHeldItem", held == null ? "" : held.name());
        return new com.group_finity.mascot.config.SavedMascotData.Entry(instance.id(), instance.imageSet(), details);
    }

    /** Remove only the location record; saved instance settings are independent. */
    private void clearSavedPin()
    {
        if(pinnedKey!=null) {
            var props=Main.getInstance().getProperties();
            props.remove(pinnedKey);
            com.group_finity.mascot.image.FacePreferences.removePinned(props,pinnedKey);
        }
        pinnedKey=null;
        pinnedLocation=false;
    }

    /** Reload the destination pack's policy, clearing every previous form's transient state. */
    private void refreshFaceConfiguration()
    {
        String faceSet = transformOrigin == null ? imageSet : transformOrigin;
        var definition=com.group_finity.mascot.image.FaceDefinition.forSet(faceSet);
        faceDefaults=definition==null ? com.group_finity.mascot.image.FaceControl.DEFAULTS : definition.defaults();
        // Instance tracking survives a transform; a pack without a face simply does not render it.
        faceReactionEngine=null;
        faceReactionExpression=null;
        lastDebugFaceExpression=null;
        lastDebugFaceTrigger=null;
        smoothedFaceSensor=Double.NaN;
        nextFaceSensorSample=0;
        lastFaceColorSource=FaceColorSource.valueOf(faceDefaults.colorSource());
        lastRenderedFaceColorStep=0;
        lastRenderedFaceColor=definition==null ? DynamicFace.heatColor(0) : definition.colorProfile().colorAt(0);
        if(definition==null || !faceDefaults.automaticReactions()) return;
        var file=java.nio.file.Path.of("img",faceSet,"conf","face-reactions.xml");
        if(!java.nio.file.Files.isRegularFile(file)) return;
        try {
            var config=com.group_finity.mascot.image.FaceReactionEngine.loadCached(file);
            if(!config.rules().isEmpty()) faceReactionEngine=new com.group_finity.mascot.image.FaceReactionEngine(config,new java.util.Random());
        } catch(Exception e) {
            log.log(Level.WARNING,"Could not load face reactions for " + imageSet,e);
        }
    }

    boolean hasFaceReactions() { return faceReactionEngine!=null; }

    String getFaceTrackingOverride() { return faceTrackingOverride; }

    void selectFaceTracking(String choice)
    {
        String source=com.group_finity.mascot.image.FaceControl.source(choice);
        if(choice!=null && source==null) return;
        faceTrackingOverride=source;
        // No reaction reset: the active action/reaction retains priority.
        if(com.group_finity.mascot.config.SavedMascotData.enabled(Main.getInstance().getProperties(),imageSet))
            Main.getInstance().updateConfigFile();
    }

    void selectFaceReactionsEnabled(boolean enabled)
    {
        Main.getInstance().getProperties().setProperty(
            "AutomaticFaceReactions.imageset."+imageSet,Boolean.toString(enabled));
        Main.getInstance().updateConfigFile();
    }

    boolean isFaceReactionsEnabled()
    {
        return hasFaceReactions() && Boolean.parseBoolean(Main.getInstance().getProperties().getProperty(
            "AutomaticFaceReactions.imageset."+imageSet,"true"));
    }

    /** Returns the name of the current UserBehavior, or null if unavailable. */
    private volatile com.group_finity.mascot.invent.HeldProp heldProp;
    private final com.group_finity.mascot.invent.PropOverlay propOverlay = new com.group_finity.mascot.invent.PropOverlay();

    /** Show a toolbag prop for this tick; actions call it again each tick they want it kept. */
    public void holdProp( final com.group_finity.mascot.invent.HeldProp held ) { heldProp = held; }

    @Override
    public int getAnchorX( ) { return getAnchor( ).x; }

    @Override
    public int clampToWorkArea( final int x )
    {
        final var area = getEnvironment( ).getWorkArea( );
        final int margin = Math.min( 40, Math.max( 0, area.getWidth( ) / 2 ) );
        return Math.max( area.getLeft( ) + margin, Math.min( area.getRight( ) - margin, x ) );
    }

    @Override
    public boolean isOnFloor( ) { return getEnvironment( ).getFloor( ).isOn( getAnchor( ) ); }

    @Override
    public boolean isOnWall( ) { return getEnvironment( ).getWall( ).isOn( getAnchor( ) ); }

    public String getCurrentBehaviorName( )
    {
        if( behavior instanceof com.group_finity.mascot.behavior.UserBehavior )
            return ( (com.group_finity.mascot.behavior.UserBehavior) behavior ).getName( );
        if( behavior instanceof com.group_finity.mascot.behavior.HoldLastStepBehavior )
            return ( (com.group_finity.mascot.behavior.HoldLastStepBehavior) behavior ).getName( );
        return null;
    }

    /**
     * Saves this mascot's current anchor, direction, and behavior name into the
     * "PinnedMascots" property so it is restored on next launch.
     * Writes through to disk immediately via updateConfigFile().
     */
    public void savePinnedLocation( )
    {
        final String behaviorName = getCurrentBehaviorName( );
        final String entry = imageSet + "|"
            + ( behaviorName != null ? behaviorName : "" ) + "|"
            + getAnchor( ).x + "|"
            + getAnchor( ).y + "|"
            + isLookRight( ) + transformPinSuffix();

        // Each mascot gets its own property slot keyed by its unique id so that
        // multiple pinned mascots (even of the same imageSet) coexist cleanly.
        pinnedKey = com.group_finity.mascot.config.SavedMascotData.pinKey(persistentInstanceId);
        Main.getInstance( ).getProperties( ).setProperty( pinnedKey, entry );
        Main.getInstance( ).updateConfigFile( );
    }

    /**
     * Removes this mascot's saved location entry and writes through to disk.
     */
    public void removePinnedLocation( )
    {
        clearSavedPin();
        Main.getInstance( ).updateConfigFile( );
    }

    private record BattleBuild(String ability, String item, java.util.List<String> slots, java.util.List<Integer> points) {}
    private volatile BattleBuild battleBuild;

    /** {@code MaxMoves} in settings.properties: how many moves a mascot can have equipped. */
    private int moveSlotCount()
    {
        if (!supportsBattleMoves()) return 0;
        try
        {
            return Math.max(1, Math.min(32, Integer.parseInt(Main.getInstance().getProperties().getProperty("MaxMoves", "4").strip())));
        }
        catch (NumberFormatException invalid) { return 4; }
    }

    private BattleBuild defaultBuild;
    private BattleProfile defaultProfile;
    private String defaultSet;

    /** The build chosen for this instance, else the default from its battle profile and the roster. */
    private BattleBuild build()
    {
        var chosen = battleBuild;
        if (chosen != null) return chosen;
        var profile = BattleProfile.forSet(battleImageSet);
        if (defaultBuild == null || defaultProfile != profile || !java.util.Objects.equals(defaultSet, battleImageSet))
        {
            var listed = BattleData.roster().find(battleImageSet);
            String ability = profile.get("Ability");
            String item = profile.get("HeldItem");
            if (item == null) item = listed == null ? "" : listed.item();
            var held = BattleData.items().find(item);
            var starting = profile.list("Moves");
            if ((starting == null || starting.isEmpty()) && listed != null && !listed.build().isEmpty()) starting = listed.build();
            var config = battleConfiguration();
            defaultBuild = new BattleBuild(ability == null ? "" : ability, held == null ? "" : held.name(), starting,
                config == null ? java.util.Collections.nCopies(6, 0) : config.getTrainingDefaults());
            defaultProfile = profile;
            defaultSet = battleImageSet;
        }
        return defaultBuild;
    }

    private static final java.util.Set<String> PROFILED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Writes this image set's battle profile, listing its game data, when it has none yet. */
    void ensureBattleProfile()
    {
        String set = battleImageSet;
        if (isItemMascot() || set.equals("moves") || ownerId >= 0 || !PROFILED.add(set)) return;
        var config = battleConfiguration();
        if (config == null || !java.nio.file.Files.isDirectory(java.nio.file.Path.of("img", set))
            || java.nio.file.Files.exists(BattleProfile.path(set))) return;
        BattleProfile.write(set, battleProfileTemplate(config));
    }

    private String battleProfileTemplate(com.group_finity.mascot.config.Configuration config)
    {
        var stats = config.getBattleStats();
        var abilities = config.getBattleAbilities();
        var moves = availableMoves();
        var listed = BattleData.roster().find(battleImageSet);
        var text = new StringBuilder();
        text.append("# Battle profile for ").append(battleImageSet).append('\n')
            .append("# Uncomment a setting to override the pack or roster, then respawn the mascot.\n")
            .append("# Build saves ability, item and stat points here. Move slots are saved per instance.\n\n")
            .append("# Species\n");
        line(text, "Type", stats.type());
        line(text, "SecondType", stats.secondaryType());
        line(text, "Abilities", String.join(", ", abilities));
        line(text, "HP", config.getBaseHitPoints());
        line(text, "Attack", stats.attack());
        line(text, "Defense", stats.defense());
        line(text, "SpecialAttack", stats.specialAttack());
        line(text, "SpecialDefense", stats.specialDefense());
        line(text, "Speed", stats.speed());
        text.append("\n# Stat points\n");
        for (String stat : new String[] { "HP", "Attack", "Defense", "SpecialAttack", "SpecialDefense", "Speed" })
            line(text, stat + "Change", 0);
        text.append("\n# Default build\n");
        line(text, "Ability", abilities.isEmpty() ? "" : abilities.get(0));
        line(text, "HeldItem", listed == null ? "" : listed.item());
        line(text, "Moves", String.join(", ", moves.subList(0, Math.min(moveSlotCount(), moves.size()))));
        return text.toString();
    }

    private static void line(StringBuilder text, String key, Object value)
    {
        text.append("# ").append(key).append(" = ").append(value).append('\n');
    }

    /** With Save data on, makes the chosen build the default in this image set's battle profile. */
    void saveBattleProfile()
    {
        var build = battleBuild;
        var config = battleConfiguration();
        if (isItemMascot() || build == null || config == null || ownerId >= 0
            || !com.group_finity.mascot.config.SavedMascotData.enabled(Main.getInstance().getProperties(), battleImageSet)) return;
        var file = BattleProfile.path(battleImageSet);
        String text;
        try
        {
            text = java.nio.file.Files.exists(file) ? java.nio.file.Files.readString(file) : battleProfileTemplate(config);
        }
        catch (java.io.IOException unreadable)
        {
            // Never replace a creator's file that could not be read.
            log.log(Level.WARNING, "Battle profile left unchanged: " + file, unreadable);
            return;
        }
        var changes = new java.util.LinkedHashMap<String, String>();
        if (!build.ability().isEmpty()) changes.put("Ability", build.ability());
        changes.put("HeldItem", build.item());
        String[] stats = { "HP", "Attack", "Defense", "SpecialAttack", "SpecialDefense", "Speed" };
        for (int i = 0; i < stats.length; i++) changes.put(stats[i] + "Change", Integer.toString(build.points().get(i)));
        BattleProfile.write(battleImageSet, BattleProfile.update(BattleProfile.removeGeneratedLearnset(text), changes));
    }
    private static final java.util.Set<String> MOVE_HELPERS = java.util.Set.of("Fall", "Dragged", "Thrown");

    java.util.List<String> availableMoves()
    {
        if (!supportsBattleMoves() || isSubstituteDoll()) return java.util.List.of();
        var shared = Main.getInstance().getConfiguration("moves");
        var pack = getConfiguration();
        if (pack == null) return java.util.List.of();
        var personal = pack.getPersonalMoves();
        var battlePack = battleConfiguration();
        var names = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        personal.forEach((move, behavior) -> {
            if (pack.hasBehavior(behavior)) names.add(move);
        });
        if (shared != null)
            for (String move : shared.getBehaviorNames())
                if (!MOVE_HELPERS.contains(move) && !move.contains("#")) names.add(move);
        return names.stream().filter((battlePack == null ? pack : battlePack)::canLearnMove).toList();
    }

    java.util.List<String> moveSlots()
    {
        var available = availableMoves();
        var chosen = build().slots();
        var source = chosen == null ? available : chosen;
        var slots = new java.util.ArrayList<String>(java.util.Collections.nCopies(moveSlotCount(), ""));
        for (int i = 0; i < slots.size() && i < source.size(); i++)
        {
            String wanted = source.get(i);
            slots.set(i, available.stream().filter(wanted::equalsIgnoreCase).findFirst().orElse(""));
        }
        return java.util.List.copyOf(slots);
    }

    java.util.List<String> battleAbilities()
    {
        if (isItemMascot()) return java.util.List.of();
        var config = battleConfiguration();
        return config == null ? java.util.List.of() : config.getBattleAbilities();
    }

    /** The held item chosen in the Build window, or empty. */
    String battleItemName()
    {
        return isItemMascot() ? "" : build().item();
    }

    void setBattleBuild(String ability, String item, java.util.List<String> choices, java.util.List<Integer> spent)
    {
        if (isItemMascot()) return;
        var available = availableMoves();
        var unique = new java.util.HashSet<String>();
        var slots = new java.util.ArrayList<String>(java.util.Collections.nCopies(moveSlotCount(), ""));
        for (int i = 0; i < slots.size() && i < choices.size(); i++) {
            String move = choices.get(i);
            if (available.contains(move) && unique.add(move)) slots.set(i, move);
        }
        String held = item != null && BattleData.items().find(item) != null ? BattleData.items().find(item).name() : "";
        if (!held.equals(battleItemName())) { itemUsedAt = 0; regenAt = 0; }
        var points = checkedPoints(spent);
        battleBuild = new BattleBuild(ability != null && battleAbilities().contains(ability) ? ability : "", held, java.util.List.copyOf(slots), points);
        health.setMaximumKeepingAlive(maximumHitPoints());
    }

    /**
     * The points to keep: six whole numbers within the per-stat limit and the total budget (the roster's {@code @max} and
     * {@code @points}). Points that match what the build already has are kept as they are, so a creator's larger default survives.
     */
    private java.util.List<Integer> checkedPoints(java.util.List<Integer> spent)
    {
        var current = build().points();
        if (spent == null || spent.size() != 6) return current;
        if (spent.equals(current)) return current;
        var roster = BattleData.roster();
        int left = roster.trainingPoints();
        var kept = new java.util.ArrayList<Integer>();
        for (int wanted : spent)
        {
            int value = Math.max(0, Math.min(Math.min(roster.trainingMax(), left), wanted));
            kept.add(value);
            left -= value;
        }
        return java.util.List.copyOf(kept);
    }

    MascotHealth.Snapshot battleHealth() { return health.snapshot(); }

    /** Type, category, power and effects of a move this mascot can learn, or null when it is unknown. */
    MoveInfo moveInfo(String move)
    {
        var config = getConfiguration();
        if (config == null || move == null || move.isBlank()) return null;
        String personal = config.getPersonalMoveBehavior(move);
        if (personal != null) {
            var shared = Main.getInstance().getConfiguration("moves");
            config.applyPersonalLikes(shared);
            String like = config.getPersonalLike(move);
            if (like != null && shared != null && shared.hasBehavior(like)) {
                var base = MoveInfo.from(like, shared.getMoveParams(like));
                return new MoveInfo(move, base.type(), base.category(), base.power(), base.accuracy(), base.effects());
            }
            return MoveInfo.from(move, config.getMoveParams(personal));
        }
        var shared = Main.getInstance().getConfiguration("moves");
        return shared != null && shared.hasBehavior(move) ? MoveInfo.from(move, shared.getMoveParams(move)) : null;
    }

    private enum MoveApproach { NONE, SURFACE, JUMP }
    private record MoveRequest(String name, Point target, MoveApproach approach) {}
    private final java.util.concurrent.atomic.AtomicReference<MoveRequest> requestedMove =
        new java.util.concurrent.atomic.AtomicReference<>();

    /** True when a shared move applies to the caster or bursts around it without aiming. */
    boolean isSelfMove(String name)
    {
        var config = getConfiguration();
        var moves = Main.getInstance().getConfiguration("moves");
        if (config == null || moves == null || name == null || config.getPersonalMoveBehavior(name) != null
            || !moves.hasBehavior(name)) return false;
        var params = moves.getMoveParams(name);
        return moveFlag(params, "ForceSelf") || moveFlag(params, "MoveCenterSelf");
    }

    /** Uses a self-targeted move at once on this mascot. */
    void requestSelfMove(String name)
    {
        requestMove(name, new Point(getAnchor()));
    }

    void requestMove(String name, Point target)
    {
        if (supportsBattleMoves()) requestedMove.set(new MoveRequest(name, new Point(target), MoveApproach.NONE));
    }

    /** True when the held item (Assault Vest) stops this mascot using the named move because it does no direct damage. */
    boolean itemBlocksMove(String name)
    {
        var item = heldItem();
        if (item == null || !item.noStatus()) return false;
        var info = moveInfo(name);
        return info != null && info.category().equals("Status");
    }

    private void startRequestedMove()
    {
        if (requestedMove.get() == null) return;
        var move = requestedMove.getAndSet(null);
        var config = getConfiguration();
        var moves = Main.getInstance().getConfiguration("moves");
        if (isDisposed() || !isAnimating() || isDragging() || !isCurrentActionInterruptable()
            || isFainted() || isAsleep() || config == null || !moveSlots().contains(move.name()) || itemBlocksMove(move.name())) return;
        var sharedParams = moves != null && moves.hasBehavior(move.name()) && config.getPersonalMoveBehavior(move.name()) == null
            ? moves.getMoveParams(move.name()) : java.util.Map.<String, String>of();
        if (!moveFlag(sharedParams, "MoveCenterSelf") && waitForMoveRange(move, sharedParams)) return;
        var attempt = battleStatus.attempt(System.nanoTime(), java.util.concurrent.ThreadLocalRandom.current()::nextDouble);
        if (attempt == BattleStatus.Attempt.CONFUSED) {
            var stats = battleStats();
            takeMoveHit(BattleMath.damage(stats, stats, new BattleMath.Move(BattleStatus.confusionPower(), "Typeless", 100),
                1, java.util.concurrent.ThreadLocalRandom.current().nextDouble()));
            return;
        }
        if (attempt != BattleStatus.Attempt.ACT) return;
        try {
            if (!isSelfMove(move.name())) setLookRight(move.target().x >= getAnchor().x);
            String personal = config.getPersonalMoveBehavior(move.name());
            if (personal != null) {
                config.applyPersonalLikes(moves);
                beginMenuMove(config.buildBehavior(personal), move.target());
                return;
            }
            if (moves == null || !moves.hasBehavior(move.name())) return;
            var shared = moves.getMoveParams(move.name());
            if ("true".equalsIgnoreCase(shared.getOrDefault("ForceSubstitute", ""))) {
                castSubstitute(moves, move, Double.parseDouble(shared.getOrDefault("SubstituteScale", "1")));
                return;
            }
            if ("true".equalsIgnoreCase(shared.getOrDefault("ForceSelf", ""))) {
                ForcedInteractions.applyEffects(this, this, MoveEffect.parse(shared.getOrDefault("ForceEffects", "")), false, 0);
                playMoveAnimation("self", move.target());
                return;
            }
            if (moveFlag(shared, "MoveCenterSelf")) {
                double radius = Double.parseDouble(shared.get("ForceRange"));
                spawnMoveBurst(MoveCatalog.burstName(move.name()), centre(), radius / MoveCatalog.RING_RADIUS);
                playMoveAnimation("area", move.target());
                return;
            }
            if ("contact".equalsIgnoreCase(shared.getOrDefault("MoveStyle", ""))) {
                launchSharedMove(moves, move);
                script = contactJump(move.target());
                return;
            }
            if (config.getMoveAnimation(shared.getOrDefault("MoveStyle", "beam")) != null) {
                launchSharedMove(moves, move);
                playMoveAnimation(shared.getOrDefault("MoveStyle", "beam"), move.target());
                return;
            }
            if (!config.hasBehavior("CastMove")) {
                launchSharedMove(moves, move);
                return;
            }
            setUserData("SelectedMove", move.name());
            setUserData("MoveTarget", move.target());
            beginMenuMove(config.buildBehavior("CastMove"), move.target());
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException failure) {
            setUserData("SelectedMove", null);
            setUserData("MoveTarget", null);
            log.log(Level.WARNING, "Could not start move " + move.name(), failure);
        }
    }

    /** Defers a cast while the mascot moves into range. */
    private boolean waitForMoveRange(MoveRequest move, java.util.Map<String, String> params)
    {
        double range;
        try { range = Double.parseDouble(params.getOrDefault("MoveRange", "0")) * statScale(); }
        catch (NumberFormatException none) { return false; }
        if (range <= 0 || MoveMotion.inRange(centre(), move.target(), range)) return false;
        if (move.approach() == MoveApproach.JUMP) return true;

        MoveScript approach = null;
        if (move.approach() == MoveApproach.NONE && Math.abs((double) centre().y - move.target().y) < range) {
            Runnable retry = () -> requestedMove.compareAndSet(null, new MoveRequest(move.name(), move.target(), MoveApproach.SURFACE));
            String gait = getEnvironment().getFloor().isOn(getAnchor()) ? MoveMotion.firstAction(this, "Run", "Walk", "Dash") : null;
            if (gait != null) {
                setLookRight(move.target().x >= getAnchor().x);
                int stopX = MoveMotion.stopX(centre(), move.target(), range);
                approach = MoveMotion.ActionScript.start(this, gait, java.util.Map.of("TargetX", Integer.toString(stopX)),
                    () -> MoveMotion.inRange(centre(), move.target(), range * 0.95), retry, MoveMotion.APPROACH_MAX_TICKS);
            }
            if (approach == null) approach = MoveMotion.Approach.start(this, move.target(), range, retry);
        }
        if (approach == null) approach = MoveMotion.Leap.approach(this, move.target(), range, () -> finishRangeJump(move));
        if (approach != null) script = approach;
        return true;
    }

    private void finishRangeJump(MoveRequest move)
    {
        var config = getConfiguration();
        if (config == null) return;
        try {
            setBehavior(config.buildBehavior(config.getSchema().getString("Fall")));
            requestedMove.compareAndSet(null, new MoveRequest(move.name(), move.target(), MoveApproach.JUMP));
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException failure) {
            log.log(Level.WARNING, "Could not recover after jumping into move range", failure);
        }
    }

    /** Jumps at a contact move's target with the pack's own Jumping action, else a plain arc. */
    private MoveScript contactJump(Point target)
    {
        Runnable after = () -> playMoveAnimation("contact", target);
        Point anchor = getAnchor();
        boolean onFloor = getEnvironment().getFloor().isOn(anchor);
        Point end = MoveMotion.leapEnd(anchor, centre(), target, MoveMotion.LEAP_REACH * statScale(), onFloor);
        MoveScript jump = MoveMotion.ActionScript.start(this, "Jumping",
            java.util.Map.of("TargetX", Integer.toString(end.x), "TargetY", Integer.toString(end.y)), () -> false, after, 150);
        return jump != null ? jump : MoveMotion.Leap.start(this, target, after);
    }

    /** Plays the pack's chosen animation for this style of move (its MoveAnimations entry); false when it has none. */
    private boolean playMoveAnimation(String style, Point target)
    {
        var config = getConfiguration();
        String name = config == null ? null : config.getMoveAnimation(style);
        if (name == null || !config.hasBehavior(name)) return false;
        try {
            beginMenuMove(config.buildBehavior(name), target);
            return true;
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException failure) {
            log.log(Level.WARNING, "Could not play move animation " + name, failure);
            return false;
        }
    }

    private long hurtAt;
    private static final long HURT_COOLDOWN = 1_500_000_000L;

    /**
     * Plays the pack's Hurt animation (MoveAnimations Hurt) when a move damages this mascot without fainting it. With none set
     * it hops away from the attacker; Hurt="none" turns the reaction off. Once per 1.5 s so beams do not restart it every tick.
     */
    void reactToHit(Mascot attacker, Knockback.Profile launch)
    {
        if (ownerId >= 0 || isDisposed() || isFainted() || isMoveFainted() || isDragging() || getBehavior() instanceof ForcedMotion) return;
        long now = System.nanoTime();
        if (now - hurtAt < HURT_COOLDOWN) return;
        var config = getConfiguration();
        String name = config == null ? null : config.getMoveAnimation("hurt");
        if ("none".equalsIgnoreCase(name)) return;
        hurtAt = now;
        script = null;
        try {
            if (name != null && config.hasBehavior(name)) setBehavior(config.buildBehavior(name));
            else if (attacker != null && !attacker.isDisposed()) ForcedInteractions.knock(this, attacker, launch);
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException failure) {
            log.log(Level.WARNING, "Could not play the hurt animation", failure);
        }
    }

    /** True while a scripted movement (approach, jump) is playing. */
    public boolean isMoveScripting() { return script != null; }

    Point centre()
    {
        Rectangle bounds = getBounds();
        return new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
    }

    /** True while the caster of this move is still in its scripted approach or jump. */
    public boolean moveOwnerScripting()
    {
        Mascot owner = battleOwner();
        return owner != this && owner.script != null;
    }

    /** Bounds of the mascot that cast this move, or null when it has no owner. */
    public Rectangle moveOwnerBounds()
    {
        Mascot owner = battleOwner();
        return owner == this ? null : owner.getBounds();
    }

    /** Spawns the second stage of an area move (its visible, damaging ring) owned by this move's caster. */
    public void spawnMoveBurst(String behavior, Point at, double scale)
    {
        spawnMoveBurst(behavior, at, scale, false);
    }

    public void spawnMoveBurst(String behavior, Point at, double scale, boolean lookRight)
    {
        var moves = Main.getInstance().getConfiguration("moves");
        Mascot caster = battleOwner();
        if (moves == null || getManager() == null || (ownerId >= 0 && caster == this)) return;
        Mascot ring = new Mascot("moves");
        try {
            ring.setOwner(caster);
            ring.setUserData("MoveTarget", new Point(at));
            ring.setAnchor(new Point(at));
            ring.setCurrentScale(scale);
            ring.setLookRight(lookRight);
            ring.setBehavior(moves.buildBehavior(behavior));
            getManager().add(ring);
        } catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException | RuntimeException failure) {
            ring.dispose();
            log.log(Level.WARNING, "Could not spawn move burst " + behavior, failure);
        }
    }

    private void castSubstitute(com.group_finity.mascot.config.Configuration moves, MoveRequest move, double scale)
        throws CantBeAliveException, com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        if (getManager() == null) return;
        Mascot previous = activeSubstitute();
        var hp = health.snapshot();
        int cost = substituteCost(hp.maximum());
        if (hp.remaining() <= cost) return;

        var stand = moves.buildBehavior(move.name());
        var doll = new Mascot("moves");
        try {
            doll.setOwner(this);
            doll.substituteOwner = this;
            doll.health.setMaximum(cost);
            doll.setAnchor(new Point(getAnchor()));
            doll.setCurrentScale(getCurrentScale() * scale);
            doll.setLookRight(isLookRight());
            doll.setBehavior(stand);
            getManager().add(doll);
        } catch (CantBeAliveException | RuntimeException failure) {
            doll.dispose();
            throw failure;
        }
        health.hit(cost);
        substitute = doll;
        if (previous != null) previous.dispose();
        script = SubstituteRetreat.start(this, move.target());
    }

    static int substituteCost(int maximumHp) { return Math.max(1, maximumHp / 4); }

    private record StreamShot(long at, String behavior, Point target, boolean reverse, boolean sky) { }

    private static boolean moveFlag(java.util.Map<String, String> params, String key)
    {
        return Boolean.parseBoolean(params.get(key));
    }

    /** Keeps the pack's cast timing and origin while giving its shared projectiles their catalog modifiers. */
    public boolean launchModifiedMoveFromPose(String name, Point origin)
        throws CantBeAliveException, com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        if (!isMenuMoveCast() || !name.equals(getUserData("SelectedMove"))
                || !(getUserData("MoveTarget") instanceof Point aim)) return false;
        var moves = Main.getInstance().getConfiguration("moves");
        if (moves == null || !moves.hasBehavior(name)) return false;
        var params = moves.getMoveParams(name);
        if (!moveFlag(params, "MoveFromSky") && !moveFlag(params, "MoveReverse")
                && !params.containsKey("MoveStream")) return false;
        launchSharedMove(moves, name, aim, origin, params);
        return true;
    }

    private final java.util.ArrayDeque<StreamShot> streamShots = new java.util.ArrayDeque<>();

    private void launchSharedMove(com.group_finity.mascot.config.Configuration moves, MoveRequest move)
        throws CantBeAliveException, com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        launchSharedMove(moves, move.name(), move.target(), null, moves.getMoveParams(move.name()));
    }

    private void launchSharedMove(com.group_finity.mascot.config.Configuration moves, String name, Point aim,
                                  Point origin, java.util.Map<String, String> params)
        throws CantBeAliveException, com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        boolean reverse = moveFlag(params, "MoveReverse");
        boolean sky = moveFlag(params, "MoveFromSky");
        spawnProjectile(moves, name, aim, origin, reverse, sky, false);
        int ticks = 0;
        try { ticks = Integer.parseInt(params.getOrDefault("MoveStream", "0")); } catch (NumberFormatException none) { }
        if (ticks > 0 && moves.hasBehavior(MoveCatalog.streamName(name)))
        {
            long now = System.nanoTime();
            streamShots.clear();
            for (int t = MoveCatalog.STREAM_GAP; t < ticks; t += MoveCatalog.STREAM_GAP)
                streamShots.add(new StreamShot(now + t * 40_000_000L, MoveCatalog.streamName(name), new Point(aim), reverse, sky));
        }
    }

    /** Fires the rest of a stream as its time comes; they are only for show, so the first orb carries the damage. */
    private void fireStreamShots()
    {
        if (streamShots.isEmpty()) return;
        if (isDisposed() || isFainted()) { streamShots.clear(); return; }
        var moves = Main.getInstance().getConfiguration("moves");
        long now = System.nanoTime();
        while (moves != null && !streamShots.isEmpty() && streamShots.peekFirst().at() <= now)
        {
            var shot = streamShots.pollFirst();
            try { spawnProjectile(moves, shot.behavior(), shot.target(), null, shot.reverse(), shot.sky(), true); }
            catch (CantBeAliveException | com.group_finity.mascot.exception.BehaviorInstantiationException | RuntimeException failure)
            {
                log.log(Level.WARNING, "Could not fire a stream orb", failure);
                streamShots.clear();
            }
        }
    }

    /**
     * Spawns a projectile that flies from the caster to the target, or from the target to the caster when {@code reverse}
     * (Absorb). {@code spread} scatters the far end a little, as the orbs of a stream do.
     */
    private void spawnProjectile(com.group_finity.mascot.config.Configuration moves, String name, Point aim,
                                 Point origin, boolean reverse, boolean sky, boolean spread)
        throws CantBeAliveException, com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        var behavior = moves.buildBehavior(name);
        Mascot projectile = new Mascot("moves");
        try {
            Rectangle bounds = getBounds();
            Point caster = new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
            // Projectiles leave from the pack's cast origin (a staff tip, say) where it names one; a reverse one still ends on the body.
            var config = getConfiguration();
            Point muzzle = reverse || config == null ? null : config.getMoveOrigin(this, aim);
            Point start = origin != null ? origin
                : muzzle == null ? caster : new Point(getAnchor().x + muzzle.x, getAnchor().y + muzzle.y);
            Point far = new Point(aim);
            if (spread)
            {
                var random = java.util.concurrent.ThreadLocalRandom.current();
                far.translate(random.nextInt(-14, 15), random.nextInt(-14, 15));
            }
            if (sky) {
                var env = getEnvironment();
                int top = env.getWorkArea().getTop();
                for (var screen : env.getComplexScreen().getAreas()) {
                    if (screen.toRectangle().contains(aim)) {
                        top = screen.getTop();
                        break;
                    }
                }
                start = new Point(far.x, Math.min(top, far.y - 1));
            }
            projectile.setOwner(this);
            projectile.ownedMenuMove = true;
            projectile.setUserData("MoveTarget", reverse ? caster : far);
            projectile.setLookRight(isLookRight());
            projectile.setAnchor(reverse ? far : start);
            projectile.setBehavior(behavior);
            getManager().add(projectile);
        } catch (CantBeAliveException | RuntimeException failure) {
            projectile.dispose();
            throw failure;
        }
    }

    void requestTransform(Behavior behavior, String form)
    {
        if (behavior != null) requestedTransform.set(new TransformRequest(imageSet, behavior, form));
    }

    private void startRequestedTransform()
    {
        if (requestedTransform.get() == null) return;
        TransformRequest request = requestedTransform.getAndSet(null);
        if (!imageSet.equals(request.source()) || isDisposed() || isDragging() || !isAnimating()
            || !isCurrentActionInterruptable()) return;
        try
        {
            setUserData("TransformRequestedForm", request.form());
            setBehavior(request.behavior());
        }
        catch (CantBeAliveException failure)
        {
            setUserData("TransformRequestedForm", null);
            log.log(Level.WARNING, "Could not start mascot transformation", failure);
            recoverFromFatalBehavior();
        }
    }

    private String transformPinSuffix() { return transformOrigin == null ? "" : "|" + transformOrigin; }

    public String getTransformOrigin() { return transformOrigin; }

    public void rememberTransformOrigin()
    {
        if (transformOrigin == null) transformOrigin = imageSet;
        transformReturnAfter = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    }

    void restoreTransformOrigin(String origin)
    {
        if (origin == null || origin.equals(imageSet) || origin.equals(transformOrigin)) return;
        var config = Main.getInstance().getConfiguration(origin);
        if (config == null || !config.hasBehavior("TransformBack")) return;
        transformOrigin = origin;
        refreshFaceConfiguration();
        transformReturnAfter = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    }

    public Behavior buildTransformReturn(boolean automatic) throws com.group_finity.mascot.exception.BehaviorInstantiationException
    {
        if (transformOrigin == null || (automatic && (isManualOnly()
            || System.nanoTime() - transformReturnAfter < 0))) return null;
        var config = Main.getInstance().getConfiguration(transformOrigin);
        if (config == null) return null;
        var builder = config.getBehaviorBuilders().get("TransformBack");
        if (builder == null || !config.isBehaviorEnabled("TransformBack", this)) return null;
        if (automatic && java.util.concurrent.ThreadLocalRandom.current().nextInt(100) >= builder.getFrequency())
            return null;
        return builder.buildBehavior();
    }

    public void setImageSet( final String set )
    {
        final boolean changed=!java.util.Objects.equals(imageSet,set);
        final String previousBattleSet = battleImageSet;
        imageSet = set;
        battleImageSet = Main.getInstance().battleSetFor(set);
        var formConfig = getConfiguration();
        itemMascot = capsule != null || formConfig != null && formConfig.isItemMascot();
        if (!itemMascot) com.group_finity.mascot.environment.CollisionRegistry.setAirborne(id, false);
        if (changed && itemMascot) battleStatus.clear();
        if (set.equals(transformOrigin)) transformOrigin = null;
        refreshScaleRenderMode( );
        if(changed) {
            com.group_finity.mascot.sound.MissingSounds.warnIfAny(set);
            liveChat.refreshVoiceMode();
            if (!isItemMascot() && !java.util.Objects.equals(previousBattleSet, battleImageSet)
                && health.setMaximum(configuredHitPoints(battleImageSet))) {
                dispose();
                return;
            }
            refreshFaceConfiguration();
            if(pinnedKey!=null) {
                var props=Main.getInstance().getProperties();
                String previous=props.getProperty(pinnedKey);
                if(previous!=null) {
                    String[] pin=previous.split("\\|",-1);
                    if(pin.length>=5) props.setProperty(pinnedKey,set+"||"+pin[2]+"|"+pin[3]+"|"+pin[4]+transformPinSuffix());
                }
            }
        }
    }

    private void refreshScaleRenderMode( )
    {
        final Main main = Main.getInstance( );
        final com.group_finity.mascot.config.Configuration config = main.getConfiguration( getImageSet( ) );
        final boolean next = com.group_finity.mascot.config.ScaleRenderPolicy.resolve(
            main.getProperties( ), getImageSet( ), config != null && config.isScaleRenderExact( ) );
        if( exactScale != next )
        {
            // Never reuse a bitmap from the old rendering mode after a transform.
            lastScaledImage = lastScaledSource = null;
            lastDisplayScale = 0.0;
            pendingScaleBuild = null;
            myScaledFrames.clear( );
        }
        exactScale = next;
    }

    // AssistantHost: state accessors for the assistant classes (fields stay here; Mascot's own code uses them directly)
    @Override public com.group_finity.mascot.assistant.AssistantBubble assistantBubble( ) { return assistantBubble; }
    @Override public void setAssistantBubble( final com.group_finity.mascot.assistant.AssistantBubble b ) { assistantBubble = b; }
    @Override public com.group_finity.mascot.assistant.AssistantInputDialog activeDialog( ) { return activeDialog; }
    @Override public void setActiveDialog( final com.group_finity.mascot.assistant.AssistantInputDialog d ) { activeDialog = d; }
    @Override public WindowControl.Selection lastActiveWindow() { return lastActiveWindow; }

    @Override public String lastActiveWindowTitle( ) { return lastActiveWindowTitle; }
    @Override public java.util.List<com.group_finity.mascot.assistant.AssistantBubble> activeBubbles( ) { return activeBubbles; }

    // AssistantHost: configuration of this mascot's image set (same lookup the assistant classes used inline)
    @Override
    public com.group_finity.mascot.config.Configuration getConfiguration( )
    {
        return Main.getInstance( ).getConfiguration( getImageSet( ) );
    }

    // AssistantHost: countdown bubble, created and registered on first use
    @Override
    public com.group_finity.mascot.assistant.AssistantBubble timerBubble( )
    {
        if( timerBubble == null )
        {
            timerBubble = new com.group_finity.mascot.assistant.AssistantBubble(
                this::handleReply, getImageSet( ) );
            timerBubble.setMascotRef( anchor.x, anchor.y, isLookRight( ) );
            timerBubble.setStatusPlacement( statusBadge.visiblePlacement() );
            activeBubbles.add( timerBubble );
        }
        return timerBubble;
    }

    @Override
    public com.group_finity.mascot.assistant.AssistantBubble existingTimerBubble( )
    {
        return timerBubble;
    }

    @Override
    public String getImageSet( )
    {
        return imageSet;
    }

    public String getSound( )
    {
        return sound;
    }

    public void setSound( final String name )
    {
        sound = name;
    }

    /** Per-image-set playback volume, 0.0 (mute) .. 1.0 (full). Read live at playback from
     *  {@code Volume.imageset.<name>} (percent, default 100). */
    private float getImageSetVolume( )
    {
        try
        {
            var settings = Main.getInstance().getProperties();
            String set = getImageSet();
            if (!Sounds.isEnabledForSet(settings, set)) return 0f;
            int pct = Integer.parseInt(settings.getProperty("Volume.imageset." + set, "100").trim());
            if( pct < 0 ) pct = 0;
            if( pct > 100 ) pct = 100;
            return pct / 100f;
        }
        catch( final Exception e )
        {
            return 1f;
        }
    }

    /** Sets the shared clip's MASTER_GAIN to its baked pose dB plus this image set's volume
     *  attenuation, just before play. Safe with shared/cached clips because the !isRunning()
     *  guard means two mascots never drive the same clip instance at once. {@code vol} is in (0,1]. */
    private void applyClipGain( final javax.sound.sampled.Clip clip, final String soundKey, final float vol )
    {
        try
        {
            final javax.sound.sampled.FloatControl gain =
                (javax.sound.sampled.FloatControl) clip.getControl( javax.sound.sampled.FloatControl.Type.MASTER_GAIN );
            float db = Sounds.getBaseGain( soundKey ) + (float)( 20.0 * Math.log10( vol ) );
            db = Math.max( gain.getMinimum( ), Math.min( gain.getMaximum( ), db ) );
            gain.setValue( db );
        }
        catch( final Exception e ) { /* leave gain unchanged on any control issue */ }
    }

    public boolean isPaused( )
    {
        return paused;
    }
    
    public void setPaused( final boolean paused )
    {
        this.paused = paused;
    }

    public boolean isDragging( )
    {
        return dragging;
    }

    public void setDragging( final boolean isDragging )
    {
        boolean pickedUp = isDragging && !dragging;
        dragging = isDragging;
        if (pickedUp && lastDiceResult != null) resetDiceRollResultFade();
        for( final var bubble : activeBubbles ) bubble.setFadeHeld( isDragging );
    }

    public boolean isHotspotClicked( )
    {
        return cursor != null;
    }
    
    public Point getCursorPosition( )
    {
        return cursor;
    }

    public void setCursorPosition( final Point point )
    {
        cursor = point;
        
        if( point == null )
            refreshCursor( false );
        else
            refreshCursor( point );
    }

    /** What the Variables tab of the debug window shows: script variables plus per-mascot userData (dashStamp, jump state...). */
    java.util.Map<String, Object> debugVariables( )
    {
        final java.util.Map<String, Object> out = new java.util.HashMap<>( );
        try
        {
            if( variables != null )
                out.putAll( variables.getRawMap( ) );
            for( final java.util.Map.Entry<String, Object> e : userData.entrySet( ) )
                out.put( "userData." + e.getKey( ), e.getValue( ) );
        }
        catch( final java.util.ConcurrentModificationException ex )
        {
            // A variable changed mid-copy; show what we have and refresh next tick.
        }
        out.put("Mascot #", getId());
        if (isItemMascot()) {
            out.put("Mascot kind", "Item");
        } else {
            final var hp = health.snapshot();
            out.put("HP", hp.remaining() + "/" + hp.maximum());
            out.put("Damage", hp.damage());
            out.put("Knockback", knockback.percent() + "%");
            var stats = battleStats();
            out.put("BattleType", stats.secondaryType().isEmpty() ? stats.type() : stats.type() + "/" + stats.secondaryType());
            out.put("BattleAbility", stats.ability());
            out.put("BattleItem", stats.item());
            out.put("Attack", stats.attack());
            out.put("Defense", stats.defense());
            out.put("SpecialAttack", stats.specialAttack());
            out.put("SpecialDefense", stats.specialDefense());
            out.put("Speed", stats.speed());
        }
        out.put( "Expression", com.group_finity.mascot.image.FaceControl.debugExpression(
            lastDebugFaceExpression,lastDebugFaceTrigger) );
        return out;
    }

    public VariableMap getVariables( )
    {
        if( variables == null )
            variables = new VariableMap( );
        return variables;
    }
}

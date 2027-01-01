package com.group_finity.mascot;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.action.RollingDie;
import com.group_finity.mascot.environment.ScreenLight;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;
import java.awt.Point;

/**
 * Maintains a list of mascots and drives the tick loop.
 *
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 *
 * Changes:
 *  - The shared EnumWindows scan runs once regardless of mascot count, and (June 2026)
 *    on its own WindowScanner daemon thread — tick() only calls ensureScanner() and
 *    reads the published snapshot, so a slow scan can't stall the tick.
 *  - mascot.tick() and mascot.apply() merged into one list pass (was two loops).
 *  - mascotListSnapshot only rebuilt when the mascot list actually changes.
 *  - Hotkey hold-to-loop: HotkeyManager tracks held keys; Manager.tick() re-fires
 *    held behaviors each tick when the mascot's current behavior has finished,
 *    producing a smooth loop rather than replaying the start animation repeatedly.
 */
public class Manager {
		/**
	 * Finds the nearest mascot with a specific affordance within a range.
	 * Useful for Mario finding blocks to hit.
	 */
	public Mascot getNearestAffordance(Mascot self, String affordance, int maxDx, int maxDy) {
		// Read the per-tick affordance bucket instead of scanning + locking the whole
		// mascot list on every call. Usually only a handful of mascots broadcast a
		// given affordance, so this is O(bucket) rather than O(N). Called on the tick
		// thread after the index is built, so no lock is needed for the snapshot read.
		final java.util.Map<String,List<Mascot>> idx = affordanceIndex;
		final List<Mascot> candidates = ( idx != null ) ? idx.get( affordance ) : null;
		if( candidates == null ) return null;

		Mascot best = null;
		double bestDist = Double.MAX_VALUE;
		for( int i = 0; i < candidates.size(); i++ ) {
			final Mascot o = candidates.get( i );
			if( o == self ) continue;

			int dx = Math.abs(o.getAnchor().x - self.getAnchor().x);
			int dy = self.getAnchor().y - o.getAnchor().y; // Up is positive

			if (dx <= maxDx && dy > 0 && dy <= maxDy && dx < bestDist) {
				bestDist = dx;
				best = o;
			}
		}
		return best;
	}

	/**
	 * Triggers a behavior on another mascot (e.g., Mario hitting a Question Block).
	 */
	public void triggerBehavior(Mascot target, String behaviorName) {
		try {
			com.group_finity.mascot.config.Configuration cfg = 
				Main.getInstance().getConfiguration(target.getImageSet());
			target.setBehavior(cfg.buildBehavior(behaviorName, target));
		} catch (Exception e) {
			log.log(Level.WARNING, "Remote trigger failed", e);
		}
	}

	private static final Logger log = Logger.getLogger(Manager.class.getName());

	/** Interval between ticks in milliseconds. */
	public static final int TICK_INTERVAL = 40;

	/**
	 * Global tick counter incremented once per Manager tick.
	 * Used by SyncedStay and AffordanceStay to keep all instances
	 * in perfect animation phase lock — immune to wall-clock drift,
	 * pause/resume, and action resets.
	 */
	public static final java.util.concurrent.atomic.AtomicLong globalSyncTick =
		new java.util.concurrent.atomic.AtomicLong( 0L );

	private final List<Mascot> mascots = new ArrayList<Mascot>();
	private final LocalLighting localLighting = new LocalLighting();
	private final ForcedInteractions forcedInteractions = new ForcedInteractions();
	private final List<Mascot> carriedMascots = new ArrayList<>();
	private final Set<Mascot> pushedMascots = new LinkedHashSet<>();
	private final ConcurrentLinkedQueue<RollingDie> pendingDieLifts = new ConcurrentLinkedQueue<>();
	private final Set<Mascot> risingDice = new LinkedHashSet<>();


	public ForcedInteractions getForcedInteractions() {
		return forcedInteractions;
	}

	void setEmissionPreview(LocalLighting.Emission preview)
	{
		localLighting.setEmissionPreview(preview);
	}

	/**
	 * Lock-free snapshot rebuilt only when mascots are added or removed.
	 * Safe to read from any thread without holding the mascots lock.
	 */
	private volatile List<Mascot> mascotListSnapshot = java.util.Collections.emptyList();

	/**
	 * Per-tick shared indices, rebuilt once at the top of every tick (O(N)) so
	 * per-mascot lookups don't each re-scan the whole list (O(N^2) across a large
	 * colony). {@code imageSetCounts} backs {@link #getCount(String)} (= mascot.count,
	 * used in breed/hunt script conditions); {@code affordanceIndex} backs
	 * {@link #getNearestAffordance}. Replaced by reference each tick (readers see a
	 * complete prior-or-current snapshot, never a partial one).
	 */
	private volatile java.util.Map<String,Integer> imageSetCounts =
		java.util.Collections.emptyMap();
	private volatile java.util.Map<String,List<Mascot>> affordanceIndex =
		java.util.Collections.emptyMap();

	private record DiceRollRequest(Mascot mascot, int count, DiceScore.Mode mode) { }
	private final java.util.concurrent.ConcurrentLinkedQueue<DiceRollRequest> diceRolls =
		new java.util.concurrent.ConcurrentLinkedQueue<>();

	private final Set<Mascot> added   = new LinkedHashSet<Mascot>();
	private final Set<Mascot> removed = new LinkedHashSet<Mascot>();

	private boolean exitOnLastRemoved = true;

	private Thread thread;
	// Medium tick delays are useful for mouse-lag diagnosis, but logging each
	// one would create its own I/O overhead. Full slow ticks are always logged.
	private long lastModerateTickReportNs = 0L;

	public void setExitOnLastRemoved(boolean exitOnLastRemoved) {
		this.exitOnLastRemoved = exitOnLastRemoved;
	}

	public boolean isExitOnLastRemoved() {
		return exitOnLastRemoved;
	}

	public Manager() { }

	public void start() {
		StallWatchdog.start();
		if ( thread!=null && thread.isAlive() ) {
			return;
		}

		thread = new Thread() {
			@Override
			public void run() {
				long nextTick = System.nanoTime();
				long lastTickEndNs = 0L;
				long lastScheduleGapReportNs = 0L;
				long lightRevision = ScreenLight.revision();
				ScreenLight.setRenderThread(Thread.currentThread());
				try {
					for (;;) {
						final long now = System.nanoTime();
						final long nanosUntilTick = nextTick - now;
						if (Thread.interrupted()) throw new InterruptedException();
						if (nanosUntilTick > 0) {
							long currentRevision = ScreenLight.revision();
							if (currentRevision != lightRevision) {
								lightRevision = currentRevision;
								for (Mascot mascot : mascotListSnapshot) {
									try { mascot.refreshAmbientTint(localLighting); }
									catch (RuntimeException e) { log.log(java.util.logging.Level.FINE, "Ambient tint refresh failed", e); }
								}
							}
							long remaining = nextTick - System.nanoTime();
							if (remaining > 1_000_000L) LockSupport.parkNanos(remaining - 1_000_000L);
							else if (remaining > 0) Thread.onSpinWait();
							continue;
						}
						nextTick += TICK_INTERVAL * 1_000_000L;
						// If more than one full interval behind (e.g. after a GC pause),
						// reset so we don't burst-catch-up with a pile of ticks
						if (System.nanoTime() - nextTick > TICK_INTERVAL * 1_000_000L) {
							nextTick = System.nanoTime();
						}
						// A pause *between* ticks won't appear in tick() timings.
						// Log large scheduling gaps separately so OS/GPU stalls can be
						// distinguished from slow mascot behavior or native painting.
						final long actualStartNs = System.nanoTime();
						if( lastTickEndNs != 0L )
						{
							final long idleGapMs = ( actualStartNs - lastTickEndNs ) / 1_000_000L;
							if( idleGapMs >= 120L && actualStartNs - lastScheduleGapReportNs >= 10_000_000_000L )
							{
								lastScheduleGapReportNs = actualStartNs;
								log.warning( "[TickWatch] Scheduler gap=" + idleGapMs
									+ "ms between ticks (manager idle; possible system scheduling stall)" );
							}
						}
						StallWatchdog.tickBegin();
						try { tick(); } finally { lastTickEndNs = System.nanoTime(); StallWatchdog.tickEnd(); }
					}
				} catch (final InterruptedException e) {
				} catch (final Throwable e) {
					log.log( java.util.logging.Level.SEVERE, "=== MANAGER THREAD KILLED BY UNCAUGHT EXCEPTION ===", e );
					try {
						java.io.PrintWriter pw = new java.io.PrintWriter( new java.io.FileWriter( new java.io.File("shimeji_watchdog.txt").getAbsoluteFile(), true ) );
						pw.println( new java.util.Date() + " MANAGER KILLED: " + e );
						e.printStackTrace( pw );
						pw.flush(); pw.close();
					} catch( Exception ignored ) {}
				} finally {
					ScreenLight.setRenderThread(null);
				}
			}
		};
		thread.setName("ManagerThread");
		thread.setDaemon(false);
		thread.start();
	}

	public void stop() {
		if ( thread==null || !thread.isAlive() ) {
			return;
		}
		thread.interrupt();
		try {
			thread.join();
		} catch (InterruptedException e) {
		}
	}

	void requestDiceRoll(Mascot mascot, int count, DiceScore.Mode mode) {
		diceRolls.add(new DiceRollRequest(mascot, count, mode));
	}

    // The compiled cache belongs to this thread. Only warm a cold scene,
    // before its first frame, never while other mascots are already animating.
    private void prepareFirstFrame() {
        java.util.Set<Configuration> configs;
        synchronized (getMascots()) {
            if (getAdded().isEmpty()) return;
            configs = new java.util.LinkedHashSet<>();
            for (Mascot mascot : getAdded()) {
                Configuration config = Main.getInstance().getConfiguration(mascot.getImageSet());
                if (config != null) configs.add(config);
            }
        }
        for (Configuration config : configs)
            for (var builder : config.getBehaviorBuilders().values()) builder.warmConditions();
    }

	private void tick( )
	{
        if (mascotListSnapshot.isEmpty()) prepareFirstFrame();
		// ── Tick watchdog ────────────────────────────────────────────────────
		// Started before the lock so contention (e.g. EDT holding the mascots
		// lock during a menu) shows up as total time unaccounted for by phases.
		final long tickStartNs = System.nanoTime();
		final long gcStartMs = StallWatchdog.gcTimeMs();
		long envScanNs = 0;
		long mascotsTotalNs = 0;
		long slowestMascotNs = 0;
		String slowestMascotName = null;
		// Phase split of the single slowest mascot's tick — names what the per-mascot
		// cost actually is (window lookup vs behavior/script vs render) at high counts.
		long slowestEnvNs = 0, slowestTickNs = 0, slowestApplyNs = 0;
		int mascotCount = 0;

		// Start all dice before the population snapshot so each gets the same first tick.
		for (DiceRollRequest request; (request = diceRolls.poll()) != null; ) {
			DiceRollGroup.start(this, request.mascot(), request.count(), request.mode());
		}

		final List<Mascot> tickList;
		synchronized (this.getMascots()) {

			// ── Run the shared EnumWindows scan ONCE before any mascot ticks ──
			// This is the key to the shared-scan optimisation: beginTick() populates
			// WindowsEnvironment's static snapshot so all mascots' tickForMascot()
			// calls read from it rather than each running their own EnumWindows.
			// Advance global sync counter once per tick for SyncedStay/AffordanceStay phase lock
			globalSyncTick.incrementAndGet();
			final long envStartNs = System.nanoTime();
			// The EnumWindows scan now runs on its own WindowScanner daemon (decoupled
			// June 2026) — a slow scan under load can't stall the tick. We just ensure it's
			// running (idempotent) and read its published snapshot below; envScan ~0 now.
			DesktopServices.CURRENT.beginTick();
			envScanNs = System.nanoTime() - envStartNs;

			// ── Flush add/remove queues ───────────────────────────────────────
			boolean listChanged = !this.getAdded().isEmpty() || !this.getRemoved().isEmpty();
			for (final Mascot mascot : this.getAdded()) {
				this.getMascots().add(mascot);
			}
			this.getAdded().clear();

			for (final Mascot mascot : this.getRemoved()) {
				this.getMascots().remove(mascot);
			}
			this.getRemoved().clear();

			// Rebuild snapshot only when the list actually changed — saves one
			// ArrayList copy + unmodifiableList wrapper every 40ms during normal play.
			if( listChanged ) {
				mascotListSnapshot = java.util.Collections.unmodifiableList(
					new java.util.ArrayList<>( this.getMascots() ) );
			}

			// ── Build shared per-tick indices ONCE (O(N)) ────────────────────
			// Population counts (mascot.count in breed/hunt scripts) and affordance
			// buckets (getNearestAffordance) were each re-scanning the whole list per
			// call -> O(N^2) across the colony. Computing them here once makes those
			// O(1)/O(bucket), which is what lets the population scale.
			{
				final java.util.HashMap<String,Integer> counts = new java.util.HashMap<>();
				java.util.Map<String,List<Mascot>> affs = java.util.Collections.emptyMap();
				for( final Mascot m : this.getMascots() )
				{
					counts.merge( m.getImageSet( ), 1, Integer::sum );
					final java.util.ArrayList<String> mAff = m.getAffordances( );
					if( !mAff.isEmpty() && affs.isEmpty() )
						affs = new java.util.HashMap<>();
					for( int a = 0; a < mAff.size( ); a++ )
						affs.computeIfAbsent( mAff.get( a ), k -> new ArrayList<>() ).add( m );
				}
				imageSetCounts  = counts;
				affordanceIndex = affs;
			}

			// Affordance can come and go without the mascot list changing (a mascot
			// starts/stops broadcasting it as its behavior changes), so check every tick.
			// FanController de-dupes, so this only spawns a WMI call on an actual transition.
			checkCoolerBoostState( );

			tickList = mascotListSnapshot;
		}

		// Use the same prior rendered scene for all receivers, independent of iteration order.
		localLighting.collect(tickList, Main.getInstance());

		// ── Tick + apply in a single pass ─────────────────────────────────────
		// Deliberately NOT under the mascots lock. UserBehavior methods are synchronized and
		// the voice/assistant path (EDT) holds a UserBehavior monitor while it queries the
		// mascot list (Manager.getMascotNearestWithAffordance -> synchronized(mascots)); with
		// the tick holding the list lock while entering UserBehavior.next() the two threads
		// deadlocked ABBA and the whole program froze (watchdog dump, Nov 2026).
		{
			for (final Mascot mascot : dieLiftOrder(tickList)) {
				if (mascot.isDisposed()) continue;
				if (mascot.isMoveFainted()) {
					mascot.tick(localLighting);
					mascot.apply();
					continue;
				}
				if (mascot.getBehavior() instanceof ForcedMotion motion && motion.isCarried()) {
					if (mascot.isAnimating()) {
						carriedMascots.add(mascot);
						continue;
					}
					motion.release();
				}
				mascotCount++;
				final long mascotStartNs = System.nanoTime();
				long envPhaseNs = 0, tickPhaseNs = 0, applyPhaseNs = 0;
				try {
					final long pe0 = System.nanoTime();
					mascot.getEnvironment().tick();
					envPhaseNs = System.nanoTime() - pe0;
					final long pt0 = System.nanoTime();
					applySteeringInput( mascot );
					mascot.tick(localLighting);

					// ── Hotkey hold-to-loop ──────────────────────────────────────
					// After mascot.tick(), UserBehavior may have just called
					// buildNextBehavior() (transitioning to Fall/Idle/etc).
					//
					// For !hold bindings on Sequence behaviors:
					//   - First press: play the whole Sequence once (all steps).
					//   - While held: when the Sequence ends, re-fire ONLY its last
					//     child action as a looping single-step behavior, so the mascot
					//     stays at full speed without replaying the ramp-up.
					//   - On release: the last-step behavior ends naturally and fires
					//     its own NextBehavior (e.g. Run → DashBrake).
					//
					// The "last step loop" behavior name is stored in _holdLastStep.
					final String heldBehavior =
						HotkeyManager.getInstance().getHeldBehaviorFor( mascot.getImageSet() );
					if( heldBehavior != null )
					{
						final String currentName = mascot.getCurrentBehaviorName();
						final String lastStepBehavior = "_holdLoop_" + heldBehavior;

						// Are we on the intro, the last-step loop, or something else?
						final boolean onIntro    = heldBehavior.equals( currentName );
						final boolean onLastStep = lastStepBehavior.equals( currentName );

						if( !onIntro && !onLastStep )
						{
							// Behavior just transitioned away from the hold chain.
							// Build a synthetic last-step behavior if we can.
							try {
								com.group_finity.mascot.config.Configuration cfg =
									Main.getInstance().getConfiguration( mascot.getImageSet() );

								// Only interrupt if we JUST came from the intro or loop —
								// prevents hijacking Fall/Thrown/etc that Mario drifted into.
								// Also skip if currently in a physics state (Fall/Thrown/Dragged) —
								// these happen when the looped action had no valid branch (e.g.
								// ManualJump Select mid-air) and keeps firing fireNextBehavior->Fall
								// every tick. Let the physics state run until Mario lands.
								final String prevName = mascot.getPreviousBehaviorName();
								final boolean cameFromHoldChain =
									heldBehavior.equals( prevName ) || lastStepBehavior.equals( prevName );
								final boolean inPhysicsState =
									com.group_finity.mascot.behavior.UserBehavior.BEHAVIOURNAME_FALL.equals( currentName )
									|| com.group_finity.mascot.behavior.UserBehavior.BEHAVIOURNAME_THROWN.equals( currentName )
									|| com.group_finity.mascot.behavior.UserBehavior.BEHAVIOURNAME_DRAGGED.equals( currentName );
								// Directional nudge while falling: directly steer the running Fall
								// action's velocityX without interrupting it. This changes Mario's
								// horizontal trajectory every tick the key is held.
								if( inPhysicsState
										&& ( com.group_finity.mascot.behavior.UserBehavior.BEHAVIOURNAME_FALL.equals( currentName )
										  || com.group_finity.mascot.behavior.UserBehavior.BEHAVIOURNAME_THROWN.equals( currentName ) )
										&& !mascot.isJumping()
										&& ( heldBehavior.toLowerCase().contains( "left" ) || heldBehavior.toLowerCase().contains( "right" ) ) )
								{
									// Find the active Fall action and steer it
									if( mascot.getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior )
									{
										com.group_finity.mascot.action.Action act =
											( (com.group_finity.mascot.behavior.UserBehavior) mascot.getBehavior() ).getAction();
										// Walk the action tree to find the active Fall leaf
										while( act instanceof com.group_finity.mascot.action.ComplexAction )
											act = ( (com.group_finity.mascot.action.ComplexAction) act ).getCurrentChildAction();
										if( act instanceof com.group_finity.mascot.action.Fall )
										{
											final double nudgeVX = heldBehavior.toLowerCase().contains( "left" ) ? -5.0 : 5.0;
											( (com.group_finity.mascot.action.Fall) act ).setVelocityX( nudgeVX );
										}
									}
								}
								else if( cameFromHoldChain && !inPhysicsState
										&& mascot.isCurrentActionInterruptable() && !mascot.isJumping()
										&& cfg.getBehaviorBuilders().containsKey( heldBehavior ) )
								{
									// Try to get the last child of the held behavior's action
									com.group_finity.mascot.config.ActionBuilder ab =
										cfg.getActionBuilderFor( heldBehavior );
									com.group_finity.mascot.config.IActionBuilder lastChild =
										( ab != null ) ? ab.getLastChildBuilder() : null;

									if( lastChild != null )
									{
										// Build a minimal Sequence wrapping just the last child action,
										// registered ephemerally so UserBehavior can run it.
										// We reuse the held behavior's NextBehaviorList by wrapping in
										// a synthetic UserBehavior that delegates next-behavior to the
										// held behavior's configured NextBehaviorList.
										// Bake parent Affordance into the action's params so getAffordance()
										// returns it on every next() call, not just on init().
										// Without this, ActionBase.next() clears affordances every tick.
										String parentAffordance = ( ab != null )
											? ab.getParams().getOrDefault( "Affordance", "" )
											: "";
										java.util.Map<String,String> actionParams = new java.util.HashMap<>();
										if( !parentAffordance.isEmpty() )
											actionParams.put( "Affordance", parentAffordance );
										com.group_finity.mascot.action.Action lastAction =
											lastChild.buildAction( actionParams );
										com.group_finity.mascot.behavior.Behavior loopBehavior =
											new com.group_finity.mascot.behavior.HoldLastStepBehavior(
												lastStepBehavior, lastAction, cfg, heldBehavior, parentAffordance );
										mascot.setBehavior( loopBehavior );
									}
									else if( cfg.getBehaviorBuilders().containsKey( heldBehavior ) )
									{
										// No child actions (e.g. atomic action) — just re-fire the whole behavior
										mascot.setUserData( "_holdIntroPlayed", null );
										mascot.setBehavior( cfg.buildBehavior( heldBehavior, mascot ) );
									}
								}
							} catch( Exception ex ) {
								log.log( java.util.logging.Level.WARNING, "Hold-loop last-step failed", ex );
							}
						}
						// else: still on intro or last-step loop — let it keep running
					}
					else
					{
						// Key released — clear any hold state
						mascot.setUserData( "_holdIntroPlayed", null );
					}

					tickPhaseNs = System.nanoTime() - pt0;   // mascot.tick() + hotkey hold logic
					final long pa0 = System.nanoTime();
					pushedMascots.remove(mascot);
					mascot.apply();
					applyPhaseNs = System.nanoTime() - pa0;
				} catch (final Throwable t) {
					log.log( java.util.logging.Level.SEVERE, "Mascot tick error: " + mascot, t );
					try {
						if (t instanceof Exception) mascot.recoverFromFatalBehavior();
						else mascot.dispose();
					} catch (Throwable ignored) {}
				}
				final long mascotNs = System.nanoTime() - mascotStartNs;
				mascotsTotalNs += mascotNs;
				if (mascotNs > slowestMascotNs) {
					slowestMascotNs = mascotNs;
					slowestMascotName = mascot.getImageSet();
					slowestEnvNs   = envPhaseNs;
					slowestTickNs  = tickPhaseNs;
					slowestApplyNs = applyPhaseNs;
				}
			}
		}

		// Render held mascots after their carriers move, regardless of spawn order.
		for (Mascot mascot : carriedMascots) {
			if (mascot.isDisposed()) continue;
			try {
				mascot.getEnvironment().tick();
				mascot.tick(localLighting);
				pushedMascots.remove(mascot);
				mascot.apply();
			} catch (RuntimeException e) {
				log.log(java.util.logging.Level.WARNING, "Held mascot tick failed", e);
				if (mascot.getBehavior() instanceof ForcedMotion motion) motion.release();
			}
		}
		carriedMascots.clear();
		for (Mascot mascot : pushedMascots) {
			if (mascot.isDisposed()) continue;
			try {
				mascot.apply();
			} catch (RuntimeException e) {
				log.log(Level.WARNING, "Pushed mascot repaint failed", e);
			}
		}
		pushedMascots.clear();
		forcedInteractions.apply(tickList);

		// ── Tick watchdog report ─────────────────────────────────────────────
		// Every 250ms+ tick is actionable. 120-249ms ticks are sampled at most
		// once per ten seconds so short mouse-lag episodes are still visible,
		// without turning normal crowded scenes into a disk-writing workload.
		//
		// Phase breakdown (each a measured sub-total, so they sum toward total):
		//   envScan   = the in-tick window-scan cost, now ~0 (the EnumWindows walk runs on
		//               the WindowScanner daemon, off-tick); enum= is that background scan's
		//               last native walk (informational — no longer part of the tick).
		//   mascotsTot= sum of ALL mascots' tick time (not just the slowest) — the true
		//               population cost. slowestMascot names the single worst one.
		//   unattr    = total - envScan - mascotsTot = EDT lock-wait (menu/bubble holding
		//               the mascots lock) or GC. The previously-opaque black box.
		// slowestMascot also carries a us-level split of that one mascot's cost:
		//   env=  per-mascot getEnvironment().tick() (window lookup)
		//   tick= mascot.tick() + hotkey hold logic (behavior/script eval)
		//   apply=mascot.apply() (render/cache).
		final long totalMs = (System.nanoTime() - tickStartNs) / 1_000_000L;
		final long reportNowNs = System.nanoTime();
		final boolean moderateSample = totalMs >= 120 && totalMs < 250
			&& reportNowNs - lastModerateTickReportNs >= 10_000_000_000L;
		if (totalMs >= 250 || moderateSample) {
			lastModerateTickReportNs = reportNowNs;
			double cpu = -1, gpu = -1;
			try {
				final com.group_finity.mascot.environment.CpuTempMonitor mon =
					com.group_finity.mascot.environment.CpuTempMonitor.existingInstance();
				if (mon != null) {
					cpu = mon.getCpuLoad();
					gpu = mon.getGpuLoad();
				}
			} catch (final Exception ignored) {}
			final long envScanMs = envScanNs / 1_000_000L;
			final long enumMs = com.sun.jna.Platform.isWindows()
				? com.group_finity.mascot.win.WindowsEnvironment.lastEnumWindowsNs / 1_000_000L : 0;
			final long mascotsTotMs = mascotsTotalNs / 1_000_000L;
			final long unattrMs = Math.max( 0, totalMs - envScanMs - mascotsTotMs );
			final Runtime rt = Runtime.getRuntime();
			log.warning( "[TickWatch] " + ( moderateSample ? "Moderate" : "Slow" )
				+ " tick: total=" + totalMs + "ms"
				+ " envScan=" + envScanMs + "ms(enum=" + enumMs + "ms)"
				+ " mascotsTot=" + mascotsTotMs + "ms"
				+ " unattr=" + unattrMs + "ms"
				+ " slowestMascot=" + slowestMascotName + "(" + ( slowestMascotNs / 1_000_000L ) + "ms"
					+ " env=" + ( slowestEnvNs / 1000L ) + "us"
					+ " tick=" + ( slowestTickNs / 1000L ) + "us"
					+ " apply=" + ( slowestApplyNs / 1000L ) + "us)"
				+ " mascots=" + mascotCount
				+ " gc=" + ( StallWatchdog.gcTimeMs() - gcStartMs ) + "ms"
				+ " heap=" + ( ( rt.totalMemory() - rt.freeMemory() ) / 1_048_576L ) + "/"
				+ ( rt.totalMemory() / 1_048_576L ) + "MB"
				+ " cpu=" + (int) cpu + "% gpu=" + (int) gpu + "%" );
		}

		if (isExitOnLastRemoved()) {
			if (this.getMascots().isEmpty() && !Main.getInstance().hasStoredCaptures()) {
				Main.getInstance().exit();
			}
		}
	}

	/** Toggle MSI Cooler Boost on/off based on whether any mascot is currently
	 *  broadcasting the "CoolerBoost" affordance. Any image set opts in purely via
	 *  XML -- an Action carrying Affordance="CoolerBoost". */
	public static final String COOLER_BOOST_AFFORDANCE = "CoolerBoost";

	private void checkCoolerBoostState( )
	{
		boolean active = false;
		for( Mascot m : this.getMascots( ) )
			if( m.getAffordances( ).contains( COOLER_BOOST_AFFORDANCE ) ) { active = true; break; }

		if( active )
			com.group_finity.mascot.environment.FanController.getInstance( ).triggerFanOn( );
		else
			com.group_finity.mascot.environment.FanController.getInstance( ).triggerFanOff( );
	}

	public void add(final Mascot mascot) {
		synchronized (this.getMascots()) {
			this.getAdded().add(mascot);
			this.getRemoved().remove(mascot);
		}
		mascot.setManager(this);
		com.group_finity.mascot.sound.MissingSounds.warnIfAny(mascot.getImageSet());
	}

	public void remove(final Mascot mascot) {
		synchronized (this.getMascots()) {
			this.getAdded().remove(mascot);
			this.getRemoved().add(mascot);
		}
		mascot.setManager(null);
	}

	/** Refresh a mascot moved by a drag after its turn in the tick. */
	public void repaintPushedMascot(Mascot mascot) {
		pushedMascots.add(mascot);
	}

	public void queueDieLift(RollingDie die) {
		pendingDieLifts.add(die);
	}

	private List<Mascot> dieLiftOrder(List<Mascot> tickList) {
		for (RollingDie lift; (lift = pendingDieLifts.poll()) != null; ) {
			risingDice.addAll(lift.transferLift(tickList));
		}
		if (risingDice.isEmpty()) return tickList;
		risingDice.removeIf(mascot -> mascot.getManager() != this || !mascot.isAnimating()
			|| !RollingDie.risingAfterLift(mascot));
		if (risingDice.isEmpty()) return tickList;

		// Publish the leading dice first during ascent, so a follower sees the moving underside
		// at its new location instead of rebounding off the position from the previous tick.
		var ordered = new ArrayList<>(risingDice);
		ordered.sort(Comparator.comparingInt(mascot -> mascot.getAnchor().y));
		for (Mascot mascot : tickList) {
			if (!risingDice.contains(mascot)) ordered.add(mascot);
		}
		return ordered;
	}

	/**
	 * Copy of the mascot list taken under the list lock. Anything that calls into a Behavior
	 * (setBehavior -> synchronized init, action internals) must iterate this and NOT hold the
	 * list lock: the tick thread holds a behavior monitor while it queries the list, so holding
	 * the list lock while taking a behavior monitor is an ABBA deadlock.
	 */
	List<Mascot> mascotsSnapshot( )
	{
		synchronized( this.getMascots( ) )
		{
			return new ArrayList<Mascot>( this.getMascots( ) );
		}
	}

	public void setBehaviorAll(final String name) {
		/* snapshot below: never call into behaviors while holding the list lock */ {
			for (final Mascot mascot : mascotsSnapshot( ) ) {
				try {
					Configuration configuration = Main.getInstance( ).getConfiguration( mascot.getImageSet( ) );
					mascot.userChoseBehavior( );
					mascot.setBehavior( configuration.buildBehavior( configuration.getSchema( ).getString( name ), mascot ) );
				} catch (final BehaviorInstantiationException e) {
					log.log(Level.SEVERE, "Failed to initialize the following actions", e);
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				} catch (final CantBeAliveException e) {
					log.log(Level.SEVERE, "Fatal Error", e);
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
			}
		}
	}

	public void setBehaviorAll(final Configuration configuration, final String name, String imageSet) {
		/* snapshot below: never call into behaviors while holding the list lock */ {
			for (final Mascot mascot : mascotsSnapshot( ) ) {
				try {
					if( mascot.getImageSet().equals(imageSet) ) {
						mascot.userChoseBehavior( );
					mascot.setBehavior(configuration.buildBehavior( configuration.getSchema( ).getString( name ), mascot ) );
					}
				} catch (final BehaviorInstantiationException e) {
					log.log(Level.SEVERE, "Failed to initialize the following actions", e);
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				} catch (final CantBeAliveException e) {
					log.log(Level.SEVERE, "Fatal Error", e);
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
			}
		}
	}

	public void setBehaviorAllSafe( final String imageSet, final String name )
	{
		setBehaviorAllSafe(imageSet, name, false, null);
	}

	void setBehaviorAllSafe(final String imageSet, final String name, final boolean dashModifier,
	                        final java.util.function.BooleanSupplier triggerHeld)
	{
		/* snapshot below: never call into behaviors while holding the list lock */
		{
			for( final Mascot mascot : mascotsSnapshot( ) )
			{
				if( !mascot.getImageSet( ).equals( imageSet ) ) continue;
				try
				{
					com.group_finity.mascot.config.Configuration configuration =
						Main.getInstance( ).getConfiguration( mascot.getImageSet( ) );
					if( dashModifier && configuration.hasBehavior( SteeringInput.Movement.DASH.behavior )
					&& mascot.getEnvironment().getFloor().isOn( mascot.getAnchor() ) ) continue;
					if( configuration.getBehaviorBuilders().containsKey(name) && mascot.isCurrentActionInterruptable() )
					{
						var behavior = configuration.buildBehavior(name, mascot);
						if (behavior instanceof com.group_finity.mascot.behavior.UserBehavior user)
							user.setTriggerHeld(triggerHeld);
						mascot.setBehavior(behavior);
					}
				}
				catch( final com.group_finity.mascot.exception.BehaviorInstantiationException e )
				{
					log.log( Level.SEVERE, "Failed to set hotkey behavior", e );
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
				catch( final com.group_finity.mascot.exception.CantBeAliveException e )
				{
					log.log( Level.SEVERE, "Fatal Error", e );
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
			}
		}
	}

	/**
	 * Fire a behavior by name for all mascots that define it.
	 * Silently skips mascots whose image set doesn't have the named behavior.
	 */
	public void setBehaviorAllSafe( final String name )
	{
		/* snapshot below: never call into behaviors while holding the list lock */
		{
			for( final Mascot mascot : mascotsSnapshot( ) )
			{
				try
				{
					com.group_finity.mascot.config.Configuration configuration =
						Main.getInstance( ).getConfiguration( mascot.getImageSet( ) );
					if( configuration.getBehaviorBuilders( ).containsKey( name ) && mascot.isCurrentActionInterruptable( ) )
						mascot.setBehavior( configuration.buildBehavior( name, mascot ) );
				}
				catch( final com.group_finity.mascot.exception.BehaviorInstantiationException e )
				{
					log.log( Level.SEVERE, "Failed to set hotkey behavior", e );
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
				catch( final com.group_finity.mascot.exception.CantBeAliveException e )
				{
					log.log( Level.SEVERE, "Fatal Error", e );
					Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedSetBehaviourErrorMessage" ), e );
					mascot.recoverFromFatalBehavior();
				}
			}
		}
	}

	/**
	 * Re-fires a held hotkey behavior on any mascot that matches and whose
	 * current behavior has completed its action (hasNext() == false).
	 * Called by Manager.tick() via HotkeyManager.tickHeldKeys().
	 * Caller must already hold synchronized(getMascots()).
	 */

	private void applySteeringInput( final Mascot mascot )
		throws com.group_finity.mascot.exception.BehaviorInstantiationException,
		       com.group_finity.mascot.exception.CantBeAliveException
	{
		final SteeringInput.Movement movement = mascot.sampleSteeringInput();
		final int direction = mascot.getSteeringDirection();
		if( mascot.isDragging() || mascot.isFainted() || mascot.getBehavior() instanceof ForcedMotion
			|| !mascot.isCurrentActionInterruptable() ) return;
		final int aim = mascot.getAimDirection();
		final String current = mascot.getCurrentBehaviorName();
		if( direction == 0 && aim == 0 && (current == null || !current.startsWith("SteerSurface")) ) return;

		final var configuration = Main.getInstance().getConfiguration( mascot.getImageSet() );
		if( configuration == null ) return;
		com.group_finity.mascot.action.Action active = null;
		if( mascot.getBehavior() instanceof com.group_finity.mascot.behavior.UserBehavior user )
		{
			active = user.getAction();
			while( active instanceof com.group_finity.mascot.action.ComplexAction complex )
				active = complex.getCurrentChildAction();
		}
		if( configuration.hasBehavior( "SteerSurfaceClingWall" )
			&& active instanceof com.group_finity.mascot.action.BorderedAction bordered )
		{
			final boolean onFloor = mascot.getEnvironment().getFloor().isOn( mascot.getAnchor() );
			String surface = null;
			if( bordered.isAttachedTo( com.group_finity.mascot.action.BorderedAction.BORDERTYPE_CEILING ) )
			{
				surface = aim > 0 ? "SteerSurfaceDropCeiling"
					: direction == 0 ? "SteerSurfaceClingCeiling" : "SteerSurfaceClimbCeiling";
			}
			else if( !onFloor && bordered.isAttachedTo( com.group_finity.mascot.action.BorderedAction.BORDERTYPE_WALL ) )
			{
				final int toward = mascot.isLookRight() ? 1 : -1;
				if (configuration.hasBehavior("SteerSurfaceHeldWall"))
				{
					if (direction == 0 && aim <= 0 && !mascot.isManualOnly()
						&& "SteerSurfaceClingWall".equals(current)) return;
					surface = direction == -toward ? "SteerSurfaceDropWall"
						: direction == toward ? "SteerSurfaceHeldWall" : "SteerSurfaceSlideWall";
				}
				else
				{
					if( "SteerSurfaceMountWall".equals(current) && aim == 0 && direction != -toward
						&& active instanceof com.group_finity.mascot.action.Move ) return;
					surface = direction == -toward ? "SteerSurfaceDropWall"
						: aim < 0 ? "SteerSurfaceClimbWall"
						: aim > 0 ? "SteerSurfaceSlideWall" : "SteerSurfaceClingWall";
				}
			}
			if( surface != null && configuration.hasBehavior( surface ) )
			{
				if( !surface.equals( current ) )
					mascot.setBehavior( configuration.buildBehavior( surface, mascot ) );
				return;
			}
		}
		final var environment = mascot.getEnvironment();
		final var anchor = mascot.getAnchor();
		if( active instanceof com.group_finity.mascot.action.Jump
			|| active instanceof com.group_finity.mascot.action.Fall ) return;
		if( active instanceof com.group_finity.mascot.action.ActionBase action )
		{
			try
			{
				if( !action.isDraggable() ) return;
			}
			catch( com.group_finity.mascot.exception.VariableException ignored ) { }
		}
		if( aim > 0 && configuration.hasBehavior("SteerSurfaceDropWindow")
			&& environment.isOnWindowFloor() && !environment.getWorkArea().getBottomBorder().isOn(anchor) )
		{
			if( !"SteerSurfaceDropWindow".equals(current) )
				mascot.setBehavior(configuration.buildBehavior("SteerSurfaceDropWindow", mascot));
			return;
		}
		if( aim > 0 && direction == 0 && environment.getFloor().isOn(anchor)
			&& configuration.hasBehavior("SteerCrouch") )
		{
			if( !"SteerCrouch".equals(current) )
				mascot.setBehavior(configuration.buildBehavior("SteerCrouch", mascot));
			return;
		}
		if( direction == 0 || !environment.getFloor().isOn(anchor)
			|| !configuration.hasBehavior(SteeringInput.Movement.RUN.behavior) ) return;
		final String desired = configuration.hasBehavior(movement.behavior)
			? movement.behavior : SteeringInput.Movement.RUN.behavior;
		if( active instanceof com.group_finity.mascot.action.Move && desired.equals(current) ) return;
		mascot.setBehavior( configuration.buildBehavior( desired, mascot ) );
	}

	/**
	 * Called on !hold key release to immediately cancel the current move/jump action
	 * by re-firing it with zeroed targets (TargetX=anchor.x stops a Move in place;
	 * TargetY=anchor.y cuts a Jump short for short-hops).
	 * Only applies to mascots whose current behavior name matches heldBehaviorName
	 * or the synthetic "_holdLoop_" prefix variant.
	 */
	public void cancelHeldActions( final String imageSet, final String heldBehaviorName )
	{
		/* snapshot below: never call into behaviors while holding the list lock */
		{
			for( final Mascot mascot : mascotsSnapshot( ) )
			{
				if( imageSet != null && !mascot.getImageSet().equals( imageSet ) ) continue;

				final String cur = mascot.getCurrentBehaviorName();
				final boolean relevant = heldBehaviorName.equals( cur )
				                      || ( "_holdLoop_" + heldBehaviorName ).equals( cur );
				if( !relevant ) continue;

				try {
					// Get the current running action
					com.group_finity.mascot.behavior.Behavior beh = mascot.getBehavior();
					com.group_finity.mascot.action.Action action = null;
					if( beh instanceof com.group_finity.mascot.behavior.UserBehavior )
						action = ( (com.group_finity.mascot.behavior.UserBehavior) beh ).getAction();
					else if( beh instanceof com.group_finity.mascot.behavior.HoldLastStepBehavior )
						action = ( (com.group_finity.mascot.behavior.HoldLastStepBehavior) beh ).getAction();

					// Drill into Sequence/Select to find the leaf action
					while( action instanceof com.group_finity.mascot.action.ComplexAction ) {
						com.group_finity.mascot.action.Action child =
							( (com.group_finity.mascot.action.ComplexAction) action ).getCurrentChildAction();
						if( child == null ) break;
						action = child;
					}

					// Cancel Move by zeroing TargetX; cancel Jump by zeroing TargetY
					if( action instanceof com.group_finity.mascot.action.Move ) {
						( (com.group_finity.mascot.action.Move) action )
							.setTargetX( mascot.getAnchor().x );
					} else if( action instanceof com.group_finity.mascot.action.Jump ) {
						( (com.group_finity.mascot.action.Jump) action )
							.setTargetY( mascot.getAnchor().y );
					}
				} catch( Exception ex ) {
					log.log( java.util.logging.Level.WARNING, "cancelHeldActions failed", ex );
				}
			}
		}
	}

	void reFireBehaviorIfFinished( final String imageSet, final String behaviorName )
	{
		for( final Mascot mascot : this.getMascots( ) )
		{
			if( imageSet != null && !mascot.getImageSet( ).equals( imageSet ) ) continue;
			try
			{
				com.group_finity.mascot.config.Configuration configuration =
					Main.getInstance( ).getConfiguration( mascot.getImageSet( ) );
				if( !configuration.getBehaviorBuilders( ).containsKey( behaviorName ) ) continue;

				// Only re-fire if the current behavior's action is exhausted.
				// This lets the animation complete naturally before looping,
				// rather than snapping back to frame 1 on every OS key-repeat.
				com.group_finity.mascot.behavior.Behavior current = mascot.getBehavior( );
				if( current instanceof com.group_finity.mascot.behavior.UserBehavior )
				{
					com.group_finity.mascot.action.Action action =
						( (com.group_finity.mascot.behavior.UserBehavior) current ).getAction( );
					if( action != null && action.hasNext( ) )
						continue;   // still running — let it finish
				}

				if( mascot.isCurrentActionInterruptable( ) )
					mascot.setBehavior( configuration.buildBehavior( behaviorName, mascot ) );
			}
			catch( final com.group_finity.mascot.exception.BehaviorInstantiationException e )
			{
				log.log( Level.SEVERE, "Failed to re-fire held hotkey behavior", e );
			}
			catch( final com.group_finity.mascot.exception.CantBeAliveException e )
			{
				log.log( Level.SEVERE, "Fatal Error in held hotkey re-fire", e );
				mascot.recoverFromFatalBehavior();
			}
			catch( final com.group_finity.mascot.exception.VariableException e )
			{
				log.log( Level.SEVERE, "Variable error in held hotkey re-fire", e );
			}
		}
	}

	public void remainOne() {
		synchronized (this.getMascots()) {
			int totalMascots = this.getMascots().size();
			for (int i = totalMascots - 1; i > 0; --i) {
				this.getMascots().get(i).dispose();
			}
		}
	}

	public void remainOne( Mascot mascot )
	{
		synchronized( this.getMascots( ) )
		{
			int totalMascots = this.getMascots( ).size( );
			for( int i = totalMascots - 1; i >= 0; --i )
			{
				if( !this.getMascots( ).get( i ).equals( mascot ) )
					this.getMascots( ).get( i ).dispose( );
			}
		}
	}

	public void remainOne( String imageSet ) {
		synchronized (this.getMascots()) {
			int totalMascots = this.getMascots().size();
			boolean isFirst = true;
			for (int i = totalMascots - 1; i >= 0; --i) {
				Mascot m = this.getMascots().get(i);
				if( m.getImageSet().equals(imageSet) ) {
					if( isFirst ) {
						isFirst = false;
					} else {
						m.dispose();
					}
				}
			}
		}
	}

	public void remainNone( String imageSet )
	{
		synchronized( this.getMascots( ) )
		{
			int totalMascots = this.getMascots( ).size( );
			for( int i = totalMascots - 1; i >= 0; --i )
			{
				Mascot m = this.getMascots( ).get( i );
				if( m.getImageSet( ).equals( imageSet ) )
					m.dispose( );
			}
		}
	}

	public void togglePauseAll( )
	{
		boolean isPaused = true;

		synchronized( this.getMascots( ) )
		{
			for( final Mascot mascot : this.getMascots( ) )
			{
				if( !mascot.isPaused( ) ) { isPaused = false; break; }
			}
			for( final Mascot mascot : this.getMascots( ) )
			{
				mascot.setPaused( !isPaused );
			}
		}
	}

	public boolean isPaused( )
	{
		boolean isPaused = true;
		synchronized( this.getMascots( ) )
		{
			for( final Mascot mascot : this.getMascots( ) )
			{
				if( !mascot.isPaused( ) ) { isPaused = false; break; }
			}
		}
		return isPaused;
	}

	public int getCount( ) { return getCount( null ); }

	public int getCount( String imageSet )
	{
		if( imageSet == null )
		{
			synchronized( getMascots( ) ) { return getMascots( ).size( ); }
		}
		// Per-tick index: O(1) population lookup (these run inside breed/hunt script
		// conditions, so an O(N) scan per call would be O(N^2) across the colony).
		final java.util.Map<String,Integer> idx = imageSetCounts;
		if( idx != null && !idx.isEmpty( ) )
		{
			final Integer c = idx.get( imageSet );
			return c == null ? 0 : c;   // absent from a populated index => genuinely zero
		}
		// Fallback before the first tick builds the index: live scan.
		synchronized( getMascots( ) )
		{
			int count = 0;
			for( int index = 0; index < getMascots( ).size( ); index++ )
				if( getMascots( ).get( index ).getImageSet( ).equals( imageSet ) ) count++;
			return count;
		}
	}

	public List<Mascot> getMascotList() { return mascotListSnapshot; }

    /** Settings checkpoint, not the per-tick rendering snapshot. */
    public List<Mascot> persistenceSnapshot() {
        synchronized(getMascots()) {
            java.util.LinkedHashSet<Mascot> live=new java.util.LinkedHashSet<>(getMascots());
            live.addAll(getAdded());
            live.removeAll(getRemoved());
            live.removeIf(Mascot::isDisposed);
            return new java.util.ArrayList<>(live);
        }
    }

	private List<Mascot>  getMascots() { return this.mascots; }
	private Set<Mascot>   getAdded()   { return this.added;   }
	private Set<Mascot>   getRemoved() { return this.removed; }

	public WeakReference<Mascot> getMascotWithAffordance( String affordance )
	{
		synchronized( this.getMascots( ) )
		{
			for( final Mascot mascot : this.getMascots( ) )
				if( mascot.getAffordances( ).contains( affordance ) )
					return new WeakReference<Mascot>( mascot );
		}
		return null;
	}

	public WeakReference<Mascot> getMascotById( int id )
	{
		synchronized( this.getMascots( ) )
		{
			for( final Mascot mascot : this.getMascots( ) )
				if( mascot.getId( ) == id )
					return new WeakReference<Mascot>( mascot );
		}
		return null;
	}

	public WeakReference<Mascot> getMascotNearestWithAffordance( String affordance, java.awt.Point anchor )
	{
		synchronized( this.getMascots( ) )
		{
			final VideoAreaServer videos = VideoAreaServer.getInstance( );
			java.util.Map<String,java.awt.Rectangle> boundaries = null;
			Mascot nearest = null;
			double nearestDistSq = Double.MAX_VALUE;
			for( final Mascot mascot : this.getMascots( ) )
			{
				if( !mascot.getAffordances( ).contains( affordance ) ) continue;
				if( videos != null && boundaries == null ) boundaries = videos.getSyntheticAreasById( );
				if( boundaries != null && VideoAreaServer.separates( boundaries, anchor, mascot.getAnchor( ) ) ) continue;
				double dx = mascot.getAnchor( ).x - anchor.x;
				double dy = mascot.getAnchor( ).y - anchor.y;
				double distSq = dx * dx + dy * dy;
				if( distSq < nearestDistSq ) { nearestDistSq = distSq; nearest = mascot; }
			}
			return nearest != null ? new WeakReference<Mascot>( nearest ) : null;
		}
	}

	public boolean hasOverlappingMascotsAtPoint( Point anchor )
	{
		int count = 0;
		synchronized( this.getMascots( ) )
		{
			for( final Mascot mascot : this.getMascots( ) )
			{
				if( mascot.getAnchor( ).equals( anchor ) ) count++;
				if( count > 1 ) return true;
			}
		}
		return false;
	}

	public void bringToFront( Mascot mascot )
	{
		synchronized( this.getMascots( ) )
		{
			if( this.getMascots( ).remove( mascot ) )
				this.getMascots( ).add( mascot );
		}
	}

	public void disposeAll() {
        for(Mascot mascot:persistenceSnapshot()) mascot.dispose();
	}
}

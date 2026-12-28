package com.group_finity.mascot;

import java.awt.Rectangle;
import java.awt.geom.Line2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.effect.BeamEffect;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;

/** Queues action requests until all mascots have stepped, so targets are changed outside actor callbacks. */
public final class ForcedInteractions
{
    private static final Logger LOG = Logger.getLogger(ForcedInteractions.class.getName());

    public enum Effect
    {
        Hop, Stumble, Behavior, Carry, Damage, Dismiss;

        public static Effect parse(String name)
        {
            if (name == null || name.isBlank()) return null;
            for (Effect effect : values())
                if (effect.name().equalsIgnoreCase(name.trim())) return effect;
            return null;
        }
    }

    public static final class ActionTrigger
    {
        private final Effect effect;
        private final boolean contact;
        private final boolean area;
        private final boolean sweep;
        private HitBox hitBox;
        private String actorBehavior = "";
        private boolean actorReactionPending;
        private final String behavior, imageSet;
        private final int range, carryX, carryY, damage;
        private final BattleMath.Move move;
        private boolean consume;
        private Set<Integer> touching = new HashSet<>();
        private Set<Integer> nextTouches = new HashSet<>();
        private boolean fired;

        public ActionTrigger(Effect effect, String selection, String behavior, String imageSet,
                             int range, int carryX, int carryY)
        {
            this(effect, selection, behavior, imageSet, range, carryX, carryY, 1);
        }

        public ActionTrigger(Effect effect, String selection, String behavior, String imageSet,
                             int range, int carryX, int carryY, int damage)
        {
            this(effect, selection, behavior, imageSet, range, carryX, carryY, damage, FLAT_MOVE);
        }

        public ActionTrigger(Effect effect, String selection, String behavior, String imageSet,
                             int range, int carryX, int carryY, int damage, BattleMath.Move move)
        {
            this.move = move;
            this.damage = clampDamage(damage);
            this.effect = effect;
            this.sweep = "Sweep".equalsIgnoreCase(selection.trim());
            this.contact = sweep || "Contact".equalsIgnoreCase(selection.trim());
            this.area = effect == Effect.Damage && "Area".equalsIgnoreCase(selection.trim());
            this.behavior = behavior.trim();
            this.imageSet = imageSet.trim().toLowerCase(Locale.ROOT);
            this.range = Math.max(-512, Math.min(512, range));
            this.carryX = Math.max(-256, Math.min(256, carryX));
            this.carryY = Math.max(-256, Math.min(256, carryY));
        }

        public ActionTrigger withHitBox(String bounds)
        {
            hitBox = HitBox.parse(bounds);
            return this;
        }

        /** The area this trigger can currently reach, for movers that want to stay out of it. Null when it reaches nothing. */
        Rectangle zone(Mascot actor)
        {
            if (area)
            {
                var center = actor.getAnchor();
                int radius = (int) Math.ceil(Math.max(0, range * actor.statScale()));
                return new Rectangle(center.x - radius, center.y - radius, radius * 2, radius * 2);
            }
            Rectangle origin = hitBox == null ? actor.getInteractionBounds() : hitBox.bounds(actor);
            if (origin == null || origin.isEmpty()) return null;
            int reach = (int) Math.ceil(Math.max(0, range * actor.statScale()));
            origin = new Rectangle(origin);
            origin.grow(reach, reach);
            return origin;
        }

        /** Whether a mascot standing in the zone would be affected: same target set, and not already immune. */
        boolean affects(Mascot target)
        {
            return (imageSet.isEmpty() || imageSet.equalsIgnoreCase(target.getImageSet())) && canTarget(target, effect);
        }

        /** One-shot triggers stop being a hazard once they have fired; contact triggers keep firing on new arrivals. */
        boolean live()
        {
            return contact && effect != Effect.Carry || !fired;
        }

        public ActionTrigger withActorBehavior(String behavior)
        {
            actorBehavior = behavior.trim();
            return this;
        }

        /** After a hit lands, remove the acting mascot too. For spawned projectiles. */
        public ActionTrigger consumeOnHit(boolean consume)
        {
            this.consume = consume;
            return this;
        }
    }

    /**
     * Whether an actor's effect may reach a target. Nobody hits themselves or the mascot that spawned them,
     * and a spawned move is an effect, never a target.
     */
    static boolean mayHit(int actorId, int actorOwnerId, int targetId, int targetOwnerId)
    {
        return targetId != actorId && targetId != actorOwnerId && targetOwnerId < 0;
    }

    /** A consuming trigger removes its mascot once the hit has landed. Always true so it chains after the effect. */
    private static boolean landed(Mascot actor, Mascot target, Action action, ActionTrigger trigger)
    {
        if (!trigger.actorBehavior.isEmpty()) trigger.actorReactionPending = true;
        if (action instanceof com.group_finity.mascot.action.MoveProjectile projectile) projectile.showImpact(target);
        if (trigger.consume && !(action instanceof com.group_finity.mascot.action.MoveProjectile projectile
                && projectile.beginReturn())) actor.dispose();
        return true;
    }

    private static boolean mayHit(Mascot actor, Mascot target)
    {
        if (target.isSubstituteDoll())
            return mayHit(actor.getId(), actor.getOwnerId(), target.battleTargetId(), -1);
        return mayHit(actor.getId(), actor.getOwnerId(), target.getId(), target.getOwnerId());
    }

    /** Anchor-relative coordinates at scale one, written for a right-facing actor. */
    record HitBox(int x, int y, int width, int height)
    {
        static HitBox parse(String value)
        {
            if (value.isBlank()) return null;
            String[] parts = value.split(",", -1);
            if (parts.length == 4)
            {
                try
                {
                    int x = Integer.parseInt(parts[0].trim()), y = Integer.parseInt(parts[1].trim());
                    int width = Integer.parseInt(parts[2].trim()), height = Integer.parseInt(parts[3].trim());
                    if (width > 0 && height > 0) return new HitBox(x, y, width, height);
                }
                catch (NumberFormatException ignored) { /* malformed boxes have no reach */ }
            }
            return new HitBox(0, 0, 0, 0);
        }

        Rectangle bounds(int anchorX, int anchorY, double scale, boolean right)
        {
            if (width <= 0 || height <= 0) return new Rectangle();
            double left = right ? x : -(double) x - width;
            int x0 = anchorX + (int) Math.floor(left * scale);
            int y0 = anchorY + (int) Math.floor(y * scale);
            int x1 = anchorX + (int) Math.ceil((left + width) * scale);
            int y1 = anchorY + (int) Math.ceil((y + (double) height) * scale);
            return new Rectangle(x0, y0, x1 - x0, y1 - y0);
        }

        Rectangle bounds(Mascot actor)
        {
            var anchor = actor.getAnchor();
            return bounds(anchor.x, anchor.y, actor.statScale(), actor.isLookRight());
        }
    }

    /** The same eligibility and geometry used by a Hop sweep, for behavior conditions. */
    static boolean hasHopTarget(Mascot actor, List<Mascot> mascots, HitBox box)
    {
        if (!canAct(actor)) return false;
        Rectangle origin = box.bounds(actor);
        for (Mascot target : mascots)
        {
            if (!mayHit(actor, target) || !canTarget(target, Effect.Hop)) continue;
            Rectangle bounds = target.getInteractionBounds();
            if (bounds != null && origin.intersects(bounds)) return true;
        }
        return false;
    }

    /**
     * Areas where another mascot's running action would force something on {@code self}: Hop, Stumble, Behavior, Carry,
     * Damage or Dismiss. Used by Move's {@code AvoidForcedZones}. Looks one tick ahead so a mover stops before the
     * effect starts rather than after.
     */
    public static List<Rectangle> hazardZones(Mascot self, List<Mascot> mascots)
    {
        List<Rectangle> zones = new ArrayList<>();
        if (self == null || mascots == null) return zones;
        for (Mascot other : mascots)
        {
            if (other == self || !mayHit(other, self) || !canAct(other)) continue;
            for (var action : other.activeActionChain())
            {
                ActionTrigger trigger = action.liveForceTrigger();
                if (trigger == null || !trigger.live() || !trigger.affects(self)) continue;
                Rectangle zone = trigger.zone(other);
                if (zone != null) zones.add(zone);
            }
        }
        return zones;
    }

    /**
     * Where a horizontal move from {@code x} toward {@code target} should end so a body at {@code bounds} (the mover's
     * current opaque bounds) stops {@code margin} pixels short of any zone it would enter. A mover already inside or
     * within the margin of a zone is left alone so it can walk out.
     */
    static int clampToZones(int x, int target, Rectangle bounds, List<Rectangle> zones, int margin)
    {
        if (target == x || bounds == null || zones.isEmpty()) return target;
        int direction = Integer.compare(target, x);
        int allowed = Math.abs(target - x);
        for (Rectangle zone : zones)
        {
            if (zone.isEmpty() || bounds.y >= zone.y + zone.height || bounds.y + bounds.height <= zone.y) continue;
            int gap = direction > 0 ? zone.x - margin - (bounds.x + bounds.width)
                                    : bounds.x - (zone.x + zone.width + margin);
            if (gap < 0) continue;
            allowed = Math.min(allowed, gap);
        }
        return x + direction * allowed;
    }

    private record Contact(Mascot actor, Action action, ActionTrigger trigger, boolean dropping) { }
    /** A flat hit: ForceDamage points, no stats, no types, never misses. */
    public static final BattleMath.Move FLAT_MOVE = new BattleMath.Move(0, BattleMath.DEFAULT_TYPE, 100);

    /** Hit points taken by one Damage effect. */
    static int clampDamage(int damage)
    {
        return Math.max(1, Math.min(100_000, damage));
    }

    private record Beam(Mascot actor, BeamEffect.Frame frame, Effect effect, String behavior, Set<Integer> hit,
                        boolean impactOnly, int damage, BattleMath.Move move, boolean menuCast) { }

    private final List<Contact> contacts = new ArrayList<>();
    private final List<Beam> beams = new ArrayList<>();
    private final List<Target> geometry = new ArrayList<>();

    private record Target(Mascot mascot, Rectangle bounds) { }

    public void queue(Mascot actor, Action action, ActionTrigger trigger, boolean dropping)
    {
        if (dropping || (!trigger.fired || trigger.contact && trigger.effect != Effect.Carry))
            contacts.add(new Contact(actor, action, trigger, dropping));
    }

    public void queueBeam(Mascot actor, BeamEffect.Frame frame, Effect effect, String behavior, Set<Integer> hit,
                          boolean impactOnly, int damage, BattleMath.Move move)
    {
        beams.add(new Beam(actor, frame, effect, behavior, hit, impactOnly, clampDamage(damage), move, actor.isMenuMoveCast()));
    }

    void apply(List<Mascot> mascots)
    {
        if (contacts.isEmpty() && beams.isEmpty()) return;
        try
        {
            for (Mascot mascot : mascots)
            {
                Rectangle bounds = mascot.isDisposed() ? null : mascot.getInteractionBounds();
                if (bounds != null) geometry.add(new Target(mascot, bounds));
            }
            for (Contact contact : contacts) apply(contact, mascots);
            for (Beam beam : beams) apply(beam);
        }
        finally
        {
            contacts.clear();
            beams.clear();
            geometry.clear();
        }
    }

    private void apply(Contact contact, List<Mascot> mascots)
    {
        Mascot actor = contact.actor();
        if (!canAct(actor) || !actor.isRunningAction(contact.action())) return;
        ActionTrigger trigger = contact.trigger();
        if (contact.dropping())
        {
            for (Mascot mascot : mascots)
                if (mascot.getBehavior() instanceof ForcedMotion held && held.carriedBy(actor))
                    held.dropAtTick(contact.action(), trigger.move.knockback());
            return;
        }

        if (trigger.area)
        {
            trigger.fired = true;
            var center = actor.getAnchor();
            double radius = Math.max(0, trigger.range * actor.statScale());
            Set<Integer> hit = new HashSet<>();
            for (Target target : geometry)
                if (withinRadius(target.bounds(), center.x, center.y, radius)
                    && (trigger.imageSet.isEmpty() || trigger.imageSet.equalsIgnoreCase(target.mascot().getImageSet())) && canHit(actor, target.mascot())
                    && hit.add(target.mascot().battleTargetId()))
                    hit(actor, target.mascot(), trigger.move, trigger.damage);
            return;
        }

        Rectangle origin = trigger.hitBox == null ? actor.getInteractionBounds() : trigger.hitBox.bounds(actor);
        if (origin == null || (trigger.hitBox != null && origin.isEmpty())) return;
        double range = trigger.range * actor.statScale();
        Target closest = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (Target target : geometry)
        {
            Mascot mascot = target.mascot();
            if (actor.isDisposed() || (contact.action() instanceof com.group_finity.mascot.action.MoveProjectile projectile
                    && projectile.isReturning())) break;
            if (!mayHit(actor, mascot) || (!trigger.imageSet.isEmpty() && !trigger.imageSet.equalsIgnoreCase(mascot.getImageSet())))
                continue;
            if (trigger.hitBox != null && range == 0 && !origin.intersects(target.bounds())) continue;
            double distance = distanceWithinRangeSquared(origin, target.bounds(), range);
            if (!Double.isFinite(distance)) continue;

            if (trigger.contact && trigger.effect != Effect.Carry)
            {
                // Keep a contact latched only after its effect has been applied.
                // A mascot held by the mouse can become eligible on release.
                int id = mascot.battleTargetId();
                if (trigger.sweep)
                {
                    if (!trigger.touching.contains(id) && canTarget(mascot, trigger.effect)
                        && applyEffect(actor, mascot, contact.action(), trigger.effect, trigger.behavior,
                            trigger.carryX, trigger.carryY, trigger.damage, trigger.move)
                        && landed(actor, mascot, contact.action(), trigger))
                        trigger.touching.add(id);
                }
                else if (trigger.nextTouches.contains(id) || trigger.touching.contains(id) || (canTarget(mascot, trigger.effect)
                        && applyEffect(actor, mascot, contact.action(), trigger.effect, trigger.behavior,
                            trigger.carryX, trigger.carryY, trigger.damage, trigger.move)
                        && landed(actor, mascot, contact.action(), trigger)))
                    trigger.nextTouches.add(id);
            }
            else if (canTarget(mascot, trigger.effect) && distance < closestDistance)
            {
                closest = target;
                closestDistance = distance;
            }
        }
        if (closest != null && !actor.isDisposed() && (trigger.effect != Effect.Carry || canCarry(actor, closest.mascot(), mascots)))
            trigger.fired |= applyEffect(actor, closest.mascot(), contact.action(), trigger.effect,
                trigger.behavior, trigger.carryX, trigger.carryY, trigger.damage, trigger.move)
                && landed(actor, closest.mascot(), contact.action(), trigger);

        if (trigger.actorReactionPending)
        {
            trigger.actorReactionPending = false;
            startActorReaction(actor, trigger.actorBehavior);
        }

        if (!trigger.sweep)
        {
            Set<Integer> previous = trigger.touching;
            trigger.touching = trigger.nextTouches;
            trigger.nextTouches = previous;
            trigger.nextTouches.clear();
        }
    }

    private static void startActorReaction(Mascot actor, String behavior)
    {
        if (!canAct(actor)) return;
        try
        {
            var config = Main.getInstance().getConfiguration(actor.getImageSet());
            if (config != null && config.hasBehavior(behavior) && config.isBehaviorEnabled(behavior, actor))
                actor.setBehavior(config.buildBehavior(behavior));
        }
        catch (BehaviorInstantiationException | CantBeAliveException | RuntimeException e)
        {
            LOG.log(Level.FINE, "Could not start the acting mascot's hit reaction", e);
        }
    }

    static boolean withinRadius(Rectangle bounds, int x, int y, double radius)
    {
        double dx = Math.max(0, Math.max(bounds.getMinX() - x, x - bounds.getMaxX()));
        double dy = Math.max(0, Math.max(bounds.getMinY() - y, y - bounds.getMaxY()));
        return dx * dx + dy * dy <= radius * radius;
    }

    private void apply(Beam beam)
    {
        if (!canAct(beam.actor())) return;
        for (Target target : geometry)
        {
            Mascot mascot = target.mascot();
            if (!mayHit(beam.actor(), mascot) || beam.hit().contains(mascot.battleTargetId()) || !canTarget(mascot, beam.effect())
                    || !beamHits(beam.frame(), target.bounds(), beam.impactOnly())) continue;
            if (beam.effect() == Effect.Damage) {
                hit(beam.actor(), mascot, beam.move(), beam.damage(), beam.menuCast());
                beam.hit().add(mascot.battleTargetId());
            } else if (applyEffect(beam.actor(), mascot, null, beam.effect(), beam.behavior(), 0, 0, beam.damage(), beam.move()))
                beam.hit().add(mascot.battleTargetId());
        }
    }

    private static boolean canAct(Mascot actor)
    {
        return !actor.isItemMascot() && !actor.isDisposed() && !actor.isMoveFainted() && actor.isAnimating() && !actor.isDragging()
            && !(actor.getBehavior() instanceof ForcedMotion);
    }

    private static boolean canTarget(Mascot target, Effect effect)
    {
        return !target.isItemMascot() && (!target.isSubstituteDoll() || effect == Effect.Damage) && !target.isDisposed() && !target.isFainted() && target.isAnimating() && !target.isDragging()
            && target.getBehavior() != null
            && (effect == Effect.Dismiss || effect == Effect.Damage || !(target.getBehavior() instanceof ForcedMotion));
    }

    private static boolean canCarry(Mascot actor, Mascot target, List<Mascot> mascots)
    {
        for (Mascot mascot : mascots)
            if (mascot.getBehavior() instanceof ForcedMotion motion
                    && (motion.carriedBy(actor) || motion.carriedBy(target)))
                return false;
        return true;
    }

    public static boolean canHit(Mascot actor, Mascot target)
    {
        return mayHit(actor, target) && canTarget(target, Effect.Damage);
    }

    /** Shared damage resolution for contact attacks, beams and targeted scan actions. */
    public static void hit(Mascot actor, Mascot target, BattleMath.Move move, int damage)
    {
        hit(actor, target, move, damage, actor.isMenuMoveCast());
    }

    private static void hit(Mascot actor, Mascot target, BattleMath.Move move, int damage, boolean menuCast)
    {
        move = BattleField.SHARED.adjust(move, System.nanoTime());
        land(actor, target, move, roll(actor, target, move, damage), menuCast);
    }

    public static void hitAfterReaction(Mascot actor, Mascot target, BattleMath.Move move,
                                        com.group_finity.mascot.behavior.Behavior reaction)
        throws CantBeAliveException
    {
        hitAfterReaction(actor, target, move, reaction, false);
    }

    public static void hitAfterReaction(Mascot actor, Mascot target, BattleMath.Move move,
                                        com.group_finity.mascot.behavior.Behavior reaction, boolean hop)
        throws CantBeAliveException
    {
        final BattleMath.Move used = BattleField.SHARED.adjust(move, System.nanoTime());
        Roll roll = roll(actor, target, used, 1);
        boolean menuCast = actor.isMenuMoveCast();
        if (!roll.landed()) return;
        Runnable impact = () -> land(actor, target, used, roll, menuCast);
        if (target.isSubstituteDoll() || target.activeSubstitute() != null)
            impact.run();
        else
        {
            int away = knockDirection(target, actor);
            Runnable finish = hop ? () -> damageAfterHop(target, away, used.knockback(), impact) : impact;
            if (reaction == null) finish.run();
            else target.setBattleReaction(reaction, finish);
        }
    }

    public static void grapple(Mascot actor, Mascot target, BattleMath.Move move, String motion, boolean hop)
        throws CantBeAliveException
    {
        if (canHit(actor, target)) hitAfterReaction(actor, target, move, new GrappleReaction(actor, target, motion), hop);
    }

    /** Keep a pack-authored hunt reaction and defer its usual one-point impact. */
    public static void huntHopAfterReaction(Mascot actor, Mascot target,
                                             com.group_finity.mascot.behavior.Behavior reaction, Knockback.Profile launch)
        throws CantBeAliveException
    {
        int away = knockDirection(target, actor);
        target.setBattleReaction(reaction, () -> damageAfterHop(target, away, launch, () -> {
            target.takeDamage();
            target.knockback.add(launch.gain());
        }));
    }

    private static void damageAfterHop(Mascot target, int away, Knockback.Profile launch, Runnable impact)
    {
        if (!canTarget(target, Effect.Hop)) return;
        try
        {
            if (launch.launches()) target.setBattleReaction(knockMotion(target, away, launch), impact);
            else impact.run();
        }
        catch (CantBeAliveException e)
        {
            LOG.log(Level.FINE, "Could not start the hop before damage", e);
        }
    }

    /** What one use of a move did: the points it takes and whether it landed at all (status moves land for 0 points). */
    private record Roll(int amount, boolean landed) { static final Roll NONE = new Roll(0, false); }

    private static Roll roll(Mascot actor, Mascot target, BattleMath.Move move, int damage)
    {
        if (!canAct(actor) || !canHit(actor, target)) return Roll.NONE;
        if (target.battleStatus().protecting(System.nanoTime())) return Roll.NONE;
        if (!move.status() && countered(actor, target)) return Roll.NONE;
        var random = java.util.concurrent.ThreadLocalRandom.current();
        long fieldNow = System.nanoTime();
        var abilities = BattleData.abilities();
        String ownAbility = actor.battleOwner().battleStats().ability();
        move = abilities.convert(ownAbility, move);
        int accuracy = (int) Math.round(move.accuracy() * actor.battleOwner().battleStatus().accuracyMultiplier()
            * abilities.accuracy(ownAbility, move.special())
            * abilities.fieldEvasion(target.battleStats().ability(), BattleField.SHARED.keys(fieldNow)));
        if (!move.status() && (abilities.neverMisses(ownAbility) || abilities.neverMisses(target.battleStats().ability()))) accuracy = 100;
        if (!BattleMath.hits(accuracy, random.nextDouble())) return Roll.NONE;
        if (move.status()) return new Roll(0, true);
        var defender = target.stagedStats();
        var absorbed = BattleData.abilities().absorbStat(defender.ability(), move.type());
        if (absorbed != null && !move.flat()) {
            target.receiveEffect(absorbed, 0);
            return Roll.NONE;
        }
        if (BattleData.abilities().absorbBoosts(defender.ability(), move.type()) && !move.flat()) {
            target.battleStatus().boostType(move.type());
            return Roll.NONE;
        }
        int heal = BattleMath.absorbPercent(defender, move);
        if (heal > 0) {
            target.healPercent(heal);
            return Roll.NONE;
        }
        var attacker = actor.stagedStats();
        int hits = move.effects().isEmpty() ? 1 : BattleMath.hitCount(move, attacker.ability(), random.nextDouble());
        int amount = 0;
        for (int strike = 0; strike < hits; strike++)
            amount += BattleMath.damage(attacker, defender, move, damage, random.nextDouble());
        if (!move.flat() && actor.battleOwner().battleStatus().boosts(move.type())) amount = (int) Math.max(1, Math.round(amount * 1.5));
        double scale = BattleMath.abilityScale(attacker, defender, move, hpFraction(actor.battleOwner()), hpFraction(target));
        if (scale != 1 && amount > 0) amount = scale <= 0 ? 0 : (int) Math.max(1, Math.round(amount * scale));
        return new Roll(amount, amount > 0);
    }

    private static double hpFraction(Mascot mascot)
    {
        var health = mascot.battleHealth();
        return health.maximum() <= 0 ? 1 : (double) health.remaining() / health.maximum();
    }

    private static void land(Mascot actor, Mascot target, BattleMath.Move move, Roll roll, boolean menuCast)
    {
        if (!roll.landed() || target.isItemMascot() || target.isDisposed() || target.isFainted()) return;
        Mascot doll = target.activeSubstitute();
        Mascot recipient = doll == null ? target : doll;
        int damageDealt = Math.min(roll.amount(), recipient.battleHealth().remaining());
        var health = recipient.battleHealth();
        if (damageDealt > 0 && damageDealt >= health.remaining() && health.remaining() == health.maximum() && health.maximum() > 1
            && (BattleData.abilities().sturdy(recipient.battleStats().ability()) || recipient.useSash()))
            damageDealt = health.remaining() - 1;
        applyDamage(recipient, damageDealt, menuCast);
        Mascot caster = actor.battleOwner();
        if (damageDealt > 0 && recipient == target && recipient.battleHealth().remaining() <= 0 && !caster.isDisposed() && caster != recipient)
            for (MoveEffect effect : BattleData.abilities().onKo(caster.battleStats().ability())) caster.receiveEffect(effect, 0);
        if ((caster != actor || actor.getOwnerId() < 0) && !caster.isDisposed() && !caster.isFainted())
            applyDamage(caster, BattleMath.recoilDamage(move, caster.battleStats().ability(), damageDealt), menuCast);
        if (!recipient.isSubstituteDoll() && !target.isDisposed() && damageDealt > 0 && move.type().equalsIgnoreCase("Fire"))
            target.battleStatus().thaw();
        if (damageDealt > 0 && !recipient.isSubstituteDoll())
        {
            var own = caster.heldItem();
            if (own != null && own.selfDamage() > 0 && !caster.isDisposed() && !caster.isFainted())
                applyDamage(caster, Math.max(1, caster.battleHealth().maximum() * own.selfDamage() / 100), menuCast);
            var theirs = recipient.heldItem();
            if (theirs != null && theirs.retaliate() > 0 && move.makesContact() && !caster.isDisposed() && !caster.isFainted())
                applyDamage(caster, Math.max(1, caster.battleHealth().maximum() * theirs.retaliate() / 100), menuCast);
        }
        applyEffects(actor, recipient, move.effects(), true, damageDealt);
        if (!recipient.isSubstituteDoll() && (damageDealt > 0 || move.status() && !move.knockback().equals(Knockback.Profile.NONE))) {
            if (damageDealt > 0 || move.knockback().launches()) recipient.reactToHit(actor, move.knockback());
            // The current hit uses the pre-impact bonus, including a deferred hop.
            if (caster != recipient) recipient.knockback.add(move.knockback().gain());
        }
        if (!recipient.isSubstituteDoll()) recipient.checkItemUse();
        if (damageDealt > 0 && !recipient.isSubstituteDoll()) abilityOnHit(caster, recipient, move);
    }

    /** Abilities that react when a move lands: the holder's own effects ({@code self.}) or ones put on the attacker. */
    private static void abilityOnHit(Mascot attacker, Mascot holder, BattleMath.Move move)
    {
        if (holder.isDisposed() || attacker == holder) return;
        var random = java.util.concurrent.ThreadLocalRandom.current();
        int spikes = move.makesContact() ? BattleData.abilities().contactDamage(holder.battleStats().ability()) : 0;
        if (spikes > 0 && !attacker.isDisposed() && !attacker.isFainted() && !attacker.isSubstituteDoll())
            applyDamage(attacker, Math.max(1, attacker.battleHealth().maximum() * spikes / 100), false);
        for (MoveEffect effect : BattleData.abilities().onHit(holder.battleStats().ability(), move.makesContact()))
        {
            if (random.nextDouble() * 100 >= effect.chance()) continue;
            Mascot subject = effect.self() ? holder : attacker;
            if (subject.isDisposed() || subject.isFainted() || subject.isSubstituteDoll()) continue;
            subject.receiveEffect(effect, 0);
        }
    }

    /** Rolls each effect's chance, then applies it to the target or, for a {@code self.} effect, to the caster. */
    static void applyEffects(Mascot actor, Mascot target, java.util.List<MoveEffect> effects, boolean rollChance, int damageDealt)
    {
        var random = java.util.concurrent.ThreadLocalRandom.current();
        for (MoveEffect effect : effects)
        {
            if (effect.isDamageRule()) continue;
            if (rollChance && !effect.self() && effect.chance() < 100)
            {
                if (BattleData.abilities().shieldDust(target.battleStats().ability())) continue;
                double lift = BattleData.abilities().effectChance(actor.battleOwner().battleStats().ability());
                if (random.nextDouble() * 100 >= Math.min(100, effect.chance() * lift)) continue;
            }
            else if (rollChance && random.nextDouble() * 100 >= effect.chance()) continue;
            if (effect.kind().equals("pass") && !effect.self()) { passBaton(actor.battleOwner(), target); continue; }
            Mascot subject = effect.self() ? actor.battleOwner() : target;
            if (subject.isDisposed() || subject.isFainted() || subject.isSubstituteDoll()) continue;
            if (effect.kind().equals("heal"))
                effect = new MoveEffect("heal", BattleField.SHARED.healFor(effects, effect.delta(), System.nanoTime()), effect.chance(), effect.self());
            subject.receiveEffect(effect, damageDealt);
        }
    }

    /** Baton Pass: the thrower gives up its stat stages and confusion, the target receives them. */
    static void passBaton(Mascot from, Mascot to)
    {
        if (from == to || from.isDisposed() || to.isDisposed() || to.isFainted() || to.isSubstituteDoll()) return;
        long now = System.nanoTime();
        to.battleStatus().receiveBaton(from.battleStatus().takeBaton(now), now);
    }

    private static void applyDamage(Mascot target, int amount, boolean menuCast)
    {
        if (amount <= 0) return;
        if (menuCast && !target.isSubstituteDoll()) target.takeMoveHit(amount);
        else target.takeHit(amount);
    }

    /** Positive horizontal speed pushes away from the actor. */
    static void knock(Mascot target, Mascot from, Knockback.Profile launch) throws CantBeAliveException
    {
        if (launch.launches()) target.setBehavior(knockMotion(target, knockDirection(target, from), launch));
    }

    private static int knockDirection(Mascot target, Mascot from)
    {
        int away = Integer.compare(target.getAnchor().x, from.getAnchor().x);
        return away == 0 ? (from.isLookRight() ? 1 : -1) : away;
    }

    private static ForcedMotion knockMotion(Mascot target, int away, Knockback.Profile launch)
    {
        double scale = Math.max(.5, Math.min(2, target.statScale()));
        double speed = target.knockback.velocity(launch.x(), scale);
        double lift = target.knockback.velocity(launch.y(), scale);
        return new ForcedMotion(target, null, null, 0, 0, Math.max(40, (int) -lift + 12), away * speed, lift);
    }

    /**
     * A target in a counter stance takes nothing from the attack. It turns toward the attacker and runs
     * the behavior named by the action's {@code CounterBehavior}.
     */
    private static boolean countered(Mascot actor, Mascot target)
    {
        for (var stance : target.activeActionChain())
        {
            String name = stance.counterBehavior();
            if (name.isEmpty()) continue;
            try
            {
                var config = Main.getInstance().getConfiguration(target.getImageSet());
                if (config == null || !config.hasBehavior(name)) return false;
                int toward = Integer.compare(actor.getAnchor().x, target.getAnchor().x);
                if (toward != 0) target.setLookRight(toward > 0);
                target.setBehavior(config.buildBehavior(name, target));
                return true;
            }
            catch (CantBeAliveException | BehaviorInstantiationException | RuntimeException e)
            {
                LOG.log(Level.WARNING, "Could not start the counter attack", e);
                return false;
            }
        }
        return false;
    }

    private static boolean applyEffect(Mascot actor, Mascot target, Action action, Effect effect,
                                       String behavior, int carryX, int carryY, int damage,
                                       BattleMath.Move move)
    {
        if ((effect == Effect.Hop || effect == Effect.Stumble || effect == Effect.Carry) && countered(actor, target))
            return true;
        try
        {
            switch (effect)
            {
                case Dismiss -> target.dispose();
                case Damage -> hit(actor, target, move, damage);
                case Behavior ->
                {
                    var config = Main.getInstance().getConfiguration(target.getImageSet());
                    if (config == null || behavior.isEmpty() || !config.isBehaviorEnabled(behavior, target)) return false;
                    var requested = config.buildBehavior(behavior);
                    var launch = move.knockback();
                    if (launch.launches())
                        target.setBehavior(knockMotion(target, knockDirection(target, actor), launch).then(requested));
                    else target.setBehavior(requested);
                    target.knockback.add(launch.gain());
                }
                case Carry ->
                {
                    int dx = Integer.compare(target.getAnchor().x, actor.getAnchor().x);
                    if (dx != 0) actor.setLookRight(dx > 0);
                    target.setBehavior(new ForcedMotion(target, actor, action, carryX, carryY, 0, 0, 0));
                }
                case Hop, Stumble -> {
                    knock(target, actor, move.knockback());
                    target.knockback.add(move.knockback().gain());
                }
            }
            return true;
        }
        catch (CantBeAliveException | BehaviorInstantiationException | RuntimeException e)
        {
            LOG.log(Level.FINE, "Could not apply the forced mascot action", e);
            return false;
        }
    }

    /** Distance for target selection, or infinity when the gap or overlap fails the trigger. */
    static double distanceWithinRangeSquared(Rectangle first, Rectangle second, double range)
    {
        double overlapX = Math.min(first.getMaxX(), second.getMaxX()) - Math.max(first.getMinX(), second.getMinX());
        double overlapY = Math.min(first.getMaxY(), second.getMaxY()) - Math.max(first.getMinY(), second.getMinY());
        if (range < 0)
            return Math.min(overlapX, overlapY) >= -range ? 0 : Double.POSITIVE_INFINITY;

        double gapX = Math.max(0, -overlapX), gapY = Math.max(0, -overlapY);
        double distance = gapX * gapX + gapY * gapY;
        return distance <= range * range ? distance : Double.POSITIVE_INFINITY;
    }

    static boolean beamHits(BeamEffect.Frame frame, Rectangle target)
    {
        return beamHits(frame, target, false);
    }

    /** With impactOnly, only the sphere where the beam lands can hit; the shaft passes through harmlessly. */
    static boolean beamHits(BeamEffect.Frame frame, Rectangle target, boolean impactOnly)
    {
        if (frame.tick() < BeamEffect.CHARGE_TICKS || frame.tick() >= BeamEffect.END_TICKS
                || Math.hypot(frame.tx() - frame.x(), frame.ty() - frame.y()) < .5 * frame.scale())
            return false;
        boolean visor = frame.visorColor() != null;
        int age = frame.tick() - BeamEffect.CHARGE_TICKS;
        double radius = frame.scale() * (visor ? Math.max(2, frame.profile().thickness() / 2)
            : age < 2 ? 15 : age < 4 ? 9.5 : age < 8 ? 5.5 : age < 12 ? 3.5 : 1.5);
        if (!impactOnly && new Line2D.Double(frame.x(), frame.y(), frame.tx(), frame.ty()).intersects(
                target.getMinX() - radius, target.getMinY() - radius,
                target.getWidth() + radius * 2, target.getHeight() + radius * 2)) return true;
        double impact = frame.scale() * (visor ? frame.profile().impactRadius() : 25);
        double dx = Math.max(0, Math.max(target.getMinX() - frame.tx(), frame.tx() - target.getMaxX()));
        double dy = Math.max(0, Math.max(target.getMinY() - frame.ty(), frame.ty() - target.getMaxY()));
        return dx * dx + dy * dy <= impact * impact;
    }
}

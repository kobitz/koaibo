package com.group_finity.mascot.action;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.ResourceBundle;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** An owned move effect that animates from its spawn point to a fixed screen position. */
public final class MoveProjectile extends SelfDestruct {
    private Point start, target;
    private int travelTicks, returnTick, returnDuration;
    private Point turn;
    private boolean returns;
    private boolean area, follow;
    private String burst = "", impact = "";
    private double burstScale = 1;
    private boolean burstSpawned;
    // Own rendering (MoveRender): the head sprite with an optional tail of smaller copies composited behind it.
    private boolean render;
    private List<BufferedImage> heads = List.of(), tails = List.of();
    private int tailCount, hold = 4, fixedSprite = -1;
    private double dirX = 1, dirY;
    private Rectangle[] hitBoxes = new Rectangle[0];
    private MascotImage[] composites = new MascotImage[0];
    private static final ConcurrentHashMap<String, BufferedImage> SPRITES = new ConcurrentHashMap<>();

    public MoveProjectile(ResourceBundle schema, List<Animation> animations, VariableMap variables) {
        super(schema, animations, variables);
    }

    @Override public void init(Mascot mascot) throws VariableException {
        super.init(mascot);
        area = "Area".equalsIgnoreCase(eval("ForceTarget", String.class, ""));
        follow = Boolean.TRUE.equals(eval("ForceFollow", Boolean.class, false));
        burst = eval("MoveBurst", String.class, "");
        impact = eval("MoveImpact", String.class, "");
        burstScale = eval("ForceRange", Number.class, 120).doubleValue() / 120.0;
        burstSpawned = false;
        returns = Boolean.TRUE.equals(eval("MoveReturn", Boolean.class, false));
        turn = null;
        render = false;
        if (Boolean.TRUE.equals(eval("MoveRender", Boolean.class, false))) {
            heads = load(eval("MoveSprites", String.class, ""));
            tails = load(eval("MoveTailSprites", String.class, ""));
            if (tails.isEmpty()) tails = heads;
            tailCount = Math.max(0, Math.min(12, eval("MoveTail", Number.class, 0).intValue()));
            hold = Math.max(1, eval("MoveHold", Number.class, 4).intValue());
            fixedSprite = Boolean.TRUE.equals(eval("MoveRandomSprite", Boolean.class, false))
                ? java.util.concurrent.ThreadLocalRandom.current().nextInt(Math.max(1, heads.size())) : -1;
            composites = new MascotImage[heads.size()];
            hitBoxes = new Rectangle[heads.size()];
            render = !heads.isEmpty();
        }
        target = mascot.getUserData("MoveTarget") instanceof Point point ? new Point(point) : null;
        if (target != null) {
            start = new Point(mascot.getAnchor());
            int available = Math.max(1, getAnimation().getDuration() / (returns ? 2 : 1) - 8);
            travelTicks = Math.min(available, Math.max(6, (int) Math.ceil(start.distance(target) / 18)));
            double length = start.distance(target);
            if (length > .5) { dirX = (target.x - start.x) / length; dirY = (target.y - start.y) / length; }
        }
    }

    public void showImpact(Mascot target) {
        if (impact.isEmpty()) return;
        Rectangle bounds = target.getInteractionBounds();
        if (bounds == null) return;
        getMascot().spawnMoveBurst(impact, new Point((int) bounds.getCenterX(), (int) bounds.getCenterY()), 1,
            getMascot().getAnchor().x > bounds.getCenterX());
    }

    public boolean isReturning() { return turn != null; }

    public boolean beginReturn() {
        if (!returns || target == null || isReturning()) return false;
        turn = new Point(getMascot().getAnchor());
        returnTick = getTime();
        returnDuration = Math.min(travelTicks, Math.max(2, (int) Math.ceil(turn.distance(start) / 18)));
        return true;
    }

    @Override protected int forceTick() {
        if (isReturning()) return Integer.MAX_VALUE;
        return area && target != null ? Math.max(0, travelTicks - 1) : super.forceTick();
    }

    @Override protected void tick() throws LostGroundException, VariableException {
        super.tick();
        if (getMascot().isDisposed()) return;
        if (render) draw();
        if (follow) {
            if (getTime() > 3 && !getMascot().moveOwnerScripting()) { getMascot().dispose(); return; }
            Rectangle owner = getMascot().moveOwnerBounds();
            if (owner != null) getMascot().setAnchorXY((int) owner.getCenterX(), (int) owner.getCenterY());
            return;
        }
        if (target == null) return;
        if (isReturning()) {
            Rectangle owner = getMascot().moveOwnerBounds();
            Point destination = owner == null ? start : new Point((int) owner.getCenterX(), (int) owner.getCenterY());
            double progress = Math.min(1, (getTime() - returnTick) / (double) returnDuration);
            getMascot().setAnchorXY((int) Math.round(turn.x + (destination.x - turn.x) * progress),
                (int) Math.round(turn.y + (destination.y - turn.y) * progress));
            if (progress >= 1) getMascot().dispose();
            return;
        }
        double progress = Math.min(1, (getTime() + 1.0) / travelTicks);
        getMascot().setAnchorXY(
            (int) Math.round(start.x + (target.x - start.x) * progress),
            (int) Math.round(start.y + (target.y - start.y) * progress));
        if (!burst.isEmpty() && !burstSpawned && progress >= 1) {
            burstSpawned = true;
            getMascot().spawnMoveBurst(burst, target, burstScale);
            getMascot().dispose();
        } else if (!area && expired(getTime(), travelTicks, forceTick()) && !beginReturn()) {
            getMascot().dispose();
        }
    }

    // Arrival is tick travelTicks - 1. Allow collision processing at the destination,
    // including short shots that arrive before their first eligible hit.
    static boolean expired(int tick, int travelTicks, int firstHit) {
        return tick >= Math.max(travelTicks - 1, firstHit) + 2;
    }

    public static void clearSpriteCache() { SPRITES.clear(); }

    private static List<BufferedImage> load(String stems) {
        List<BufferedImage> found = new ArrayList<>();
        for (String stem : stems.split(",")) {
            stem = stem.strip();
            if (!stem.matches("[A-Za-z0-9_\\-]+")) continue;
            BufferedImage image = SPRITES.computeIfAbsent(stem, name -> {
                try { return com.group_finity.mascot.image.SpriteTint.read(java.nio.file.Path.of("img", "moves", name + ".png")); }
                catch (java.io.IOException | RuntimeException missing) { return null; }
            });
            if (image != null) found.add(image);
        }
        return found;
    }

    /** Puts the current frame, with its tail, on the mascot. */
    private void draw() {
        int frame = fixedSprite >= 0 ? fixedSprite : (getTime() / hold) % Math.max(1, heads.size());
        frame = Math.max(0, Math.min(heads.size() - 1, frame));
        if (composites[frame] == null) composites[frame] = compose(frame);
        getMascot().setProjectileImage(composites[frame], hitBoxes[frame]);
    }

    /**
     * The head sprite with {@code tailCount} copies trailing behind it against the direction of travel, each 20% smaller than the
     * one before, so a tail is only a picture: the hit area and damage stay those of the head.
     */
    private MascotImage compose(int frame) {
        var built = compose(heads.get(frame), tails, frame, tailCount, dirX, dirY, Mascot.getGlobalScaling());
        hitBoxes[frame] = built.headBounds();
        return new MascotImage(built.image(), built.origin());
    }

    record Composite(BufferedImage image, Point origin, Rectangle headBounds) { }

    static Composite compose(BufferedImage head, List<BufferedImage> tails, int frame, int segments, double dirX, double dirY) {
        return compose(head, tails, frame, segments, dirX, dirY, 1);
    }

    static Composite compose(BufferedImage head, List<BufferedImage> tails, int frame, int segments, double dirX, double dirY, double scaling) {
        double[] width = new double[segments + 1], height = new double[segments + 1], along = new double[segments + 1];
        width[0] = Math.max(1, Math.round(head.getWidth() * scaling));
        height[0] = Math.max(1, Math.round(head.getHeight() * scaling));
        double minX = -width[0] / 2, maxX = width[0] / 2, minY = -height[0] / 2, maxY = height[0] / 2;
        for (int k = 1; k <= segments; k++) {
            BufferedImage piece = tails.get((frame + k) % tails.size());
            double scale = scaling * Math.max(.15, Math.pow(.8, k));
            width[k] = Math.max(2, piece.getWidth() * scale);
            height[k] = Math.max(2, piece.getHeight() * scale);
            double before = (width[k - 1] + height[k - 1]) / 2, here = (width[k] + height[k]) / 2;
            along[k] = along[k - 1] + (before + here) / 2 * .7;
            double cx = -dirX * along[k], cy = -dirY * along[k];
            minX = Math.min(minX, cx - width[k] / 2);
            maxX = Math.max(maxX, cx + width[k] / 2);
            minY = Math.min(minY, cy - height[k] / 2);
            maxY = Math.max(maxY, cy + height[k] / 2);
        }
        int w = (int) Math.ceil(maxX - minX) + 2, h = (int) Math.ceil(maxY - minY) + 2;
        int originX = (int) Math.round(-minX) + 1, originY = (int) Math.round(-minY) + 1;
        BufferedImage canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            for (int k = segments; k >= 0; k--) {
                BufferedImage piece = k == 0 ? head : tails.get((frame + k) % tails.size());
                float alpha = segments == 0 ? 1f : (float) (1 - .45 * k / segments);
                g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, alpha));
                double cx = originX - dirX * along[k], cy = originY - dirY * along[k];
                g.drawImage(piece, (int) Math.round(cx - width[k] / 2), (int) Math.round(cy - height[k] / 2),
                    (int) Math.round(width[k]), (int) Math.round(height[k]), null);
            }
        } finally {
            g.dispose();
        }
        Rectangle opaque = com.group_finity.mascot.environment.CollisionRegistry.cachedOpaqueBounds(head);
        if (opaque == null) opaque = new Rectangle(0, 0, head.getWidth(), head.getHeight());
        Rectangle hit = new Rectangle(originX - (int)width[0] / 2 + (int)Math.round(opaque.x * scaling),
            originY - (int)height[0] / 2 + (int)Math.round(opaque.y * scaling),
            Math.max(1, (int)Math.round(opaque.width * scaling)), Math.max(1, (int)Math.round(opaque.height * scaling)));
        return new Composite(canvas, new Point(originX, originY), hit);
    }
}

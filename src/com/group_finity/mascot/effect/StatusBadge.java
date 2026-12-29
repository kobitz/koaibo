package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.Timer;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.group_finity.mascot.win.jna.User32;

/**
 * The live battle badge on a mascot's top-left corner: a coloured square with an icon for a major status
 * (paralysis, burn, poison, freeze), small tags for confusion and flinch, and Showdown-style pills for stat
 * stages (green for a boost, red for a drop). It is a small click-through window that follows the mascot and
 * exists only while there is something to show.
 */
public final class StatusBadge {
    private static final Logger LOG = Logger.getLogger(StatusBadge.class.getName());
    private static final int NO_ACTIVATE = 0x08000000;
    private static final int MAX_WINDOWS = 40;
    private static int activeWindows;
    private static final long FADE_START = 20_000_000_000L;
    private static final long FADE_END = 30_000_000_000L;
    private static final long MESSAGE_FADE_NANOS = 10_000_000_000L;
    private static final Font MESSAGE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    private static final java.awt.font.FontRenderContext MESSAGE_FONT_CONTEXT =
        new java.awt.font.FontRenderContext(null, true, false);
    private static final int MESSAGE_HEIGHT = 23, MESSAGE_PADDING = 10;
    public static final String SHOW_SETTING = "ShowBattleOverlays";

    public static float opacity(long idleNanos) {
        return opacity(idleNanos, FADE_START, FADE_END);
    }

    private static float opacity(long idleNanos, long fadeStart, long fadeEnd) {
        if (idleNanos <= fadeStart) return 1f;
        if (idleNanos >= fadeEnd) return 0f;
        return (float) (fadeEnd - idleNanos) / (fadeEnd - fadeStart);
    }

    public static final int SQUARE = 22, PILL_H = 14, WIDTH = 84, GAP = 2, BAR_H = 8, TAIL_H = 6, TAIL_W = 5, Y_GAP = 4;
    private static final String[] STAT_LABELS = { "Atk", "Def", "SpA", "SpD", "Spe", "Acc" };

    /** What to draw. {@code major} is NONE, BURN, PARALYSIS, POISON or FREEZE. */
    public record Model(String major, List<String> tags, List<Pill> pills, int hp, String message) {
        public Model(String major, List<String> tags, List<Pill> pills, int hp) {
            this(major, tags, pills, hp, null);
        }

        public static Model message(String text) {
            return new Model("NONE", List.of(), List.of(), -1, text);
        }

        private int tailHeight() { return message == null ? TAIL_H : 0; }
        public record Pill(String text, boolean boost) { }

        public static Model of(String major, boolean confused, boolean flinched, List<Integer> stages) {
            return of(major, confused, flinched, false, stages);
        }

        public static Model of(String major, boolean confused, boolean flinched, boolean protecting, List<Integer> stages) {
            return of(major, confused, flinched, protecting, stages, -1);
        }

        /** {@code hp} is the health left as a percent from 0 to 100, or -1 to show no health bar. */
        public static Model of(String major, boolean confused, boolean flinched, boolean protecting, List<Integer> stages, int hp) {
            List<String> tags = new ArrayList<>();
            if (protecting) tags.add("PROTECT");
            if (confused) tags.add("CONF");
            if (flinched) tags.add("FLINCH");
            List<Pill> pills = new ArrayList<>();
            for (int i = 0; i < stages.size() && i < STAT_LABELS.length; i++)
                if (stages.get(i) != 0) pills.add(new Pill(STAT_LABELS[i] + " " + (stages.get(i) > 0 ? "+" : "") + stages.get(i), stages.get(i) > 0));
            return new Model(major, List.copyOf(tags), List.copyOf(pills), hp < 0 ? -1 : Math.min(100, hp));
        }

        public Model withKnockback(int percent) {
            if (percent <= 0) return this;
            var rows = new ArrayList<>(pills);
            rows.add(new Pill("KB +" + percent + "%", false));
            return new Model(major, tags, List.copyOf(rows), hp, message);
        }

        public boolean hasMajor() { return !major.equals("NONE"); }

        /** Window size needed for this model: the square or tag row, then one row per pill. */
        public Dimension size() {
            if (message != null) {
                int width = (int) Math.ceil(MESSAGE_FONT.getStringBounds(message, MESSAGE_FONT_CONTEXT).getWidth());
                return new Dimension(width + 2 * MESSAGE_PADDING, MESSAGE_HEIGHT);
            }
            int top = topHeight();
            return new Dimension(WIDTH, Math.max(1, barHeight() + (top > 0 ? top + GAP : 0) + pills.size() * (PILL_H + GAP)));
        }

        /** Room taken by the health bar above everything else. */
        int barHeight() { return hp < 0 ? 0 : BAR_H + GAP; }

        /** Height of the top block: the status square, with condition tags stacked beside it. */
        int topHeight() {
            return Math.max(hasMajor() ? SQUARE : 0, tags.isEmpty() ? 0 : tags.size() * (PILL_H + GAP) - GAP);
        }
    }

    // ── Painting (static, so it can be tested without a window) ──────────────────────────────────

    /** Square colour for a major status, from {@code conf/status.txt}. */
    public static Color majorColor(String major) {
        return new Color(com.group_finity.mascot.BattleData.status().get(major).color());
    }

    private static Color tagColor(String tag) {
        String kind = switch (tag) { case "PROTECT" -> "protect"; case "FLINCH" -> "flinch"; default -> "confusion"; };
        return new Color(com.group_finity.mascot.BattleData.status().get(kind).color());
    }

    public static void paint(Graphics2D g, Model model) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (model.message() != null) {
            int width = model.size().width;
            RoundRectangle2D shape = new RoundRectangle2D.Float(.5f, .5f, width - 1, MESSAGE_HEIGHT - 1, 8, 8);
            g.setColor(new Color(0x202020));
            g.fill(shape);
            g.setColor(Color.WHITE);
            g.draw(shape);
            g.setFont(MESSAGE_FONT);
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(model.message(), (width - metrics.stringWidth(model.message())) / 2,
                (MESSAGE_HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2);
            return;
        }
        if (model.hp() >= 0) {
            paintHealthBar(g, WIDTH, BAR_H, model.hp(), null);
            g.translate(0, model.barHeight());
        }
        int x = 0;
        if (model.hasMajor()) {
            paintMajor(g, model.major());
            x = SQUARE + 3;
        }
        Font tagFont = new Font(Font.SANS_SERIF, Font.BOLD, 9);
        g.setFont(tagFont);
        FontMetrics fm = g.getFontMetrics();
        int y = 0;
        for (String tag : model.tags()) {
            int w = fm.stringWidth(tag) + 8;
            pill(g, x, y, w, tag, tagColor(tag), Color.WHITE);
            y += PILL_H + GAP;
        }
        y = model.topHeight() > 0 ? model.topHeight() + GAP : 0;
        for (Model.Pill p : model.pills()) {
            pill(g, 0, y, Math.max(fm.stringWidth(p.text()) + 10, 44), p.text(),
                p.boost() ? new Color(0x2E9A4B) : new Color(0xC43D3D), Color.WHITE);
            y += PILL_H + GAP;
        }
    }

    private static void paintMajor(Graphics2D g, String major) {
        Color base = majorColor(major);
        g.setColor(base);
        g.fill(new RoundRectangle2D.Float(0, 0, SQUARE, SQUARE, 6, 6));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2f));
        g.draw(new RoundRectangle2D.Float(1, 1, SQUARE - 2, SQUARE - 2, 6, 6));
        var file = com.group_finity.mascot.BattleData.icon(com.group_finity.mascot.BattleData.status().get(major).icon());
        if (file != null) g.drawImage(file, 0, 0, SQUARE, SQUARE, null);
        else glyph(g, major);
    }

    private static final int COMPACT_COLUMNS = 3;
    private static final int COMPACT_PILL_WIDTH = 44;

    /** One major icon and six stat stages, with a row for temporary conditions when present. */
    public static Dimension compactSize(Model model) {
        return new Dimension(SQUARE + GAP + COMPACT_COLUMNS * (COMPACT_PILL_WIDTH + GAP) - GAP,
            2 * PILL_H + GAP + (model.tags().isEmpty() ? 0 : PILL_H + GAP));
    }

    public static void paintCompact(Graphics2D g, Model model) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (model.hasMajor()) {
            Graphics2D icon = (Graphics2D) g.create(0, (2 * PILL_H + GAP - SQUARE) / 2, SQUARE, SQUARE);
            try { paintMajor(icon, model.major()); } finally { icon.dispose(); }
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
        int x = SQUARE + GAP;
        for (int i = 0; i < model.pills().size(); i++) {
            var stage = model.pills().get(i);
            pill(g, x + (i % COMPACT_COLUMNS) * (COMPACT_PILL_WIDTH + GAP),
                (i / COMPACT_COLUMNS) * (PILL_H + GAP), COMPACT_PILL_WIDTH, stage.text(),
                stage.boost() ? new Color(0x2E9A4B) : new Color(0xC43D3D), Color.WHITE);
        }
        for (String tag : model.tags()) {
            int width = g.getFontMetrics().stringWidth(tag) + 8;
            pill(g, x, 2 * (PILL_H + GAP), width, tag, tagColor(tag), Color.WHITE);
            x += width + GAP;
        }
    }

    /** Draws a health bar at the current graphics origin, with optional HP text. */
    public static void paintHealthBar(Graphics2D g, int width, int height, int percent, String label) {
        g.setColor(new Color(0x202020));
        g.fill(new RoundRectangle2D.Float(0, 0, width, height, 6, 6));
        // Keep the desktop colors, and use darker fills behind the menu's white HP text.
        int fillColor;
        if (label == null) fillColor = percent > 50 ? 0x4CAF50 : percent > 20 ? 0xF0C020 : 0xD03030;
        else fillColor = percent > 50 ? 0x2E7534 : percent > 20 ? 0x836309 : 0xA42929;
        g.setColor(new Color(fillColor));
        int fill = percent == 0 ? 0 : Math.max(2, Math.round((width - 2) * percent / 100f));
        if (fill > 0) g.fill(new RoundRectangle2D.Float(1, 1, fill, height - 2, 4, 4));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(.5f, .5f, width - 1, height - 1, 6, 6));
        if (label != null) {
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(label, (width - metrics.stringWidth(label)) / 2,
                (height + metrics.getAscent() - metrics.getDescent()) / 2);
        }
    }

    private static void pill(Graphics2D g, int x, int y, int w, String text, Color fill, Color ink) {
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Float(x, y, w, PILL_H, 8, 8));
        g.setColor(ink);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, x + (w - fm.stringWidth(text)) / 2, y + (PILL_H + fm.getAscent() - fm.getDescent()) / 2);
    }

    /** The built-in glyph, used when a status has no icon file. Also what the shipped icon files were made from. */
    public static void glyph(Graphics2D g, String major) {
        g.setColor(Color.WHITE);
        switch (major) {
            case "PARALYSIS" -> {
                Path2D bolt = new Path2D.Float();
                bolt.moveTo(13, 4); bolt.lineTo(7, 12); bolt.lineTo(11, 12); bolt.lineTo(9, 19); bolt.lineTo(16, 10); bolt.lineTo(12, 10);
                bolt.closePath();
                g.setColor(new Color(0x5A4300));
                g.fill(bolt);
            }
            case "BURN" -> {
                Path2D flame = new Path2D.Float();
                flame.moveTo(11, 3); flame.curveTo(15, 7, 17, 10, 16, 14); flame.curveTo(15, 18, 7, 18, 6, 14);
                flame.curveTo(5, 11, 8, 10, 8, 7); flame.curveTo(9, 8, 10, 8, 11, 3); flame.closePath();
                g.fill(flame);
                g.setColor(new Color(0xFFD070));
                g.fill(new java.awt.geom.Ellipse2D.Float(8, 11, 6, 6));
            }
            case "POISON" -> {
                Path2D drop = new Path2D.Float();
                drop.moveTo(11, 3); drop.curveTo(17, 10, 17, 17, 11, 18); drop.curveTo(5, 17, 5, 10, 11, 3); drop.closePath();
                g.fill(drop);
            }
            case "SLEEP" -> {
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
                g.drawString("Z", 6, 17);
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
                g.drawString("z", 14, 11);
            }
            case "FREEZE" -> {
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 3; i++) {
                    double a = Math.PI / 3 * i;
                    g.draw(new java.awt.geom.Line2D.Double(11 - 7 * Math.cos(a), 11 - 7 * Math.sin(a), 11 + 7 * Math.cos(a), 11 + 7 * Math.sin(a)));
                }
            }
            default -> { }
        }
    }

    /** The badge drawn on a transparent image of the size it needs. For tests and previews. */
    public static BufferedImage render(Model model) {
        Dimension d = model.size();
        BufferedImage image = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try { paint(g, model); } finally { g.dispose(); }
        return image;
    }

    // ── Window ───────────────────────────────────────────────────────────────────────────────────

    private record Sample(Model model, Rectangle mascotBounds, long changedAt) {
        float opacityAt(long now) {
            long elapsed = now - changedAt;
            return model.message() == null ? opacity(elapsed)
                : opacity(elapsed, 0, MESSAGE_FADE_NANOS);
        }
    }
    private final AtomicReference<Sample> newest = new AtomicReference<>();
    private volatile boolean opening;
    private JWindow window;
    private Timer timer;
    private boolean ownsSlot;
    private Model painted;
    private float paintedOpacity = 1f;
    /** Opening order and where this badge was last placed, so badges of nearby mascots stack instead of overlapping. */
    private static final List<StatusBadge> LIVE = new ArrayList<>();
    private static long nextOrder;
    private long order;
    private Rectangle placed = new Rectangle();
    public record Placement(int top, int bottom, boolean above) { }
    private volatile Placement visiblePlacement;

    public Placement visiblePlacement() {
        return newest.get() == null ? null : visiblePlacement;
    }

    private void publishPlacement() {
        Placement prior = visiblePlacement;
        int bottom = placed.y + placed.height;
        if (prior == null || prior.top() != placed.y || prior.bottom() != bottom || prior.above() != above)
            visiblePlacement = new Placement(placed.y, bottom, above);
    }
    private boolean above = true;
    private int tailX = WIDTH / 2;
    public static final int STACK_GAP = 2;

    /**
     * Moves {@code want} clear of every rectangle in {@code taken} that it overlaps, like chat bubbles: the first badge
     * keeps its place and later ones stack away from the mascot (up when the badge sits above it, down when below).
     */
    public static Rectangle stack(Rectangle want, List<Rectangle> taken, boolean above) {
        Rectangle r = new Rectangle(want);
        for (int guard = 0; guard < 64; guard++) {
            Rectangle hit = firstOverlap(r, taken);
            if (hit == null) break;
            r.y = above ? hit.y - r.height - STACK_GAP : hit.y + hit.height + STACK_GAP;
        }
        return r;
    }

    private static Rectangle firstOverlap(Rectangle r, List<Rectangle> taken) {
        for (Rectangle other : taken) if (r.intersects(other)) return other;
        return null;
    }

    /** Where a badge of {@code size} goes for a mascot: centred over it, below it when there is no room above, kept on screen. */
    public static Rectangle place(Rectangle mascot, Dimension size, Rectangle screen, boolean[] aboveOut) {
        boolean above = mascot.y - size.height - Y_GAP >= screen.y;
        int x = mascot.x + mascot.width / 2 - size.width / 2;
        int y = above ? mascot.y - size.height - Y_GAP : mascot.y + mascot.height + Y_GAP;
        x = Math.max(screen.x, Math.min(x, screen.x + screen.width - size.width));
        y = Math.max(screen.y, Math.min(y, screen.y + screen.height - size.height));
        if (aboveOut != null) aboveOut[0] = above;
        return new Rectangle(x, y, size.width, size.height);
    }

    /** The x (inside the window) the tail points at: the mascot's centre, kept clear of the corners. */
    public static int tailX(Rectangle window, Rectangle mascot) {
        return Math.max(TAIL_W + 4, Math.min(window.width - TAIL_W - 4, mascot.x + mascot.width / 2 - window.x));
    }

    /** Paints the badge with its tail: below the content when above the mascot, above it when below. */
    public static void paintWithTail(Graphics2D g, Model model, boolean above, int tailX) {
        if (model.tailHeight() == 0) {
            paint(g, model);
            return;
        }
        Dimension content = model.size();
        Graphics2D c = (Graphics2D) g.create();
        try {
            if (!above) c.translate(0, TAIL_H);
            paint(c, model);
        } finally { c.dispose(); }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int base = above ? content.height : TAIL_H, tip = above ? content.height + TAIL_H : 0;
        Path2D tail = new Path2D.Float();
        tail.moveTo(tailX - TAIL_W, base);
        tail.lineTo(tailX, tip);
        tail.lineTo(tailX + TAIL_W, base);
        tail.closePath();
        g.setColor(new Color(0x202020));
        g.fill(tail);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1f));
        g.draw(tail);
    }

    private Rectangle stacked(Rectangle mascot, Model model) {
        Rectangle screen = new Rectangle(0, 0, 1920, 1080);
        Point centre = new Point(mascot.x + mascot.width / 2, mascot.y + mascot.height / 2);
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
            if (device.getDefaultConfiguration().getBounds().contains(centre)) screen = device.getDefaultConfiguration().getBounds();
        for (var display : com.group_finity.mascot.generic.LinuxWindows.layout().displays())
            if (display.screen().contains(centre)) screen = display.work();
        boolean[] above = new boolean[1];
        Dimension size = model.size();
        size.height += model.tailHeight();
        Rectangle want = place(mascot, size, screen, above);
        this.above = above[0];
        List<Rectangle> taken = new ArrayList<>();
        for (StatusBadge other : LIVE)
            if (other != this && other.order < order) taken.add(other.placed);
        Rectangle r = stack(want, taken, this.above);
        r.y = Math.max(screen.y, Math.min(r.y, screen.y + screen.height - r.height));   // clip against the screen edge like a bubble
        tailX = tailX(r, mascot);
        return r;
    }

    /** Latest state and the mascot's bounds. Called from the mascot tick; the window is made and moved on the EDT. */
    public void offer(Model model, Rectangle mascotBounds, long changedAt) {
        newest.set(new Sample(model, new Rectangle(mascotBounds), changedAt));
        if (!opening) {
            opening = true;
            EventQueue.invokeLater(this::open);
        }
    }

    /** Repositions an active badge without changing its fade deadline. */
    public void moveTo(int x, int y, int width, int height) {
        Sample sample = newest.get();
        if (sample == null) return;
        Rectangle current = sample.mascotBounds();
        if (current.x != x || current.y != y || current.width != width || current.height != height)
            newest.compareAndSet(sample, new Sample(sample.model(), new Rectangle(x, y, width, height), sample.changedAt()));
    }

    /** Nothing to show any more. */
    public void clear() {
        newest.set(null);
        if (opening) EventQueue.invokeLater(this::closeOnEdt);
    }

    private static boolean setClickThrough(JWindow w) {
        if (com.sun.jna.Platform.isLinux()) return LinuxOverlay.clickThrough(w);
        Pointer hwnd = Native.getComponentPointer(w);
        int mask = User32.WS_EX_LAYERED | User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | NO_ACTIVATE;
        int style = User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE);
        User32.INSTANCE.SetWindowLongW(hwnd, User32.GWL_EXSTYLE, style | mask);
        return (User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE) & mask) == mask;
    }

    private void open() {
        try {
            Sample sample = newest.get();
            if (sample == null) { opening = false; return; }
            if ((!com.sun.jna.Platform.isWindows() && !com.sun.jna.Platform.isLinux()) || GraphicsEnvironment.isHeadless() || activeWindows >= MAX_WINDOWS) { opening = false; return; }
            activeWindows++;
            ownsSlot = true;
            window = com.group_finity.mascot.effect.WaylandOverlay.create();
            window.setType(Window.Type.UTILITY);
            window.setFocusableWindowState(false);
            window.setAutoRequestFocus(false);
            window.setBackground(new Color(0, 0, 0, 0));
            window.setAlwaysOnTop(true);
            JComponent canvas = new JComponent() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setComposite(AlphaComposite.Clear);
                        g.fillRect(0, 0, getWidth(), getHeight());
                        g.setComposite(AlphaComposite.SrcOver.derive(paintedOpacity));
                        if (painted != null) StatusBadge.paintWithTail(g, painted, above, tailX);
                    } finally { g.dispose(); }
                }
            };
            canvas.setOpaque(false);
            window.setContentPane(canvas);
            order = nextOrder++;
            LIVE.add(this);
            placed = stacked(sample.mascotBounds(), sample.model());
            window.setBounds(placed);
            window.addNotify();
            if (!setClickThrough(window)) { closeOnEdt(); return; }
            painted = sample.model();
            paintedOpacity = sample.opacityAt(System.nanoTime());
            window.setVisible(true);
            if (!setClickThrough(window)) { closeOnEdt(); return; }
            publishPlacement();
            timer = new Timer(33, e -> refresh());
            timer.setCoalesce(true);
            timer.start();
        } catch (RuntimeException | LinkageError e) {
            LOG.warning("Status badge unavailable: " + e);
            closeOnEdt();
        }
    }

    private int ticks;

    private void refresh() {
        Sample sample = newest.get();
        if (sample == null) { closeOnEdt(); return; }
        float alpha = sample.opacityAt(System.nanoTime());
        if (alpha == 0f) {
            if (newest.compareAndSet(sample, null)) closeOnEdt();
            return;
        }
        boolean wasAbove = above;
        int wasTail = tailX;
        placed = stacked(sample.mascotBounds(), sample.model());
        boolean look = !sample.model().equals(painted) || wasAbove != above || wasTail != tailX || alpha != paintedOpacity;
        paintedOpacity = alpha;
        painted = sample.model();
        if (window.getWidth() != placed.width || window.getHeight() != placed.height) window.setBounds(placed);
        else if (window.getX() != placed.x || window.getY() != placed.y) window.setLocation(placed.x, placed.y);
        publishPlacement();
        if (look) window.getContentPane().repaint();
        if (++ticks % 15 == 0) window.toFront();
    }

    private void closeOnEdt() {
        opening = false;
        if (timer != null) { timer.stop(); timer = null; }
        if (window != null) { window.dispose(); window = null; }
        painted = null;
        visiblePlacement = null;
        LIVE.remove(this);
        if (ownsSlot) { activeWindows--; ownsSlot = false; }
        // A newer state may have arrived while this window was closing.
        if (newest.get() != null && !opening) { opening = true; EventQueue.invokeLater(this::open); }
    }
}

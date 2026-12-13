package com.group_finity.mascot;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.HashSet;
import javax.swing.*;

final class BattleBuildWindow extends JFrame {
    private final Mascot mascot;
    private final JLabel types = new JLabel();
    private final JLabel hp = new JLabel();
    private final JLabel status = new JLabel();
    private final JLabel pointsLeft = new JLabel(" ");
    private final StatBars stats;
    private final JLabel notice = new JLabel(" ");
    private final JLabel abilityText = new JLabel(" ");
    private final JLabel moveSummary = new JLabel(wrap("Select a move to see its details."));
    private final JLabel moveEffects = new JLabel(" ");
    private final JComboBox<String> ability;
    private final JComboBox<String> item = new JComboBox<>();
    private final JLabel itemText = new JLabel(" ");
    private final ArrayList<JComboBox<String>> slots = new ArrayList<>();
    private static final String EMPTY_SLOT = "";
    /** Width in pixels that descriptions wrap at, so long ability, item and move text flows onto more lines. */
    private static final int TEXT_WIDTH = 380;

    /** Label text that wraps at {@link #TEXT_WIDTH}. */
    private static String wrap(String text) {
        String safe = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><body style='width:" + TEXT_WIDTH + "px'>" + safe + "</body></html>";
    }

    /**
     * The six stats as bars with the value and a total. Drag on a bar (or use the mouse wheel, or Up/Down to pick a row and
     * Left/Right to change it) to spend stat points: the lighter end of the bar is what the points add.
     */
    private static final class StatBars extends JComponent {
        private static final String[] NAMES = { "HP", "Attack", "Defense", "Sp. Atk", "Sp. Def", "Speed" };
        private static final int SCALE = 255;
        private int[] live = new int[6], applied = new int[6], pending = new int[6];
        private boolean started;
        private int selected;
        private final int budget, limit;
        private final Runnable changed;
        /** A label the theme has coloured: the bars take its text colour so they follow the configured theme. */
        private final JLabel colorSource;

        StatBars(JLabel colorSource, int budget, int limit, Runnable changed) {
            this.colorSource = colorSource;
            this.budget = budget;
            this.limit = limit;
            this.changed = changed;
            setFocusable(true);
            var mouse = new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) { requestFocusInWindow(); drag(e); }
                @Override public void mouseDragged(java.awt.event.MouseEvent e) { drag(e); }
                @Override public void mouseWheelMoved(java.awt.event.MouseWheelEvent e) {
                    int row = rowAt(e.getY());
                    if (row >= 0) { selected = row; set(row, pending[row] - e.getWheelRotation()); }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
            var keys = getInputMap(WHEN_FOCUSED);
            var actions = getActionMap();
            bind(keys, actions, "UP", "up", () -> { selected = Math.max(0, selected - 1); repaint(); });
            bind(keys, actions, "DOWN", "down", () -> { selected = Math.min(5, selected + 1); repaint(); });
            bind(keys, actions, "LEFT", "less", () -> set(selected, pending[selected] - 1));
            bind(keys, actions, "RIGHT", "more", () -> set(selected, pending[selected] + 1));
            bind(keys, actions, "shift LEFT", "less5", () -> set(selected, pending[selected] - 5));
            bind(keys, actions, "shift RIGHT", "more5", () -> set(selected, pending[selected] + 5));
        }

        private static void bind(InputMap keys, ActionMap actions, String key, String name, Runnable run) {
            keys.put(KeyStroke.getKeyStroke(key), name);
            actions.put(name, new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { run.run(); } });
        }

        /** The stats now in effect (with the points already applied) and those applied points. Pending points start equal to them. */
        void show(int[] effective, int[] spent) {
            if (!started) { pending = spent.clone(); started = true; }
            if (java.util.Arrays.equals(live, effective) && java.util.Arrays.equals(applied, spent)) return;
            live = effective.clone();
            applied = spent.clone();
            repaint();
        }

        java.util.List<Integer> points() { return java.util.Arrays.stream(pending).boxed().toList(); }

        int left() { return budget - java.util.Arrays.stream(pending).sum(); }

        int budget() { return budget; }

        int limit() { return limit; }

        private int base(int row) { return Math.max(1, live[row] - applied[row]); }

        private void set(int row, int wanted) {
            int room = left() + pending[row];
            int next = Math.max(0, Math.min(Math.min(limit, room), wanted));
            if (next == pending[row]) return;
            pending[row] = next;
            repaint();
            changed.run();
        }

        private int line() { return getFontMetrics(getFont()).getHeight() + 8; }

        private int rowAt(int y) { int row = y / line(); return row >= 0 && row < 6 ? row : -1; }

        private int barLeft() {
            var metrics = getFontMetrics(getFont());
            return metrics.stringWidth("Defense") + 6 + metrics.stringWidth("9999") + 10;
        }

        private void drag(java.awt.event.MouseEvent e) {
            int row = rowAt(e.getY());
            if (row < 0) return;
            selected = row;
            int barMax = Math.max(20, getWidth() - barLeft() - 4);
            int total = (int) Math.round((e.getX() - barLeft()) * (double) SCALE / barMax);
            set(row, total - base(row));
        }

        static java.awt.Color colorFor(int value) {
            if (value < 30) return new java.awt.Color(0xF34444);
            if (value < 60) return new java.awt.Color(0xFF7F0F);
            if (value < 90) return new java.awt.Color(0xFFDD57);
            if (value < 120) return new java.awt.Color(0xA0E515);
            if (value < 150) return new java.awt.Color(0x23CD5E);
            return new java.awt.Color(0x00C2B8);
        }

        @Override public java.awt.Dimension getPreferredSize() {
            return new java.awt.Dimension(TEXT_WIDTH, line() * 7);
        }

        @Override protected void paintComponent(java.awt.Graphics g0) {
            var g = (java.awt.Graphics2D) g0.create();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var metrics = g.getFontMetrics();
            int line = line();
            int nameWidth = metrics.stringWidth("Defense") + 6, valueWidth = metrics.stringWidth("9999") + 10;
            int barLeft = nameWidth + valueWidth, barMax = Math.max(20, getWidth() - barLeft - 4);
            var text = colorSource.getForeground();
            var rule = new java.awt.Color(text.getRed(), text.getGreen(), text.getBlue(), 40);
            var muted = new java.awt.Color(text.getRed(), text.getGreen(), text.getBlue(), 150);
            int total = 0;
            for (int i = 0; i < 6; i++) {
                int y = i * line, mid = y + line / 2 + metrics.getAscent() / 2 - 2;
                int value = base(i) + pending[i];
                total += value;
                g.setColor(rule);
                g.drawLine(0, y, getWidth(), y);
                g.setColor(i == selected && isFocusOwner() ? text : muted);
                g.drawString(NAMES[i], 0, mid);
                g.setColor(text);
                g.setFont(getFont().deriveFont(java.awt.Font.BOLD));
                String shown = Integer.toString(value);
                g.drawString(shown, nameWidth + valueWidth - 10 - g.getFontMetrics().stringWidth(shown), mid);
                g.setFont(getFont());
                var color = colorFor(value);
                int baseWidth = Math.max(2, (int) Math.round(barMax * Math.min(base(i), SCALE) / (double) SCALE));
                int fullWidth = Math.max(2, (int) Math.round(barMax * Math.min(value, SCALE) / (double) SCALE));
                g.setColor(color);
                g.fillRoundRect(barLeft, y + 6, fullWidth, line - 12, 6, 6);
                if (pending[i] > 0) {
                    // The points' share of the bar is lighter, with a divider where the base ends.
                    g.setColor(new java.awt.Color(255, 255, 255, 110));
                    g.fillRoundRect(barLeft + baseWidth, y + 6, fullWidth - baseWidth, line - 12, 6, 6);
                    g.setColor(color.darker());
                    g.drawLine(barLeft + baseWidth, y + 6, barLeft + baseWidth, y + line - 7);
                }
                g.setColor(color.darker());
                g.drawRoundRect(barLeft, y + 6, fullWidth, line - 12, 6, 6);
                if (pending[i] > 0) {
                    g.setColor(muted);
                    g.drawString("+" + pending[i], barLeft + fullWidth + 6, mid);
                }
            }
            int y = 6 * line, mid = y + line / 2 + metrics.getAscent() / 2 - 2;
            g.setColor(rule);
            g.drawLine(0, y, getWidth(), y);
            g.setColor(muted);
            g.drawString("Total", 0, mid);
            g.setColor(text);
            g.setFont(getFont().deriveFont(java.awt.Font.BOLD));
            String sum = Integer.toString(total);
            g.drawString(sum, nameWidth + valueWidth - 10 - g.getFontMetrics().stringWidth(sum), mid);
            g.dispose();
        }
    }

    /** One Build window per mascot; opening it again just brings it forward. A taskbar button of its own. */
    static void open(Mascot mascot) {
        if (mascot.isItemMascot()) return;
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w instanceof BattleBuildWindow b && b.mascot == mascot && b.isDisplayable()) {
                b.setExtendedState(b.getExtendedState() & ~JFrame.ICONIFIED);
                b.setVisible(true);
                b.toFront();
                return;
            }
        }
        new BattleBuildWindow(mascot).setVisible(true);
    }

    /** Another window changed shared state: restyle and re-read the live readout. */
    void refreshFromOthers() {
        SwingUtilities.updateComponentTreeUI(this);
        updateReadout();
    }

    BattleBuildWindow(Mascot mascot) {
        super(mascot.getImageSet() + " — Build");
        setIconImages(WindowSupport.icons());
        this.mascot = mascot;
        var roster = BattleData.roster();
        stats = new StatBars(types, roster.trainingPoints(), roster.trainingMax(), this::updatePoints);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel summary = new JPanel();
        summary.setLayout(new BoxLayout(summary, BoxLayout.Y_AXIS));
        summary.setBorder(BorderFactory.createTitledBorder("Battle profile"));
        summary.add(types);
        summary.add(hp);
        summary.add(status);
        summary.add(pointsLeft);
        summary.add(stats);

        var abilities = mascot.battleAbilities();
        ability = new JComboBox<>(abilities.toArray(String[]::new));
        if (!abilities.isEmpty()) ability.setSelectedItem(mascot.battleStats().ability());
        if (abilities.size() > 1) summary.add(row("Ability", ability));
        else summary.add(new JLabel("Ability  " + (abilities.isEmpty() ? "—" : abilities.get(0))));
        summary.add(abilityText);
        item.addItem("");
        BattleData.items().names().forEach(item::addItem);
        item.setSelectedItem(mascot.battleItemName());
        summary.add(row("Held item", item));
        summary.add(itemText);
        item.addActionListener(e -> showItem());
        showItem();
        ability.addActionListener(e -> showAbility());
        showAbility();

        mascot.ensureBattleProfile();
        for (java.awt.Component part : summary.getComponents())
            ((JComponent) part).setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        JButton apply = new JButton("Apply");
        apply.addActionListener(e -> save());
        JButton close = new JButton("Close");
        close.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(notice);
        buttons.add(close);
        buttons.add(apply);

        JButton call = new JButton("Call Another");
        call.addActionListener(e -> Main.getInstance().createMascot(mascot.getImageSet()));
        JButton respawn = new JButton("Respawn");
        respawn.setToolTipText("Reload this set and respawn its instances using their applied builds");
        respawn.addActionListener(e -> Main.getInstance().respawn(mascot.getImageSet()));
        JPanel mascotActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        mascotActions.add(call);
        mascotActions.add(respawn);

        JPanel footer = new JPanel(new BorderLayout());
        footer.add(mascotActions, BorderLayout.WEST);
        footer.add(buttons, BorderLayout.EAST);
        JPanel content = new JPanel(new BorderLayout(10, 10));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(summary, BorderLayout.NORTH);
        if (mascot.supportsBattleMoves()) content.add(createMoveLoadout(), BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(apply);
        updateReadout();
        Timer refresh = new Timer(250, e -> updateReadout());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { refresh.stop(); }
        });
        pack();
        setLocationRelativeTo(mascot.getWindow().asComponent());
        refresh.start();
    }

    private JPanel createMoveLoadout() {
        var moves = mascot.availableMoves();
        var equipped = mascot.moveSlots();
        JPanel choices = new JPanel(new GridLayout(0, 1, 0, 5));
        choices.setBorder(BorderFactory.createTitledBorder("Moves menu"));
        for (int i = 0; i < equipped.size(); i++) {
            JComboBox<String> slot = new JComboBox<>();
            slot.addItem(EMPTY_SLOT);
            moves.forEach(slot::addItem);
            slot.setSelectedItem(equipped.get(i));
            slot.addActionListener(e -> showMove((String) slot.getSelectedItem()));
            slot.setEnabled(!moves.isEmpty());
            slots.add(slot);
            choices.add(row("Slot " + (i + 1), slot));
        }

        JList<String> available = new JList<>(moves.toArray(String[]::new));
        available.setVisibleRowCount(4);
        available.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showMove(available.getSelectedValue());
        });
        JScrollPane learned = new JScrollPane(available);
        learned.setBorder(BorderFactory.createTitledBorder("Available moves"));

        JPanel lists = new JPanel(new GridLayout(1, 2, 10, 0));
        lists.add(learned);
        JScrollPane chosen = new JScrollPane(choices);
        chosen.setBorder(BorderFactory.createEmptyBorder());
        chosen.getVerticalScrollBar().setUnitIncrement(16);
        // A large MaxMoves scrolls instead of making the window taller than the screen.
        var size = choices.getPreferredSize();
        chosen.setPreferredSize(new java.awt.Dimension(size.width + 20, Math.min(size.height + 4, 280)));
        lists.add(chosen);
        JPanel details = new JPanel();
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.setBorder(BorderFactory.createTitledBorder("Move details"));
        details.add(moveSummary);
        details.add(moveEffects);
        for (java.awt.Component part : details.getComponents())
            ((JComponent) part).setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        JPanel loadout = new JPanel(new BorderLayout(0, 10));
        loadout.add(lists, BorderLayout.CENTER);
        loadout.add(details, BorderLayout.SOUTH);
        return loadout;
    }

    private static JPanel row(String name, JComboBox<String> control) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        JLabel label = new JLabel(name);
        label.setLabelFor(control);
        row.add(label, BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    private void showItem() {
        String name = (String) item.getSelectedItem();
        String text = name == null || name.isEmpty() ? "No held item." : BattleData.items().text(name);
        itemText.setText(wrap(text.isEmpty() ? " " : text));
    }

    private void showAbility() {
        String name = (String) ability.getSelectedItem();
        String text = name == null ? "" : BattleData.abilities().text(name);
        abilityText.setText(wrap(text.isEmpty() ? " " : text));
    }

    private void showMove(String move) {
        var info = move == null || move.isEmpty() ? null : mascot.moveInfo(move);
        moveSummary.setText(wrap(info == null ? "Select a move to see its details." : info.summary()));
        moveEffects.setText(wrap(info == null ? " " : "Effects  " + info.effectText()));
    }

    private void updateReadout() {
        if (mascot.isDisposed()) { dispose(); return; }
        var battle = mascot.battleStats();
        var health = mascot.battleHealth();
        String type = battle.type();
        if (!battle.secondaryType().isEmpty()) type += " / " + battle.secondaryType();
        types.setText("Type  " + type);
        hp.setText("HP  " + health.remaining() + " / " + health.maximum());
        status.setText("Status  " + (mascot.isFainted() ? "Fainted" : "None"));
        stats.show(new int[] { health.maximum(), battle.attack(), battle.defense(), battle.specialAttack(), battle.specialDefense(), battle.speed() },
            mascot.battlePoints().stream().mapToInt(Integer::intValue).toArray());
        updatePoints();
    }

    private void updatePoints() {
        pointsLeft.setText(wrap("Stat points left: " + stats.left() + " / " + stats.budget() + "  (up to " + stats.limit()
            + " in one stat; drag a bar, or use the wheel or arrow keys)"));
        if (stats.left() < 0) notice.setText("Over the point budget.");
    }

    private void save() {
        var selected = slots.stream().map(slot -> (String) slot.getSelectedItem()).toList();
        var seen = new HashSet<String>();
        for (String move : selected) {
            if (!move.isEmpty() && !seen.add(move)) {
                notice.setText("Use each move once.");
                return;
            }
        }
        mascot.setBattleBuild((String) ability.getSelectedItem(), (String) item.getSelectedItem(), selected, stats.points());
        mascot.saveBattleProfile();
        Main.getInstance().updateConfigFile();
        notice.setText("Saved");
    }
}

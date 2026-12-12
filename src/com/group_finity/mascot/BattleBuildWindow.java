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
    private final StatBars stats = new StatBars(types);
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

    /** The six base stats as bars with the value and a total, coloured from weak to strong. */
    private static final class StatBars extends JComponent {
        private static final String[] NAMES = { "HP", "Attack", "Defense", "Sp. Atk", "Sp. Def", "Speed" };
        private int[] values = new int[6];
        /** A label the theme has coloured: the bars take its text colour so they follow the configured theme. */
        private final JLabel colorSource;

        StatBars(JLabel colorSource) { this.colorSource = colorSource; }

        void show(int... next) {
            if (java.util.Arrays.equals(values, next)) return;
            values = next;
            repaint();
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
            int line = getFontMetrics(getFont()).getHeight() + 8;
            return new java.awt.Dimension(TEXT_WIDTH, line * 7);
        }

        @Override protected void paintComponent(java.awt.Graphics g0) {
            var g = (java.awt.Graphics2D) g0.create();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var metrics = g.getFontMetrics();
            int line = metrics.getHeight() + 8;
            int nameWidth = metrics.stringWidth("Defense") + 6, valueWidth = metrics.stringWidth("9999") + 10;
            int barLeft = nameWidth + valueWidth, barMax = Math.max(20, getWidth() - barLeft - 4);
            var text = colorSource.getForeground();
            var rule = new java.awt.Color(text.getRed(), text.getGreen(), text.getBlue(), 40);
            var muted = new java.awt.Color(text.getRed(), text.getGreen(), text.getBlue(), 150);
            int total = 0;
            for (int i = 0; i < 6; i++) {
                int y = i * line, mid = y + line / 2 + metrics.getAscent() / 2 - 2;
                total += values[i];
                g.setColor(rule);
                g.drawLine(0, y, getWidth(), y);
                g.setColor(muted);
                g.drawString(NAMES[i], 0, mid);
                g.setColor(text);
                String value = Integer.toString(values[i]);
                g.setFont(getFont().deriveFont(java.awt.Font.BOLD));
                g.drawString(value, nameWidth + valueWidth - 10 - g.getFontMetrics().stringWidth(value), mid);
                g.setFont(getFont());
                int width = Math.max(2, (int) Math.round(barMax * Math.min(values[i], 255) / 255.0));
                var color = colorFor(values[i]);
                g.setColor(color);
                g.fillRoundRect(barLeft, y + 6, width, line - 12, 6, 6);
                g.setColor(color.darker());
                g.drawRoundRect(barLeft, y + 6, width, line - 12, 6, 6);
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
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel summary = new JPanel();
        summary.setLayout(new BoxLayout(summary, BoxLayout.Y_AXIS));
        summary.setBorder(BorderFactory.createTitledBorder("Battle profile"));
        summary.add(types);
        summary.add(hp);
        summary.add(status);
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
        for (JPanel box : new JPanel[] { summary, details })
            for (java.awt.Component part : box.getComponents()) ((JComponent) part).setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        JPanel loadout = new JPanel(new BorderLayout(0, 10));
        loadout.add(lists, BorderLayout.CENTER);
        loadout.add(details, BorderLayout.SOUTH);

        JButton apply = new JButton("Apply");
        apply.addActionListener(e -> save());
        JButton close = new JButton("Close");
        close.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(notice);
        buttons.add(close);
        buttons.add(apply);

        JPanel content = new JPanel(new BorderLayout(10, 10));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(summary, BorderLayout.NORTH);
        content.add(loadout, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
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
        stats.show(health.maximum(), battle.attack(), battle.defense(), battle.specialAttack(), battle.specialDefense(), battle.speed());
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
        mascot.setBattleBuild((String) ability.getSelectedItem(), (String) item.getSelectedItem(), selected);
        mascot.saveBattleProfile();
        Main.getInstance().updateConfigFile();
        notice.setText("Saved");
    }
}

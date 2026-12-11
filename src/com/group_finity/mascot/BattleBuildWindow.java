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
    private final JLabel stats = new JLabel();
    private final JLabel notice = new JLabel(" ");
    private final JLabel abilityText = new JLabel(" ");
    private final JLabel moveSummary = new JLabel("Select a move to see its details.");
    private final JLabel moveEffects = new JLabel(" ");
    private final JComboBox<String> ability;
    private final JComboBox<String> item = new JComboBox<>();
    private final JLabel itemText = new JLabel(" ");
    private final ArrayList<JComboBox<String>> slots = new ArrayList<>();
    private static final String EMPTY_SLOT = "";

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

        JPanel summary = new JPanel(new GridLayout(0, 1, 0, 5));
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
        JPanel details = new JPanel(new GridLayout(0, 1, 0, 3));
        details.setBorder(BorderFactory.createTitledBorder("Move details"));
        details.add(moveSummary);
        details.add(moveEffects);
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
        itemText.setText(text.isEmpty() ? " " : text);
    }

    private void showAbility() {
        String name = (String) ability.getSelectedItem();
        String text = name == null ? "" : BattleData.abilities().text(name);
        abilityText.setText(text.isEmpty() ? " " : text);
    }

    private void showMove(String move) {
        var info = move == null || move.isEmpty() ? null : mascot.moveInfo(move);
        moveSummary.setText(info == null ? "Select a move to see its details." : info.summary());
        moveEffects.setText(info == null ? " " : "Effects  " + info.effectText());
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
        stats.setText("<html>Attack " + battle.attack()
            + " &nbsp; Defense " + battle.defense() + "<br>Special Attack " + battle.specialAttack()
            + " &nbsp; Special Defense " + battle.specialDefense() + " &nbsp; Speed " + battle.speed() + "</html>");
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

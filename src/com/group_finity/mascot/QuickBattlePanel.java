package com.group_finity.mascot;

import com.group_finity.mascot.effect.StatusBadge;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.ArrayList;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

final class QuickBattlePanel extends JPanel {
    private static final int HEALTH_HEIGHT = 18;
    private static final int MOVE_COLUMNS = 2;
    private static final int MAX_VISIBLE_ROWS = 2;
    private static final int MOVE_GAP = 4;

    QuickBattlePanel(Mascot mascot, Runnable close) {
        super(new BorderLayout(8, 6));

        JPanel header = new JPanel(new BorderLayout(0, 5));
        JPanel identity = new JPanel(new BorderLayout(8, 0));
        JLabel name = new JLabel(mascot.getImageSet());
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        identity.add(name, BorderLayout.WEST);
        header.add(identity, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        if (!mascot.isItemMascot()) {
            var health = mascot.battleHealth();
            String hp = health.remaining() + " / " + health.maximum() + " HP";
            JLabel bar = new JLabel(hp) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setFont(getFont());
                        StatusBadge.paintHealthBar(g, getWidth(), getHeight(), Mascot.healthPercent(health), getText());
                    } finally {
                        g.dispose();
                    }
                }
            };
            bar.setPreferredSize(new Dimension(0, HEALTH_HEIGHT));
            header.add(bar, BorderLayout.SOUTH);

            var stats = mascot.battleStats();
            String types = stats.secondaryType().isEmpty() ? stats.type() : stats.type() + " / " + stats.secondaryType();
            identity.add(new JLabel(types, JLabel.RIGHT), BorderLayout.EAST);
            identity.add(conditions(mascot.menuBattleBadge()), BorderLayout.CENTER);
        }

        if (!ManualMoves.hasMenu(mascot)) return;
        var assigned = ManualMoves.assigned(mascot);
        if (assigned.isEmpty()) {
            add(new JLabel("No moves assigned"), BorderLayout.CENTER);
            return;
        }

        JPanel moves = new JPanel(new GridLayout(0, MOVE_COLUMNS, MOVE_GAP, MOVE_GAP));
        for (String move : assigned) {
            JButton button = new JButton(move);
            String reason = ManualMoves.unavailable(mascot, move);
            button.setEnabled(reason == null);
            button.setToolTipText(reason == null ? move : reason);
            button.addActionListener(e -> {
                close.run();
                ManualMoves.select(mascot, move);
            });
            moves.add(button);
        }
        if (assigned.size() % MOVE_COLUMNS != 0) moves.add(new JPanel());
        if (assigned.size() <= MOVE_COLUMNS * MAX_VISIBLE_ROWS) {
            JPanel topAligned = new JPanel(new BorderLayout());
            topAligned.add(moves, BorderLayout.NORTH);
            add(topAligned, BorderLayout.CENTER);
        } else {
            JScrollPane scroll = new JScrollPane(moves,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(null);
            int rowHeight = moves.getComponent(0).getPreferredSize().height + MOVE_GAP;
            scroll.getVerticalScrollBar().setUnitIncrement(rowHeight);
            scroll.setPreferredSize(new Dimension(moves.getPreferredSize().width + scroll.getVerticalScrollBar().getPreferredSize().width,
                rowHeight * MAX_VISIBLE_ROWS - MOVE_GAP));
            add(scroll, BorderLayout.CENTER);
        }
    }

    private static JComponent conditions(StatusBadge.Model model) {
        JComponent component = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    Dimension size = getPreferredSize();
                    g.translate((getWidth() - size.width) / 2, (getHeight() - size.height) / 2);
                    StatusBadge.paintCompact(g, model);
                } finally {
                    g.dispose();
                }
            }
        };
        component.setPreferredSize(StatusBadge.compactSize(model));
        var descriptions = new ArrayList<String>();
        if (model.hasMajor()) descriptions.add(model.major());
        descriptions.addAll(model.tags());
        for (var stage : model.pills()) descriptions.add(stage.text());
        if (!descriptions.isEmpty()) component.setToolTipText(String.join(", ", descriptions));
        return component;
    }
}

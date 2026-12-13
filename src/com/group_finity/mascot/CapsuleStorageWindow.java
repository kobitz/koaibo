package com.group_finity.mascot;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.SavedMascotData.Entry;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;

final class CapsuleStorageWindow extends JFrame {
    private final Mascot mascot;
    private final Capsule capsule;
    private List<Entry> rows = List.of();
    private final DefaultTableModel model = new DefaultTableModel(new String[] {"Mascot", "HP", "Status", "Held item"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JButton release = new JButton("Release");
    private final JLabel message = new JLabel();

    static void open(Mascot mascot) {
        if (mascot.isDisposed() || mascot.getCapsule() == null) return;
        for (Window window : Window.getWindows()) {
            if (window instanceof CapsuleStorageWindow storage && storage.mascot == mascot && storage.isDisplayable()) {
                storage.setExtendedState(storage.getExtendedState() & ~ICONIFIED);
                storage.setVisible(true);
                storage.toFront();
                return;
            }
        }
        new CapsuleStorageWindow(mascot).setVisible(true);
    }

    private CapsuleStorageWindow(Mascot mascot) {
        super(mascot.getImageSet() + " — Storage");
        this.mascot = mascot;
        capsule = mascot.getCapsule();
        setIconImages(WindowSupport.icons());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(24, table.getFontMetrics(table.getFont()).getHeight() + 8));
        table.getColumnModel().getColumn(0).setPreferredWidth(140);
        table.getColumnModel().getColumn(1).setPreferredWidth(65);
        table.getColumnModel().getColumn(2).setPreferredWidth(120);
        table.getColumnModel().getColumn(3).setPreferredWidth(125);
        table.getSelectionModel().addListSelectionListener(e -> updateRelease());
        var scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(480, 186));

        release.addActionListener(e -> {
            Entry selected = selected();
            if (selected != null && capsule.unavailable(selected) == null) capsule.requestRelease(selected.id());
        });
        var call = new JButton("Call Another");
        call.addActionListener(e -> Main.getInstance().createMascot(mascot.getImageSet()));
        var respawn = new JButton("Respawn");
        respawn.addActionListener(e -> Main.getInstance().respawn(mascot.getImageSet()));
        var close = new JButton("Close");
        close.addActionListener(e -> dispose());
        var footer = new JPanel(new BorderLayout());
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        for (JButton button : List.of(call, respawn, close, release)) {
            SettingsLook.styleButton(button, button == release);
            actions.add(button);
        }
        footer.add(message, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);

        var content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(scroll, BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        refresh();
        var timer = new Timer(400, e -> refresh());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { timer.stop(); }
        });
        timer.start();
        pack();
        setLocationRelativeTo(mascot.getWindow().asComponent());
    }

    void refreshFromOthers() {
        SwingUtilities.updateComponentTreeUI(this);
        refresh();
    }

    private Entry selected() {
        int row = table.getSelectedRow();
        return row < 0 || row >= rows.size() ? null : rows.get(row);
    }

    private void refresh() {
        if (mascot.isDisposed()) { dispose(); return; }
        var entries = capsule.contents();
        if (!entries.equals(rows)) {
            Entry selected = selected();
            rows = entries;
            model.setRowCount(0);
            var totals = new HashMap<String, Integer>();
            var copies = new HashMap<String, Integer>();
            for (Entry entry : rows) totals.merge(entry.imageSet(), 1, Integer::sum);
            int selectedRow = -1;
            for (int i = 0; i < rows.size(); i++) {
                Entry entry = rows.get(i);
                String set = entry.imageSet();
                String label = totals.get(set) > 1 ? set + " #" + copies.merge(set, 1, Integer::sum) : set;
                var config = Main.getInstance().getConfiguration(set);
                model.addRow(new Object[] {label, healthText(entry, config), statusText(entry), itemText(entry)});
                if (selected != null && selected.id().equals(entry.id())) selectedRow = i;
            }
            if (selectedRow >= 0) table.setRowSelectionInterval(selectedRow, selectedRow);
        }
        updateRelease();
    }

    private void updateRelease() {
        Entry entry = selected();
        String reason = entry == null ? null : capsule.unavailable(entry);
        release.setEnabled(entry != null && reason == null);
        release.setToolTipText(reason);
        if (reason != null) message.setText(reason);
        else if (rows.isEmpty()) message.setText("No captured mascots.");
        else message.setText(rows.size() == 1 ? "1 captured mascot" : rows.size() + " captured mascots");
    }

    static String healthText(Entry entry, Configuration config) {
        int maximum = number(entry.get("capturedMaxHp"), 0);
        if (maximum < 1 && config != null) {
            String points = entry.get("battlePoints");
            maximum = points == null ? config.getHitPoints()
                : Math.max(1, config.getBaseHitPoints() + number(points.split(",", 2)[0], 0));
        }
        if (maximum < 1) return "—";
        int damage = Math.max(0, number(entry.get("damage"), 0));
        return Math.max(0, maximum - damage) + " / " + maximum;
    }

    static String statusText(Entry entry) {
        var status = new BattleStatus();
        long now = System.nanoTime();
        status.restore(entry.get("status"), now);
        var snapshot = status.snapshot(now);
        var labels = new ArrayList<String>();
        if (snapshot.major() != BattleStatus.Major.NONE) {
            String name = snapshot.major().name().toLowerCase(Locale.ROOT);
            labels.add(Character.toUpperCase(name.charAt(0)) + name.substring(1));
        }
        if (snapshot.confused()) labels.add("Confused");
        return labels.isEmpty() ? "None" : String.join(", ", labels);
    }

    static String itemText(Entry entry) {
        String held = entry.get("capturedHeldItem");
        if (held == null) held = entry.get("battleItem");
        if (held == null) {
            held = BattleProfile.forSet(entry.imageSet()).get("HeldItem");
            var listed = BattleData.roster().find(entry.imageSet());
            if (held == null && listed != null) held = listed.item();
        }
        return held == null || held.isBlank() ? "—" : held;
    }

    private static int number(String text, int fallback) {
        try { return Integer.parseInt(text); }
        catch (NumberFormatException invalid) { return fallback; }
    }
}

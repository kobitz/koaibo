package com.group_finity.mascot.editor;

import com.group_finity.mascot.SettingsLook;
import com.group_finity.mascot.config.PackConfigurationFiles.Kind;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import javax.swing.undo.UndoManager;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

final class DocumentEditor extends JPanel {
    private final PackDocument pack;
    private final MascotEditor owner;
    private final boolean actions;
    private final DefaultListModel<Element> entries = new DefaultListModel<>();
    private final JList<Element> list = new JList<>(entries);
    private final JTextField search = new JTextField();
    private final JLabel heading = new JLabel();
    private final JComboBox<InspectorNode> section = new JComboBox<>();
    private final JPanel fields = new JPanel(new GridBagLayout());
    private final AnimationEditor animation;
    private final EditHistory history;
    private boolean updatingList;
    private Element shownEntry;
    private JButton expandInspector;

    private record InspectorNode(Element element, String label) {
        @Override public String toString() { return label; }
    }

    DocumentEditor(PackDocument pack, MascotEditor owner) throws IOException {
        super(new BorderLayout(8, 8));
        this.pack = pack;
        this.owner = owner;
        history = new EditHistory(() -> owner.changed(this));
        actions = pack.kind == Kind.ACTIONS;
        setBorder(BorderFactory.createEmptyBorder(2, 4, 4, 8));

        var filterLabel = new JLabel(actions ? "Filter actions" : "Filter behaviors");
        filterLabel.setLabelFor(search);
        installTextUndo(search);
        onTextChange(search, ignored -> refreshList(shownEntry));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(24);
        list.setCellRenderer((component, element, index, selected, focused) ->
                new DefaultListCellRenderer().getListCellRendererComponent(component,
                        pack.get(element, "Name"), index, selected, focused));
        var browser = new JPanel(new BorderLayout(0, 6));
        var filter = new JPanel(new BorderLayout(0, 4));
        filter.add(filterLabel, BorderLayout.NORTH);
        String newLabel = actions ? "New action" : "New behavior";
        JButton add = MascotEditor.iconButton(TransportIcon.ZOOM_IN, newLabel, newLabel, this::addEntry);
        JButton more = MascotEditor.menuButton(this::entryMenu, false);
        String commands = actions ? "Action commands" : "Behavior commands";
        TransportIcon.set(more, TransportIcon.MORE, commands, commands);
        JPanel commandsRow = new JPanel(new GridLayout(1, 2, 3, 0));
        commandsRow.add(add);
        commandsRow.add(more);
        JPanel filterRow = new JPanel(new BorderLayout(4, 0));
        filterRow.add(search);
        filterRow.add(commandsRow, BorderLayout.EAST);
        filter.add(filterRow);
        browser.add(filter, BorderLayout.NORTH);
        browser.add(new JScrollPane(list));

        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 21f));
        JPanel inspectorHeader = new JPanel(new BorderLayout(4, 7));
        inspectorHeader.setOpaque(false);
        JPanel inspectorTitle = new JPanel(new BorderLayout(4, 0));
        inspectorTitle.setOpaque(false);
        inspectorTitle.add(heading);
        JButton minimize = new JButton();
        if (actions) {
            TransportIcon.set(minimize, TransportIcon.ZOOM_OUT, "Collapse action editor", "Collapse action editor");
            minimize.setPreferredSize(new Dimension(30, 26));
            inspectorTitle.add(minimize, BorderLayout.EAST);
        }
        inspectorHeader.add(inspectorTitle, BorderLayout.NORTH);
        section.getAccessibleContext().setAccessibleName("XML element");
        section.addActionListener(event -> showFields());
        inspectorHeader.add(section);
        inspectorHeader.add(MascotEditor.button("Add field\u2026", this::addField), BorderLayout.EAST);

        var inspector = new SettingsLook.Card(new BorderLayout(0, 7));
        inspector.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        inspector.add(inspectorHeader, BorderLayout.NORTH);
        JPanel topAlignedFields = new JPanel(new BorderLayout());
        topAlignedFields.add(fields, BorderLayout.NORTH);
        fields.setOpaque(false);
        topAlignedFields.setOpaque(false);
        var scroll = new JScrollPane(topAlignedFields);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        inspector.add(scroll);

        animation = actions ? new AnimationEditor(pack, owner, history, this::openSourceAction,
                this::showAnimationAction) : null;
        if (animation != null)
            animation.onFrameEditStateChanged(() -> owner.changed(this));
        JComponent right = inspector;
        if (animation != null) {
            inspector.setMinimumSize(new Dimension(245, 110));
            var layout = owner.workspaceLayout();
            var canvas = layout.trailingSplit(JSplitPane.VERTICAL_SPLIT, animation, inspector,
                    "propertiesHeight", 164);
            JPanel previewDock = new JPanel(new BorderLayout());
            JButton expand = new JButton("Action editor");
            expandInspector = expand;
            expand.setHorizontalAlignment(SwingConstants.LEADING);
            expand.setToolTipText("Expand the action editor");
            Consumer<Boolean> showInspector = visible -> {
                layout.put("propertiesVisible", visible ? 1 : 0);
                previewDock.removeAll();
                if (visible) {
                    canvas.setTopComponent(animation);
                    canvas.setDividerLocation(-1);
                    previewDock.add(canvas);
                } else {
                    previewDock.add(animation);
                    previewDock.add(expand, BorderLayout.SOUTH);
                }
                previewDock.revalidate();
                previewDock.repaint();
            };
            minimize.addActionListener(event -> {
                showInspector.accept(false);
                expand.requestFocusInWindow();
            });
            expand.addActionListener(event -> {
                showInspector.accept(true);
                minimize.requestFocusInWindow();
            });
            showInspector.accept(layout.get("propertiesVisible", 1) != 0);
            right = layout.trailingSplit(JSplitPane.HORIZONTAL_SPLIT, previewDock, animation.frameDock(),
                    "framesWidth", 370);
        }
        browser.setMinimumSize(new Dimension(105, 0));
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, browser, right);
        owner.workspaceLayout().remember(split, actions ? "actionsWidth" : "behaviorsWidth", 148);
        add(split);
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updatingList)
                showEntry();
        });
        refreshList(null);
    }

    PackDocument document() { return pack; }

    boolean goToIssue(PackValidator.Issue issue) {
        Element target = issue.target();
        if (target == null || target.getOwnerDocument() != pack.xml
                || (pack.xml.compareDocumentPosition(target) & Node.DOCUMENT_POSITION_CONTAINED_BY) == 0)
            return false;
        Element entry = issue.entry();
        if (!pack.entries().contains(entry)) {
            editSource(target);
            return true;
        }
        if (!entries.contains(entry))
            search.setText("");
        list.setSelectedValue(entry, true);
        if (animation != null && pack.is(target, "Pose")) {
            if (!animation.showValidationFrame(target, issue.field()))
                editSource(target);
            return true;
        }
        if (expandInspector != null && expandInspector.isShowing())
            expandInspector.doClick(0);
        for (int index = 0; index < section.getItemCount(); index++) {
            if (section.getItemAt(index).element() == target) {
                section.setSelectedIndex(index);
                String key = pack.alias(issue.field());
                for (Component component : fields.getComponents()) {
                    if (component instanceof JComponent field && key.equals(field.getName())) {
                        field.scrollRectToVisible(new Rectangle(field.getSize()));
                        Component input = field instanceof JScrollPane pane ? pane.getViewport().getView() : field;
                        if (input instanceof JTextComponent text)
                            text.selectAll();
                        input.requestFocusInWindow();
                        return true;
                    }
                }
                section.requestFocusInWindow();
                return true;
            }
        }
        editSource(target);
        return true;
    }

    boolean dirty() { return history.dirty(); }
    boolean canUndo() { return history.canUndo() || (animation != null && animation.editingFrame()); }
    boolean canRedo() { return history.canRedo(); }

    void undo() {
        changeRevision(false);
    }

    void redo() {
        changeRevision(true);
    }

    private void changeRevision(boolean redo) {
        finishEditing();
        if (redo ? !history.canRedo() : !history.canUndo())
            return;
        Element previous = shownEntry;
        String name = previous == null ? "" : pack.get(previous, "Name");
        int propertySection = section.getSelectedIndex();
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        JTextComponent focusedField = focus instanceof JTextComponent field
                && SwingUtilities.isDescendingFrom(field, fields) ? field : null;
        String fieldKey = focusedField == null ? null : focusedField.getName();
        int caret = focusedField == null ? 0 : focusedField.getCaretPosition();
        if (redo)
            history.redo();
        else
            history.undo();
        Element pick = previous;
        if (previous != null && previous.getOwnerDocument() != pack.xml)
            pick = pack.entries().stream().filter(entry -> name.equals(pack.get(entry, "Name"))).findFirst().orElse(null);
        refreshList(pick);
        if (shownEntry == pick && propertySection >= 0 && propertySection < section.getItemCount())
            section.setSelectedIndex(propertySection);
        if (fieldKey != null && shownEntry == pick) {
            for (Component component : fields.getComponents()) {
                Component input = component instanceof JScrollPane pane ? pane.getViewport().getView() : component;
                if (input instanceof JTextComponent field && fieldKey.equals(field.getName())) {
                    field.setCaretPosition(Math.min(caret, field.getDocument().getLength()));
                    field.requestFocusInWindow();
                    break;
                }
            }
        }
    }

    void refreshTheme() {
        if (animation != null)
            animation.refreshTheme();
    }

    void finishEditing() {
        if (animation != null)
            animation.commit();
    }

    void save() throws Exception {
        finishEditing();
        if (!dirty())
            return;
        pack.save();
        history.saved();
        owner.status("Saved " + pack.target + "  \u2022  Restart your mascot app to reload.");
    }

    EditorSession.Selection selection() {
        return new EditorSession.Selection(search.getText(), shownEntry == null ? "" : pack.get(shownEntry, "Name"),
                section.getSelectedIndex());
    }

    void restoreSelection(EditorSession.Selection selection) {
        search.setText(selection.filter());
        Element entry = pack.entries().stream().filter(node -> selection.name().equals(pack.get(node, "Name")))
                .findFirst().orElse(null);
        refreshList(entry);
        if (entry != null && selection.section() >= 0 && selection.section() < section.getItemCount())
            section.setSelectedIndex(selection.section());
    }

    EditorSession.Preview previewSession() {
        return animation.previewSession();
    }

    void restorePreviewSession(EditorSession.Preview state) {
        animation.restorePreviewSession(state);
    }

    void close() {
        if (animation != null)
            animation.close();
    }

    private void refreshList(Element pick) {
        String query = search.getText().strip().toLowerCase(java.util.Locale.ROOT);
        var definitions = pack.entries();
        Element selected;
        updatingList = true;
        try {
            entries.clear();
            for (Element entry : definitions) {
                if (pack.get(entry, "Name").toLowerCase(java.util.Locale.ROOT).contains(query))
                    entries.addElement(entry);
            }
            selected = pick != null && (entries.contains(pick) || (actions && definitions.contains(pick)))
                    ? pick : entries.isEmpty() ? null : entries.get(0);
            list.setSelectedValue(selected, true);
        } finally {
            updatingList = false;
        }
        showEntry(selected, true);
    }

    private void showAnimationAction(Element entry) {
        updatingList = true;
        try {
            list.setSelectedValue(entry, true);
        } finally {
            updatingList = false;
        }
        showEntry(entry, false);
    }

    private void openSourceAction(Element source, Element clip) {
        if (!entries.contains(source))
            search.setText("");
        list.setSelectedValue(source, true);
        animation.selectClip(clip);
        for (int index = 0; index < section.getItemCount(); index++) {
            if (section.getItemAt(index).element() == clip.getParentNode()) {
                section.setSelectedIndex(index);
                break;
            }
        }
    }

    private void showEntry() {
        showEntry(list.getSelectedValue(), true);
    }

    private void showEntry(Element entry, boolean updateAnimation) {
        shownEntry = entry;
        heading.setText(entry == null ? "No selection" : pack.get(entry, "Name"));
        section.removeAllItems();
        if (entry != null) {
            addSections(entry, "");
            for (var parent = entry.getParentNode(); parent instanceof Element element
                    && pack.is(element, "Condition"); parent = element.getParentNode())
                section.addItem(new InspectorNode(element, "Parent condition"));
        }
        showFields();
        if (animation != null && updateAnimation)
            animation.showAction(entry);
    }

    private void addSections(Element node, String prefix) {
        String name = pack.get(node, "Name");
        section.addItem(new InspectorNode(node, prefix + node.getTagName()
                + (name.isEmpty() ? "" : "  \u2014  " + name)));
        for (Element child : PackDocument.children(node)) {
            if (!pack.is(child, "Pose"))
                addSections(child, prefix + "  ");
        }
    }

    private void showFields() {
        fields.removeAll();
        InspectorNode item = (InspectorNode) section.getSelectedItem();
        if (item != null) {
            var attributes = item.element().getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                var attribute = attributes.item(i);
                String key = attribute.getNodeName();
                if (key.equals("xmlns") || key.startsWith("xmlns:"))
                    continue;
                String value = attribute.getNodeValue();
                if (key.equals(pack.alias("AvoidForcedZones"))
                        && (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false"))) {
                    addAvoidForcedZonesToggle(item.element(), key, i, Boolean.parseBoolean(value));
                    continue;
                }
                JTextComponent input;
                JComponent field;
                if (key.equals(pack.alias("Condition")) || value.length() > 72
                        || value.startsWith("${") || value.startsWith("#{")) {
                    JTextArea wrapped = new JTextArea(value, 3, 14);
                    wrapped.setLineWrap(true);
                    wrapped.setWrapStyleWord(true);
                    wrapped.setFont(UIManager.getFont("TextField.font"));
                    wrapped.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
                            KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                    .getDefaultFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS));
                    wrapped.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
                            KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                    .getDefaultFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS));
                    field = new JScrollPane(wrapped, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
                    input = wrapped;
                } else {
                    field = new JTextField(value);
                    input = (JTextField) field;
                }
                field.setName(key);
                input.setName(key);
                Object typing = new Object();
                input.addFocusListener(new FocusAdapter() {
                    @Override public void focusLost(FocusEvent event) { history.endGroup(); }
                });
                JLabel label = new JLabel(key);
                label.setLabelFor(input);
                GridBagConstraints constraints = new GridBagConstraints();
                constraints.insets = new Insets(3, 6, 3, 6);
                constraints.anchor = GridBagConstraints.WEST;
                constraints.gridy = i;
                fields.add(label, constraints);
                constraints.gridx = 1;
                constraints.weightx = 1;
                constraints.fill = GridBagConstraints.HORIZONTAL;
                fields.add(field, constraints);
                onTextChange(input, text -> {
                    if (!history.setAttribute(item.element(), key, text, typing))
                        return;
                    if (key.equals(pack.alias("Name")) && item.element() == shownEntry) {
                        heading.setText(text);
                        list.repaint();
                    }
                    if (animation != null)
                        animation.refreshPreview();
                });
            }
            String avoidZones = pack.alias("AvoidForcedZones");
            if (pack.is(item.element(), "Action") && pack.alias("Move").equals(pack.get(item.element(), "Type"))
                    && !item.element().hasAttribute(avoidZones))
                addAvoidForcedZonesToggle(item.element(), avoidZones, attributes.getLength(), false);
        }
        fields.revalidate();
        fields.repaint();
    }

    private void addAvoidForcedZonesToggle(Element action, String key, int row, boolean enabled) {
        JCheckBox checkbox = new JCheckBox("Avoid forced actions", enabled);
        checkbox.setName(key);
        checkbox.setToolTipText("Steer away from nearby actions that could force this mascot to react");
        checkbox.addActionListener(event -> {
            history.endGroup();
            history.setAttribute(action, key, Boolean.toString(checkbox.isSelected()), null);
            if (animation != null)
                animation.refreshPreview();
        });
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(3, 6, 3, 6);
        constraints.gridy = row;
        constraints.gridwidth = 2;
        constraints.anchor = GridBagConstraints.WEST;
        fields.add(checkbox, constraints);
    }

    private void addField() {
        InspectorNode item = (InspectorNode) section.getSelectedItem();
        if (item == null)
            return;
        String field = JOptionPane.showInputDialog(this, "XML attribute name");
        if (field == null || field.isBlank())
            return;
        try {
            String key = pack.alias(field.strip());
            if (item.element().hasAttribute(key))
                throw new IOException("This element already has a " + key + " field.");
            history.setAttribute(item.element(), key, "", null);
            showFields();
        } catch (Exception error) {
            owner.error(error);
        }
    }

    private void addEntry() {
        String name = JOptionPane.showInputDialog(this, actions ? "Action name" : "Behavior name (matching an action)");
        if (name == null || name.isBlank())
            return;
        String title = name.strip();
        if (pack.entries().stream().anyMatch(entry -> title.equals(pack.get(entry, "Name")))) {
            owner.error(new IOException("An entry named " + title + " already exists."));
            return;
        }
        Element entry = pack.append(pack.list(), actions ? "Action" : "Behaviour");
        pack.set(entry, "Name", title);
        if (actions) {
            pack.set(entry, "Type", pack.alias("Animate"));
            pack.append(entry, "Animation");
        } else {
            pack.set(entry, "Frequency", "0");
        }
        history.added(entry);
        search.setText("");
        refreshList(entry);
    }

    private JPopupMenu entryMenu() {
        JPopupMenu menu = new JPopupMenu();
        menu.add(MascotEditor.menuItem("Edit XML\u2026", this::editSource));
        if (!actions) {
            JMenuItem transition = MascotEditor.menuItem("Add transition", this::addTransition);
            transition.setEnabled(shownEntry != null);
            menu.add(transition);
        }
        menu.addSeparator();
        JMenuItem delete = MascotEditor.menuItem("Delete selected", this::removeEntry);
        delete.setEnabled(shownEntry != null);
        menu.add(delete);
        return menu;
    }

    private void addTransition() {
        Element entry = shownEntry;
        if (entry == null)
            return;
        String[] destinations = pack.entries().stream().map(node -> pack.get(node, "Name"))
                .distinct().sorted().toArray(String[]::new);
        String destination = (String) JOptionPane.showInputDialog(this, "Next behavior", "Add transition",
                JOptionPane.PLAIN_MESSAGE, null, destinations, destinations[0]);
        if (destination == null)
            return;
        Element next = pack.children(entry, "NextBehaviourList").stream().findFirst().orElse(null);
        boolean newGroup = next == null;
        if (newGroup) {
            next = pack.append(entry, "NextBehaviourList");
            pack.set(next, "Add", "false");
        }
        Element reference = pack.append(next, "BehaviourReference");
        pack.set(reference, "Name", destination);
        pack.set(reference, "Frequency", "1");
        history.added(newGroup ? next : reference);
        showEntry();
        for (int i = 0; i < section.getItemCount(); i++) {
            if (section.getItemAt(i).element() == reference) {
                section.setSelectedIndex(i);
                break;
            }
        }
    }

    private void removeEntry() {
        Element entry = shownEntry;
        if (entry == null)
            return;
        if (JOptionPane.showConfirmDialog(this, "Delete " + pack.get(entry, "Name") + " from this document?",
                "Delete entry", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION)
            return;
        history.remove(entry);
        refreshList(null);
    }

    private void editSource() {
        editSource(null);
    }

    private void editSource(Element target) {
        try {
            if (animation != null)
                animation.commit();
            PackDocument.SourceLocation source = pack.sourceLocation(target);
            String original = source.text();
            JTextArea text = new JTextArea(original, 29, 94);
            text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            text.setTabSize(4);
            text.setCaretPosition(source.offset());
            installTextUndo(text);
            var pane = new JScrollPane(text);
            String selectedName = shownEntry == null ? "" : pack.get(shownEntry, "Name");
            Object[] buttons = {"Apply XML", "Cancel"};
            while (JOptionPane.showOptionDialog(this, pane, pack.kind.filename,
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]) == 0) {
                if (original.equals(text.getText()))
                    return;
                try {
                    applyXml(text.getText(), selectedName);
                    return;
                } catch (Exception invalid) {
                    owner.error(invalid);
                }
            }
        } catch (Exception error) {
            owner.error(error);
        }
    }

    void applyXml(String text, String selectedName) throws Exception {
        PackDocument.Content before = pack.content();
        pack.replace(text.getBytes(StandardCharsets.UTF_8));
        PackDocument.Content after = pack.content();
        history.record(() -> pack.restore(before), () -> pack.restore(after));
        Element pick = pack.entries().stream().filter(node ->
                selectedName.equals(pack.get(node, "Name"))).findFirst().orElse(null);
        refreshList(pick);
    }

    static UndoManager installTextUndo(JTextComponent text) {
        UndoManager undo = new UndoManager();
        text.getDocument().addUndoableEditListener(undo);
        text.registerKeyboardAction(event -> { if (undo.canUndo()) undo.undo(); },
                KeyStroke.getKeyStroke("control Z"), JComponent.WHEN_FOCUSED);
        text.registerKeyboardAction(event -> { if (undo.canRedo()) undo.redo(); },
                KeyStroke.getKeyStroke("control Y"), JComponent.WHEN_FOCUSED);
        return undo;
    }

    static void onTextChange(JTextComponent field, Consumer<String> handler) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { handler.accept(field.getText()); }
            @Override public void removeUpdate(DocumentEvent event) { handler.accept(field.getText()); }
            @Override public void changedUpdate(DocumentEvent event) { handler.accept(field.getText()); }
        });
    }
}

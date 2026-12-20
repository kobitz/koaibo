package com.group_finity.mascot.editor;

import com.group_finity.mascot.SettingsLook;
import com.group_finity.mascot.config.PackConfigurationFiles.Kind;
import org.w3c.dom.Element;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.undo.UndoManager;
import java.awt.*;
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
    private boolean dirty;

    private record InspectorNode(Element element, String label) {
        @Override public String toString() { return label; }
    }

    DocumentEditor(PackDocument pack, MascotEditor owner) throws IOException {
        super(new BorderLayout(8, 8));
        this.pack = pack;
        this.owner = owner;
        actions = pack.kind == Kind.ACTIONS;
        setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 8));

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        tools.add(MascotEditor.button(actions ? "New action" : "New behavior", this::addEntry));
        tools.add(MascotEditor.button("Delete selected", this::removeEntry));
        if (!actions)
            tools.add(MascotEditor.button("Add transition", this::addTransition));
        tools.add(MascotEditor.button("Edit XML\u2026", this::editSource));
        add(tools, BorderLayout.NORTH);

        var filterLabel = new JLabel(actions ? "Filter actions" : "Filter behaviors");
        filterLabel.setLabelFor(search);
        onTextChange(search, ignored -> refreshList(list.getSelectedValue()));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(24);
        list.setCellRenderer((component, element, index, selected, focused) ->
                new DefaultListCellRenderer().getListCellRendererComponent(component,
                        pack.get(element, "Name"), index, selected, focused));
        var browser = new JPanel(new BorderLayout(0, 6));
        var filter = new JPanel(new BorderLayout(0, 4));
        filter.add(filterLabel, BorderLayout.NORTH);
        filter.add(search);
        browser.add(filter, BorderLayout.NORTH);
        browser.add(new JScrollPane(list));

        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 21f));
        JPanel inspectorHeader = new JPanel(new BorderLayout(4, 7));
        inspectorHeader.setOpaque(false);
        inspectorHeader.add(heading, BorderLayout.NORTH);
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

        animation = actions ? new AnimationEditor(pack, owner, this::markChanged, this::openSourceAction) : null;
        JComponent right = inspector;
        if (animation != null) {
            inspector.setMinimumSize(new Dimension(245, 110));
            var layout = owner.workspaceLayout();
            var canvas = layout.trailingSplit(JSplitPane.VERTICAL_SPLIT, animation, inspector,
                    "propertiesHeight", 164);
            right = layout.trailingSplit(JSplitPane.HORIZONTAL_SPLIT, canvas, animation.frameDock(),
                    "framesWidth", 370);
        }
        browser.setMinimumSize(new Dimension(105, 0));
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, browser, right);
        owner.workspaceLayout().remember(split, actions ? "actionsWidth" : "behaviorsWidth", 148);
        add(split);
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting())
                showEntry();
        });
        refreshList(null);
    }

    boolean dirty() { return dirty; }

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
        if (!dirty)
            return;
        pack.save();
        dirty = false;
        owner.changed(this);
        owner.status("Saved " + pack.target + "  \u2022  Restart your mascot app to reload.");
    }

    EditorSession.Selection selection() {
        Element entry = list.getSelectedValue();
        return new EditorSession.Selection(search.getText(), entry == null ? "" : pack.get(entry, "Name"),
                section.getSelectedIndex());
    }

    void restoreSelection(EditorSession.Selection selection) {
        search.setText(selection.filter());
        for (int i = 0; i < entries.size(); i++) {
            if (pack.get(entries.get(i), "Name").equals(selection.name())) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                if (selection.section() >= 0 && selection.section() < section.getItemCount())
                    section.setSelectedIndex(selection.section());
                return;
            }
        }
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

    private void markChanged() {
        dirty = true;
        owner.changed(this);
    }

    private void refreshList(Element pick) {
        String query = search.getText().strip().toLowerCase(java.util.Locale.ROOT);
        entries.clear();
        for (Element entry : pack.entries()) {
            if (pack.get(entry, "Name").toLowerCase(java.util.Locale.ROOT).contains(query))
                entries.addElement(entry);
        }
        if (pick != null && entries.contains(pick))
            list.setSelectedValue(pick, true);
        else if (!entries.isEmpty())
            list.setSelectedIndex(0);
        else
            showEntry();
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
        Element entry = list.getSelectedValue();
        heading.setText(entry == null ? "No selection" : pack.get(entry, "Name"));
        section.removeAllItems();
        if (entry != null) {
            addSections(entry, "");
            for (var parent = entry.getParentNode(); parent instanceof Element element
                    && pack.is(element, "Condition"); parent = element.getParentNode())
                section.addItem(new InspectorNode(element, "Parent condition"));
        }
        showFields();
        if (animation != null)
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
                JTextField input = new JTextField(attribute.getNodeValue());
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
                fields.add(input, constraints);
                onTextChange(input, text -> {
                    item.element().setAttribute(key, text);
                    markChanged();
                    if (key.equals(pack.alias("Name")) && item.element() == list.getSelectedValue()) {
                        heading.setText(text);
                        list.repaint();
                    }
                    if (animation != null)
                        animation.refreshPreview();
                });
            }
        }
        fields.revalidate();
        fields.repaint();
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
            item.element().setAttribute(key, "");
            markChanged();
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
        markChanged();
        search.setText("");
        refreshList(entry);
    }

    private void addTransition() {
        Element entry = list.getSelectedValue();
        if (entry == null)
            return;
        String[] destinations = pack.entries().stream().map(node -> pack.get(node, "Name"))
                .distinct().sorted().toArray(String[]::new);
        String destination = (String) JOptionPane.showInputDialog(this, "Next behavior", "Add transition",
                JOptionPane.PLAIN_MESSAGE, null, destinations, destinations[0]);
        if (destination == null)
            return;
        Element next = pack.children(entry, "NextBehaviourList").stream().findFirst().orElseGet(() -> {
            Element group = pack.append(entry, "NextBehaviourList");
            pack.set(group, "Add", "false");
            return group;
        });
        Element reference = pack.append(next, "BehaviourReference");
        pack.set(reference, "Name", destination);
        pack.set(reference, "Frequency", "1");
        markChanged();
        showEntry();
        for (int i = 0; i < section.getItemCount(); i++) {
            if (section.getItemAt(i).element() == reference) {
                section.setSelectedIndex(i);
                break;
            }
        }
    }

    private void removeEntry() {
        Element entry = list.getSelectedValue();
        if (entry == null)
            return;
        if (JOptionPane.showConfirmDialog(this, "Delete " + pack.get(entry, "Name") + " from this document?",
                "Delete entry", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION)
            return;
        entry.getParentNode().removeChild(entry);
        markChanged();
        refreshList(null);
    }

    private void editSource() {
        try {
            if (animation != null)
                animation.commit();
            String original = pack.sourceText();
            JTextArea text = new JTextArea(original, 29, 94);
            text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            text.setTabSize(4);
            text.setCaretPosition(0);
            UndoManager undo = new UndoManager();
            text.getDocument().addUndoableEditListener(undo);
            text.registerKeyboardAction(event -> { if (undo.canUndo()) undo.undo(); },
                    KeyStroke.getKeyStroke("control Z"), JComponent.WHEN_FOCUSED);
            text.registerKeyboardAction(event -> { if (undo.canRedo()) undo.redo(); },
                    KeyStroke.getKeyStroke("control Y"), JComponent.WHEN_FOCUSED);
            var pane = new JScrollPane(text);
            String selectedName = list.getSelectedValue() == null ? "" : pack.get(list.getSelectedValue(), "Name");
            Object[] buttons = {"Apply XML", "Cancel"};
            while (JOptionPane.showOptionDialog(this, pane, pack.kind.filename,
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]) == 0) {
                if (original.equals(text.getText()))
                    return;
                try {
                    pack.replace(text.getText().getBytes(StandardCharsets.UTF_8));
                    markChanged();
                    Element pick = pack.entries().stream().filter(node ->
                            selectedName.equals(pack.get(node, "Name"))).findFirst().orElse(null);
                    refreshList(pick);
                    return;
                } catch (Exception invalid) {
                    owner.error(invalid);
                }
            }
        } catch (Exception error) {
            owner.error(error);
        }
    }

    static void onTextChange(JTextField field, Consumer<String> handler) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { handler.accept(field.getText()); }
            @Override public void removeUpdate(DocumentEvent event) { handler.accept(field.getText()); }
            @Override public void changedUpdate(DocumentEvent event) { handler.accept(field.getText()); }
        });
    }
}

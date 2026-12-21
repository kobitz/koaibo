package com.group_finity.mascot.editor;

import com.group_finity.mascot.SettingsLook;
import com.group_finity.mascot.WindowSupport;
import com.group_finity.mascot.config.PackConfigurationFiles.Kind;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public final class MascotEditor extends JFrame {
    private final EditorLayout layout = new EditorLayout();
    private final AnimationEditor.Viewport previewViewport;
    private final DefaultListModel<Path> packs = new DefaultListModel<>();
    private final JList<Path> library = new JList<>(packs);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JPanel packsTab = new JPanel();
    private final JLabel status = new JLabel(" ");
    private final JPanel validationPanel = new JPanel(new BorderLayout(0, 4));
    private final JLabel validationSummary = new JLabel();
    private final DefaultListModel<PackValidator.Issue> validationIssues = new DefaultListModel<>();
    private final JList<PackValidator.Issue> validationList = new JList<>(validationIssues);
    private final JPanel toolbar = new JPanel(new BorderLayout());
    private final JButton undoButton = iconButton(TransportIcon.UNDO, "Undo", "Undo (Ctrl+Z)", this::undo);
    private final JButton redoButton = iconButton(TransportIcon.REDO, "Redo", "Redo (Ctrl+Y)", this::redo);
    private final JButton packsButton = button("Mascot Packs", () -> setPacksVisible(false));
    private final JPanel sidebar = new SettingsLook.Card(new BorderLayout(0, 10));
    private final JSplitPane workspace = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar, tabs);
    private boolean lightMode;
    private Path img;
    private Path selected;
    private DocumentEditor actions;
    private DocumentEditor behaviors;
    private boolean updatingLibrary;
    private boolean updatingTabs;
    private Component documentTab;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            boolean light = EditorAppearance.lightMode();
            EditorAppearance.install(light);
            MascotEditor editor = new MascotEditor(args.length == 0 ? null : Path.of(args[0]), light);
            editor.setVisible(true);
            if (editor.img == null)
                editor.chooseFolder();
        });
    }

    private MascotEditor(Path folder, boolean light) {
        super("Mascot Editor");
        EditorSession session = EditorSession.load();
        previewViewport = new AnimationEditor.Viewport(session.preview());
        setIconImages(WindowSupport.icons("icon-editor.png"));
        lightMode = light;
        tabs.putClientProperty(SettingsLook.FlatTabsUI.COMPACT, Boolean.TRUE);
        tabs.updateUI();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (confirmLeave()) {
                    layout.put("windowMaximized", (getExtendedState() & MAXIMIZED_BOTH) != 0 ? 1 : 0);
                    layout.save();
                    saveSession();
                    closeEditors();
                    dispose();
                }
            }
        });

        var fileTools = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 0));
        fileTools.setOpaque(false);
        JButton file = menuButton(this::fileMenu, false);
        file.setText("File");
        file.setHorizontalTextPosition(SwingConstants.LEADING);
        TransportIcon.set(file, TransportIcon.DROPDOWN, "File", "Mascot files and folders");
        file.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        file.setPreferredSize(new Dimension(62, 26));
        JButton save = button("Save", this::save);
        save.setToolTipText("Save current tab (Ctrl+S)");
        save.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        save.setPreferredSize(new Dimension(60, 26));
        fileTools.add(file);
        fileTools.add(save);
        fileTools.add(undoButton);
        fileTools.add(redoButton);
        updateHistoryButtons();
        JButton settings = menuButton(this::appearanceMenu, true);
        TransportIcon.set(settings, TransportIcon.SETTINGS, "Editor settings", "Editor settings");
        toolbar.add(fileTools);
        toolbar.add(settings, BorderLayout.EAST);
        add(toolbar, BorderLayout.NORTH);
        getRootPane().registerKeyboardAction(event -> save(),
                KeyStroke.getKeyStroke("control S"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(event -> undo(),
                KeyStroke.getKeyStroke("control Z"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(event -> redo(),
                KeyStroke.getKeyStroke("control Y"), JComponent.WHEN_IN_FOCUSED_WINDOW);

        library.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        library.setFixedCellHeight(27);
        library.setCellRenderer((list, value, index, active, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value.getFileName(), index, active, focus));
        library.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updatingLibrary)
                selectPack(library.getSelectedValue());
        });
        sidebar.setBorder(BorderFactory.createEmptyBorder(14, 12, 12, 12));
        sidebar.setMinimumSize(new Dimension(115, 0));
        packsButton.setToolTipText("Collapse Mascot Packs into a tab");
        packsButton.getAccessibleContext().setAccessibleName("Collapse Mascot Packs");
        sidebar.add(packsButton, BorderLayout.NORTH);
        sidebar.add(new JScrollPane(library));
        workspace.setResizeWeight(0);
        workspace.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, event -> {
            if (workspace.isShowing() && sidebar.isVisible() && workspace.getDividerLocation() > 0)
                layout.put("packsWidth", workspace.getDividerLocation());
        });
        tabs.addChangeListener(event -> {
            if (updatingTabs)
                return;
            Component selectedTab = tabs.getSelectedComponent();
            if (selectedTab == packsTab) {
                // Let Swing finish selecting the tab before removing it from the strip.
                SwingUtilities.invokeLater(() -> {
                    if (tabs.getSelectedComponent() != packsTab)
                        return;
                    setPacksVisible(true);
                    if (tabs.indexOfComponent(documentTab) >= 0)
                        tabs.setSelectedComponent(documentTab);
                });
            } else {
                documentTab = selectedTab;
            }
            updateHistoryButtons();
        });
        setPacksVisible(layout.get("packsVisible", 1) != 0);
        add(workspace);
        status.setOpaque(true);
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(status, BorderLayout.SOUTH);
        configureValidationPanel();
        footer.add(validationPanel);
        add(footer, BorderLayout.SOUTH);
        updateThemeSurfaces();
        configureWindow();
        Path start = folder == null ? session.folder() : folder.toAbsolutePath().normalize();
        if (folder == null && (start == null || !Files.isDirectory(start)))
            start = Path.of("img").toAbsolutePath().normalize();
        if (Files.isDirectory(start)) {
            boolean sameFolder = start.equals(session.folder());
            openFolder(start, sameFolder ? session.pack() : "");
            if (sameFolder && selected != null && selected.getFileName().toString().equals(session.pack()))
                restoreSession(session);
        } else {
            status("Choose the img folder for a Koaibo or Shimeji-ee installation.");
        }
    }

    private void configureWindow() {
        int x = layout.get("windowX", Integer.MIN_VALUE);
        int y = layout.get("windowY", Integer.MIN_VALUE);
        GraphicsEnvironment displays = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle screen = displays.getMaximumWindowBounds();
        boolean onScreen = false;
        for (GraphicsDevice device : displays.getScreenDevices()) {
            GraphicsConfiguration config = device.getDefaultConfiguration();
            Rectangle bounds = config.getBounds();
            if (bounds.contains(x, y)) {
                Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
                screen = new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                        bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom);
                onScreen = true;
                break;
            }
        }
        setMinimumSize(new Dimension(Math.min(1060, screen.width), Math.min(680, screen.height)));
        setSize(Math.min(screen.width, Math.max(getMinimumSize().width, layout.get("windowWidth", 1440))),
                Math.min(screen.height, Math.max(getMinimumSize().height, layout.get("windowHeight", 880))));
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                if ((getExtendedState() & MAXIMIZED_BOTH) == 0) {
                    layout.put("windowWidth", getWidth());
                    layout.put("windowHeight", getHeight());
                }
            }
        });
        if (onScreen) {
            setLocation(Math.max(screen.x, Math.min(x, screen.x + screen.width - getWidth())),
                    Math.max(screen.y, Math.min(y, screen.y + screen.height - getHeight())));
        } else {
            setLocationByPlatform(true);
        }
        addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent event) {
                if ((getExtendedState() & MAXIMIZED_BOTH) == 0) {
                    layout.put("windowX", getX());
                    layout.put("windowY", getY());
                }
            }
        });
        if (layout.get("windowMaximized", 0) != 0)
            setExtendedState(MAXIMIZED_BOTH);
    }

    private void restoreSession(EditorSession session) {
        if (actions != null) {
            actions.restoreSelection(session.actions());
            actions.restorePreviewSession(session.preview());
        }
        if (behaviors != null)
            behaviors.restoreSelection(session.behaviors());
        if (session.behaviorsTab()) {
            int index = tabs.indexOfTab("Behaviors");
            if (index >= 0)
                tabs.setSelectedIndex(index);
        }
    }

    private void saveSession() {
        int activeTab = tabs.getSelectedIndex();
        new EditorSession(img, selected == null ? "" : selected.getFileName().toString(),
                activeTab >= 0 && tabs.getTitleAt(activeTab).startsWith("Behaviors"),
                actions == null ? EditorSession.Selection.EMPTY : actions.selection(),
                behaviors == null ? EditorSession.Selection.EMPTY : behaviors.selection(),
                actions == null ? previewViewport.session(-1, 0, true) : actions.previewSession()).save();
    }

    EditorLayout workspaceLayout() {
        return layout;
    }

    AnimationEditor.Viewport previewViewport() {
        return previewViewport;
    }

    private void setPacksVisible(boolean visible) {
        sidebar.setVisible(visible);
        workspace.setDividerSize(visible ? UIManager.getInt("SplitPane.dividerSize") : 0);
        workspace.setDividerLocation(visible ? layout.get("packsWidth", 156) : 0);
        updatePacksTab();
        layout.put("packsVisible", visible ? 1 : 0);
        workspace.revalidate();
        workspace.repaint();
    }

    private void updatePacksTab() {
        updatingTabs = true;
        try {
            int index = tabs.indexOfComponent(packsTab);
            if (sidebar.isVisible()) {
                if (index >= 0)
                    tabs.removeTabAt(index);
            } else if (index < 0) {
                tabs.insertTab("Mascot Packs", null, packsTab, "Show the mascot packs sidebar", 0);
                if (tabs.getTabCount() == 1)
                    tabs.setSelectedIndex(-1);
            }
        } finally {
            updatingTabs = false;
        }
    }

    private JPopupMenu fileMenu() {
        JPopupMenu menu = new JPopupMenu();
        menu.add(menuItem("Set img directory\u2026", this::chooseFolder));
        menu.add(menuItem("New mascot\u2026", this::newPack));
        menu.addSeparator();
        JMenuItem validate = menuItem("Validate Pack", this::validatePack);
        validate.setEnabled(selected != null);
        menu.add(validate);
        return menu;
    }

    private void configureValidationPanel() {
        validationPanel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        validationPanel.setVisible(false);
        validationList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        validationList.setVisibleRowCount(5);
        validationList.getAccessibleContext().setAccessibleName("Pack validation results");
        validationList.setToolTipText("Click an issue or press Enter to open its location");
        validationList.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int row = validationList.locationToIndex(event.getPoint());
                if (SwingUtilities.isLeftMouseButton(event) && row >= 0
                        && validationList.getCellBounds(row, row).contains(event.getPoint()))
                    openValidationIssue(validationIssues.get(row));
            }
        });
        validationList.registerKeyboardAction(event -> openValidationIssue(validationList.getSelectedValue()),
                KeyStroke.getKeyStroke("ENTER"), JComponent.WHEN_FOCUSED);

        var controls = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 0));
        controls.add(button("Recheck", this::validatePack));
        controls.add(button("Close", () -> validationPanel.setVisible(false)));
        var header = new JPanel(new BorderLayout());
        header.add(validationSummary);
        header.add(controls, BorderLayout.EAST);
        validationPanel.add(header, BorderLayout.NORTH);
        validationPanel.add(new JScrollPane(validationList));
    }

    private void validatePack() {
        if (selected == null)
            return;
        if (actions != null)
            actions.finishEditing();
        if (behaviors != null)
            behaviors.finishEditing();
        var issues = PackValidator.validate(actions == null ? null : actions.document(),
                behaviors == null ? null : behaviors.document());
        validationIssues.clear();
        issues.forEach(validationIssues::addElement);
        int count = issues.size();
        validationSummary.setText(count == 0 ? "Validate Pack  \u2014  No issues found"
                : "Validate Pack  \u2014  " + count + (count == 1 ? " issue" : " issues"));
        validationPanel.setVisible(true);
        validationList.requestFocusInWindow();
    }

    private void openValidationIssue(PackValidator.Issue issue) {
        if (issue == null)
            return;
        boolean inActions = issue.kind() == Kind.ACTIONS;
        DocumentEditor editor = inActions ? actions : behaviors;
        if (editor != null) {
            tabs.setSelectedComponent(editor);
            if (!editor.goToIssue(issue))
                validationSummary.setText("The configuration changed. Recheck to refresh the results.");
        } else {
            int index = tabs.indexOfTab(inActions ? "Actions" : "Behaviors");
            if (index >= 0)
                tabs.setSelectedIndex(index);
        }
    }

    private JPopupMenu appearanceMenu() {
        JPopupMenu menu = new JPopupMenu();
        var dark = new JRadioButtonMenuItem("Dark mode", !lightMode);
        var light = new JRadioButtonMenuItem("Light mode", lightMode);
        var modes = new ButtonGroup();
        modes.add(dark);
        modes.add(light);
        dark.addActionListener(event -> setLightMode(false));
        light.addActionListener(event -> setLightMode(true));
        menu.add(dark);
        menu.add(light);
        return menu;
    }

    private void setLightMode(boolean light) {
        if (light == lightMode)
            return;
        if (actions != null)
            actions.finishEditing();
        lightMode = light;
        EditorAppearance.apply(lightMode);
        EditorAppearance.saveLightMode(lightMode);
        SwingUtilities.updateComponentTreeUI(this);
        if (!sidebar.isVisible())
            workspace.setDividerSize(0);
        updateThemeSurfaces();
        if (actions != null)
            actions.refreshTheme();
        revalidate();
        repaint();
    }

    private void updateThemeSurfaces() {
        Color rail = UIManager.getColor("Button.background");
        Color outline = UIManager.getColor("Separator.foreground");
        toolbar.setBackground(rail);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, outline),
                BorderFactory.createEmptyBorder(3, 4, 3, 8)));
        status.setBackground(rail);
        status.setForeground(UIManager.getColor("Label.disabledForeground"));
        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, outline),
                BorderFactory.createEmptyBorder(6, 12, 7, 12)));
    }

    static JButton button(String text, Runnable handler) {
        JButton button = new JButton(text);
        button.addActionListener(event -> handler.run());
        return button;
    }

    static JButton iconButton(TransportIcon icon, String label, String tooltip, Runnable handler) {
        JButton button = button("", handler);
        TransportIcon.set(button, icon, label, tooltip);
        button.setPreferredSize(new Dimension(29, 26));
        return button;
    }

    static JButton menuButton(Supplier<JPopupMenu> buildMenu, boolean alignRight) {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(29, 26));
        button.addActionListener(event -> {
            JPopupMenu menu = buildMenu.get();
            int offset = alignRight ? button.getWidth() - menu.getPreferredSize().width : 0;
            menu.show(button, offset, button.getHeight());
        });
        return button;
    }

    static JMenuItem menuItem(String label, Runnable handler) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(event -> handler.run());
        return item;
    }

    private void chooseFolder() {
        var chooser = img == null ? new JFileChooser() : new JFileChooser(img.toFile());
        chooser.setDialogTitle("Set img directory");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && confirmLeave()) {
            Path folder = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            Path nested = folder.resolve("img");
            openFolder(Files.isDirectory(nested) ? nested : folder, "");
        }
    }

    private void openFolder(Path folder, String preferredPack) {
        try {
            List<Path> found = scan(folder);
            img = folder;
            Path pick = found.stream().filter(pack -> pack.getFileName().toString().equals(preferredPack))
                    .findFirst().orElse(found.isEmpty() ? null : found.get(0));
            populateLibrary(found, pick);
        } catch (IOException error) {
            status.setText(error.getMessage());
        }
    }

    private static List<Path> scan(Path folder) throws IOException {
        try (var entries = Files.list(folder)) {
            return entries.filter(Files::isDirectory)
                    .filter(pack -> !pack.getFileName().toString().startsWith("."))
                    .filter(pack -> Files.isRegularFile(pack.resolve("shime1.png"))
                            || Files.isDirectory(pack.resolve("conf")))
                    .sorted(Comparator.comparing(pack -> pack.getFileName().toString(),
                            String.CASE_INSENSITIVE_ORDER)).toList();
        }
    }

    private void populateLibrary(List<Path> found, Path pick) {
        updatingLibrary = true;
        packs.clear();
        found.forEach(packs::addElement);
        library.setSelectedValue(pick, true);
        updatingLibrary = false;
        loadPack(pick);
    }

    private void selectPack(Path pack) {
        if (pack == null || pack.equals(selected))
            return;
        if (confirmLeave()) {
            loadPack(pack);
        } else {
            updatingLibrary = true;
            library.setSelectedValue(selected, true);
            updatingLibrary = false;
        }
    }

    private void loadPack(Path pack) {
        validationPanel.setVisible(false);
        validationIssues.clear();
        closeEditors();
        selected = pack;
        updatingTabs = true;
        try {
            tabs.removeAll();
            status.setText(img.toString());
            if (pack != null) {
                actions = openTab("Actions", Kind.ACTIONS);
                behaviors = openTab("Behaviors", Kind.BEHAVIORS);
            }
            documentTab = tabs.getSelectedComponent();
        } finally {
            updatingTabs = false;
        }
        updatePacksTab();
        updateHistoryButtons();
    }

    private DocumentEditor openTab(String title, Kind kind) {
        try {
            DocumentEditor editor = new DocumentEditor(new PackDocument(img, selected, kind), this);
            tabs.addTab(title, editor);
            return editor;
        } catch (Exception error) {
            JTextArea message = new JTextArea("Could not open " + kind.filename + "\n\n" + error.getMessage());
            message.setEditable(false);
            message.setLineWrap(true);
            message.setWrapStyleWord(true);
            tabs.addTab(title, new JScrollPane(message));
            return null;
        }
    }

    void status(String message) {
        status.setText(message);
    }

    void changed(DocumentEditor editor) {
        int index = tabs.indexOfComponent(editor);
        if (index >= 0)
            tabs.setTitleAt(index, (editor == actions ? "Actions" : "Behaviors") + (editor.dirty() ? " *" : ""));
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        DocumentEditor editor = activeDocument();
        undoButton.setEnabled(editor != null && editor.canUndo());
        redoButton.setEnabled(editor != null && editor.canRedo());
    }

    private DocumentEditor activeDocument() {
        return tabs.getSelectedComponent() instanceof DocumentEditor editor ? editor : null;
    }

    private void undo() {
        DocumentEditor editor = activeDocument();
        if (editor != null)
            editor.undo();
    }

    private void redo() {
        DocumentEditor editor = activeDocument();
        if (editor != null)
            editor.redo();
    }

    void error(Exception error) {
        JOptionPane.showMessageDialog(this, error.getMessage(), "Mascot Editor", JOptionPane.ERROR_MESSAGE);
    }

    private void save() {
        if (tabs.getSelectedComponent() instanceof DocumentEditor editor)
            save(editor);
    }

    private boolean save(DocumentEditor editor) {
        try {
            editor.save();
            return true;
        } catch (Exception error) {
            error(error);
            return false;
        }
    }

    private boolean confirmLeave() {
        if (actions != null)
            actions.finishEditing();
        boolean changed = (actions != null && actions.dirty()) || (behaviors != null && behaviors.dirty());
        if (!changed)
            return true;
        Object[] choices = {"Save changes", "Discard changes", "Keep editing"};
        int response = JOptionPane.showOptionDialog(this, "Save your changes before leaving this pack?",
                "Unsaved changes", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[0]);
        return response == 1 || (response == 0
                && (actions == null || save(actions)) && (behaviors == null || save(behaviors)));
    }

    private void closeEditors() {
        if (actions != null)
            actions.close();
        if (behaviors != null)
            behaviors.close();
        actions = null;
        behaviors = null;
    }

    private void newPack() {
        if (img == null) {
            chooseFolder();
            if (img == null)
                return;
        }
        String name = JOptionPane.showInputDialog(this, "Mascot folder name");
        if (name == null)
            return;
        name = name.trim();
        if (!name.matches("[\\p{L}\\p{N}_-][\\p{L}\\p{N} _-]{0,63}")
                || name.matches("(?i)CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]")) {
            error(new IOException("Use a name with letters, numbers, spaces, underscores or hyphens."));
            return;
        }
        var chooser = pngChooser("Choose the first sprite (PNG)");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION || !confirmLeave())
            return;
        try {
            BufferedImage sprite = ImageIO.read(chooser.getSelectedFile());
            if (sprite == null)
                throw new IOException("Choose a readable PNG sprite.");
            createPack(img, name, sprite);
            populateLibrary(scan(img), img.resolve(name));
            status("Created " + name + ". Restart your mascot app to load edited configurations.");
        } catch (Exception error) {
            error(error);
        }
    }

    static JFileChooser pngChooser(String title) {
        var chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileFilter(new FileNameExtensionFilter("PNG sprites", "png"));
        chooser.setAcceptAllFileFilterUsed(false);
        return chooser;
    }

    static void createPack(Path img, String name, BufferedImage sprite) throws IOException {
        Path target = img.resolve(name);
        if (Files.exists(target))
            throw new IOException("A folder named " + name + " already exists.");
        String pose = "<Animation><Pose Image=\"/shime1.png\" ImageAnchor=\""
                + sprite.getWidth() / 2 + "," + sprite.getHeight() + "\" Velocity=\"0,0\" Duration=\"12\"/></Animation>";
        String actions = """
                <Mascot xmlns="http://www.group-finity.com/Mascot">
                  <ActionList>
                    <Action Name="Stand" Type="Stay" BorderType="Floor">%1$s</Action>
                    <Action Name="Fall" Type="Embedded" Class="com.group_finity.mascot.action.Fall"
                        InitialVX="0" InitialVY="0" Gravity="2" RegistanceX="0" RegistanceY="0">%1$s</Action>
                    <Action Name="Dragged" Type="Embedded" Class="com.group_finity.mascot.action.Dragged"
                        OffsetX="0" OffsetY="0">%1$s</Action>
                    <Action Name="Thrown" Type="Embedded" Class="com.group_finity.mascot.action.Fall"
                        InitialVX="\u0024{mascot.environment.cursor.dx}" InitialVY="\u0024{mascot.environment.cursor.dy}"
                        Gravity="2" RegistanceX="0" RegistanceY="0">%1$s</Action>
                  </ActionList>
                </Mascot>
                """.formatted(pose);
        String behaviors = """
                <Mascot xmlns="http://www.group-finity.com/Mascot">
                  <BehaviorList>
                    <Behavior Name="Stand" Frequency="100"/>
                    <Behavior Name="Fall" Frequency="0" Hidden="true"/>
                    <Behavior Name="Dragged" Frequency="0" Hidden="true"/>
                    <Behavior Name="Thrown" Frequency="0" Hidden="true"/>
                  </BehaviorList>
                </Mascot>
                """;
        Path stage = Files.createTempDirectory(img, ".mascot-editor-");
        Path conf = stage.resolve("conf");
        try {
            Files.createDirectory(conf);
            Files.writeString(conf.resolve("actions.xml"), actions);
            Files.writeString(conf.resolve("behaviors.xml"), behaviors);
            if (!ImageIO.write(sprite, "png", stage.resolve("shime1.png").toFile()))
                throw new IOException("Could not write the initial sprite.");
            Files.move(stage, target);
        } finally {
            Files.deleteIfExists(conf.resolve("actions.xml"));
            Files.deleteIfExists(conf.resolve("behaviors.xml"));
            Files.deleteIfExists(conf);
            Files.deleteIfExists(stage.resolve("shime1.png"));
            Files.deleteIfExists(stage);
        }
    }
}

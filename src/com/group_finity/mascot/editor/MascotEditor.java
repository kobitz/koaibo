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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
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
    private final JTabbedPane workspaceTabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
    private final List<EditorSession.Workspace> workspaces = new ArrayList<>();
    private final Map<Path, OpenPack> openPacks = new LinkedHashMap<>();
    private int activeWorkspace = -1;
    private boolean updatingWorkspaces;

    private record OpenPack(DocumentEditor actions, DocumentEditor behaviors, Component actionsView,
                            Component behaviorsView) {}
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
        EditorSession.Workspaces saved = EditorSession.Workspaces.load();
        workspaces.addAll(saved.entries());
        previewViewport = new AnimationEditor.Viewport(EditorSession.Preview.DEFAULT);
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
        toolbar.add(fileTools, BorderLayout.WEST);
        toolbar.add(workspaceBar(), BorderLayout.CENTER);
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
        int initial = saved.active();
        if (folder != null) {
            Path explicit = folder.toAbsolutePath().normalize();
            if (!explicit.equals(workspaces.get(initial).session().folder())) {
                int match = 0;
                while (match < workspaces.size() && !explicit.equals(workspaces.get(match).session().folder()))
                    match++;
                if (match == workspaces.size())
                    workspaces.add(new EditorSession.Workspace(nextWorkspaceName(), EditorSession.blank(explicit, "")));
                initial = match;
            }
        }
        showWorkspace(initial);
        refreshWorkspaceTabs();
    }

    private JPanel workspaceBar() {
        workspaceTabs.putClientProperty(SettingsLook.FlatTabsUI.COMPACT, Boolean.TRUE);
        workspaceTabs.updateUI();
        workspaceTabs.getAccessibleContext().setAccessibleName("Animation workspaces");
        workspaceTabs.setPreferredSize(new Dimension(0, 28));
        workspaceTabs.addChangeListener(event -> {
            int index = workspaceTabs.getSelectedIndex();
            if (!updatingWorkspaces && index >= 0 && index != activeWorkspace) {
                captureWorkspace();
                showWorkspace(index);
                saveSession();
            }
        });
        var add = iconButton(TransportIcon.ZOOM_IN, "New workspace", "New workspace", this::newWorkspace);
        add.setPreferredSize(new Dimension(28, 26));
        var bar = new JPanel(new BorderLayout(3, 0));
        bar.setOpaque(false);
        bar.add(workspaceTabs);
        bar.add(add, BorderLayout.EAST);
        return bar;
    }

    private void refreshWorkspaceTabs() {
        updatingWorkspaces = true;
        try {
            workspaceTabs.removeAll();
            for (EditorSession.Workspace workspace : workspaces)
                workspaceTabs.addTab(workspace.name(), new JPanel());
            workspaceTabs.setSelectedIndex(activeWorkspace);
        } finally {
            updatingWorkspaces = false;
        }
    }

    private String nextWorkspaceName() {
        int number = 1;
        var names = workspaces.stream().map(EditorSession.Workspace::name).toList();
        while (names.contains("Workspace " + number))
            number++;
        return "Workspace " + number;
    }

    private void newWorkspace() {
        captureWorkspace();
        String pack = selected == null ? "" : selected.getFileName().toString();
        workspaces.add(new EditorSession.Workspace(nextWorkspaceName(), EditorSession.blank(img, pack)));
        showWorkspace(workspaces.size() - 1);
        refreshWorkspaceTabs();
        saveSession();
    }

    private void renameWorkspace() {
        var current = workspaces.get(activeWorkspace);
        String name = JOptionPane.showInputDialog(this, "Workspace name", current.name());
        if (name == null || name.isBlank())
            return;
        if (name.strip().length() > 40) {
            error(new IOException("Use a workspace name of 40 characters or fewer."));
            return;
        }
        workspaces.set(activeWorkspace, new EditorSession.Workspace(name.strip(), current.session()));
        workspaceTabs.setTitleAt(activeWorkspace, name.strip());
        saveSession();
    }

    private void closeWorkspace() {
        if (workspaces.size() <= 1)
            return;
        String name = workspaces.get(activeWorkspace).name();
        if (JOptionPane.showConfirmDialog(this, "Remove the saved animation setup for " + name + "?",
                "Close workspace", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION)
            return;
        workspaces.remove(activeWorkspace);
        showWorkspace(Math.min(activeWorkspace, workspaces.size() - 1));
        refreshWorkspaceTabs();
        saveSession();
    }

    private void showWorkspace(int index) {
        activeWorkspace = index;
        EditorSession session = workspaces.get(index).session();
        Path folder = session.folder();
        if (folder == null) {
            Path local = Path.of("img").toAbsolutePath().normalize();
            if (Files.isDirectory(local))
                folder = local;
        }
        if (folder != null && Files.isDirectory(folder)) {
            Path wanted = folder.resolve(session.pack());
            if (!folder.equals(img) || !wanted.equals(selected))
                openFolder(folder, session.pack());
            if (folder.equals(img) && (session.pack().isEmpty() || wanted.equals(selected)))
                restoreSession(session);
        } else {
            img = folder;
            populateLibrary(List.of(), null);
            status(folder == null ? "Choose the img folder for a Koaibo or Shimeji-ee installation."
                    : "Workspace img folder is unavailable: " + folder);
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
        Component requested = session.behaviorsTab() ? behaviors : actions;
        if (requested != null)
            tabs.setSelectedComponent(requested);
    }

    private void captureWorkspace() {
        if (activeWorkspace < 0 || (img != null && !Files.isDirectory(img)))
            return;
        if (actions != null)
            actions.finishEditing();
        int activeTab = tabs.getSelectedIndex();
        var session = new EditorSession(img, selected == null ? "" : selected.getFileName().toString(),
                activeTab >= 0 && tabs.getTitleAt(activeTab).startsWith("Behaviors"),
                actions == null ? EditorSession.Selection.EMPTY : actions.selection(),
                behaviors == null ? EditorSession.Selection.EMPTY : behaviors.selection(),
                actions == null ? EditorSession.Preview.DEFAULT : actions.previewSession());
        workspaces.set(activeWorkspace, new EditorSession.Workspace(workspaces.get(activeWorkspace).name(), session));
    }

    private void saveSession() {
        captureWorkspace();
        new EditorSession.Workspaces(workspaces, activeWorkspace).save();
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
        menu.add(menuItem("New workspace", this::newWorkspace));
        menu.add(menuItem("Rename workspace\u2026", this::renameWorkspace));
        menu.add(menuItem("Save workspace", () -> {
            saveSession();
            status("Saved workspace " + workspaces.get(activeWorkspace).name());
        }));
        JMenuItem close = menuItem("Close workspace\u2026", this::closeWorkspace);
        close.setEnabled(workspaces.size() > 1);
        menu.add(close);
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
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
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
        loadPack(pack);
    }

    private void loadPack(Path pack) {
        validationPanel.setVisible(false);
        validationIssues.clear();
        if (actions != null)
            actions.finishEditing();
        selected = pack;
        actions = null;
        behaviors = null;
        updatingTabs = true;
        try {
            tabs.removeAll();
            status.setText(img == null ? " " : img.toString());
            if (pack != null) {
                OpenPack cached = openPacks.get(pack);
                if (cached != null && cached.actions() != null) {
                    actions = cached.actions();
                    tabs.addTab(actions.dirty() ? "Actions *" : "Actions", cached.actionsView());
                } else {
                    actions = openTab("Actions", Kind.ACTIONS);
                }
                if (cached != null && cached.behaviors() != null) {
                    behaviors = cached.behaviors();
                    tabs.addTab(behaviors.dirty() ? "Behaviors *" : "Behaviors", cached.behaviorsView());
                } else {
                    behaviors = openTab("Behaviors", Kind.BEHAVIORS);
                }
                openPacks.put(pack, new OpenPack(actions, behaviors, tabs.getComponentAt(0), tabs.getComponentAt(1)));
                if (cached != null) {
                    SwingUtilities.updateComponentTreeUI(tabs);
                    if (actions != null)
                        actions.refreshTheme();
                }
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
        var dirty = new ArrayList<DocumentEditor>();
        for (OpenPack pack : openPacks.values()) {
            if (pack.actions() != null && pack.actions().dirty())
                dirty.add(pack.actions());
            if (pack.behaviors() != null && pack.behaviors().dirty())
                dirty.add(pack.behaviors());
        }
        if (dirty.isEmpty())
            return true;
        Object[] choices = {"Save changes", "Discard changes", "Keep editing"};
        int response = JOptionPane.showOptionDialog(this, "Save changes to " + dirty.size()
                        + (dirty.size() == 1 ? " modified document?" : " modified documents?"),
                "Unsaved changes", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[0]);
        if (response == 0) {
            for (DocumentEditor editor : dirty)
                if (!save(editor))
                    return false;
            return true;
        }
        return response == 1;
    }

    private void closeEditors() {
        for (OpenPack pack : openPacks.values()) {
            if (pack.actions() != null)
                pack.actions().close();
            if (pack.behaviors() != null)
                pack.behaviors().close();
        }
        openPacks.clear();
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
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION)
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

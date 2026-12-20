package com.group_finity.mascot.editor;

import org.w3c.dom.Element;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

final class AnimationEditor extends JPanel {
    private static final int TICK_MILLIS = 40;
    private static final int ANCHOR_COLUMN = 3;
    private static final int ANCHOR_HIT_RADIUS = 10;
    private static final int PREVIEW_PADDING = 12;

    private record Clip(Element element, String label, Element sourceAction, Element reference) {
        @Override public String toString() { return label; }
    }

    private record PreviewPose(BufferedImage sprite, Point anchor, boolean right, boolean mirror) {
        double left() { return right ? (double) anchor.x - sprite.getWidth() : -(double) anchor.x; }
        double top() { return -(double) anchor.y; }
    }

    private record PreviewLayout(double x, double y, double scale) {}

    static final class Viewport {
        private double scale;
        private double panX;
        private double panY;
        private boolean facingRight;
        private boolean halfSpeed;
        private boolean onionSkin;

        Viewport(EditorSession.Preview state) {
            scale = Math.max(0, state.scale());
            panX = state.panX();
            panY = state.panY();
            facingRight = state.right();
            halfSpeed = state.halfSpeed();
            onionSkin = state.onionSkin();
        }

        EditorSession.Preview session(int clip, int frame, boolean playing) {
            return new EditorSession.Preview(clip, frame, playing, scale, panX, panY,
                    facingRight, halfSpeed, onionSkin);
        }
    }

    private record AnchorDrag(PreviewLayout layout, Point press, Point start, Point value, boolean right) {
        AnchorDrag moved(Point cursor) {
            double dx = ((double) cursor.x - press.x) / layout.scale();
            double dy = ((double) cursor.y - press.y) / layout.scale();
            Point next = new Point(coordinate(start.x + (right ? -dx : dx)), coordinate(start.y + dy));
            return new AnchorDrag(layout, press, start, next, right);
        }

        double markerX() { return layout.x() + (right ? -1 : 1) * ((double) value.x - start.x) * layout.scale(); }
        double markerY() { return layout.y() + ((double) value.y - start.y) * layout.scale(); }

        private static int coordinate(double value) {
            return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(value)));
        }
    }

    private final PackDocument pack;
    private final MascotEditor owner;
    private final Runnable changed;
    private final JComboBox<Clip> clips = new JComboBox<>();
    private final DefaultListModel<String> sprites = new DefaultListModel<>();
    private final JList<String> library = new JList<>(sprites);
    private List<Element> poses = List.of();
    private final Frames frames = new Frames();
    private final JTable timeline = new JTable(frames);
    private PreviewPose previewPose;
    private PreviewPose previousGhost;
    private PreviewPose nextGhost;
    private AnchorDrag anchorDrag;
    private final Rectangle2D.Double previewBounds = new Rectangle2D.Double();
    private final JLabel preview = new JLabel("No frames", SwingConstants.CENTER) {
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (previewPose != null)
                paintPreview(graphics);
            if (isFocusOwner()) {
                graphics.setColor(UIManager.getColor("focus"));
                graphics.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
            }
        }
    };
    private final JSlider scrubber = new JSlider(1, 1, 1);
    private final JLabel frameCount = new JLabel("0 of 0", SwingConstants.RIGHT);
    private final JLabel zoomValue = new JLabel("Fit", SwingConstants.CENTER);
    private final JSplitPane frameDock;
    private Point panStart;
    private final Viewport viewport;
    private final JLabel clipInfo = new JLabel(" ");
    private final JButton openSource;
    private final JButton detachTemplate;
    private final Map<String, BufferedImage> images = new LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> oldest) {
            return size() > 128;
        }
    };
    private final Map<String, Icon> thumbnails = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Icon> oldest) {
            return size() > 256;
        }
    };
    private final Timer player = new Timer(TICK_MILLIS, event -> tick());
    private final JButton play = MascotEditor.button("", this::togglePlayback);
    private final JButton back = MascotEditor.button("", () -> stepFrame(-1));
    private final JButton next = MascotEditor.button("", () -> stepFrame(1));
    private Element action;
    private int frame;
    private int elapsed;
    private boolean playing = true;
    private boolean timelineSpaceHeld;

    AnimationEditor(PackDocument pack, MascotEditor owner, Runnable changed,
                    BiConsumer<Element, Element> navigateToSource) throws IOException {
        super(new BorderLayout(6, 6));
        this.pack = pack;
        this.owner = owner;
        this.changed = changed;
        viewport = owner.previewViewport();
        var controls = new JPanel(new BorderLayout(6, 0));
        controls.add(clips);
        var editClips = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 0));
        editClips.add(MascotEditor.button("New animation", this::addClip));
        detachTemplate = MascotEditor.button("Make frames editable", this::detachTemplate);
        editClips.add(detachTemplate);
        controls.add(editClips, BorderLayout.EAST);
        JPanel zoomTools = new JPanel(new FlowLayout(FlowLayout.TRAILING, 5, 4));
        JButton zoomOut = MascotEditor.button("", () -> zoomBy(1 / 1.25));
        JButton zoomIn = MascotEditor.button("", () -> zoomBy(1.25));
        TransportIcon.set(zoomOut, TransportIcon.ZOOM_OUT, "Zoom out", "Zoom out");
        TransportIcon.set(zoomIn, TransportIcon.ZOOM_IN, "Zoom in", "Zoom in");
        zoomOut.setPreferredSize(new Dimension(35, 30));
        zoomIn.setPreferredSize(new Dimension(35, 30));
        zoomValue.setPreferredSize(new Dimension(53, 30));
        zoomValue.setToolTipText("Scale relative to the original sprite pixels");
        zoomTools.add(zoomOut);
        zoomTools.add(zoomValue);
        zoomTools.add(zoomIn);
        JButton fit = MascotEditor.button("Fit", this::fitPreview);
        fit.setToolTipText("Fit the whole animation in the preview");
        zoomTools.add(fit);
        JPanel previewHeader = new JPanel(new BorderLayout());
        previewHeader.add(controls, BorderLayout.NORTH);
        previewHeader.add(zoomTools, BorderLayout.SOUTH);
        clips.getAccessibleContext().setAccessibleName("Animation");
        clips.addActionListener(event -> {
            commit();
            refreshPreview();
        });

        timeline.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        timeline.setRowHeight(44);
        timeline.setFillsViewportHeight(true);
        timeline.setSurrendersFocusOnKeystroke(true);
        installPlaybackKeys(timeline);
        timeline.putClientProperty("terminateEditOnFocusLost", true);
        timeline.getColumnModel().getColumn(0).setPreferredWidth(49);
        timeline.getColumnModel().getColumn(0).setMaxWidth(58);
        timeline.getColumnModel().getColumn(1).setPreferredWidth(134);
        timeline.getColumnModel().getColumn(2).setPreferredWidth(48);
        timeline.getColumnModel().getColumn(3).setPreferredWidth(63);
        timeline.getColumnModel().getColumn(4).setPreferredWidth(74);
        timeline.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                setIcon(value instanceof Icon icon ? icon : null);
                setText("");
                setHorizontalAlignment(CENTER);
            }
        });
        timeline.setDragEnabled(true);
        timeline.setDropMode(DropMode.INSERT_ROWS);
        timeline.setTransferHandler(new FrameTransfer());
        timeline.getSelectionModel().addListSelectionListener(event -> {
            int row = timeline.getSelectedRow();
            if (!event.getValueIsAdjusting() && row >= 0 && row != frame) {
                playing = false;
                updatePlayback();
                showFrame(row);
            }
        });
        var editFrames = new JPanel(new GridLayout(2, 2, 4, 4));
        editFrames.add(MascotEditor.button("Add selected sprite", () -> insertSprite(library.getSelectedValue(), poses.size())));
        JButton remove = MascotEditor.button("Remove frame", this::removeFrame);
        remove.setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport support) {
                return support.isDrop() && support.isDataFlavorSupported(DataFlavor.stringFlavor)
                        && editable() && timeline.getSelectedRow() >= 0;
            }
            @Override public boolean importData(TransferSupport support) {
                if (!canImport(support))
                    return false;
                try {
                    String data = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                    if (!data.equals("frame:" + timeline.getSelectedRow()))
                        return false;
                    removeFrame();
                    return true;
                } catch (Exception error) {
                    owner.error(error);
                    return false;
                }
            }
        });
        editFrames.add(remove);
        editFrames.add(MascotEditor.button("Move up", () -> shift(-1)));
        editFrames.add(MascotEditor.button("Move down", () -> shift(1)));
        JPanel strip = new JPanel(new BorderLayout(0, 5));
        openSource = MascotEditor.button("Open source action", () -> {
            Clip current = clip();
            if (current != null && current.sourceAction() != action) {
                commit();
                navigateToSource.accept(current.sourceAction(), current.element());
            }
        });
        JPanel frameHeader = new JPanel(new BorderLayout(6, 0));
        frameHeader.add(clipInfo);
        frameHeader.add(openSource, BorderLayout.EAST);
        strip.add(frameHeader, BorderLayout.NORTH);
        strip.add(new JScrollPane(timeline));
        strip.add(editFrames, BorderLayout.SOUTH);

        preview.setOpaque(true);
        preview.setFocusable(true);
        preview.getAccessibleContext().setAccessibleName("Animation preview");
        preview.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { preview.repaint(); }
            @Override public void focusLost(FocusEvent event) { preview.repaint(); }
        });
        installPlaybackKeys(preview);

        preview.setMinimumSize(new Dimension(200, 165));
        preview.setToolTipText("Space plays or pauses. Arrow keys step while paused. Scroll to zoom or drag to pan.");
        preview.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { updateZoomValue(); }
        });
        MouseAdapter anchorMouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent event) {
                int cursor = canGrabAnchor(event.getPoint()) ? Cursor.CROSSHAIR_CURSOR : Cursor.HAND_CURSOR;
                preview.setCursor(previewPose == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(cursor));
            }

            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) || SwingUtilities.isMiddleMouseButton(event))
                    preview.requestFocusInWindow();
                if (SwingUtilities.isLeftMouseButton(event) && canGrabAnchor(event.getPoint())) {
                    beginAnchorDrag(event.getPoint());
                } else if ((SwingUtilities.isLeftMouseButton(event) || SwingUtilities.isMiddleMouseButton(event))
                        && previewPose != null) {
                    panStart = event.getPoint();
                    preview.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
            }

            @Override public void mouseDragged(MouseEvent event) {
                if (anchorDrag != null) {
                    anchorDrag = anchorDrag.moved(event.getPoint());
                    preview.repaint();
                } else if (panStart != null) {
                    viewport.panX += event.getX() - panStart.x;
                    viewport.panY += event.getY() - panStart.y;
                    panStart = event.getPoint();
                    preview.repaint();
                }
            }

            @Override public void mouseReleased(MouseEvent event) {
                finishAnchorDrag(event.getPoint());
                panStart = null;
                mouseMoved(event);
            }

            @Override public void mouseWheelMoved(java.awt.event.MouseWheelEvent event) {
                zoomAt(Math.pow(1.2, -event.getPreciseWheelRotation()), event.getPoint());
            }
        };
        preview.addMouseListener(anchorMouse);
        preview.addMouseMotionListener(anchorMouse);
        preview.addMouseWheelListener(anchorMouse);
        TransportIcon.set(back, TransportIcon.BACK, "Previous frame", "Previous frame while paused (Left or Up)");
        TransportIcon.set(next, TransportIcon.NEXT, "Next frame", "Next frame while paused (Right or Down)");
        TransportIcon.set(play, TransportIcon.PAUSE, "Pause", "Pause preview (Space)");
        JToggleButton halfSpeed = new JToggleButton();
        TransportIcon.set(halfSpeed, TransportIcon.HALF_SPEED, "Half speed", "Half speed");
        var focusPreview = new MouseAdapter() {
            @Override public void mouseReleased(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) && event.getComponent().isEnabled()
                        && event.getComponent().contains(event.getPoint()))
                    preview.requestFocusInWindow();
            }
        };
        for (AbstractButton control : List.of(back, play, next, halfSpeed)) {
            control.setPreferredSize(new Dimension(35, 30));
            control.addMouseListener(focusPreview);
        }
        halfSpeed.setSelected(viewport.halfSpeed);
        updateSpeed();
        halfSpeed.addActionListener(event -> {
            viewport.halfSpeed = halfSpeed.isSelected();
            updateSpeed();
        });
        JCheckBox right = new JCheckBox("Face right", viewport.facingRight);
        right.setOpaque(false);
        right.addActionListener(event -> {
            anchorDrag = null;
            viewport.facingRight = right.isSelected();
            measurePreview();
            drawFrame();
        });
        JToggleButton onion = new JToggleButton("Onion skin", viewport.onionSkin);
        onion.setToolTipText("Show the previous and next frames behind the current frame");
        onion.addActionListener(event -> {
            viewport.onionSkin = onion.isSelected();
            drawFrame();
        });
        scrubber.getAccessibleContext().setAccessibleName("Preview frame");
        scrubber.setToolTipText("Drag while paused to jump to a frame");
        scrubber.addChangeListener(event -> {
            int index = scrubber.getValue() - 1;
            if (scrubber.isEnabled() && index != frame)
                seekFrame(index);
        });
        JPanel scrubControls = new JPanel(new BorderLayout(4, 0));
        scrubControls.setBorder(BorderFactory.createEmptyBorder(0, 3, 3, 4));
        scrubControls.add(scrubber);
        scrubControls.add(frameCount, BorderLayout.EAST);

        JPanel transport = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 0));
        transport.add(back);
        transport.add(play);
        transport.add(next);
        transport.add(halfSpeed);
        transport.add(right);
        transport.add(onion);
        JPanel playback = new JPanel(new BorderLayout());
        playback.add(scrubControls, BorderLayout.NORTH);
        playback.add(transport, BorderLayout.SOUTH);
        JPanel monitor = new JPanel(new BorderLayout(0, 5));
        monitor.add(previewHeader, BorderLayout.NORTH);
        monitor.add(preview);
        monitor.add(playback, BorderLayout.SOUTH);

        library.setFixedCellHeight(40);
        library.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        library.setCellRenderer((list, path, index, selected, focused) -> {
            JLabel label = (JLabel) new DefaultListCellRenderer().getListCellRendererComponent(
                    list, path.substring(1), index, selected, focused);
            if (label.getIcon() == null)
                label.setIcon(thumbnail(path));
            return label;
        });
        library.setDragEnabled(true);
        library.setTransferHandler(new TransferHandler() {
            @Override public int getSourceActions(JComponent component) { return COPY; }
            @Override protected StringSelection createTransferable(JComponent component) {
                String path = library.getSelectedValue();
                return path == null ? null : new StringSelection("sprite:" + path);
            }
        });
        loadSprites();
        JPanel assets = new JPanel(new BorderLayout(0, 5));
        assets.add(new JLabel("Sprites"), BorderLayout.NORTH);
        assets.add(new JScrollPane(library));
        assets.add(MascotEditor.button("Import PNG\u2026", this::importSprites), BorderLayout.SOUTH);
        strip.setMinimumSize(new Dimension(260, 143));
        assets.setMinimumSize(new Dimension(260, 93));
        frameDock = owner.workspaceLayout().trailingSplit(JSplitPane.VERTICAL_SPLIT, strip, assets,
                "spritesHeight", 185);
        frameDock.setMinimumSize(new Dimension(278, 0));
        add(monitor);
        refreshTheme();
    }

    private void installPlaybackKeys(JComponent component) {
        InputMap keys = component.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap actions = component.getActionMap();
        for (int key : new int[]{KeyEvent.VK_LEFT, KeyEvent.VK_UP})
            keys.put(KeyStroke.getKeyStroke(key, 0), "preview-previous");
        for (int key : new int[]{KeyEvent.VK_RIGHT, KeyEvent.VK_DOWN})
            keys.put(KeyStroke.getKeyStroke(key, 0), "preview-next");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0, component != timeline), "preview-toggle");
        actions.put("preview-previous", playbackAction(component, () -> stepFrame(-1)));
        actions.put("preview-next", playbackAction(component, () -> stepFrame(1)));
        actions.put("preview-toggle", playbackAction(component,
                component == timeline ? this::toggleFromTimeline : this::togglePlayback));
        if (component == timeline) {
            // Do not let the typed event start a cell edit after toggling playback.
            keys.put(KeyStroke.getKeyStroke(' '), "preview-space-typed");
            actions.put("preview-space-typed", playbackAction(component, () -> {}));
            timeline.addKeyListener(new KeyAdapter() {
                @Override public void keyReleased(KeyEvent event) {
                    if (event.getKeyCode() == KeyEvent.VK_SPACE)
                        timelineSpaceHeld = false;
                }
            });
            timeline.addFocusListener(new FocusAdapter() {
                @Override public void focusLost(FocusEvent event) { timelineSpaceHeld = false; }
            });

            // Single-line cell editors do not bind Up or Down. Without this override
            // JTable would move the selection and end the edit via its ancestor bindings.
            InputMap editingKeys = timeline.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            for (int key : new int[]{KeyEvent.VK_UP, KeyEvent.VK_DOWN})
                editingKeys.put(KeyStroke.getKeyStroke(key, 0), "preview-keep-cell");
            actions.put("preview-keep-cell", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent event) {}
            });
        }
    }

    private Action playbackAction(JComponent component, Runnable command) {
        return new AbstractAction() {
            @Override public boolean isEnabled() {
                return component != timeline || !timeline.isEditing();
            }

            @Override public void actionPerformed(ActionEvent event) {
                command.run();
            }
        };
    }

    JComponent frameDock() {
        return frameDock;
    }

    void refreshTheme() {
        preview.setBackground(UIManager.getColor("TextField.background"));
        preview.setForeground(UIManager.getColor("Label.foreground"));
        drawFrame();
    }

    void showAction(Element entry) {
        commit();
        action = entry;
        clips.removeAllItems();
        if (entry != null) {
            Map<String, Element> actionsByName = new LinkedHashMap<>();
            for (Element definition : pack.entries())
                actionsByName.put(pack.get(definition, "Name"), definition);
            collectClips(entry, "", new HashSet<>(), entry, null, actionsByName);
        }
        refreshPreview();
    }

    private void collectClips(Element node, String label, Set<Element> route, Element sourceAction,
                              Element reference, Map<String, Element> actionsByName) {
        if (route.size() >= 64 || clips.getItemCount() >= 500 || !route.add(node))
            return;
        for (Element child : PackDocument.children(node)) {
            if (pack.is(child, "Animation")) {
                String condition = pack.get(child, "Condition");
                String template = pack.get(child, "Template");
                clips.addItem(new Clip(child, label + "Animation " + (clips.getItemCount() + 1)
                        + (template.isEmpty() ? "" : "  \u00b7  " + template)
                        + (condition.isEmpty() ? "" : "  \u00b7  " + condition), sourceAction, reference));
            } else if (pack.is(child, "Action")) {
                collectClips(child, label + pack.get(child, "Name") + " / ", route, sourceAction, null, actionsByName);
            } else if (pack.is(child, "ActionReference")) {
                String name = pack.get(child, "Name");
                Element definition = actionsByName.get(name);
                if (definition != null)
                    collectClips(definition, label + name + " / ", route, definition, child, actionsByName);
            }
        }
        route.remove(node);
    }

    private Clip clip() { return (Clip) clips.getSelectedItem(); }

    private Element template(Clip clip) {
        if (clip == null)
            return null;
        String name = pack.get(clip.element(), "Template");
        if (name.isEmpty())
            return null;
        return pack.children(pack.list(), "AnimationTemplate").stream()
                .filter(node -> name.equals(pack.get(node, "Name"))).findFirst().orElse(null);
    }

    private boolean editable() {
        Clip clip = clip();
        return clip != null && template(clip) == null;
    }

    void refreshPreview() {
        anchorDrag = null;
        if (timeline.isEditing()) {
            drawFrame();
            return;
        }
        Clip clip = clip();
        panStart = null;
        Element template = template(clip);
        poses = clip == null ? List.of() : pack.children(template == null ? clip.element() : template, "Pose");
        boolean shared = clip != null && clip.sourceAction() != action;
        openSource.setVisible(shared);
        openSource.setToolTipText(shared ? pack.get(clip.sourceAction(), "Name") : null);
        detachTemplate.setVisible(template != null);
        detachTemplate.setToolTipText(shared
                ? "Copy template frames into the source animation. Edits affect every reference."
                : "Copy template frames into this animation to edit them individually.");
        clipInfo.setText(template != null ? "Template frames" : shared ? "Shared frames" : "Frames");
        clipInfo.setToolTipText(clip == null ? "Choose or create an animation"
                : shared ? "Edits affect every action that uses these frames"
                : "Drag frames to reorder them or drop a sprite to add a frame");
        frames.fireTableDataChanged();
        measurePreview();
        showFrame(0);
        updatePlayback();
    }

    private void addClip() {
        if (action == null)
            return;
        Element target = pack.append(action, "Animation");
        changed.run();
        showAction(action);
        selectClip(target);
    }

    void selectClip(Element target) {
        for (int index = 0; index < clips.getItemCount(); index++) {
            if (clips.getItemAt(index).element() == target) {
                clips.setSelectedIndex(index);
                return;
            }
        }
    }

    private void detachTemplate() {
        Clip clip = clip();
        Element template = template(clip);
        if (template == null)
            return;
        // The loader ignores inline poses while a template resolves. Replace those poses
        // with the effective template frames and retain the clip's other child nodes.
        for (Element ignored : pack.children(clip.element(), "Pose"))
            clip.element().removeChild(ignored);
        for (Element pose : pack.children(template, "Pose")) {
            Element copy = (Element) pose.cloneNode(true);
            for (String key : List.of("Duration", "Velocity", "ImageAnchor")) {
                if (clip.element().hasAttribute(pack.alias(key)))
                    pack.set(copy, key, pack.get(clip.element(), key));
            }
            clip.element().appendChild(copy);
        }
        clip.element().removeAttribute(pack.alias("Template"));
        changed.run();
        showAction(action);
        selectClip(clip.element());
    }

    private String effective(Element pose, String key) {
        Clip clip = clip();
        if (template(clip) != null && clip.element().hasAttribute(pack.alias(key)))
            return pack.get(clip.element(), key);
        return pack.get(pose, key);
    }

    private boolean insertSprite(String path, int index) {
        if (path == null || !editable() || !sprites.contains(path))
            return false;
        BufferedImage sprite = image(path);
        if (sprite == null)
            return false;
        commit();
        Element parent = clip().element();
        Element pose = pack.xml.createElement(pack.alias("Pose"));
        pack.set(pose, "Image", path);
        pack.set(pose, "ImageAnchor", sprite.getWidth() / 2 + "," + sprite.getHeight());
        pack.set(pose, "Velocity", "0,0");
        pack.set(pose, "Duration", "6");
        parent.insertBefore(pose, index < poses.size() ? poses.get(index) : null);
        finishFrameEdit(index);
        return true;
    }

    private void removeFrame() {
        int index = timeline.getSelectedRow();
        if (!editable() || index < 0)
            return;
        commit();
        clip().element().removeChild(poses.get(index));
        finishFrameEdit(Math.min(index, poses.size() - 2));
    }

    private void shift(int direction) {
        int row = timeline.getSelectedRow();
        if (row >= 0 && row + direction >= 0 && row + direction < poses.size())
            moveFrame(row, direction < 0 ? row - 1 : row + 2);
    }

    private boolean moveFrame(int from, int insertion) {
        if (!editable() || from < 0 || from >= poses.size() || insertion < 0 || insertion > poses.size())
            return false;
        if (insertion == from || insertion == from + 1)
            return true;
        commit();
        Element moving = poses.get(from);
        moving.getParentNode().insertBefore(moving, insertion == poses.size() ? null : poses.get(insertion));
        finishFrameEdit(insertion > from ? insertion - 1 : insertion);
        return true;
    }

    private void finishFrameEdit(int row) {
        changed.run();
        refreshPreview();
        if (row >= 0 && row < poses.size()) {
            timeline.setRowSelectionInterval(row, row);
            timeline.scrollRectToVisible(timeline.getCellRect(row, 0, true));
        }
    }

    private class FrameTransfer extends TransferHandler {
        @Override public int getSourceActions(JComponent component) { return COPY; }
        @Override protected StringSelection createTransferable(JComponent component) {
            int row = timeline.getSelectedRow();
            return editable() && row >= 0 ? new StringSelection("frame:" + row) : null;
        }
        @Override public boolean canImport(TransferSupport support) {
            return support.isDrop() && editable() && support.isDataFlavorSupported(DataFlavor.stringFlavor);
        }
        @Override public boolean importData(TransferSupport support) {
            if (!canImport(support))
                return false;
            try {
                String data = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                int index = ((JTable.DropLocation) support.getDropLocation()).getRow();
                if (data.startsWith("sprite:"))
                    return insertSprite(data.substring(7), index);
                return data.startsWith("frame:") && moveFrame(Integer.parseInt(data.substring(6)), index);
            } catch (Exception error) {
                owner.error(error);
                return false;
            }
        }
    }

    private class Frames extends AbstractTableModel {
        private final String[] columns = {"", "Sprite", "Ticks", "Anchor", "Velocity"};
        private final String[] keys = {"", "Image", "Duration", "ImageAnchor", "Velocity"};

        @Override public int getRowCount() { return poses.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public boolean isCellEditable(int row, int column) { return column > 0 && editable(); }
        @Override public Object getValueAt(int row, int column) {
            Element pose = poses.get(row);
            return column == 0 ? thumbnail(pack.get(pose, "Image")) : effective(pose, keys[column]);
        }
        @Override public void setValueAt(Object value, int row, int column) {
            if (column == 2) {
                try {
                    Integer.parseInt(value.toString());
                } catch (NumberFormatException error) {
                    owner.status("Frame duration must be a whole number of ticks.");
                    return;
                }
            }
            pack.set(poses.get(row), keys[column], value.toString());
            fireTableRowsUpdated(row, row);
            changed.run();
            if (column == 1 || column == ANCHOR_COLUMN)
                measurePreview();
            drawFrame();
        }
    }

    private void loadSprites() throws IOException {
        sprites.clear();
        try (var paths = Files.walk(pack.pack)) {
            paths.filter(Files::isRegularFile).map(pack.pack::relativize)
                    .filter(path -> path.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png"))
                    .filter(path -> !Set.of("conf", "expressions", "custom").contains(path.getName(0).toString()))
                    .map(path -> "/" + path.toString().replace('\\', '/')).sorted().forEach(sprites::addElement);
        }
    }

    private void importSprites() {
        var chooser = MascotEditor.pngChooser("Import sprites into " + pack.pack.getFileName());
        chooser.setMultiSelectionEnabled(true);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION)
            return;
        String imported = null;
        try {
            for (var file : chooser.getSelectedFiles()) {
                if (ImageIO.read(file) == null)
                    throw new IOException("Could not read " + file.getName());
                Files.copy(file.toPath(), pack.pack.resolve(file.getName()));
                imported = "/" + file.getName();
                images.remove(imported);
                thumbnails.remove(imported);
            }
        } catch (Exception error) {
            owner.error(error);
        }
        try {
            loadSprites();
            library.setSelectedValue(imported, true);
        } catch (IOException error) {
            owner.error(error);
        }
    }

    private BufferedImage image(String path) {
        if (path.isBlank())
            return null;
        return images.computeIfAbsent(path, key -> {
            try {
                Path resolved = pack.pack.resolve(key.replaceFirst("^[/\\\\]+", "")).normalize();
                if (!resolved.startsWith(pack.pack) || !Files.isRegularFile(resolved))
                    return null;
                BufferedImage sprite = ImageIO.read(resolved.toFile());
                if (sprite == null || !sprite.getColorModel().hasAlpha() || sprite.isAlphaPremultiplied())
                    return sprite;
                // Resample premultiplied pixels so transparent colors cannot fringe the silhouette.
                BufferedImage premultiplied = new BufferedImage(sprite.getWidth(), sprite.getHeight(),
                        BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D canvas = premultiplied.createGraphics();
                try {
                    canvas.setComposite(AlphaComposite.Src);
                    canvas.drawImage(sprite, 0, 0, null);
                } finally {
                    canvas.dispose();
                }
                return premultiplied;
            } catch (IOException | IllegalArgumentException error) {
                return null;
            }
        });
    }

    private Icon thumbnail(String path) {
        return thumbnails.computeIfAbsent(path, this::createThumbnail);
    }

    private Icon createThumbnail(String path) {
        BufferedImage sprite = image(path);
        if (sprite == null)
            return null;
        double scale = Math.min(36.0 / sprite.getWidth(), 36.0 / sprite.getHeight());
        return new ImageIcon(sprite.getScaledInstance(Math.max(1, (int) (sprite.getWidth() * scale)),
                Math.max(1, (int) (sprite.getHeight() * scale)), Image.SCALE_FAST));
    }

    private void toggleFromTimeline() {
        if (!timelineSpaceHeld) {
            timelineSpaceHeld = true;
            togglePlayback();
        }
    }

    private void togglePlayback() {
        if (poses.size() < 2)
            return;
        if (anchorDrag != null) {
            anchorDrag = null;
            preview.repaint();
        }
        playing = !playing;
        updatePlayback();
    }

    private void updateSpeed() {
        int delay = (viewport.halfSpeed ? 2 : 1) * TICK_MILLIS;
        player.setDelay(delay);
        player.setInitialDelay(delay);
        if (player.isRunning())
            player.restart();
    }

    private void updatePlayback() {
        boolean canAnimate = poses.size() > 1;
        TransportIcon.set(play, playing ? TransportIcon.PAUSE : TransportIcon.PLAY,
                playing ? "Pause" : "Play", playing ? "Pause preview (Space)" : "Play preview (Space)");
        play.setEnabled(canAnimate);
        back.setEnabled(canAnimate && !playing);
        next.setEnabled(canAnimate && !playing);
        scrubber.setEnabled(canAnimate && !playing);
        if (playing && canAnimate)
            player.start();
        else
            player.stop();
    }

    private void stepFrame(int direction) {
        if (playing || poses.size() < 2)
            return;
        seekFrame(Math.floorMod(frame + direction, poses.size()));
    }

    private void seekFrame(int index) {
        showFrame(index);
        timeline.setRowSelectionInterval(index, index);
        timeline.scrollRectToVisible(timeline.getCellRect(index, 0, true));
    }

    private void showFrame(int index) {
        anchorDrag = null;
        frame = index;
        elapsed = 0;
        int count = poses.size();
        scrubber.getModel().setRangeProperties(index + 1, 0, 1, Math.max(1, count),
                scrubber.getValueIsAdjusting());
        frameCount.setText((count == 0 ? 0 : index + 1) + " of " + count);
        drawFrame();
    }

    private void tick() {
        if (!playing || !isShowing() || poses.size() < 2)
            return;
        int ticks = number(effective(poses.get(frame), "Duration"), 6);
        if (++elapsed >= Math.max(1, ticks))
            showFrame((frame + 1) % poses.size());
    }

    private static int number(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            return fallback;
        }
    }

    private PreviewPose previewPose(Element pose) {
        BufferedImage right = viewport.facingRight ? image(pack.get(pose, "ImageRight")) : null;
        BufferedImage sprite = right == null ? image(pack.get(pose, "Image")) : right;
        if (sprite == null)
            return null;
        String[] anchor = effective(pose, "ImageAnchor").split(",", -1);
        int x = anchor.length == 2 ? number(anchor[0], sprite.getWidth() / 2) : sprite.getWidth() / 2;
        int y = anchor.length == 2 ? number(anchor[1], sprite.getHeight()) : sprite.getHeight();
        return new PreviewPose(sprite, new Point(x, y), viewport.facingRight, viewport.facingRight && right == null);
    }

    private void measurePreview() {
        // Include every frame and the anchor so the preview keeps a stable scale and origin.
        previewBounds.setRect(0, 0, 0, 0);
        for (Element pose : poses) {
            PreviewPose image = previewPose(pose);
            if (image == null)
                continue;
            previewBounds.add(image.left(), image.top());
            previewBounds.add(image.left() + image.sprite().getWidth(), image.top() + image.sprite().getHeight());
        }
    }

    private void drawFrame() {
        previewPose = frame < poses.size() ? previewPose(poses.get(frame)) : null;
        boolean showGhosts = viewport.onionSkin && previewPose != null;
        previousGhost = showGhosts && frame > 0 ? previewPose(poses.get(frame - 1)) : null;
        nextGhost = showGhosts && frame + 1 < poses.size() ? previewPose(poses.get(frame + 1)) : null;
        preview.setText(previewPose != null ? "" : poses.isEmpty() ? "No frames" : "Missing sprite");
        updateZoomValue();
        preview.repaint();
    }

    private String previewBorder() {
        Clip selected = clip();
        if (selected == null)
            return "";
        Element reference = selected.reference();
        if (reference != null && reference.hasAttribute(pack.alias("BorderType")))
            return pack.get(reference, "BorderType");
        return pack.get((Element) selected.element().getParentNode(), "BorderType");
    }

    private PreviewLayout previewLayout() {
        int width = preview.getWidth();
        int height = preview.getHeight();
        if (width <= PREVIEW_PADDING * 2 || height <= PREVIEW_PADDING * 2 || previewBounds.isEmpty())
            return null;
        if (viewport.scale == 0)
            fitViewport(width, height);
        return new PreviewLayout(width / 2.0 + viewport.panX,
                height / 2.0 + viewport.panY, viewport.scale);
    }

    private void fitViewport(int width, int height) {
        viewport.scale = Math.min((width - 2.0 * PREVIEW_PADDING) / previewBounds.width,
                (height - 2.0 * PREVIEW_PADDING) / previewBounds.height);
        viewport.panX = -previewBounds.getCenterX() * viewport.scale;
        viewport.panY = -previewBounds.getCenterY() * viewport.scale;
    }

    private void fitPreview() {
        if (previewLayout() == null)
            return;
        fitViewport(preview.getWidth(), preview.getHeight());
        panStart = null;
        updateZoomValue();
        preview.repaint();
    }

    private void updateZoomValue() {
        previewLayout();
        zoomValue.setText(viewport.scale == 0 ? "Fit" : Math.round(viewport.scale * 100) + "%");
    }

    private void zoomBy(double factor) {
        zoomAt(factor, new Point(preview.getWidth() / 2, preview.getHeight() / 2));
    }

    private void zoomAt(double factor, Point point) {
        PreviewLayout before = previewLayout();
        if (before == null || anchorDrag != null)
            return;
        double minimum = Math.min(0.001, before.scale());
        double maximum = Math.max(256, before.scale());
        viewport.scale = Math.max(minimum, Math.min(maximum, before.scale() * factor));
        double ratio = viewport.scale / before.scale();
        viewport.panX += (point.x - before.x()) * (1 - ratio);
        viewport.panY += (point.y - before.y()) * (1 - ratio);
        updateZoomValue();
        preview.repaint();
    }

    private boolean canGrabAnchor(Point point) {
        PreviewLayout layout = previewLayout();
        return previewPose != null && layout != null && editable()
                && point.distance(layout.x(), layout.y()) <= ANCHOR_HIT_RADIUS;
    }

    private void beginAnchorDrag(Point point) {
        if (!canGrabAnchor(point))
            return;
        commit();
        PreviewLayout layout = previewLayout();
        if (previewPose == null || layout == null)
            return;
        playing = false;
        updatePlayback();
        timeline.setRowSelectionInterval(frame, frame);
        Point anchor = previewPose.anchor();
        anchorDrag = new AnchorDrag(layout, point, anchor, anchor, previewPose.right());
    }

    private void finishAnchorDrag(Point point) {
        if (anchorDrag == null)
            return;
        AnchorDrag completed = anchorDrag.moved(point);
        anchorDrag = null;
        if (!completed.start().equals(completed.value())) {
            Point anchor = completed.value();
            frames.setValueAt(anchor.x + "," + anchor.y, frame, ANCHOR_COLUMN);
            timeline.scrollRectToVisible(timeline.getCellRect(frame, ANCHOR_COLUMN, true));
        }
        preview.repaint();
    }

    private void paintPreview(Graphics graphics) {
        PreviewLayout layout = anchorDrag == null ? previewLayout() : anchorDrag.layout();
        if (layout == null)
            return;
        double anchorX = anchorDrag == null ? layout.x() : anchorDrag.markerX();
        double anchorY = anchorDrag == null ? layout.y() : anchorDrag.markerY();
        double scale = layout.scale();
        Graphics2D canvas = (Graphics2D) graphics.create();
        try {
            String border = previewBorder();
            canvas.setColor(UIManager.getColor("Label.disabledForeground"));
            if (border.equals(pack.alias("Wall")))
                canvas.draw(new Line2D.Double(anchorX, 0, anchorX, preview.getHeight()));
            else if (border.equals(pack.alias("Floor")) || border.equals(pack.alias("Ceiling")))
                canvas.draw(new Line2D.Double(0, anchorY, preview.getWidth(), anchorY));

            canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale >= 3
                    ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (previousGhost != null || nextGhost != null) {
                Composite original = canvas.getComposite();
                canvas.setComposite(AlphaComposite.SrcOver.derive(0.25f));
                if (previousGhost != null)
                    paintSprite(canvas, previousGhost, anchorX, anchorY, scale);
                if (nextGhost != null)
                    paintSprite(canvas, nextGhost, anchorX, anchorY, scale);
                canvas.setComposite(original);
            }
            paintSprite(canvas, previewPose, layout.x(), layout.y(), scale);

            int x = (int) Math.round(anchorX);
            int y = (int) Math.round(anchorY);
            canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            canvas.setColor(preview.getBackground());
            canvas.fillOval(x - 5, y - 5, 11, 11);
            canvas.setColor(UIManager.getColor("Slider.foreground"));
            canvas.drawLine(x - 4, y, x + 4, y);
            canvas.drawLine(x, y - 4, x, y + 4);
        } finally {
            canvas.dispose();
        }
    }

    private static void paintSprite(Graphics2D canvas, PreviewPose pose, double x, double y, double scale) {
        var transform = new AffineTransform();
        transform.translate(x + scale * pose.left(), y + scale * pose.top());
        transform.scale(scale, scale);
        if (pose.mirror()) {
            transform.translate(pose.sprite().getWidth(), 0);
            transform.scale(-1, 1);
        }
        canvas.drawImage(pose.sprite(), transform, null);
    }

    EditorSession.Preview previewSession() {
        return viewport.session(clips.getSelectedIndex(), frame, playing);
    }

    void restorePreviewSession(EditorSession.Preview state) {
        if (clips.getItemCount() > 0 && state.clip() >= 0)
            clips.setSelectedIndex(Math.min(state.clip(), clips.getItemCount() - 1));
        if (!poses.isEmpty())
            seekFrame(Math.max(0, Math.min(state.frame(), poses.size() - 1)));
        playing = state.playing();
        updatePlayback();
    }

    void commit() {
        if (timeline.isEditing())
            timeline.getCellEditor().stopCellEditing();
    }

    void close() {
        player.stop();
    }
}

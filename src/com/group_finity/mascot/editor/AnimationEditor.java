package com.group_finity.mascot.editor;

import com.group_finity.mascot.KoaiboSliderUI;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.DragSource;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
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
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

final class AnimationEditor extends JPanel {
    private static final int TICK_MILLIS = 40;
    private static final int ANCHOR_COLUMN = 3;
    private static final int VELOCITY_COLUMN = 4;
    private static final int ANCHOR_HIT_RADIUS = 10;
    private static final int VELOCITY_HIT_RADIUS = 8;
    private static final double VELOCITY_PIXELS_PER_UNIT = 10;
    private static final double MAX_VELOCITY_ARROW_LENGTH = 140;
    private static final int VELOCITY_ARROW_PADDING = 5;
    private static final BasicStroke VELOCITY_ARROW_OUTLINE = new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final BasicStroke VELOCITY_ARROW_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final int PREVIEW_PADDING = 12;
    private static final int ZOOM_STEPS_PER_OCTAVE = 20;
    private static final double MIN_ZOOM = 0.001;
    private static final double MAX_ZOOM = 256;

    private record Clip(Element element, String label, Element sourceAction, Element reference) {
        @Override public String toString() { return label; }
    }

    private static final class PreviewTab {
        private JLabel title;
        private JButton picker;
        private Element action;
        private String actionName = "";
        private Element animation;
        private Element reference;
        private int clip = -1;
        private int frame;
        private boolean facingRight;
    }

    record FramePosition(int tab, int frame) {
        static FramePosition atSequenceIndex(int index, int[] offsets) {
            for (int tab = 0; index >= 0 && tab + 1 < offsets.length; tab++) {
                if (index < offsets[tab + 1])
                    return new FramePosition(tab, index - offsets[tab]);
            }
            return new FramePosition(-1, -1);
        }

        FramePosition advance(int direction, int tabCount, IntUnaryOperator frameCount) {
            int adjacent = frame + direction;
            if (frame >= 0 && adjacent >= 0 && adjacent < frameCount.applyAsInt(tab))
                return new FramePosition(tab, adjacent);
            for (int offset = 1; offset <= tabCount; offset++) {
                int candidate = Math.floorMod(tab + offset * direction, tabCount);
                int count = frameCount.applyAsInt(candidate);
                if (count > 0)
                    return new FramePosition(candidate, direction > 0 ? 0 : count - 1);
            }
            return this;
        }
    }

    private record PreviewPose(BufferedImage sprite, Point anchor, boolean right, boolean mirror) {
        double left() { return right ? (double) anchor.x - sprite.getWidth() : -(double) anchor.x; }
        double top() { return -(double) anchor.y; }
    }

    private record PreviewLayout(double x, double y, double scale) {}
    private record GhostImage(BufferedImage source, Color color) {}

    static final class Viewport {
        private double scale;
        private double panX;
        private double panY;
        private boolean facingRight;
        private boolean halfSpeed;
        private boolean onionSkin;
        private boolean colorOnion;
        private EditorSession.OnionPalette onionPalette;
        private int ghostOpacity;
        private int workingOpacity;

        Viewport(EditorSession.Preview state) {
            restore(state);
        }

        void restore(EditorSession.Preview state) {
            scale = Math.max(0, state.scale());
            panX = state.panX();
            panY = state.panY();
            facingRight = state.right();
            halfSpeed = state.halfSpeed();
            onionSkin = state.onionSkin().enabled();
            colorOnion = state.onionSkin().colored();
            onionPalette = state.onionSkin().palette();
            ghostOpacity = state.onionSkin().ghostOpacity();
            workingOpacity = state.onionSkin().workingOpacity();
        }

        EditorSession.Preview session(int clip, int frame, boolean playing) {
            return session(clip, frame, playing, List.of(), 0);
        }

        EditorSession.Preview session(int clip, int frame, boolean playing, List<EditorSession.AnimationTab> tabs,
                                      int activeTab) {
            return new EditorSession.Preview(clip, frame, playing, scale, panX, panY, facingRight, halfSpeed,
                    new EditorSession.OnionSkin(onionSkin, colorOnion, onionPalette, ghostOpacity, workingOpacity),
                    tabs, activeTab);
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

    record FrameVelocity(int x, int y) {
        static FrameVelocity parse(String value) {
            String[] parts = value.split(",", -1);
            if (parts.length != 2)
                return null;
            try {
                return new FrameVelocity(Integer.parseInt(parts[0].strip()), Integer.parseInt(parts[1].strip()));
            } catch (NumberFormatException invalid) {
                return null;
            }
        }

        double screenX(boolean right) {
            return right ? -(double) x : x;
        }

        double magnitude() {
            return Math.hypot(x, y);
        }

        FrameVelocity offset(double screenDx, double screenDy, boolean right) {
            return new FrameVelocity(AnchorDrag.coordinate(x + (right ? -screenDx : screenDx)),
                    AnchorDrag.coordinate(y + screenDy));
        }

        Point2D.Double tip(double anchorX, double anchorY, int width, int height,
                           double pixelsPerUnit, boolean right) {
            double magnitude = magnitude();
            if (magnitude == 0 || anchorX < 0 || anchorX >= width || anchorY < 0 || anchorY >= height)
                return null;
            double dx = screenX(right);
            double dy = y;
            double scale = Math.min(pixelsPerUnit, MAX_VELOCITY_ARROW_LENGTH / magnitude);
            scale = Math.min(scale, visibleScale(anchorX, dx, width));
            scale = Math.min(scale, visibleScale(anchorY, dy, height));
            if (scale * magnitude < VELOCITY_ARROW_PADDING)
                return null;
            return new Point2D.Double(anchorX + dx * scale, anchorY + dy * scale);
        }

        private static double visibleScale(double anchor, double component, int size) {
            if (component == 0)
                return Double.POSITIVE_INFINITY;
            double edge = component > 0 ? size - VELOCITY_ARROW_PADDING : VELOCITY_ARROW_PADDING;
            return (edge - anchor) / component;
        }

        String xmlValue() { return x + "," + y; }
    }

    private record VelocityDrag(PreviewLayout layout, Point press, FrameVelocity start, FrameVelocity value,
                                double pixelsPerUnit, boolean right) {
        VelocityDrag moved(Point cursor) {
            double dx = ((double) cursor.x - press.x) / pixelsPerUnit;
            double dy = ((double) cursor.y - press.y) / pixelsPerUnit;
            return new VelocityDrag(layout, press, start, start.offset(dx, dy, right), pixelsPerUnit, right);
        }
    }

    private final PackDocument pack;
    private final MascotEditor owner;
    private final EditHistory history;
    private record TabSlide(double from, int to, long started) {
        private static final long DURATION = 160_000_000;

        boolean finished(long now) { return now - started >= DURATION; }

        double x(long now) {
            double remaining = 1 - Math.min(1, (now - started) / (double) DURATION);
            return to + (from - to) * remaining * remaining * remaining;
        }
    }

    private record TabArtwork(BufferedImage image, int insetX, int insetY) {}

    private final Map<Component, TabSlide> tabSlides = new LinkedHashMap<>();
    private final Map<Component, TabArtwork> tabArtwork = new LinkedHashMap<>();
    private PreviewTab draggedTab;
    private Component settlingTab;
    private double tabGrabOffset;
    private double draggedTabX;
    private final JTabbedPane animationTabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT) {
        @Override protected boolean isPaintingOrigin() { return !tabArtwork.isEmpty(); }

        @Override protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            paintTabMotion(graphics);
        }
    };
    private final Timer tabMotionTimer = new Timer(16, event -> {
        long now = System.nanoTime();
        tabSlides.values().removeIf(slide -> slide.finished(now));
        if (!tabSlides.containsKey(settlingTab))
            settlingTab = null;
        if (tabSlides.isEmpty()) {
            ((Timer) event.getSource()).stop();
            if (draggedTab == null)
                tabArtwork.clear();
        }
        animationTabs.repaint();
    });
    private final List<PreviewTab> sequence = new ArrayList<>();
    private final JButton addTabButton = MascotEditor.button("", this::addAnimationTab);
    private List<Clip> actionClips = List.of();
    private int selectedClip = -1;
    private final Consumer<Element> showTabAction;
    private int activeTab;
    private boolean changingTab;
    private final DefaultListModel<String> sprites = new DefaultListModel<>();
    private final JList<String> library = new JList<>(sprites);
    private List<Element> poses = List.of();
    private final Frames frames = new Frames();
    private final JTable timeline = new JTable(frames);
    private PreviewPose previewPose;
    private PreviewPose previousGhost;
    private PreviewPose nextGhost;
    private AnchorDrag anchorDrag;
    private FrameVelocity frameVelocity;
    private VelocityDrag velocityDrag;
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
    private int[] tabFrameOffsets = {0};
    private boolean updatingScrubber;
    private final JLabel frameCount = new JLabel("0 of 0", SwingConstants.RIGHT) {
        @Override public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            FontMetrics metrics = getFontMetrics(getFont());
            int digitWidth = 0;
            for (char digit = '0'; digit <= '9'; digit++)
                digitWidth = Math.max(digitWidth, metrics.charWidth(digit));
            String total = Integer.toString(sequenceFrameCount());
            Insets insets = getInsets();
            // Keep the slider track fixed as the current frame gains or loses digits.
            size.width = insets.left + total.length() * digitWidth
                    + metrics.stringWidth(" of " + total) + insets.right;
            return size;
        }
    };
    private final JToggleButton halfSpeed = new JToggleButton();
    private final JToggleButton onion = new JToggleButton("Onion skin");
    private Runnable syncOnionControls;
    private final JCheckBox faceRight = new JCheckBox("Face right");
    private final JLabel zoomValue = new JLabel("Fit", SwingConstants.CENTER);
    private final JSlider zoomSlider = new JSlider(SwingConstants.VERTICAL, -200, 160, 0);
    private final JPanel previewSurface = new JPanel(new BorderLayout());
    private final JButton fitButton = MascotEditor.button("Fit", this::fitPreview);
    private boolean updatingZoom;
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
    private final Map<GhostImage, BufferedImage> ghostImages = new LinkedHashMap<>(24, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<GhostImage, BufferedImage> oldest) {
            return size() > 24;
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

    AnimationEditor(PackDocument pack, MascotEditor owner, EditHistory history,
                    BiConsumer<Element, Element> navigateToSource, Consumer<Element> showTabAction)
            throws IOException {
        super(new BorderLayout(6, 6));
        this.pack = pack;
        this.owner = owner;
        this.history = history;
        this.showTabAction = showTabAction;
        viewport = owner.previewViewport();
        faceRight.setSelected(viewport.facingRight);
        animationTabs.getAccessibleContext().setAccessibleName("Animation sequence");
        animationTabs.getAccessibleContext().setAccessibleDescription("Scroll over the tab strip to reach more tabs");
        animationTabs.setToolTipText("Scroll to see more animation tabs");
        animationTabs.addMouseWheelListener(this::scrollAnimationTabs);
        animationTabs.setPreferredSize(new Dimension(0,
                animationTabs.getFontMetrics(animationTabs.getFont()).getHeight() + 27));
        addTab(new PreviewTab());
        TransportIcon.set(addTabButton, TransportIcon.ZOOM_IN, "Add animation tab", "Add an animation tab");
        addTabButton.setPreferredSize(new Dimension(26, 24));
        addTabControl();
        animationTabs.addChangeListener(event -> {
            int selected = animationTabs.getSelectedIndex();
            if (!changingTab && selected >= 0 && selected < sequence.size() && activeTab != selected) {
                playing = false;
                activateTab(selected, sequence.get(selected).frame);
            }
        });
        detachTemplate = MascotEditor.button("Make frames editable", this::detachTemplate);
        previewSurface.add(preview);
        previewSurface.add(zoomRail(), BorderLayout.EAST);

        timeline.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        timeline.setRowHeight(44);
        JTextField cell = new JTextField();
        var cellHistory = DocumentEditor.installTextUndo(cell);
        timeline.setDefaultEditor(Object.class, new DefaultCellEditor(cell) {
            @Override public Component getTableCellEditorComponent(JTable table, Object value, boolean selected,
                                                                   int row, int column) {
                Component component = super.getTableCellEditorComponent(table, value, selected, row, column);
                cellHistory.discardAllEdits();
                return component;
            }
        });
        timeline.setFillsViewportHeight(true);
        timeline.setSurrendersFocusOnKeystroke(true);
        installPlaybackKeys(timeline);
        timeline.putClientProperty("terminateEditOnFocusLost", true);
        timeline.getColumnModel().getColumn(0).setPreferredWidth(49);
        timeline.getColumnModel().getColumn(0).setMaxWidth(58);
        timeline.getColumnModel().getColumn(1).setPreferredWidth(134);
        timeline.getColumnModel().getColumn(2).setPreferredWidth(48);
        timeline.getColumnModel().getColumn(3).setPreferredWidth(63);
        timeline.getColumnModel().getColumn(VELOCITY_COLUMN).setPreferredWidth(74);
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
        frameHeader.add(detachTemplate, BorderLayout.SOUTH);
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
        preview.setToolTipText("Space plays or pauses. Arrow keys step while paused. Drag the velocity arrow tip to edit, scroll to zoom, or drag the canvas to pan.");
        preview.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { updateZoomValue(); }
        });
        MouseAdapter previewMouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent event) {
                int cursor = Cursor.HAND_CURSOR;
                if (canGrabVelocity(event.getPoint()))
                    cursor = Cursor.MOVE_CURSOR;
                else if (canGrabAnchor(event.getPoint()))
                    cursor = Cursor.CROSSHAIR_CURSOR;
                preview.setCursor(previewPose == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(cursor));
            }

            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) || SwingUtilities.isMiddleMouseButton(event))
                    preview.requestFocusInWindow();
                if (SwingUtilities.isLeftMouseButton(event) && canGrabVelocity(event.getPoint())) {
                    beginVelocityDrag(event.getPoint());
                } else if (SwingUtilities.isLeftMouseButton(event) && canGrabAnchor(event.getPoint())) {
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
                } else if (velocityDrag != null) {
                    velocityDrag = velocityDrag.moved(event.getPoint());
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
                finishVelocityDrag(event.getPoint());
                panStart = null;
                mouseMoved(event);
            }

            @Override public void mouseWheelMoved(java.awt.event.MouseWheelEvent event) {
                zoomAt(Math.pow(1.2, -event.getPreciseWheelRotation()), event.getPoint());
            }
        };
        preview.addMouseListener(previewMouse);
        preview.addMouseMotionListener(previewMouse);
        preview.addMouseWheelListener(previewMouse);
        TransportIcon.set(back, TransportIcon.BACK, "Previous frame", "Previous frame while paused (Left or Up)");
        TransportIcon.set(next, TransportIcon.NEXT, "Next frame", "Next frame while paused (Right or Down)");
        TransportIcon.set(play, TransportIcon.PAUSE, "Pause", "Pause preview (Space)");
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
        faceRight.setOpaque(false);
        faceRight.setToolTipText("Face right in this animation tab");
        faceRight.addActionListener(event -> {
            anchorDrag = null;
            velocityDrag = null;
            viewport.facingRight = faceRight.isSelected();
            if (activeTab >= 0)
                sequence.get(activeTab).facingRight = viewport.facingRight;
            measurePreview();
            drawFrame();
        });
        onion.setSelected(viewport.onionSkin);
        onion.setToolTipText("Show previous and next frames, including neighboring animation tabs");
        JPanel onionControls = onionControls();
        onionControls.setVisible(viewport.onionSkin);
        onion.addActionListener(event -> {
            viewport.onionSkin = onion.isSelected();
            onionControls.setVisible(viewport.onionSkin);
            drawFrame();
        });
        scrubber.getAccessibleContext().setAccessibleName("Frame in animation sequence");
        scrubber.setToolTipText("Click or drag while paused. Each divider marks the first frame of a tab.");
        scrubber.addChangeListener(event -> {
            if (!updatingScrubber && scrubber.isEnabled())
                seekSequenceFrame(scrubber.getValue() - 1);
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
        transport.add(faceRight);
        transport.add(onion);
        JPanel playback = new JPanel(new BorderLayout());
        playback.add(scrubControls, BorderLayout.NORTH);
        playback.add(transport);
        playback.add(onionControls, BorderLayout.SOUTH);
        JPanel monitor = new JPanel(new BorderLayout(0, 5));
        monitor.add(animationTabs, BorderLayout.NORTH);
        monitor.add(previewSurface);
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
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0)
                updatePlayback();
        });
        refreshTheme();
    }

    private JPanel zoomRail() {
        JPanel controls = new JPanel(new BorderLayout(0, 3));
        controls.setOpaque(false);
        controls.setBorder(BorderFactory.createEmptyBorder(6, 2, 0, 6));
        fitButton.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        fitButton.setPreferredSize(new Dimension(45, 25));
        fitButton.setToolTipText("Fit the whole animation in the preview");
        zoomSlider.setPreferredSize(new Dimension(45, 100));
        zoomSlider.getAccessibleContext().setAccessibleName("Preview zoom");
        zoomSlider.setToolTipText("Zoom the animation preview");
        zoomValue.setPreferredSize(new Dimension(45, 18));
        zoomValue.setToolTipText("Scale relative to the original sprite pixels");
        zoomSlider.addChangeListener(event -> {
            if (updatingZoom || viewport.scale <= 0 || zoomSlider.getValue() == zoomPosition(viewport.scale))
                return;
            double scale = Math.pow(2, zoomSlider.getValue() / (double) ZOOM_STEPS_PER_OCTAVE);
            zoomAt(scale / viewport.scale, new Point(preview.getWidth() / 2, preview.getHeight() / 2));
        });
        controls.add(fitButton, BorderLayout.NORTH);
        controls.add(zoomSlider);
        controls.add(zoomValue, BorderLayout.SOUTH);
        JPanel rail = new JPanel(new BorderLayout());
        rail.setOpaque(false);
        rail.add(controls, BorderLayout.NORTH);
        return rail;
    }

    private JPanel onionControls() {
        JPanel controls = new JPanel(new BorderLayout());
        JPanel opacity = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(1, 4, 1, 3);
        JSlider ghosts = addOpacitySlider(opacity, c, "Ghosts", "Onion frame opacity", viewport.ghostOpacity,
                value -> viewport.ghostOpacity = value);
        JSlider working = addOpacitySlider(opacity, c, "Working", "Working frame opacity", viewport.workingOpacity,
                value -> viewport.workingOpacity = value);
        JPanel palettes = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 0));
        JCheckBox colors = new JCheckBox("Color code", viewport.colorOnion);
        colors.setToolTipText("Use different colors for previous and next frames");
        JComboBox<EditorSession.OnionPalette> palette = new JComboBox<>(EditorSession.OnionPalette.values());
        palette.getAccessibleContext().setAccessibleName("Onion skin color palette");
        palette.setToolTipText("Choose previous and next colors. Orange to Blue is the colorblind option.");
        palette.setSelectedItem(viewport.onionPalette);
        palette.setEnabled(viewport.colorOnion);
        colors.addActionListener(event -> {
            viewport.colorOnion = colors.isSelected();
            palette.setEnabled(viewport.colorOnion);
            drawFrame();
        });
        palette.addActionListener(event -> {
            viewport.onionPalette = (EditorSession.OnionPalette) palette.getSelectedItem();
            drawFrame();
        });
        palettes.add(colors);
        palettes.add(palette);
        controls.add(opacity, BorderLayout.NORTH);
        controls.add(palettes, BorderLayout.SOUTH);
        syncOnionControls = () -> {
            colors.setSelected(viewport.colorOnion);
            palette.setSelectedItem(viewport.onionPalette);
            palette.setEnabled(viewport.colorOnion);
            ghosts.setValue(viewport.ghostOpacity);
            working.setValue(viewport.workingOpacity);
            controls.setVisible(viewport.onionSkin);
        };
        return controls;
    }

    private JSlider addOpacitySlider(JPanel controls, GridBagConstraints c, String caption, String name,
                                  int initial, java.util.function.IntConsumer changed) {
        JSlider slider = new JSlider(0, 100, initial);
        slider.setPreferredSize(new Dimension(78, 23));
        slider.setMinimumSize(new Dimension(26, 23));
        slider.getAccessibleContext().setAccessibleName(name);
        slider.setToolTipText(name + ": " + initial + "%");
        slider.addChangeListener(event -> {
            int value = slider.getValue();
            changed.accept(value);
            slider.setToolTipText(name + ": " + value + "%");
            preview.repaint();
        });
        JLabel label = new JLabel(caption);
        label.setLabelFor(slider);
        controls.add(label, c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        controls.add(slider, c);
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        return slider;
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
        previewSurface.setBackground(preview.getBackground());
        preview.setForeground(UIManager.getColor("Label.foreground"));
        drawFrame();
    }

    void showAction(Element entry) {
        commit();
        if (activeTab < 0) {
            action = entry;
            return;
        }
        PreviewTab current = sequence.get(activeTab);
        boolean replacedDocument = action != null && action.getOwnerDocument() != pack.xml;
        boolean sameAction = entry != null && (entry == action
                || (replacedDocument && current.actionName.equals(pack.get(entry, "Name"))));
        if (!sameAction && sequence.size() > 1)
            playing = false;
        replaceAction(entry, sameAction ? current : new PreviewTab(), availableClips(entry), sameAction ? frame : 0);
        if (replacedDocument)
            updateInactiveTabLabels();
    }

    private void addTab(PreviewTab tab) {
        int index = sequence.size();
        sequence.add(tab);
        tab.title = new JLabel() {
            @Override public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                size.width = Math.min(size.width, 160);
                return size;
            }
        };
        tab.title.putClientProperty("html.disable", true);
        tab.title.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        tab.picker = tabButton(TransportIcon.DROPDOWN, "Choose animation", () -> showAnimationMenu(tab));
        JButton close = tabButton(TransportIcon.CLOSE, "Close animation tab", () -> removeAnimationTab(tab));
        JPanel header = new JPanel(new BorderLayout(4, 0));
        header.setOpaque(false);
        header.add(tab.picker, BorderLayout.WEST);
        header.add(tab.title);
        header.add(close, BorderLayout.EAST);
        MouseAdapter drag = new MouseAdapter() {
            private Point start;

            @Override public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event))
                    start = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), animationTabs);
            }

            @Override public void mouseDragged(MouseEvent event) {
                if (start == null || sequence.size() < 2)
                    return;
                Point point = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), animationTabs);
                if (draggedTab != tab) {
                    if (start.distance(point) < DragSource.getDragThreshold())
                        return;
                    commit();
                    int index = sequence.indexOf(tab);
                    tabGrabOffset = start.x - tabX(index, System.nanoTime());
                    tabSlides.remove(header);
                    settlingTab = null;
                    draggedTab = tab;
                    captureTabArtwork();
                }
                draggedTabX = point.x - tabGrabOffset;
                moveDraggedTab(point);
                animationTabs.repaint();
            }

            @Override public void mouseReleased(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event) || start == null)
                    return;
                start = null;
                int from = sequence.indexOf(tab);
                if (draggedTab != tab) {
                    if (from >= 0)
                        animationTabs.setSelectedIndex(from);
                    return;
                }
                draggedTab = null;
                if (from >= 0) {
                    settlingTab = header;
                    slideTab(header, draggedTabX, animationTabs.getBoundsAt(from).x, System.nanoTime());
                    if (!tabSlides.containsKey(header))
                        settlingTab = null;
                }
                if (tabSlides.isEmpty())
                    tabArtwork.clear();
                animationTabs.repaint();
            }
        };
        header.setCursor(tab.title.getCursor());
        header.addMouseListener(drag);
        header.addMouseMotionListener(drag);
        tab.title.addMouseListener(drag);
        tab.title.addMouseMotionListener(drag);
        boolean wasChanging = changingTab;
        changingTab = true;
        try {
            animationTabs.insertTab("", null, new JPanel(), null, index);
            animationTabs.setTabComponentAt(index, header);
            setTabLabel(index, null, false);
        } finally {
            changingTab = wasChanging;
        }
    }

    private JViewport animationTabViewport() {
        if (animationTabs.getTabCount() == 0)
            return null;
        Component header = animationTabs.getTabComponentAt(0);
        return (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, header);
    }

    private void captureTabArtwork() {
        // Render the live headers once, outside Swing's repaint pass and without double buffering.
        tabArtwork.clear();
        for (int index = 0; index < animationTabs.getTabCount(); index++) {
            Component header = animationTabs.getTabComponentAt(index);
            if (header.getWidth() <= 0 || header.getHeight() <= 0)
                return;
            Rectangle bounds = animationTabs.getBoundsAt(index);
            Point origin = SwingUtilities.convertPoint(header, 0, 0, animationTabs);
            BufferedImage image = new BufferedImage(header.getWidth(), header.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            try {
                header.printAll(graphics);
            } finally {
                graphics.dispose();
            }
            tabArtwork.put(header, new TabArtwork(image, origin.x - bounds.x, origin.y - bounds.y));
        }
    }

    private void paintTabMotion(Graphics graphics) {
        int lifted = draggedTab == null
                ? animationTabs.indexOfTabComponent(settlingTab) : sequence.indexOf(draggedTab);
        if ((lifted < 0 && tabSlides.isEmpty()) || tabArtwork.size() != animationTabs.getTabCount())
            return;

        JViewport viewport = animationTabViewport();
        if (viewport == null)
            return;
        Rectangle strip = SwingUtilities.convertRectangle(viewport,
                new Rectangle(0, 0, viewport.getWidth(), viewport.getHeight()), animationTabs);

        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.clip(strip);
            g.setColor(animationTabs.getBackground());
            g.fill(strip);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            long now = System.nanoTime();
            for (int index = 0; index < animationTabs.getTabCount(); index++) {
                if (index != lifted)
                    paintMovingTab(g, index, tabX(index, now), false);
            }
            if (lifted >= 0)
                paintMovingTab(g, lifted, draggedTab == null ? tabX(lifted, now) : draggedTabX, true);
        } finally {
            g.dispose();
        }
    }

    private void paintMovingTab(Graphics2D graphics, int index, double x, boolean lifted) {
        Rectangle bounds = animationTabs.getBoundsAt(index);
        if (!graphics.hitClip((int) x, bounds.y, bounds.width, bounds.height))
            return;
        TabArtwork artwork = tabArtwork.get(animationTabs.getTabComponentAt(index));
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.translate(x - bounds.x, 0);
            if (lifted || index == animationTabs.getSelectedIndex()) {
                g.setColor(UIManager.getColor("List.selectionBackground"));
                g.fillRoundRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4, 10, 10);
            }
            if (lifted) {
                g.setColor(UIManager.getColor("focus"));
                g.setStroke(new BasicStroke(2));
                g.drawRoundRect(bounds.x + 2, bounds.y + 3, bounds.width - 5, bounds.height - 7, 8, 8);
            }
            if (artwork != null)
                g.drawImage(artwork.image(), bounds.x + artwork.insetX(), bounds.y + artwork.insetY(), null);
        } finally {
            g.dispose();
        }
    }

    private double tabX(int index, long now) {
        TabSlide slide = tabSlides.get(animationTabs.getTabComponentAt(index));
        return slide == null ? animationTabs.getBoundsAt(index).x : slide.x(now);
    }

    private void slideTab(Component header, double from, int to, long now) {
        if (Math.abs(from - to) < 0.5) {
            tabSlides.remove(header);
            return;
        }
        tabSlides.put(header, new TabSlide(from, to, now));
        tabMotionTimer.start();
    }

    private void moveDraggedTab(Point point) {
        int target = animationTabs.indexAtLocation(point.x, point.y);
        if (target < 0)
            return;
        int from = sequence.indexOf(draggedTab);
        if (target == sequence.size()) {
            moveAnimationTab(from, target - 1);
        } else if (target != from) {
            double midpoint = animationTabs.getBoundsAt(target).getCenterX();
            if (target < from ? point.x < midpoint : point.x >= midpoint)
                moveAnimationTab(from, target);
        }
    }

    private void moveAnimationTab(int from, int to) {
        if (from < 0 || from == to)
            return;
        var previousPositions = new LinkedHashMap<Component, Double>();
        long now = System.nanoTime();
        for (int index = Math.min(from, to); index <= Math.max(from, to); index++) {
            if (index != from)
                previousPositions.put(animationTabs.getTabComponentAt(index), tabX(index, now));
        }
        PreviewTab selected = sequence.get(activeTab);
        JViewport viewport = animationTabViewport();
        Point scrollPosition = viewport == null ? null : viewport.getViewPosition();
        int direction = Integer.signum(to - from);
        changingTab = true;
        try {
            // Move the neighboring headers around the dragged one so it keeps receiving mouse events.
            for (int index = from; index != to; index += direction) {
                int neighbor = index + direction;
                String title = animationTabs.getTitleAt(neighbor);
                Component panel = animationTabs.getComponentAt(neighbor);
                Component header = animationTabs.getTabComponentAt(neighbor);
                sequence.add(index, sequence.remove(neighbor));
                animationTabs.removeTabAt(neighbor);
                animationTabs.insertTab(title, null, panel, null, index);
                animationTabs.setTabComponentAt(index, header);
            }
            activeTab = sequence.indexOf(selected);
            animationTabs.setSelectedIndex(activeTab);
        } finally {
            changingTab = false;
        }
        animationTabs.doLayout();
        if (scrollPosition != null) {
            // Reselection can otherwise jump the strip back to the active tab during a reorder.
            int maxX = Math.max(0, viewport.getViewSize().width - viewport.getExtentSize().width);
            scrollPosition.x = Math.min(scrollPosition.x, maxX);
            viewport.setViewPosition(scrollPosition);
        }
        now = System.nanoTime();
        for (var position : previousPositions.entrySet()) {
            int index = animationTabs.indexOfTabComponent(position.getKey());
            slideTab(position.getKey(), position.getValue(), animationTabs.getBoundsAt(index).x, now);
        }
        rebuildScrubber();
        updateScrubber();
        drawFrame();
    }

    private void scrollAnimationTabs(MouseWheelEvent event) {
        int rotation = event.getWheelRotation();
        if (rotation == 0 || draggedTab != null)
            return;
        String command = rotation > 0 ? "scrollTabsForwardAction" : "scrollTabsBackwardAction";
        Action scroll = animationTabs.getActionMap().get(command);
        if (scroll == null || !scroll.isEnabled())
            return;
        // The slide coordinates are relative to the current viewport.
        tabMotionTimer.stop();
        tabSlides.clear();
        tabArtwork.clear();
        settlingTab = null;
        var step = new ActionEvent(animationTabs, ActionEvent.ACTION_PERFORMED, command);
        int steps = Math.min(Math.abs(rotation), animationTabs.getTabCount());
        for (int i = 0; i < steps; i++)
            scroll.actionPerformed(step);
        animationTabs.repaint();
        event.consume();
    }

    private void addTabControl() {
        int index = animationTabs.getTabCount();
        animationTabs.addTab("", new JPanel());
        animationTabs.setTabComponentAt(index, addTabButton);
        animationTabs.setEnabledAt(index, false);
    }

    private JButton tabButton(TransportIcon icon, String label, Runnable clicked) {
        JButton button = MascotEditor.button("", clicked);
        TransportIcon.set(button, icon, label, label);
        button.setPreferredSize(new Dimension(21, 23));
        return button;
    }

    private void showAnimationMenu(PreviewTab tab) {
        int index = sequence.indexOf(tab);
        if (index < 0)
            return;
        playing = false;
        if (index != activeTab)
            activateTab(index, tab.frame);
        else
            updatePlayback();
        if (action == null)
            return;
        JPopupMenu menu = buildAnimationMenu();
        menu.show(tab.picker, 0, tab.picker.getHeight());
        if (menu.getComponent(0) instanceof JScrollPane scroll)
            scroll.getViewport().getView().requestFocusInWindow();
    }

    private JPopupMenu buildAnimationMenu() {
        JPopupMenu menu = new JPopupMenu();
        if (!actionClips.isEmpty()) {
            JList<Clip> items = new JList<>(actionClips.toArray(Clip[]::new));
            items.getAccessibleContext().setAccessibleName("Animations for the selected action");
            items.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            items.setCellRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                        boolean selected, boolean focused) {
                    putClientProperty("html.disable", true);
                    return super.getListCellRendererComponent(list, value, index, selected, focused);
                }
            });
            items.setSelectedIndex(selectedClip);
            items.setVisibleRowCount(Math.min(10, actionClips.size()));
            Runnable choose = () -> {
                int index = items.getSelectedIndex();
                if (index >= 0) {
                    menu.setVisible(false);
                    chooseClip(index);
                    preview.requestFocusInWindow();
                }
            };
            items.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    int row = items.locationToIndex(event.getPoint());
                    if (SwingUtilities.isLeftMouseButton(event) && row >= 0
                            && items.getCellBounds(row, row).contains(event.getPoint()))
                        choose.run();
                }
            });
            items.registerKeyboardAction(event -> choose.run(), KeyStroke.getKeyStroke("ENTER"), JComponent.WHEN_FOCUSED);
            items.registerKeyboardAction(event -> menu.setVisible(false), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
            JScrollPane scroll = new JScrollPane(items);
            scroll.setPreferredSize(new Dimension(Math.max(180, Math.min(480, scroll.getPreferredSize().width)),
                    scroll.getPreferredSize().height));
            menu.add(scroll);
            items.ensureIndexIsVisible(selectedClip);
            menu.addSeparator();
        }
        JMenuItem add = new JMenuItem("New animation");
        add.addActionListener(event -> addClip());
        menu.add(add);
        return menu;
    }

    private void addAnimationTab() {
        commit();
        var tab = new PreviewTab();
        tab.action = action;
        tab.actionName = action == null ? "" : pack.get(action, "Name");
        tab.clip = selectedClip;
        tab.facingRight = viewport.facingRight;
        addTab(tab);
        playing = false;
        activateTab(sequence.size() - 1, 0);
    }

    private void removeAnimationTab(PreviewTab tab) {
        int removed = sequence.indexOf(tab);
        if (removed < 0)
            return;
        commit();
        boolean wasActive = removed == activeTab;
        changingTab = true;
        try {
            sequence.remove(removed);
            animationTabs.removeTabAt(removed);
            if (wasActive)
                activeTab = -1;
            else if (removed < activeTab)
                activeTab--;
        } finally {
            changingTab = false;
        }
        if (sequence.isEmpty()) {
            playing = false;
            actionClips = List.of();
            selectedClip = -1;
            refreshPreview(0);
        } else if (wasActive) {
            int next = Math.min(removed, sequence.size() - 1);
            playing = false;
            activateTab(next, sequence.get(next).frame);
        } else {
            rebuildScrubber();
            updateScrubber();
            drawFrame();
            updatePlayback();
        }
    }

    private void setTabLabel(int index, Clip selected, boolean hasAction) {
        PreviewTab tab = sequence.get(index);
        String label = selected == null ? "No animation" : selected.label();
        tab.title.setText(label);
        tab.title.setToolTipText(label);
        tab.picker.setEnabled(hasAction);
        animationTabs.setTitleAt(index, label);
    }

    private void updateInactiveTabLabels() {
        for (int i = 0; i < sequence.size(); i++) {
            if (i != activeTab) {
                TabContent content = tabContent(i);
                setTabLabel(i, content.clip(), content.action() != null);
            }
        }
    }

    private void rememberTab() {
        if (activeTab < 0)
            return;
        PreviewTab tab = sequence.get(activeTab);
        tab.action = action;
        tab.actionName = action == null ? "" : pack.get(action, "Name");
        Clip selected = clip();
        tab.animation = selected == null ? null : selected.element();
        tab.reference = selected == null ? null : selected.reference();
        tab.clip = selectedClip;
        tab.frame = frame;
        tab.facingRight = viewport.facingRight;
        setTabLabel(activeTab, selected, action != null);
    }

    private Element tabAction(PreviewTab tab) {
        List<Element> definitions = pack.entries();
        if (tab.action != null && tab.action.getOwnerDocument() == pack.xml)
            return definitions.contains(tab.action) ? tab.action : null;
        if (tab.actionName.isEmpty())
            return null;
        return definitions.stream().filter(entry -> tab.actionName.equals(pack.get(entry, "Name")))
                .findFirst().orElse(null);
    }

    private static int matchingClip(PreviewTab tab, List<Clip> available) {
        for (int i = 0; i < available.size() && tab.animation != null; i++) {
            Clip candidate = available.get(i);
            if (candidate.element() == tab.animation && candidate.reference() == tab.reference)
                return i;
        }
        return available.isEmpty() ? -1 : Math.max(0, Math.min(tab.clip, available.size() - 1));
    }

    private void activateTab(int index, int requestedFrame) {
        PreviewTab tab = sequence.get(index);
        Element entry = tabAction(tab);
        activateTab(index, requestedFrame, entry, availableClips(entry));
    }

    private void activateTab(int index, int requestedFrame, Element entry, List<Clip> available) {
        commit();
        rememberTab();
        activeTab = index;
        changingTab = true;
        try {
            animationTabs.setSelectedIndex(index);
        } finally {
            changingTab = false;
        }
        PreviewTab tab = sequence.get(index);
        setPreviewFacing(tab.facingRight);
        boolean newEntry = entry != action;
        replaceAction(entry, tab, available, requestedFrame);
        if (newEntry)
            showTabAction.accept(entry);
    }

    private void setPreviewFacing(boolean right) {
        viewport.facingRight = right;
        faceRight.setSelected(right);
    }

    private void replaceAction(Element entry, PreviewTab state, List<Clip> available, int requestedFrame) {
        action = entry;
        actionClips = available;
        selectedClip = matchingClip(state, available);
        refreshPreview(requestedFrame);
        rememberTab();
    }

    private List<Clip> availableClips(Element entry) {
        if (entry == null)
            return List.of();
        Map<String, Element> actionsByName = new LinkedHashMap<>();
        for (Element definition : pack.entries())
            actionsByName.put(pack.get(definition, "Name"), definition);
        List<Clip> available = new ArrayList<>();
        collectClips(entry, "", new HashSet<>(), entry, null, actionsByName, available);
        return available;
    }

    private void collectClips(Element node, String label, Set<Element> route, Element sourceAction,
                              Element reference, Map<String, Element> actionsByName, List<Clip> available) {
        if (route.size() >= 64 || available.size() >= 500 || !route.add(node))
            return;
        for (Element child : PackDocument.children(node)) {
            if (pack.is(child, "Animation")) {
                String condition = pack.get(child, "Condition");
                String template = pack.get(child, "Template");
                if (available.size() >= 500)
                    break;
                available.add(new Clip(child, label + "Animation " + (available.size() + 1)
                        + (template.isEmpty() ? "" : "  \u00b7  " + template)
                        + (condition.isEmpty() ? "" : "  \u00b7  " + condition), sourceAction, reference));
            } else if (pack.is(child, "Action")) {
                collectClips(child, label + pack.get(child, "Name") + " / ", route, sourceAction, null, actionsByName, available);
            } else if (pack.is(child, "ActionReference")) {
                String name = pack.get(child, "Name");
                Element definition = actionsByName.get(name);
                if (definition != null)
                    collectClips(definition, label + name + " / ", route, definition, child, actionsByName, available);
            }
        }
        route.remove(node);
    }

    private Clip clip() { return selectedClip < 0 ? null : actionClips.get(selectedClip); }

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
        if (activeTab >= 0) {
            replaceAction(action, sequence.get(activeTab), availableClips(action), frame);
            updateInactiveTabLabels();
        }
    }

    private void refreshPreview(int requestedFrame) {
        anchorDrag = null;
        velocityDrag = null;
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
        rebuildScrubber();
        showFrame(Math.max(0, Math.min(requestedFrame, poses.size() - 1)));
        if (!poses.isEmpty())
            timeline.setRowSelectionInterval(frame, frame);
        updatePlayback();
    }

    private void addClip() {
        if (action == null)
            return;
        Element target = pack.append(action, "Animation");
        history.added(target);
        showAction(action);
        selectClip(target);
    }

    void selectClip(Element target) {
        for (int index = 0; index < actionClips.size(); index++) {
            if (actionClips.get(index).element() == target) {
                chooseClip(index);
                return;
            }
        }
    }

    boolean showValidationFrame(Element pose, String key) {
        if (!(pose.getParentNode() instanceof Element clip) || !pack.is(clip, "Animation"))
            return false;
        if (activeTab < 0)
            addAnimationTab();
        selectClip(clip);
        int row = poses.indexOf(pose);
        if (row < 0)
            return false;
        playing = false;
        updatePlayback();
        seekFrame(row);
        int column = switch (key) {
            case "Duration" -> 2;
            case "ImageAnchor" -> ANCHOR_COLUMN;
            case "Velocity" -> VELOCITY_COLUMN;
            default -> 1;
        };
        timeline.changeSelection(row, column, false, false);
        timeline.requestFocusInWindow();
        return true;
    }

    private void chooseClip(int index) {
        if (index == selectedClip)
            return;
        commit();
        if (sequence.size() > 1)
            playing = false;
        selectedClip = index;
        refreshPreview(0);
        rememberTab();
    }

    private void detachTemplate() {
        Clip clip = clip();
        Element template = template(clip);
        if (template == null)
            return;
        // The loader ignores inline poses while a template resolves. Replace those poses
        // with the effective template frames and retain the clip's other child nodes.
        commit();
        Element target = clip.element();
        List<Node> original = new ArrayList<>();
        List<Node> detached = new ArrayList<>();
        for (Node child = target.getFirstChild(); child != null; child = child.getNextSibling()) {
            original.add(child);
            if (!(child instanceof Element element) || !pack.is(element, "Pose"))
                detached.add(child);
        }
        for (Element pose : pack.children(template, "Pose")) {
            Element copy = (Element) pose.cloneNode(true);
            for (String key : List.of("Duration", "Velocity", "ImageAnchor")) {
                if (clip.element().hasAttribute(pack.alias(key)))
                    pack.set(copy, key, pack.get(clip.element(), key));
            }
            detached.add(copy);
        }
        String attribute = pack.alias("Template");
        String templateName = target.getAttribute(attribute);
        history.apply(() -> {
            replaceChildren(target, original);
            target.setAttribute(attribute, templateName);
        }, () -> {
            replaceChildren(target, detached);
            target.removeAttribute(attribute);
        });
        showAction(action);
        selectClip(target);
    }

    private static void replaceChildren(Element parent, List<Node> children) {
        while (parent.hasChildNodes())
            parent.removeChild(parent.getFirstChild());
        children.forEach(parent::appendChild);
    }

    private String effective(Element pose, String key) {
        Clip selected = clip();
        return effective(pose, key, selected, template(selected));
    }

    private String effective(Element pose, String key, Clip clip, Element template) {
        if (template != null && clip.element().hasAttribute(pack.alias(key)))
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
        history.added(pose);
        finishFrameEdit(index);
        return true;
    }

    private void removeFrame() {
        int index = timeline.getSelectedRow();
        if (!editable() || index < 0)
            return;
        commit();
        history.remove(poses.get(index));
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
        history.moveBefore(moving, insertion == poses.size() ? null : poses.get(insertion));
        finishFrameEdit(insertion > from ? insertion - 1 : insertion);
        return true;
    }

    private void finishFrameEdit(int row) {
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
            if (!history.setAttribute(poses.get(row), pack.alias(keys[column]), value.toString(), null))
                return;
            fireTableRowsUpdated(row, row);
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
                Path resolved = pack.spritePath(key);
                if (resolved == null || !Files.isRegularFile(resolved))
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
        if (!canAnimate())
            return;
        if (anchorDrag != null || velocityDrag != null) {
            anchorDrag = null;
            velocityDrag = null;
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

    private boolean canAnimate() {
        return sequenceFrameCount() > 1;
    }

    private void updatePlayback() {
        boolean canAnimate = canAnimate();
        TransportIcon.set(play, playing ? TransportIcon.PAUSE : TransportIcon.PLAY,
                playing ? "Pause" : "Play", playing ? "Pause preview (Space)" : "Play preview (Space)");
        play.setEnabled(canAnimate);
        back.setEnabled(canAnimate && !playing);
        next.setEnabled(canAnimate && !playing);
        scrubber.setEnabled(canAnimate && !playing);
        if (playing && canAnimate && isShowing())
            player.start();
        else
            player.stop();
    }

    private void stepFrame(int direction) {
        if (!playing && canAnimate())
            advanceFrame(direction, true);
    }

    private record TabContent(Element action, List<Clip> clips, Clip clip, Element template, List<Element> poses) {}

    private TabContent tabContent(int index) {
        PreviewTab tab = sequence.get(index);
        Element entry = tabAction(tab);
        List<Clip> available = availableClips(entry);
        int selected = matchingClip(tab, available);
        Clip clip = selected < 0 ? null : available.get(selected);
        Element source = template(clip);
        List<Element> frames = clip == null ? List.of() : pack.children(source == null ? clip.element() : source, "Pose");
        return new TabContent(entry, available, clip, source, frames);
    }

    private FramePosition adjacentFrame(int direction, Map<Integer, TabContent> candidates) {
        FramePosition current = new FramePosition(activeTab, poses.isEmpty() ? -1 : frame);
        return current.advance(direction, sequence.size(), index -> index == activeTab
                ? poses.size() : candidates.computeIfAbsent(index, this::tabContent).poses().size());
    }

    private void advanceFrame(int direction, boolean seek) {
        int adjacent = frame + direction;
        if (adjacent >= 0 && adjacent < poses.size()) {
            if (seek)
                seekFrame(adjacent);
            else
                showFrame(adjacent);
            return;
        }
        Map<Integer, TabContent> candidates = new LinkedHashMap<>();
        FramePosition nextFrame = adjacentFrame(direction, candidates);
        if (nextFrame.tab() != activeTab) {
            TabContent next = candidates.get(nextFrame.tab());
            activateTab(nextFrame.tab(), nextFrame.frame(), next.action(), next.clips());
        } else if (nextFrame.frame() >= 0) {
            if (seek)
                seekFrame(nextFrame.frame());
            else
                showFrame(nextFrame.frame());
        } else {
            playing = false;
            updatePlayback();
        }
    }

    private int sequenceFrameCount() {
        return tabFrameOffsets[tabFrameOffsets.length - 1];
    }

    private void rebuildScrubber() {
        tabFrameOffsets = new int[sequence.size() + 1];
        var markers = new ArrayList<Integer>();
        for (int tab = 0; tab < sequence.size(); tab++) {
            int count = tab == activeTab ? poses.size() : tabContent(tab).poses().size();
            int start = tabFrameOffsets[tab];
            if (count > 0 && start > 0)
                markers.add(start + 1);
            tabFrameOffsets[tab + 1] = start + count;
        }
        scrubber.putClientProperty(KoaiboSliderUI.FRAME_MARKERS, List.copyOf(markers));
    }

    private void seekSequenceFrame(int index) {
        FramePosition target = FramePosition.atSequenceIndex(index, tabFrameOffsets);
        if (target.tab() < 0)
            return;
        if (target.tab() != activeTab)
            activateTab(target.tab(), target.frame());
        else if (target.frame() != frame)
            seekFrame(target.frame());
    }

    private void updateScrubber() {
        int count = sequenceFrameCount();
        int index = activeTab < 0 || poses.isEmpty() ? 0 : tabFrameOffsets[activeTab] + frame + 1;
        updatingScrubber = true;
        try {
            scrubber.getModel().setRangeProperties(Math.max(1, index), 0, 1, Math.max(1, count),
                    scrubber.getValueIsAdjusting());
        } finally {
            updatingScrubber = false;
        }
        frameCount.setText(index + " of " + count);
        scrubber.repaint();
    }

    private void seekFrame(int index) {
        showFrame(index);
        timeline.setRowSelectionInterval(index, index);
        timeline.scrollRectToVisible(timeline.getCellRect(index, 0, true));
    }

    private void showFrame(int index) {
        anchorDrag = null;
        velocityDrag = null;
        frame = index;
        elapsed = 0;
        updateScrubber();
        drawFrame();
    }

    private void tick() {
        if (!playing || !isShowing() || !canAnimate())
            return;
        if (sequence.size() > 1) {
            var keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            Component focus = keyboard.getFocusOwner();
            boolean editingText = focus instanceof javax.swing.text.JTextComponent
                    && SwingUtilities.getWindowAncestor(focus) == owner;
            boolean editingDialog = keyboard.getActiveWindow() instanceof Dialog dialog && dialog.getOwner() == owner;
            if (timeline.isEditing() || editingText || editingDialog)
                return;
        }
        if (poses.isEmpty() || ++elapsed >= Math.max(1, number(effective(poses.get(frame), "Duration"), 6)))
            advanceFrame(1, false);
    }

    private static int number(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            return fallback;
        }
    }

    private PreviewPose previewPose(Element pose) {
        Clip selected = clip();
        return previewPose(pose, selected, template(selected), viewport.facingRight);
    }

    private PreviewPose previewPose(Element pose, Clip clip, Element template, boolean facingRight) {
        BufferedImage right = facingRight ? image(pack.get(pose, "ImageRight")) : null;
        BufferedImage sprite = right == null ? image(pack.get(pose, "Image")) : right;
        if (sprite == null)
            return null;
        String[] anchor = effective(pose, "ImageAnchor", clip, template).split(",", -1);
        int x = anchor.length == 2 ? number(anchor[0], sprite.getWidth() / 2) : sprite.getWidth() / 2;
        int y = anchor.length == 2 ? number(anchor[1], sprite.getHeight()) : sprite.getHeight();
        return new PreviewPose(sprite, new Point(x, y), facingRight, facingRight && right == null);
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
        Element pose = frame < poses.size() ? poses.get(frame) : null;
        Clip selected = clip();
        Element source = pose == null ? null : template(selected);
        previewPose = pose == null ? null : previewPose(pose, selected, source, viewport.facingRight);
        frameVelocity = previewPose == null ? null : FrameVelocity.parse(effective(pose, "Velocity", selected, source));
        boolean showGhosts = viewport.onionSkin && previewPose != null;
        previousGhost = null;
        nextGhost = null;
        if (showGhosts) {
            boolean atBoundary = sequence.size() > 1 && (frame == 0 || frame + 1 == poses.size());
            Map<Integer, TabContent> candidates = atBoundary ? new LinkedHashMap<>() : Map.of();
            previousGhost = onionPose(-1, candidates);
            nextGhost = onionPose(1, candidates);
            if (viewport.colorOnion) {
                previousGhost = tintedGhost(previousGhost, viewport.onionPalette.before);
                nextGhost = tintedGhost(nextGhost, viewport.onionPalette.after);
            }
        }
        preview.setText(previewPose != null ? "" : poses.isEmpty() ? "No frames" : "Missing sprite");
        updateZoomValue();
        preview.repaint();
    }

    private PreviewPose onionPose(int direction, Map<Integer, TabContent> candidates) {
        FramePosition position = adjacentFrame(direction, candidates);
        if (position.tab() == activeTab)
            return position.frame() == frame ? null : previewPose(poses.get(position.frame()));
        TabContent tab = candidates.get(position.tab());
        return previewPose(tab.poses().get(position.frame()), tab.clip(), tab.template(),
                sequence.get(position.tab()).facingRight);
    }

    private PreviewPose tintedGhost(PreviewPose ghost, Color color) {
        if (ghost == null)
            return null;
        BufferedImage tinted = ghostImages.computeIfAbsent(new GhostImage(ghost.sprite(), color), image -> {
            BufferedImage sprite = image.source();
            BufferedImage result = new BufferedImage(sprite.getWidth(), sprite.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = result.createGraphics();
            try {
                graphics.drawImage(sprite, 0, 0, null);
                graphics.setComposite(AlphaComposite.SrcAtop.derive(0.72f));
                graphics.setColor(image.color());
                graphics.fillRect(0, 0, sprite.getWidth(), sprite.getHeight());
            } finally {
                graphics.dispose();
            }
            return result;
        });
        return new PreviewPose(tinted, ghost.anchor(), ghost.right(), ghost.mirror());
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
        boolean hasSprite = previewLayout() != null;
        fitButton.setEnabled(hasSprite);
        zoomSlider.setEnabled(hasSprite);
        double scale = viewport.scale;
        zoomValue.setText(!hasSprite ? "" : scale < .01
                ? String.format("%.1f%%", scale * 100) : Math.round(scale * 100) + "%");
        if (hasSprite) {
            updatingZoom = true;
            try {
                zoomSlider.setValue(zoomPosition(scale));
            } finally {
                updatingZoom = false;
            }
        }
    }

    private static int zoomPosition(double scale) {
        return (int) Math.round(ZOOM_STEPS_PER_OCTAVE * (Math.log(scale) / Math.log(2)));
    }

    private void zoomAt(double factor, Point point) {
        PreviewLayout before = previewLayout();
        if (before == null || anchorDrag != null || velocityDrag != null)
            return;
        double minimum = Math.min(MIN_ZOOM, before.scale());
        double maximum = Math.max(MAX_ZOOM, before.scale());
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

    private Point2D.Double velocityTip(PreviewLayout layout) {
        if (layout == null || previewPose == null || frameVelocity == null)
            return null;
        return frameVelocity.tip(layout.x(), layout.y(), preview.getWidth(), preview.getHeight(),
                VELOCITY_PIXELS_PER_UNIT, previewPose.right());
    }

    private boolean canGrabVelocity(Point point) {
        if (frameVelocity == null || frameVelocity.magnitude() == 0 || !editable())
            return false;
        PreviewLayout layout = previewLayout();
        Point2D.Double tip = velocityTip(layout);
        return tip != null && tip.distance(point) <= VELOCITY_HIT_RADIUS
                && tip.distance(point) < point.distance(layout.x(), layout.y());
    }

    private void beginVelocityDrag(Point point) {
        commit();
        PreviewLayout layout = previewLayout();
        Point2D.Double tip = velocityTip(layout);
        if (tip == null || !editable())
            return;
        playing = false;
        updatePlayback();
        timeline.setRowSelectionInterval(frame, frame);
        double pixelsPerUnit = tip.distance(layout.x(), layout.y()) / frameVelocity.magnitude();
        velocityDrag = new VelocityDrag(layout, point, frameVelocity, frameVelocity, pixelsPerUnit, previewPose.right());
    }

    private void finishVelocityDrag(Point point) {
        if (velocityDrag == null)
            return;
        VelocityDrag completed = velocityDrag.moved(point);
        velocityDrag = null;
        if (!completed.start().equals(completed.value())) {
            frames.setValueAt(completed.value().xmlValue(), frame, VELOCITY_COLUMN);
            timeline.scrollRectToVisible(timeline.getCellRect(frame, VELOCITY_COLUMN, true));
        }
        preview.repaint();
    }

    private void paintPreview(Graphics graphics) {
        PreviewLayout layout = previewLayout();
        if (anchorDrag != null)
            layout = anchorDrag.layout();
        else if (velocityDrag != null)
            layout = velocityDrag.layout();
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
            Composite original = canvas.getComposite();
            if (previousGhost != null || nextGhost != null) {
                canvas.setComposite(AlphaComposite.SrcOver.derive(viewport.ghostOpacity / 100f));
                if (previousGhost != null)
                    paintSprite(canvas, previousGhost, anchorX, anchorY, scale);
                if (nextGhost != null)
                    paintSprite(canvas, nextGhost, anchorX, anchorY, scale);
            }
            canvas.setComposite(viewport.onionSkin
                    ? AlphaComposite.SrcOver.derive(viewport.workingOpacity / 100f) : original);
            paintSprite(canvas, previewPose, layout.x(), layout.y(), scale);
            canvas.setComposite(original);

            int x = (int) Math.round(anchorX);
            int y = (int) Math.round(anchorY);
            canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            paintVelocityArrow(canvas, anchorX, anchorY);
            canvas.setColor(preview.getBackground());
            canvas.fillOval(x - 5, y - 5, 11, 11);
            canvas.setColor(UIManager.getColor("Slider.foreground"));
            canvas.drawLine(x - 4, y, x + 4, y);
            canvas.drawLine(x, y - 4, x, y + 4);
        } finally {
            canvas.dispose();
        }
    }

    private void paintVelocityArrow(Graphics2D canvas, double x, double y) {
        FrameVelocity velocity = velocityDrag == null ? frameVelocity : velocityDrag.value();
        if (velocity == null)
            return;
        double pixelsPerUnit = velocityDrag == null ? VELOCITY_PIXELS_PER_UNIT : velocityDrag.pixelsPerUnit();
        Point2D.Double tip = velocity.tip(x, y, preview.getWidth(), preview.getHeight(), pixelsPerUnit, previewPose.right());
        if (tip == null)
            return;
        double length = tip.distance(x, y);
        double vx = (tip.x - x) / length;
        double vy = (tip.y - y) / length;
        double head = Math.min(length * .55, 10);
        double wing = head * .55;
        Path2D.Double arrow = new Path2D.Double();
        arrow.moveTo(x, y);
        arrow.lineTo(tip.x, tip.y);
        arrow.moveTo(tip.x - vx * head - vy * wing, tip.y - vy * head + vx * wing);
        arrow.lineTo(tip.x, tip.y);
        arrow.lineTo(tip.x - vx * head + vy * wing, tip.y - vy * head - vx * wing);
        Stroke original = canvas.getStroke();
        canvas.setStroke(VELOCITY_ARROW_OUTLINE);
        canvas.setColor(preview.getBackground());
        canvas.draw(arrow);
        canvas.setStroke(VELOCITY_ARROW_STROKE);
        canvas.setColor(UIManager.getColor("Slider.foreground"));
        canvas.draw(arrow);
        canvas.setStroke(original);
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
        rememberTab();
        List<EditorSession.AnimationTab> tabs = sequence.stream()
                .map(tab -> new EditorSession.AnimationTab(tab.action != null && tab.action.getOwnerDocument() == pack.xml
                        ? pack.get(tab.action, "Name") : tab.actionName, tab.clip, tab.frame, tab.facingRight))
                .toList();
        return viewport.session(selectedClip, frame, playing, tabs, activeTab);
    }

    void restorePreviewSession(EditorSession.Preview state) {
        commit();
        tabMotionTimer.stop();
        tabSlides.clear();
        tabArtwork.clear();
        draggedTab = null;
        settlingTab = null;
        viewport.restore(state);
        halfSpeed.setSelected(viewport.halfSpeed);
        onion.setSelected(viewport.onionSkin);
        syncOnionControls.run();
        updateSpeed();

        List<EditorSession.AnimationTab> savedTabs = state.tabs();
        if (savedTabs.isEmpty() && state.activeTab() >= 0) {
            String name = action == null ? "" : pack.get(action, "Name");
            savedTabs = List.of(new EditorSession.AnimationTab(name, state.clip(), state.frame(), state.right()));
        }
        changingTab = true;
        try {
            sequence.clear();
            animationTabs.removeAll();
            activeTab = -1;
            for (EditorSession.AnimationTab saved : savedTabs) {
                var tab = new PreviewTab();
                tab.actionName = saved.action();
                tab.clip = saved.clip();
                tab.frame = saved.frame();
                tab.facingRight = saved.right();
                addTab(tab);
            }
            addTabControl();
            updateInactiveTabLabels();
        } finally {
            changingTab = false;
        }
        if (sequence.isEmpty()) {
            setPreviewFacing(state.right());
            actionClips = List.of();
            selectedClip = -1;
            refreshPreview(0);
        } else {
            int selected = Math.max(0, Math.min(state.activeTab(), sequence.size() - 1));
            activateTab(selected, sequence.get(selected).frame);
        }
        playing = state.playing();
        updatePlayback();
    }

    void onFrameEditStateChanged(Runnable update) {
        timeline.addPropertyChangeListener("tableCellEditor", event -> update.run());
    }

    boolean editingFrame() {
        return timeline.isEditing();
    }

    void commit() {
        if (timeline.isEditing())
            timeline.getCellEditor().stopCellEditing();
    }

    void close() {
        player.stop();
        tabMotionTimer.stop();
        tabArtwork.clear();
    }
}

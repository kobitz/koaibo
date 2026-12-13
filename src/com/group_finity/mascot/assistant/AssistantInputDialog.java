package com.group_finity.mascot.assistant;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.function.Consumer;

/**
 * A mascot popover with an optional assistant input row.
 *
 * Uses an undecorated JDialog (not JWindow) so that it properly receives
 * keyboard focus on Windows. JWindow is focus-impaired on Windows — it can
 * never become the focused window in the AWT focus cycle, so typing is
 * impossible without the JDialog workaround.
 *
 * Position: prefers above the mascot, falls back to below if the mascot is
 * near the top of the screen.
 *
 * Dismisses on: Enter / Send button (submits), Escape (cancels), or clicking
 * anywhere outside the dialog (focus lost with a short guard delay to avoid
 * false dismissals from the initial focus handoff).
 */
public class AssistantInputDialog
{
    // ── Appearance ────────────────────────────────────────────────────────────
    private static final Color BORDER = new Color( 120, 120, 120 );
    private static final Color BTN_BG = new Color(  60, 120, 200 );
    private static final Color BTN_FG = Color.WHITE;
    private static final int   MIN_WIDTH = 336;
    private static final int   Y_GAP  = 8;

    /** Milliseconds after show() before windowLostFocus is armed.
     *  Prevents the dialog from self-closing during the initial focus handoff. */
    private static final int FOCUS_ARM_DELAY_MS = 400;

    public interface SubmitCallback
    {
        void onSubmit( String userText );
    }

    // ── State ─────────────────────────────────────────────────────────────────
    private final JDialog dialog;
    private final JTextField field;
    private final Consumer<AssistantInputDialog> onClose;
    private final Timer positioningTimer;
    private volatile Rectangle mascotBounds;
    private Rectangle positionedBounds;
    private boolean          focusArmed = false;
    private boolean          closed     = false;

    // ── Constructor ───────────────────────────────────────────────────────────
    public AssistantInputDialog( final Rectangle mascotBounds,
                                 final JComponent quickPanel,
                                 final String mascotName,
                                 final SubmitCallback callback,
                                 final Consumer<AssistantInputDialog> onClose )
    {
        this.mascotBounds = mascotBounds;
        this.onClose = onClose;
        // Undecorated JDialog with null owner — floats freely, receives focus properly
        dialog = new JDialog( (Frame) null, false );
        dialog.setUndecorated( true );
        dialog.setAlwaysOnTop( true );
        dialog.setBackground( new Color( 0, 0, 0, 0 ) );

        // ── Layout ────────────────────────────────────────────────────────
        final JPanel root = new JPanel(new BorderLayout(0, 8));
        Color borderColor = UIManager.getColor("Component.borderColor");
        root.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor == null ? BORDER : borderColor),
            new EmptyBorder(8, 8, 8, 8)));
        root.setFocusable(true);
        root.add(quickPanel, BorderLayout.CENTER);
        field = callback == null ? null : addInputRow(root, mascotName, callback);
        dialog.setContentPane(root);
        dialog.pack();
        dialog.setSize(Math.max(MIN_WIDTH, dialog.getWidth()), dialog.getHeight());
        positionDialog(mascotBounds);
        positioningTimer = new Timer(33, e -> {
            Rectangle bounds = this.mascotBounds;
            if (!positionedBounds.equals(bounds)) positionDialog(bounds);
        });

        final KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(esc, "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { close(); }
        });

        dialog.addWindowFocusListener(new WindowAdapter() {
            @Override public void windowLostFocus(WindowEvent e) {
                if (focusArmed) close();
            }
        });
    }

    private JTextField addInputRow(JPanel root, String mascotName, SubmitCallback callback)
    {
        final JPanel input = new JPanel(new BorderLayout(6, 0));
        final String hint = "Talk to " + mascotName + "...";

        final JTextField field = new JTextField(18);
        field.setFont( new Font( Font.SANS_SERIF, Font.PLAIN, 13 ) );
        // The active Look & Feel can supply a dark text-field background.
        // Keep typed text (and the caret) legible regardless of the selected palette.
        final Color inputText = readableTextColor( field.getBackground() );
        final Color hintText = new Color( inputText.getRed(), inputText.getGreen(), inputText.getBlue(), 160 );
        field.setForeground( hintText );
        field.setCaretColor( inputText );
        field.setText( hint );
        field.addFocusListener( new FocusAdapter()
        {
            @Override public void focusGained( final FocusEvent e )
            {
                if( field.getText().equals( hint ) )
                {
                    field.setText( "" );
                    field.setForeground( inputText );
                }
            }
            @Override public void focusLost( final FocusEvent e )
            {
                if( field.getText().isEmpty() )
                {
                    field.setForeground( hintText );
                    field.setText( hint );
                }
            }
        });

        // Use a custom-painted JPanel instead of JButton so the action keeps
        // the intended appearance independently of built-in button chrome.
        final JPanel sendBtn = new JPanel( new java.awt.GridBagLayout() )
        {
            @Override protected void paintComponent( final Graphics g )
            {
                final Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
                g2.setColor( getBackground() );
                g2.fillRoundRect( 0, 0, getWidth(), getHeight(), 6, 6 );
                g2.dispose();
            }
        };
        sendBtn.setBackground( BTN_BG );
        sendBtn.setOpaque( false );
        sendBtn.setCursor( Cursor.getPredefinedCursor( Cursor.HAND_CURSOR ) );
        sendBtn.setBorder( new EmptyBorder( 6, 10, 6, 10 ) );

        final JLabel sendLabel = new JLabel( "Send" );
        sendLabel.setFont( new Font( Font.SANS_SERIF, Font.BOLD, 12 ) );
        sendLabel.setForeground( BTN_FG );
        sendBtn.add( sendLabel );

        input.add(field, BorderLayout.CENTER);
        input.add(sendBtn, BorderLayout.EAST);
        root.add(input, BorderLayout.SOUTH);

        // ── Submit action ─────────────────────────────────────────────────
        final Runnable submit = () ->
        {
            final String text = field.getText().trim();
            if( text.isEmpty() || text.equals( hint ) ) return;
            close();
            callback.onSubmit( text );
        };

        sendBtn.addMouseListener( new MouseAdapter() {
            @Override public void mousePressed( final MouseEvent e ) { submit.run(); }
            @Override public void mouseEntered( final MouseEvent e ) { sendBtn.setBackground( BTN_BG.brighter() ); sendBtn.repaint(); }
            @Override public void mouseExited(  final MouseEvent e ) { sendBtn.setBackground( BTN_BG );           sendBtn.repaint(); }
        });
        sendLabel.addMouseListener( new MouseAdapter() {
            @Override public void mousePressed( final MouseEvent e ) { submit.run(); }
            @Override public void mouseEntered( final MouseEvent e ) { sendBtn.setBackground( BTN_BG.brighter() ); sendBtn.repaint(); }
            @Override public void mouseExited(  final MouseEvent e ) { sendBtn.setBackground( BTN_BG );           sendBtn.repaint(); }
        });
        field.addActionListener( e -> submit.run() ); // Enter key

        return field;
    }

    /** Dark themes need light input text; light themes keep the familiar dark input text. */
    static Color readableTextColor( final Color background )
    {
        if( background == null ) return Color.BLACK;
        final double luminance = 0.2126 * background.getRed() + 0.7152 * background.getGreen()
            + 0.0722 * background.getBlue();
        return luminance < 140 ? Color.WHITE : Color.BLACK;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public void show()
    {
        focusArmed = false;
        dialog.setVisible( true );
        positioningTimer.start();
        // Request focus once the dialog is shown.
        SwingUtilities.invokeLater( () ->
        {
            if (closed) return;
            dialog.toFront();
            (field == null ? dialog.getContentPane() : field).requestFocusInWindow();
        });
        // Arm the focus-loss listener after a short delay so the initial
        // focus handoff from the Shimeji window doesn't immediately close us
        final Timer armTimer = new Timer( FOCUS_ARM_DELAY_MS, e -> focusArmed = true );
        armTimer.setRepeats( false );
        armTimer.start();
    }

    /** Reposition the dialog relative to the mascot. Call every tick. */
    public void reposition( final Rectangle mascotBounds )
    {
        this.mascotBounds = mascotBounds;
    }

    public void close()
    {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::close);
            return;
        }
        if (closed) return;
        closed = true;
        positioningTimer.stop();
        dialog.dispose();
        onClose.accept(this);
    }

    // ── Private ───────────────────────────────────────────────────────────────

    private void positionDialog( final Rectangle mascotBounds )
    {
        positionedBounds = mascotBounds;
        final Rectangle screen = getScreenBounds( mascotBounds );
        final int h = dialog.getHeight();
        final int w = dialog.getWidth();
        int x = mascotBounds.x + mascotBounds.width / 2 - w / 2;

        // Prefer above the mascot; fall back to below if there isn't room
        int y = mascotBounds.y - h - Y_GAP;
        if( y < screen.y )
            y = mascotBounds.y + mascotBounds.height + Y_GAP;

        x = Math.max(screen.x, Math.min(x, screen.x + screen.width - w));
        y = Math.max(screen.y, Math.min(y, screen.y + screen.height - h));
        if (x != dialog.getX() || y != dialog.getY()) dialog.setLocation(x, y);
    }

    private static Rectangle getScreenBounds( final Rectangle r )
    {
        final int cx = r.x + r.width  / 2;
        final int cy = r.y + r.height / 2;
        for( final GraphicsDevice gd :
             GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices() )
        {
            final Rectangle b = gd.getDefaultConfiguration().getBounds();
            if( b.contains( cx, cy ) ) return b;
        }
        return GraphicsEnvironment.getLocalGraphicsEnvironment()
                                  .getDefaultScreenDevice()
                                  .getDefaultConfiguration()
                                  .getBounds();
    }
}

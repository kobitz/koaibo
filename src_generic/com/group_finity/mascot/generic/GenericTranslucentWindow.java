package com.group_finity.mascot.generic;

import java.awt.Component;
import java.awt.Graphics;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JWindow;

import com.group_finity.mascot.image.NativeImage;
import com.group_finity.mascot.image.TranslucentWindow;
import com.sun.jna.examples.WindowUtils;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

class GenericTranslucentWindow extends JWindow implements TranslucentWindow {
    

	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * To view images.
	 */
	private volatile GenericNativeImage image;
	
	private JPanel panel;
    private static final boolean WL = Boolean.getBoolean("koaibo.wl");
    private volatile boolean shown;
    volatile boolean above = true;

    @Override public void setMascotLayer(boolean onTop) {
        if (!WL) {
            Type wanted = typeFor(onTop);
            if (getType() != wanted) {
                // The type is fixed while a native window exists, so rebuild it.
                boolean visible = super.isVisible();
                removeNotify();
                setType(wanted);
                maskAlpha = null;
                if (visible) { setVisible(true); updateImage(); }
            }
            setAlwaysOnTop(onTop);
            return;
        }
        above = onTop;
        if (surface != null) surface.changed();
    }
    /** X11 window managers keep managed windows on screen; a popup is left where we put it. */
    private static Type typeFor(boolean onTop) {
        return !WL && onTop && com.sun.jna.Platform.isLinux() ? Type.POPUP : Type.NORMAL;
    }
    @Override public boolean isVisible() { return WL ? shown : super.isVisible(); }
    @Override public boolean isShowing() { return WL ? shown : super.isShowing(); }
    @Override public void dispose() {
        shown = false;
        maskAlpha = null;
        super.dispose();
    }

    private volatile float alpha = 1.0f;
    private final WaylandSurface surface = WaylandSurface.enabled() ? new WaylandSurface(this) : null;

	public GenericTranslucentWindow() {
		super(WL ? null : WindowUtils.getAlphaCompatibleGraphicsConfiguration());
		this.init();
		setType(typeFor(true));

		this.panel = new JPanel() {
			/**
			 * 
			 */
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(final Graphics g) {
				GenericNativeImage displayed = getImage();
				if (displayed == null) return;
				// Linux translucent windows are not always cleared first, so frames would pile up.
				if (com.sun.jna.Platform.isLinux()) replacePixels((java.awt.Graphics2D) g.create(), displayed);
				else g.drawImage(displayed.getManagedImage(), 0, 0, null);
			}
		};
		this.setContentPane(this.panel);
	}

	private void init() {
		System.setProperty("sun.java2d.noddraw", "true");
		if (!com.sun.jna.Platform.isLinux()) System.setProperty("sun.java2d.opengl", "true");
	}

	/**
	 * A resized X11 window is empty until it is repainted, so on Linux the window only grows, in
	 * steps, and smaller frames leave a transparent click-through margin.
	 */
	@Override
	public void setBounds(int x, int y, int width, int height) {
		if (com.sun.jna.Platform.isLinux() && !WL && width > 0 && height > 0) {
			width = Math.max(getWidth(), (width + 63) / 64 * 64);
			height = Math.max(getHeight(), (height + 63) / 64 * 64);
		}
		super.setBounds(x, y, width, height);
	}

	@Override
	public void setVisible(final boolean b) {
        // GTK owns the toplevel. Do not map a second Swing window at compositor-selected coordinates.
        if (WL) {
            shown = b;
            if (b) surface.start();
            return;
        }
		// JNA's X11 transparency clears the window, then draws over a second connection, so every
		// frame blinks. Java's own per-pixel translucency draws offscreen and copies once.
		if (b && com.sun.jna.Platform.isLinux()) {
			setBackground(new java.awt.Color(0, 0, 0, 0));
			// An opaque pane paints a white box behind the mascot whenever Swing redraws it.
			((javax.swing.JComponent) getContentPane()).setOpaque(false);
			getRootPane().setOpaque(false);
		}
		super.setVisible(b);
		if (b && com.sun.jna.Platform.isLinux()) LinuxInputShape.clearNewArea(this);
		if (b) {
			if (!com.sun.jna.Platform.isLinux()) WindowUtils.setWindowTransparent(this, true);
            if (surface != null) surface.start();
		}
	}

	@Override
	protected void addImpl(final Component comp, final Object constraints, final int index) {
		super.addImpl(comp, constraints, index);
		if (comp instanceof JComponent) {
			final JComponent jcomp = (JComponent) comp;
			jcomp.setOpaque(false);
		}
	}

	public void setAlpha(final float alpha) {
        if (!WL) WindowUtils.setWindowAlpha(this, surface != null && surface.active ? 0f : alpha);
		this.alpha = alpha;
	}

	public float getAlpha() {
		return this.alpha;
	}
	
	@Override
	public Component asComponent() {
		return this;
	}

	@Override
	public String toString() {
		return "LayeredWindow[hashCode="+hashCode()+",bounds="+getBounds()+"]";
	}
	
	public GenericNativeImage getImage() {
		return this.image;
	}

	public void setImage(final NativeImage image) {
		this.image = (GenericNativeImage)image;
	}

    @Override public boolean showingImage(NativeImage candidate) {
        return candidate != null && candidate == image;
    }

    // Recoloring and tinting often leave the silhouette untouched. Compare every
    // alpha byte so mutable frames and changed transparent holes cannot go stale.
    private byte[] maskAlpha;
    private int[] maskRow;
    private int maskWidth;
    private boolean sameMask(java.awt.image.BufferedImage frame) {
        int width = frame.getWidth(), height = frame.getHeight();
        boolean same = maskAlpha != null && maskWidth == width && maskAlpha.length == width * height;
        if (!same) {
            maskWidth = width;
            maskRow = new int[width];
            maskAlpha = new byte[width * height];
        }
        for (int y = 0, at = 0; y < height; y++) {
            frame.getRGB(0, y, width, 1, maskRow, 0, width);
            for (int x = 0; x < width; x++, at++) {
                byte alpha = (byte)(maskRow[x] >>> 24);
                if (maskAlpha[at] != alpha) same = false;
                maskAlpha[at] = alpha;
            }
        }
        return same;
    }

	public void updateImage() {
        if (WL) { surface.changed(); return; }
        if (sameMask(image.getManagedImage())) { present(null); return; }
        present(image);
	}

    // Swing clears a translucent window on screen before painting it, which shows as a blink.
    // Replace the pixels in one copy instead. Expose events still go through paintComponent.
    private void overwrite() {
        GenericNativeImage displayed = getImage();
        java.awt.Graphics2D g = (java.awt.Graphics2D) panel.getGraphics();
        if (displayed == null || g == null) { repaint(); return; }
        replacePixels(g, displayed);
    }

    private void replacePixels(java.awt.Graphics2D g, GenericNativeImage displayed) {
        try {
            java.awt.image.BufferedImage frame = displayed.getManagedImage();
            g.setComposite(java.awt.AlphaComposite.Src);
            g.drawImage(frame, 0, 0, null);
            // A smaller frame must not leave the previous one around its edges.
            g.setColor(new java.awt.Color(0, 0, 0, 0));
            if (panel.getWidth() > frame.getWidth())
                g.fillRect(frame.getWidth(), 0, panel.getWidth() - frame.getWidth(), panel.getHeight());
            if (panel.getHeight() > frame.getHeight())
                g.fillRect(0, frame.getHeight(), panel.getWidth(), panel.getHeight() - frame.getHeight());
        } finally { g.dispose(); }
    }

    // Keep the click region and the pixels in step by updating both in the same event.
    private void present(GenericNativeImage reshape) {
        Runnable draw = () -> {
            if (reshape != null) {
                boolean clicksOnly = com.sun.jna.Platform.isLinux()
                        && LinuxInputShape.apply(this, reshape.getManagedImage());
                if (!clicksOnly) {
                    try { WindowUtils.setWindowMask(this, reshape.getIcon()); }
                    catch (RuntimeException | LinkageError failure) { maskAlpha = null; throw failure; }
                }
                validate();
            }
            if (surface != null) surface.changed();
            if (panel.isShowing()) {
                if (com.sun.jna.Platform.isLinux()) overwrite();
                else panel.paintImmediately(0, 0, panel.getWidth(), panel.getHeight());
                java.awt.Toolkit.getDefaultToolkit().sync();
            } else repaint();
        };
        if (javax.swing.SwingUtilities.isEventDispatchThread()) draw.run();
        else javax.swing.SwingUtilities.invokeLater(draw);
    }
}

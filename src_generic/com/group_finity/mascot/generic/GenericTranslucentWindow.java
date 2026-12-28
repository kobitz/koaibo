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
        if (!WL) { setAlwaysOnTop(onTop); return; }
        above = onTop;
        if (surface != null) surface.changed();
    }
    @Override public boolean isVisible() { return WL ? shown : super.isVisible(); }
    @Override public boolean isShowing() { return WL ? shown : super.isShowing(); }
    @Override public void dispose() {
        shown = false;
        super.dispose();
    }

    private volatile float alpha = 1.0f;
    private final WaylandSurface surface = WaylandSurface.enabled() ? new WaylandSurface(this) : null;

	public GenericTranslucentWindow() {
		super(WL ? null : WindowUtils.getAlphaCompatibleGraphicsConfiguration());
		this.init();

		this.panel = new JPanel() {
			/**
			 * 
			 */
			private static final long serialVersionUID = 1L;

			@Override
			protected void paintComponent(final Graphics g) {
				GenericNativeImage displayed = getImage();
				if (displayed != null) g.drawImage(displayed.getManagedImage(), 0, 0, null);
			}
		};
		this.setContentPane(this.panel);
	}

	private void init() {
		System.setProperty("sun.java2d.noddraw", "true");
		if (!com.sun.jna.Platform.isLinux()) System.setProperty("sun.java2d.opengl", "true");
	}

	@Override
	public void setVisible(final boolean b) {
        // GTK owns the toplevel. Do not map a second Swing window at compositor-selected coordinates.
        if (WL) {
            shown = b;
            if (b) surface.start();
            return;
        }
		super.setVisible(b);
		if (b) {
			WindowUtils.setWindowTransparent(this, true);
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

	public void updateImage() {
        if (WL) { surface.changed(); return; }
		WindowUtils.setWindowMask(this, this.getImage().getIcon());
		validate();
        if (surface != null) surface.changed();
		this.repaint();
	}
}

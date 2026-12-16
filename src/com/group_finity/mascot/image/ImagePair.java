package com.group_finity.mascot.image;

import java.lang.ref.WeakReference;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 *
 * A sprite facing left and facing right. When a pack gives no separate right-facing art, the right image is the left
 * one mirrored. That mirror is made on demand and held weakly, so only frames some mascot is actually showing facing
 * right stay in memory (a mirrored copy costs a second heap bitmap plus a second native bitmap).
 */
public class ImagePair {

	private final MascotImage leftImage;

	/** Dedicated right-facing art, or null when the right image is the mirrored left. */
	private final MascotImage rightImage;

	private volatile WeakReference<MascotImage> mirrored = new WeakReference<>(null);
	private volatile int mirrorBuilds;

	public ImagePair(final MascotImage leftImage, final MascotImage rightImage) {
		this.leftImage = leftImage;
		this.rightImage = rightImage;
	}

	/** A pair whose right image is {@code left} mirrored, created when first needed. */
	public static ImagePair mirrored(final MascotImage left) {
		return new ImagePair(left, null);
	}

	public MascotImage getImage(final boolean lookRight) {
		return lookRight ? this.getRightImage() : this.getLeftImage();
	}

	private MascotImage getLeftImage() {
		return this.leftImage;
	}

	private MascotImage getRightImage() {
		if (rightImage != null) return rightImage;
		MascotImage made = mirrored.get();
		if (made != null) return made;
		synchronized (this) {
			made = mirrored.get();
			if (made == null) {
				made = new MascotImage(ImagePairLoader.flip(leftImage.getBufferedImage()), new java.awt.Point(0, 0),
					leftImage.getLightRgb());
				made.setSource(leftImage.getSourcePath(), true);
				mirrored = new WeakReference<>(made);
				mirrorBuilds++;
			}
			return made;
		}
	}

	/** Whether the mirrored image currently exists (tests and diagnostics). */
	boolean mirrorLoaded() { return rightImage == null && mirrored.get() != null; }

	/** How many times the mirror has been built (tests and diagnostics). */
	int mirrorBuilds() { return mirrorBuilds; }
}

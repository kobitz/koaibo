package com.group_finity.mascot.environment;

import java.awt.Point;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

public interface Border {

	public boolean isOn(Point location);

	public Point move(Point location);

	/** If travel along this border crosses a covered section, return where support ends. */
	default Point lostContact(int fromX, int fromY, Point to) {
		return null;
	}
}

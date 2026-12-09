package com.group_finity.mascot.environment;

import java.awt.Rectangle;

/**
 * Pairs a DXGI output, which is in physical pixels, with an AWT monitor, which is in scaled user space.
 * Kept free of native code so it can be tested on any platform.
 */
final class DesktopOutputMatch
{
    private DesktopOutputMatch() { }

    /**
     * True when the physical output rectangle is this AWT monitor at the given display scale.
     * Size and origin must both agree, so identical monitors side by side are not confused.
     */
    static boolean matches( final Rectangle physical, final Rectangle awt, final double scaleX, final double scaleY )
    {
        if( physical.equals( awt ) ) return true;
        if( !usable( scaleX ) || !usable( scaleY ) ) return false;
        // AWT rounds each scaled value to whole pixels, which can be off by up to about one scale step.
        final double toleranceX = Math.ceil( scaleX ) + 1, toleranceY = Math.ceil( scaleY ) + 1;
        return Math.abs( physical.width - awt.width * scaleX ) <= toleranceX
            && Math.abs( physical.height - awt.height * scaleY ) <= toleranceY
            && Math.abs( physical.x - awt.x * scaleX ) <= toleranceX
            && Math.abs( physical.y - awt.y * scaleY ) <= toleranceY;
    }

    private static boolean usable( final double scale )
    {
        return Double.isFinite( scale ) && scale >= 1 && scale <= 8;
    }
}

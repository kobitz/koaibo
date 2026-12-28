package com.group_finity.mascot.image;

import java.awt.Component;
import java.awt.Rectangle;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

public interface TranslucentWindow
{
    public Component asComponent( );

    public void setImage( NativeImage image );

    public void updateImage( );

    /** True only if the current native shape and pixels can be reused while moving. */
    default boolean showingImage(NativeImage image) { return false; }

    /**
     * Present a bitmap with its screen bounds. Windows submits both in one
     * native update. The default uses the component's normal repaint path.
     */
    default void updateImage( NativeImage image, Rectangle bounds )
    {
        setImage( image );
        updateImage( bounds );
    }

    default void updateImage( Rectangle bounds )
    {
        asComponent( ).setBounds( bounds );
        updateImage( );
    }

    /** Raise this window above other windows. */
    default void bringToFront( )
    {
        if( asComponent( ) instanceof java.awt.Window )
            ( (java.awt.Window) asComponent( ) ).toFront( );
    }

    public void dispose( );
    
    public void setAlwaysOnTop( boolean onTop );

    default void setMascotLayer(boolean onTop) { setAlwaysOnTop(onTop); }
}

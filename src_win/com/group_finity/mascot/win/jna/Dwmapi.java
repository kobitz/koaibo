package com.group_finity.mascot.win.jna;

import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.win32.StdCallLibrary;

/**
 * Wraps up Dwmapi to get access to the new Cloaked variable.
 * 
 * Visit kilkakon.com/shimeji for updates
 * @author Kilkakon
 */
public interface Dwmapi extends StdCallLibrary
{
    Dwmapi INSTANCE = (Dwmapi) Native.loadLibrary( "Dwmapi", Dwmapi.class );
    
    int DWMWA_CLOAKED = 14;
    int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    int DWMWA_CAPTION_COLOR = 35;
    int DWMWA_TEXT_COLOR = 36;
    
    NativeLong DwmGetWindowAttribute( Pointer hwnd, int dwAttribute, LongByReference pvAttribute, int cbAttribute );

    int DwmSetWindowAttribute( Pointer hwnd, int attribute, IntByReference value, int size );
}

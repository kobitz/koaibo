package com.group_finity.mascot;

import com.group_finity.mascot.win.jna.Dwmapi;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.ptr.IntByReference;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowEvent;

/** Styles native captions while keeping window movement, snapping and controls in Windows. */
final class WindowTitleBars
{
    private static boolean installed;
    private static boolean unavailable;

    private WindowTitleBars() { }

    static synchronized void install()
    {
        if( installed || GraphicsEnvironment.isHeadless() || !Platform.isWindows() )
            return;

        Toolkit.getDefaultToolkit().addAWTEventListener( event -> {
            if( event instanceof WindowEvent windowEvent && event.getID() == WindowEvent.WINDOW_OPENED )
                apply( windowEvent.getWindow() );
        }, AWTEvent.WINDOW_EVENT_MASK );
        installed = true;
    }

    static void refresh()
    {
        if( !installed )
            return;
        if( !EventQueue.isDispatchThread() )
        {
            EventQueue.invokeLater( WindowTitleBars::refresh );
            return;
        }
        for( final Window window : Window.getWindows() )
            apply( window );
    }

    private static void apply( final Window window )
    {
        final boolean decorated = window instanceof Frame frame && !frame.isUndecorated()
                || window instanceof Dialog dialog && !dialog.isUndecorated();
        if( unavailable || !decorated || !window.isShowing() )
            return;

        try
        {
            final var handle = Native.getWindowPointer( window );
            final Color caption = SettingsLook.RAIL;
            final boolean dark = 299 * caption.getRed() + 587 * caption.getGreen()
                    + 114 * caption.getBlue() < 128_000;
            final var value = new IntByReference( dark ? 1 : 0 );
            final var composer = Dwmapi.INSTANCE;
            // Older Windows versions can ignore the explicit colors and use their native caption.
            composer.DwmSetWindowAttribute( handle, Dwmapi.DWMWA_USE_IMMERSIVE_DARK_MODE, value, Integer.BYTES );
            value.setValue( colorRef( caption ) );
            composer.DwmSetWindowAttribute( handle, Dwmapi.DWMWA_CAPTION_COLOR, value, Integer.BYTES );
            value.setValue( colorRef( SettingsLook.TEXT ) );
            composer.DwmSetWindowAttribute( handle, Dwmapi.DWMWA_TEXT_COLOR, value, Integer.BYTES );
        }
        catch( final LinkageError error )
        {
            unavailable = true;
        }
    }

    private static int colorRef( final Color color )
    {
        return color.getRed() | color.getGreen() << 8 | color.getBlue() << 16;
    }
}

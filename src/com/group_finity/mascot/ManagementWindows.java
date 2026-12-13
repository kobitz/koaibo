package com.group_finity.mascot;

import java.awt.Window;
import javax.swing.SwingUtilities;

/**
 * Settings, the Mascot Library and the Build windows are independent windows with their own taskbar
 * buttons. Each saves and cancels on its own; after a save this tells the others to re-read shared state.
 */
final class ManagementWindows
{
    private ManagementWindows() {}

    /** Live update of every other open management window. Safe from any thread. */
    static void refreshAll()
    {
        if( !SwingUtilities.isEventDispatchThread() )
        {
            SwingUtilities.invokeLater( ManagementWindows::refreshAll );
            return;
        }
        for( final Window window : Window.getWindows() )
        {
            if( !window.isDisplayable() ) continue;
            if( window instanceof MascotLibraryWindow library ) library.refreshFromOthers();
            else if( window instanceof SettingsWindow settings ) settings.refreshLibraryCount();
            else if( window instanceof BattleBuildWindow build ) build.refreshFromOthers();
            else if( window instanceof CapsuleStorageWindow storage ) storage.refreshFromOthers();
        }
    }
}

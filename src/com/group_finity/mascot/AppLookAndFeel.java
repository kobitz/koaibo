package com.group_finity.mascot;

import java.awt.Color;
import java.awt.Font;
import java.util.Enumeration;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.MetalLookAndFeel;

/**
 * Built-in, redistributable look and feel for dialogs not explicitly drawn by
 * SettingsLook. No third-party UI delegate or window decoration is required.
 */
final class AppLookAndFeel
{
    private static FontUIResource appFont;

    private AppLookAndFeel() { }

    static void install( final Font font ) throws javax.swing.UnsupportedLookAndFeelException
    {
        JFrame.setDefaultLookAndFeelDecorated( false );
        JDialog.setDefaultLookAndFeelDecorated( false );
        UIManager.setLookAndFeel( new MetalLookAndFeel() );
        appFont = new FontUIResource( font );
        for( final Enumeration<Object> keys = UIManager.getLookAndFeelDefaults().keys();
             keys.hasMoreElements(); )
        {
            final Object key = keys.nextElement();
            if( UIManager.getLookAndFeelDefaults().get( key ) instanceof FontUIResource )
                UIManager.put( key, appFont );
        }
        applyPalette();
    }

    /** Refresh defaults for subsequently opened dialogs when a palette is previewed. */
    static void applyPalette()
    {
        final ColorUIResource root = color( SettingsLook.ROOT );
        final ColorUIResource rail = color( SettingsLook.RAIL );
        final ColorUIResource field = color( SettingsLook.FIELD );
        final ColorUIResource text = color( SettingsLook.TEXT );
        final ColorUIResource muted = color( SettingsLook.MUTED );
        final ColorUIResource accent = color( SettingsLook.ACCENT );
        final ColorUIResource selection = color( SettingsLook.SELECTED );
        final ColorUIResource outline = color( SettingsLook.OUTLINE );

        defaults( root, "control", "Panel.background", "OptionPane.background",
                "FileChooser.background", "ColorChooser.background", "Viewport.background" );
        defaults( rail, "Menu.background", "MenuItem.background", "CheckBoxMenuItem.background",
                "RadioButtonMenuItem.background", "PopupMenu.background", "ToolTip.background",
                "TabbedPane.background", "ScrollPane.background", "Button.background",
                "ToggleButton.background", "CheckBox.background", "RadioButton.background" );
        defaults( field, "TextField.background", "FormattedTextField.background",
                "PasswordField.background", "TextArea.background", "TextPane.background",
                "EditorPane.background", "ComboBox.background", "List.background",
                "Table.background", "Tree.background", "Spinner.background" );
        defaults( text, "controlText", "textText", "Label.foreground", "Button.foreground",
                "ToggleButton.foreground", "CheckBox.foreground", "RadioButton.foreground",
                "Menu.foreground", "MenuItem.foreground", "CheckBoxMenuItem.foreground",
                "RadioButtonMenuItem.foreground", "OptionPane.messageForeground",
                "TextField.foreground", "FormattedTextField.foreground", "PasswordField.foreground",
                "TextArea.foreground", "TextPane.foreground", "EditorPane.foreground",
                "List.foreground", "Table.foreground", "Tree.foreground",
                "ComboBox.foreground", "TabbedPane.foreground", "ToolTip.foreground" );
        defaults( muted, "Label.disabledForeground", "MenuItem.disabledForeground",
                "CheckBoxMenuItem.disabledForeground", "RadioButtonMenuItem.disabledForeground" );
        defaults( selection, "List.selectionBackground", "Table.selectionBackground",
                "Tree.selectionBackground", "TextField.selectionBackground",
                "TextArea.selectionBackground", "TextPane.selectionBackground" );
        defaults( accent, "List.selectionForeground", "Table.selectionForeground",
                "Tree.selectionForeground", "TextField.selectionForeground",
                "TextArea.selectionForeground", "TextPane.selectionForeground" );
        // Metal otherwise paints pale beveled highlights around standard
        // dialogs even when their surfaces use a dark palette.
        defaults( outline, "controlShadow", "controlDkShadow", "controlHighlight",
                "controlLtHighlight", "primaryControlShadow", "Separator.foreground" );
        defaults( accent, "focus", "primaryControl" );
    }

    private static ColorUIResource color( final Color color )
    {
        return new ColorUIResource( color );
    }

    private static void defaults( final ColorUIResource color, final String... keys )
    {
        for( final String key : keys ) UIManager.put( key, color );
    }
}

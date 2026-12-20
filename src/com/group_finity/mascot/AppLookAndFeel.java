package com.group_finity.mascot;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Enumeration;
import javax.swing.Icon;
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
public final class AppLookAndFeel
{
    private static FontUIResource appFont;

    private AppLookAndFeel() { }

    public static void install( final Font font ) throws javax.swing.UnsupportedLookAndFeelException
    {
        JFrame.setDefaultLookAndFeelDecorated( false );
        JDialog.setDefaultLookAndFeelDecorated( false );
        UIManager.setLookAndFeel( new MetalLookAndFeel() );
        // Standard dialogs created by Swing use these same flat controls as
        // the modern settings pages. This replaces Metal's glossy buttons and
        // light tabs without touching application-specific control handlers.
        UIManager.put( "ButtonUI", KoaiboButtonUI.class.getName() );
        UIManager.put( "TabbedPaneUI", SettingsLook.FlatTabsUI.class.getName() );
        UIManager.put( "SliderUI", KoaiboSliderUI.class.getName() );
        UIManager.put( "ScrollBarUI", KoaiboScrollBarUI.class.getName() );
        UIManager.put( "ComboBoxUI", KoaiboComboBoxUI.class.getName() );
        UIManager.put( "CheckBoxUI", javax.swing.plaf.basic.BasicCheckBoxUI.class.getName() );
        UIManager.put( "RadioButtonUI", javax.swing.plaf.basic.BasicRadioButtonUI.class.getName() );
        UIManager.put( "CheckBox.icon", new KoaiboControls.ToggleIcon( false ) );
        UIManager.put( "RadioButton.icon", new KoaiboControls.ToggleIcon( true ) );
        final KoaiboControls.FieldBorder fieldBorder = new KoaiboControls.FieldBorder();
        for( final String key : new String[]{ "TextField.border", "FormattedTextField.border",
                "PasswordField.border", "ComboBox.border", "Spinner.border",
                "TitledBorder.border" } )
            UIManager.put( key, fieldBorder );
        UIManager.put( "ScrollBar.width", 14 );
        UIManager.put( "ScrollBar.minimumThumbSize", new Dimension( 10, 20 ) );
        UIManager.put( "OptionPane.questionIcon", new StatusIcon( "?", null ) );
        UIManager.put( "OptionPane.informationIcon", new StatusIcon( "i", null ) );
        UIManager.put( "OptionPane.warningIcon", new StatusIcon( "!", new Color( 240, 184, 96 ) ) );
        UIManager.put( "OptionPane.errorIcon", new StatusIcon( "!", new Color( 240, 124, 136 ) ) );
        appFont = new FontUIResource( font );
        for( final Enumeration<Object> keys = UIManager.getLookAndFeelDefaults().keys();
             keys.hasMoreElements(); )
        {
            final Object key = keys.nextElement();
            if( UIManager.getLookAndFeelDefaults().get( key ) instanceof FontUIResource )
                UIManager.put( key, appFont );
        }
        WindowTitleBars.install();
        applyPalette();
    }

    public static void applyStandardPalette( final boolean light )
    {
        SettingsLook.applyPalette( light ? AppearancePalettes.LIGHT : AppearancePalettes.DARK );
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
                "FileChooser.background", "ColorChooser.background", "Viewport.background",
                "Slider.background" );
        defaults( rail, "Menu.background", "MenuItem.background", "CheckBoxMenuItem.background",
                "RadioButtonMenuItem.background", "PopupMenu.background", "ToolTip.background",
                "TabbedPane.background", "ScrollPane.background", "Button.background",
                "ToggleButton.background", "CheckBox.background", "RadioButton.background" );
        defaults( field, "ComboBox.buttonBackground", "ComboBox.disabledBackground",
                "Spinner.arrowButtonBackground", "TextField.inactiveBackground" );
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
                "CheckBoxMenuItem.disabledForeground", "RadioButtonMenuItem.disabledForeground",
                "Button.disabledText", "TitledBorder.titleColor" );
        defaults( selection, "List.selectionBackground", "Table.selectionBackground",
                "Tree.selectionBackground", "TextField.selectionBackground",
                "TextArea.selectionBackground", "TextPane.selectionBackground" );
        defaults( selection, "ComboBox.selectionBackground" );
        defaults( accent, "List.selectionForeground", "Table.selectionForeground",
                "Tree.selectionForeground", "TextField.selectionForeground",
                "TextArea.selectionForeground", "TextPane.selectionForeground" );
        defaults( accent, "ComboBox.selectionForeground" );
        // Metal otherwise paints pale beveled highlights around standard
        // dialogs even when their surfaces use a dark palette.
        defaults( outline, "controlShadow", "controlDkShadow", "controlHighlight",
                "controlLtHighlight", "primaryControlShadow", "Separator.foreground",
                "ComboBox.buttonShadow", "ComboBox.buttonDarkShadow",
                "ComboBox.buttonHighlight", "Spinner.arrowButtonBorderColor" );
        defaults( accent, "focus", "primaryControl" );
        WindowTitleBars.refresh();
    }

    private static ColorUIResource color( final Color color )
    {
        return new ColorUIResource( color );
    }

    private static void defaults( final ColorUIResource color, final String... keys )
    {
        for( final String key : keys ) UIManager.put( key, color );
    }

    private static final class StatusIcon implements Icon
    {
        private final String glyph;
        private final Color fixedColor;

        StatusIcon( final String glyph, final Color fixedColor )
        {
            this.glyph = glyph;
            this.fixedColor = fixedColor;
        }

        @Override public int getIconWidth() { return 32; }
        @Override public int getIconHeight() { return 32; }

        @Override public void paintIcon( final Component component, final Graphics graphics,
                                         final int x, final int y )
        {
            final Graphics2D g = (Graphics2D) graphics.create();
            try
            {
                g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON );
                final Color highlight = fixedColor == null ? SettingsLook.ACCENT : fixedColor;
                g.setColor( SettingsLook.FIELD );
                g.fillRoundRect( x + 1, y + 1, 29, 29, 10, 10 );
                g.setColor( highlight );
                g.drawRoundRect( x + 1, y + 1, 29, 29, 10, 10 );
                g.setFont( new Font( "SansSerif", Font.BOLD, 19 ) );
                final FontMetrics metrics = g.getFontMetrics();
                g.drawString( glyph, x + ( 32 - metrics.stringWidth( glyph ) ) / 2,
                        y + ( 32 - metrics.getHeight() ) / 2 + metrics.getAscent() );
            }
            finally { g.dispose(); }
        }
    }
}

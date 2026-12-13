package com.group_finity.mascot;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JCheckBox;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.JPopupMenu;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JScrollBar;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ButtonUI;

/** Headless coverage for local menu styling without rebuilding menu actions. */
public final class MenuStyleTest
{
    private static int checks;

    private static void check( final boolean value, final String message )
    {
        checks++;
        if( !value ) throw new AssertionError( message );
    }

    private static final class EmbeddedRow extends JMenuItem { }

    public static void main( final String[] args ) throws Exception
    {
        SwingUtilities.invokeAndWait( () ->
        {
            try { AppLookAndFeel.install( new Font( "SansSerif", Font.PLAIN, 13 ) ); }
            catch( final javax.swing.UnsupportedLookAndFeelException error )
            { throw new AssertionError( "the built-in UI must initialize", error ); }
            check( javax.swing.UIManager.getLookAndFeel() instanceof javax.swing.plaf.metal.MetalLookAndFeel,
                    "the app no longer initializes the third-party look and feel" );
            final JButton dialogButton = new JButton( "Confirm" );
            check( dialogButton.getUI() instanceof KoaiboButtonUI,
                    "standard confirmation/chooser buttons receive koaibo styling" );
            check( new JTabbedPane().getUI() instanceof SettingsLook.FlatTabsUI,
                    "standard color-chooser tabs use the flat appearance" );
            final JSlider dialogSlider = new JSlider( 0, 100, 40 );
            check( dialogSlider.getUI() instanceof KoaiboSliderUI,
                    "color chooser and Settings sliders share a flat delegate" );
            check( !dialogSlider.isOpaque(),
                    "HSV sliders let the chooser panel show through" );
            dialogSlider.setOpaque( true );
            dialogSlider.setBackground( java.awt.Color.WHITE );
            dialogSlider.setSize( 180, 32 );
            final BufferedImage hsvPixels = new BufferedImage( 180, 32, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D hsvGraphics = hsvPixels.createGraphics();
            dialogSlider.paint( hsvGraphics );
            hsvGraphics.dispose();
            check( hsvPixels.getRGB( 4, 2 ) == SettingsLook.ROOT.getRGB(),
                    "opaque chooser sliders paint theme background, not white" );
            dialogSlider.setValue( 70 );
            check( dialogSlider.getValue() == 70, "themed slider retains its value model" );
            final JScrollBar dialogScrollbar = new JScrollBar();
            check( dialogScrollbar.getUI() instanceof KoaiboScrollBarUI,
                    "file chooser scrollbars use the palette-aware delegate" );
            dialogScrollbar.setValues( 25, 10, 0, 100 );
            check( dialogScrollbar.getValue() == 25, "themed scrollbar retains its range model" );
            final JCheckBox dialogCheck = new JCheckBox( "Enabled", true );
            final JRadioButton dialogRadio = new JRadioButton( "Hue", true );
            check( javax.swing.UIManager.getIcon( "CheckBox.icon" ) instanceof KoaiboControls.ToggleIcon
                    && javax.swing.UIManager.getIcon( "RadioButton.icon" ) instanceof KoaiboControls.ToggleIcon,
                    "checkboxes and radio buttons have unified toggle artwork" );
            check( dialogCheck.getUI() instanceof javax.swing.plaf.basic.BasicCheckBoxUI
                    && dialogRadio.getUI() instanceof javax.swing.plaf.basic.BasicRadioButtonUI,
                    "standard toggles use the lightweight basic delegates" );
            dialogCheck.doClick();
            check( !dialogCheck.isSelected(), "themed checkbox still toggles normally" );
            final JComboBox<String> dialogCombo = new JComboBox<>( new String[]{ "Koaibo Dark", "Light" } );
            check( dialogCombo.getUI() instanceof KoaiboComboBoxUI,
                    "dropdowns use the palette-aware arrow and background" );
            dialogCombo.setSelectedIndex( 1 );
            check( "Light".equals( dialogCombo.getSelectedItem() ),
                    "themed dropdown keeps its selection model" );
            final JTextField dialogEntry = new JTextField( "test" );
            check( dialogEntry.getBorder() instanceof KoaiboControls.FieldBorder,
                    "text entry borders inherit the muted palette outline" );
            check( new JSpinner().getBorder() instanceof KoaiboControls.FieldBorder
                    && javax.swing.UIManager.getBorder( "TitledBorder.border" )
                    instanceof KoaiboControls.FieldBorder,
                    "numeric and chooser-panel outlines share the palette border" );
            final BufferedImage fieldPixels = new BufferedImage( 120, 28, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D fieldPaint = fieldPixels.createGraphics();
            dialogEntry.getBorder().paintBorder( dialogEntry, fieldPaint, 0, 0, 120, 28 );
            fieldPaint.dispose();
            check( ( fieldPixels.getRGB( 40, 0 ) & 0xffffff )
                    == ( SettingsLook.OUTLINE.getRGB() & 0xffffff ),
                    "field outline paints with the theme instead of bright white" );
            SettingsLook.applyPalette( AppearancePalettes.LIGHT );
            AppLookAndFeel.applyPalette();
            final BufferedImage lightOutline = new BufferedImage( 120, 28, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D lightGraphics = lightOutline.createGraphics();
            dialogEntry.getBorder().paintBorder( dialogEntry, lightGraphics, 0, 0, 120, 28 );
            lightGraphics.dispose();
            check( ( lightOutline.getRGB( 40, 0 ) & 0xffffff )
                    == ( AppearancePalettes.LIGHT.get( 4 ).getRGB() & 0xffffff ),
                    "existing field borders repaint with a newly selected palette" );
            SettingsLook.applyPalette( AppearancePalettes.DARK );
            AppLookAndFeel.applyPalette();
            check( javax.swing.UIManager.getIcon( "OptionPane.questionIcon" ).getIconWidth() == 32
                    && javax.swing.UIManager.getIcon( "OptionPane.warningIcon" ).getIconHeight() == 32,
                    "standard dialogs use the compact status icons" );
            dialogButton.setSize( 120, 34 );
            final BufferedImage buttonPixels = new BufferedImage( 120, 34, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D buttonPaint = buttonPixels.createGraphics();
            dialogButton.paint( buttonPaint );
            buttonPaint.dispose();
            check( buttonPixels.getRGB( 10, 8 ) == SettingsLook.RAIL.getRGB(),
                    "dialog button uses a dark, non-gradient surface" );
            for( final AppearancePalettes.Palette palette : AppearancePalettes.PRESETS )
            {
                SettingsLook.applyPalette( palette );
                final JButton disabledCall = new JButton( "Call Another" );
                disabledCall.setEnabled( false );
                SettingsLook.styleButton( disabledCall, false );
                disabledCall.setSize( 160, 34 );
                final BufferedImage disabledPixels = new BufferedImage( 160, 34,
                        BufferedImage.TYPE_INT_ARGB );
                final Graphics2D disabledPaint = disabledPixels.createGraphics();
                disabledCall.paint( disabledPaint );
                disabledPaint.dispose();
                final int visibleText = SettingsLook.disabledButtonTextColor().getRGB();
                boolean paintedText = false;
                for( int y = 5; y < 29 && !paintedText; y++ )
                    for( int x = 10; x < 150; x++ )
                        if( disabledPixels.getRGB( x, y ) == visibleText )
                        {
                            paintedText = true;
                            break;
                        }
                check( paintedText, "disabled Call Another text uses legible theme color: " + palette.id() );
                check( textContrast( SettingsLook.disabledButtonTextColor(), SettingsLook.OUTLINE ) >= 4.5,
                        "disabled button text contrasts with its fill: " + palette.id() );
                check( !disabledCall.isEnabled(), "disabled Call Another stays noninteractive" );
            }
            SettingsLook.applyPalette( AppearancePalettes.DARK );
            AppLookAndFeel.applyPalette();
            check( SettingsLook.TEXT.equals( javax.swing.UIManager.getColor( "Label.foreground" ) ),
                    "standard dialogs inherit the modern palette" );
            SettingsLook.applyPalette( AppearancePalettes.LIGHT );
            AppLookAndFeel.applyPalette();
            check( AppearancePalettes.LIGHT.get( 7 ).equals(
                            javax.swing.UIManager.getColor( "Label.foreground" ) )
                            && AppearancePalettes.LIGHT.get( 0 ).equals(
                            javax.swing.UIManager.getColor( "OptionPane.background" ) ),
                    "standard dialogs follow the light appearance preset" );
            SettingsLook.applyPalette( AppearancePalettes.DARK );
            AppLookAndFeel.applyPalette();
            final JPopupMenu popup = new JPopupMenu();
            final JPanel header = MenuStyle.header( "koaibo", "MASCOT 1 | ACTIVE", 36 );
            final int headerHeight = header.getPreferredSize().height;
            header.setSize( 220, headerHeight );
            header.doLayout();
            final BufferedImage headerPixels = new BufferedImage( 220, headerHeight,
                    BufferedImage.TYPE_INT_ARGB );
            final Graphics2D headerGraphics = headerPixels.createGraphics();
            header.paint( headerGraphics );
            headerGraphics.dispose();
            check( headerPixels.getRGB( 110, headerHeight - 1 ) == SettingsLook.RAIL.getRGB(),
                    "tray brand header has no stray dividing line above Call Mascot" );
            final JMenuItem action = new JMenuItem( "Follow Cursor" );
            final int[] invoked = { 0 };
            action.addActionListener( e -> invoked[0]++ );
            final JCheckBoxMenuItem enabled = new JCheckBoxMenuItem( "Assistant Mode", true );
            final JMenu nested = new JMenu( "Behaviours" );
            nested.add( new JMenuItem( "Stand" ) );
            final EmbeddedRow custom = new EmbeddedRow();
            final ButtonUI originalUI = custom.getUI();
            popup.add( header );
            popup.add( action );
            popup.add( enabled );
            popup.add( nested );
            popup.add( custom );
            MenuStyle.popup( popup );
            check( popup.getComponent( 0 ) == header, "non-interactive header stays first" );
            check( SettingsLook.RAIL.equals( popup.getBackground() ), "popup uses koaibo rail color" );
            check( SettingsLook.RAIL.equals( nested.getPopupMenu().getBackground() ),
                    "nested menus inherit the same palette" );
            check( enabled.isSelected(), "restyling preserves selected toggles" );
            check( custom.getUI() == originalUI, "embedded control row keeps its UI delegate" );
            check( action.getPreferredSize().height >= 29, "command rows have a comfortable hit area" );
            check( enabled.getPreferredSize().height == action.getPreferredSize().height,
                    "toggle and command rows share the same alignment" );
            check( popup.getUI().getClass() == javax.swing.plaf.basic.BasicPopupMenuUI.class,
                    "styled popups bypass NimROD's native popup rendering" );
            check( popup.getBorder().getBorderInsets( popup ).left >= 7,
                    "rounded popup keeps its content away from clipped corners" );
            final BufferedImage borderPixels = new BufferedImage( 210, 90, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D borderGraphics = borderPixels.createGraphics();
            borderGraphics.setColor( SettingsLook.RAIL );
            borderGraphics.fillRect( 0, 0, 210, 90 );
            popup.getBorder().paintBorder( popup, borderGraphics, 0, 0, 210, 90 );
            borderGraphics.dispose();
            check( borderPixels.getRGB( 0, 20 ) != java.awt.Color.WHITE.getRGB()
                    && borderPixels.getRGB( 60, 0 ) != java.awt.Color.WHITE.getRGB(),
                    "the popup border has no forced pale fringe at the top or left" );
            final JPopupMenu mascotMenu = new JPopupMenu();
            mascotMenu.add( new JMenuItem( "Stand" ) );
            MenuStyle.mascotPopup( mascotMenu );
            final BufferedImage mascotBorder = new BufferedImage( 210, 90, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D mascotGraphics = mascotBorder.createGraphics();
            mascotMenu.getBorder().paintBorder( mascotMenu, mascotGraphics, 0, 0, 210, 90 );
            mascotGraphics.dispose();
            check( ( mascotBorder.getRGB( 209, 89 ) >>> 24 ) != 0,
                    "mascot context menu keeps a pointed lower-right anchor" );
            for( final MenuStyle.PointerCorner corner : MenuStyle.PointerCorner.values() )
            {
                MenuStyle.setPointerCorner( mascotMenu, corner );
                final BufferedImage corners = new BufferedImage( 210, 90, BufferedImage.TYPE_INT_ARGB );
                final Graphics2D g = corners.createGraphics();
                mascotMenu.getBorder().paintBorder( mascotMenu, g, 0, 0, 210, 90 );
                g.dispose();
                final int x = corner == MenuStyle.PointerCorner.TOP_LEFT
                        || corner == MenuStyle.PointerCorner.BOTTOM_LEFT ? 0 : 209;
                final int y = corner == MenuStyle.PointerCorner.TOP_LEFT
                        || corner == MenuStyle.PointerCorner.TOP_RIGHT ? 0 : 89;
                check( ( corners.getRGB( x, y ) >>> 24 ) > 0,
                        "pointed corner is drawn at " + corner );
            }
            check( MenuStyle.PointerCorner.BOTTOM_RIGHT == MenuStyle.closestCorner(
                    new Point( 800, 600 ), new Point( 600, 300 ), new Dimension( 200, 300 ) ),
                    "up-left popup points from lower-right" );
            check( MenuStyle.PointerCorner.TOP_LEFT == MenuStyle.closestCorner(
                    new Point( 40, 50 ), new Point( 40, 50 ), new Dimension( 200, 300 ) ),
                    "down-right popup points from upper-left" );
            check( MenuStyle.PointerCorner.TOP_RIGHT == MenuStyle.closestCorner(
                    new Point( 800, 50 ), new Point( 600, 50 ), new Dimension( 200, 300 ) ),
                    "down-left popup points from upper-right" );
            check( MenuStyle.PointerCorner.BOTTOM_LEFT == MenuStyle.closestCorner(
                    new Point( 40, 600 ), new Point( 40, 300 ), new Dimension( 200, 300 ) ),
                    "up-right popup points from lower-left" );
            check( new Point( 600, 300 ).equals( MenuStyle.mascotPopupLocation(
                    new Point( 800, 600 ), new java.awt.Dimension( 200, 300 ),
                    new Rectangle( 0, 0, 1920, 1080 ) ) ),
                    "menu opens up-left with its bottom-right corner on the click" );
            check( new Point( 40, 50 ).equals( MenuStyle.mascotPopupLocation(
                    new Point( 40, 50 ), new java.awt.Dimension( 200, 300 ),
                    new Rectangle( 0, 0, 1920, 1080 ) ) ),
                    "menu flips into view near the upper-left monitor edge" );
            check( new Point( -1200, 400 ).equals( MenuStyle.mascotPopupLocation(
                    new Point( -1000, 700 ), new java.awt.Dimension( 200, 300 ),
                    new Rectangle( -1920, 0, 1920, 1080 ) ) ),
                    "the click anchor also works on monitors with negative coordinates" );
            final BufferedImage painted = new BufferedImage( 210, 30, BufferedImage.TYPE_INT_ARGB );
            enabled.setSize( 210, 30 );
            final Graphics2D graphics = painted.createGraphics();
            enabled.paint( graphics );
            graphics.dispose();
            check( painted.getRGB( 7, 15 ) == SettingsLook.RAIL.getRGB(),
                    "no old checkbox gutter is painted at the left" );
            check( painted.getRGB( 184, 15 ) == SettingsLook.ACCENT.getRGB(),
                    "enabled switches are rendered at the right edge" );
            final BufferedImage sprite = new BufferedImage( 80, 80, BufferedImage.TYPE_INT_ARGB );
            for( int y = 30; y < 50; y++ )
                for( int x = 4; x < 24; x++ ) sprite.setRGB( x, y, 0xff88e5ff );
            final BufferedImage avatar = MenuStyle.cropThumbnail( sprite, 36 );
            check( avatar.getWidth() == 36 && avatar.getHeight() == 36,
                    "mascot thumbnails use a fixed menu avatar size" );
            check( ( avatar.getRGB( 18, 18 ) >>> 24 ) > 0
                    && ( avatar.getRGB( 0, 0 ) >>> 24 ) == 0,
                    "off-center sprite art is centered without its empty canvas" );
            action.doClick();
            check( invoked[0] == 1, "restyling preserves action handlers" );

            final int[] opened = { 0 };
            final JMenuItem identity = MenuStyle.mascotHeaderAction(
                    "__missing_test_sprite__", "koaibo", "Open Build", 36,
                    new MascotHealth.Snapshot(100, 27),
                    com.group_finity.mascot.effect.StatusBadge.Model.of("BURN", true, false, java.util.List.of(1)),
                    () -> opened[0]++ );
            final JMenuItem storage = MenuStyle.mascotHeaderAction(
                "__missing_storage_sprite__", "orb-capsule", "Storage", 36, null, null, () -> {});
            check("Storage".equals(storage.getAccessibleContext().getAccessibleDescription()),
                "an item badge has a storage action without an HP label");
            check(storage.getPreferredSize().height < identity.getPreferredSize().height,
                "a storage badge omits the battle readout");
            final JMenu oldSelection = new JMenu( "Desktop & Tools" );
            final JPopupMenu mascotPopup = new JPopupMenu();
            mascotPopup.add( identity );
            mascotPopup.add( oldSelection );
            MenuStyle.popup( mascotPopup );
            check( identity instanceof MenuElement && identity.getCursor().getType() == Cursor.HAND_CURSOR,
                    "the card is a standard, fully clickable menu action" );
            check( "Open Build".equals( identity.getToolTipText() ),
                    "the card identifies the build action" );
            check( identity.getAccessibleContext().getAccessibleDescription().contains("73 / 100 HP"),
                    "the card exposes the exact HP" );
            final MenuSelectionManager selections = MenuSelectionManager.defaultManager();
            selections.setSelectedPath( new MenuElement[]{ mascotPopup, oldSelection } );
            identity.dispatchEvent( mouse( identity, MouseEvent.MOUSE_ENTERED, MouseEvent.NOBUTTON ) );
            final MenuElement[] path = selections.getSelectedPath();
            check( path.length == 2 && path[1] == identity && !oldSelection.isSelected(),
                    "hovering the card clears other highlighted menu rows" );
            identity.setSize(identity.getPreferredSize());
            final BufferedImage highlighted = new BufferedImage(identity.getWidth(), identity.getHeight(), BufferedImage.TYPE_INT_ARGB);
            final Graphics2D selectedGraphics = highlighted.createGraphics();
            identity.paint( selectedGraphics );
            selectedGraphics.dispose();
            check( highlighted.getRGB( 3, 3 ) == SettingsLook.SELECTED.getRGB(),
                    "the active card uses the same highlight as other menu rows" );
            identity.doClick();
            check( opened[0] == 1, "the card invokes the build action" );
            selections.clearSelectedPath();

            var soundSettings = new java.util.Properties();
            soundSettings.setProperty("Sounds", "false");
            soundSettings.setProperty("Volume.imageset.example", "67");
            var volumeRow = new MascotPopupMenu.VolumeMenuItem(soundSettings, "example", () -> {});
            var soundSlider = (JSlider) volumeRow.getComponent(0);
            var mute = (javax.swing.JButton) volumeRow.getComponent(1);
            check(soundSlider.getValue() == 0 && "Unmute sound effects".equals(mute.getAccessibleContext().getAccessibleName()),
                "the inherited mute state shows zero volume");
            mute.doClick(0);
            check(soundSlider.getValue() == 67, "unmute restores the previous nonzero setting");
            int[][] levels = {{1, 1}, {33, 1}, {34, 2}, {66, 2}, {67, 3}, {100, 3}, {0, 0}};
            for (int[] level : levels) {
                soundSlider.setValue(level[0]);
                var icon = (MascotPopupMenu.VolumeMenuItem.SpeakerIcon) mute.getIcon();
                check(icon.waves() == level[1], "speaker shows the expected waves at " + level[0] + " percent");
            }
            soundSlider.setValue(57);
            mute.doClick(0);
            check(soundSlider.getValue() == 0 && "0".equals(soundSettings.getProperty("Volume.imageset.example"))
                && !com.group_finity.mascot.sound.Sounds.isEnabledForSet(soundSettings, "example"),
                "mute moves the slider to zero and silences the set");
            var reopened = new MascotPopupMenu.VolumeMenuItem(soundSettings, "example", () -> {});
            ((javax.swing.JButton) reopened.getComponent(1)).doClick(0);
            check(((JSlider) reopened.getComponent(0)).getValue() == 57
                && com.group_finity.mascot.sound.Sounds.isEnabledForSet(soundSettings, "example"),
                "unmute restores the previous level after closing and reopening the popup");
            final JSlider volume = new JSlider( 0, 100, 50 );
            MenuStyle.slider( volume );
            check( !( volume.getUI() instanceof KoaiboSliderUI ),
                    "mascot volume keeps its purpose-built slider UI" );
            volume.setSize( 160, 32 );
            final BufferedImage sliderImage = new BufferedImage( 160, 32, BufferedImage.TYPE_INT_ARGB );
            final Graphics2D sliderGraphics = sliderImage.createGraphics();
            volume.paint( sliderGraphics );
            sliderGraphics.dispose();
            check( volume.getValue() == 50 && sliderImage.getRGB( 0, 0 ) != 0xffffffff,
                    "the themed volume control preserves its value without a white frame" );
        } );
        System.out.println( "MenuStyleTest: " + checks + "/" + checks + " passed" );
    }

    private static double textContrast( final java.awt.Color a, final java.awt.Color b )
    {
        final double first = luminance( a ), second = luminance( b );
        return ( Math.max( first, second ) + 0.05 ) / ( Math.min( first, second ) + 0.05 );
    }

    private static double luminance( final java.awt.Color color )
    {
        final int[] channels = { color.getRed(), color.getGreen(), color.getBlue() };
        final double[] weights = { 0.2126, 0.7152, 0.0722 };
        double sum = 0;
        for( int i = 0; i < channels.length; i++ )
        {
            final double component = channels[i] / 255.0;
            sum += weights[i] * ( component <= 0.04045 ? component / 12.92
                    : Math.pow( ( component + 0.055 ) / 1.055, 2.4 ) );
        }
        return sum;
    }


    private static MouseEvent mouse( final java.awt.Component source, final int type, final int button )
    {
        return new MouseEvent( source, type, System.currentTimeMillis(), 0, 2, 2,
                type == MouseEvent.MOUSE_CLICKED ? 1 : 0, false, button );
    }
}

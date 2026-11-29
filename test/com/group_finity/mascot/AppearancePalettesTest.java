package com.group_finity.mascot;

import java.awt.Color;
import java.util.Properties;
import javax.swing.SwingUtilities;

/** Preset persistence and live styling tests; no display server is required. */
public final class AppearancePalettesTest
{
    private static int checks;

    private static void check( final boolean condition, final String message )
    {
        checks++;
        if( !condition ) throw new AssertionError( message );
    }

    public static void main( final String[] args ) throws Exception
    {
        SwingUtilities.invokeAndWait( () ->
        {
            final Properties settings = new Properties();
            check( AppearancePalettes.active( settings ) == AppearancePalettes.DARK,
                    "existing installations default to the current dark palette" );
            for( final AppearancePalettes.Palette preset : AppearancePalettes.PRESETS )
            {
                settings.setProperty( AppearancePalettes.ACTIVE_KEY, preset.id() );
                check( AppearancePalettes.active( settings ) == preset,
                        "built-in preset round-trips by stable ID: " + preset.id() );
                check( preset.colors().length == AppearancePalettes.ROLES.length,
                        "every palette has the full set of design roles" );
            }
            final AppearancePalettes.Palette changed = AppearancePalettes.DARK.with( 6,
                    new Color( 0xD0, 0x8A, 0xFF ) );
            AppearancePalettes.store( settings, changed, changed );
            check( AppearancePalettes.CUSTOM_KEY.equals( settings.getProperty(
                    AppearancePalettes.ACTIVE_KEY ) ), "custom selection persists" );
            check( AppearancePalettes.active( settings ).get( 6 ).equals( changed.get( 6 ) ),
                    "edited accent survives a save and reload" );
            check( AppearancePalettes.DARK.get( 6 ).equals( new Color( 140, 229, 245 ) ),
                    "editing Custom never mutates the built-in dark theme" );
            settings.setProperty( "AppearancePalette.Custom.Accent", "not a color" );
            check( AppearancePalettes.active( settings ).get( 6 ).equals( AppearancePalettes.DARK.get( 6 ) ),
                    "invalid saved custom colors fall back safely" );
            settings.setProperty( AppearancePalettes.ACTIVE_KEY, "not-a-palette" );
            check( AppearancePalettes.active( settings ) == AppearancePalettes.DARK,
                    "unknown selection falls back to dark" );

            final SettingsNavigation navigation = new SettingsNavigation();
            try
            {
                SettingsLook.applyPalette( AppearancePalettes.LIGHT );
                navigation.restylePages();
                check( navigation.getBackground().equals( AppearancePalettes.LIGHT.get( 0 ) ),
                        "live light preview recolors the settings shell" );
                check( SettingsLook.TEXT.equals( AppearancePalettes.LIGHT.get( 7 ) ),
                        "light theme uses dark, readable foreground text" );
            }
            finally
            {
                SettingsLook.applyPalette( AppearancePalettes.DARK );
            }
        } );
        System.out.println( "AppearancePalettesTest: " + checks + "/" + checks + " passed" );
    }
}

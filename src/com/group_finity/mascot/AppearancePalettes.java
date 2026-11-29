package com.group_finity.mascot;

import java.awt.Color;
import java.util.List;
import java.util.Properties;

/** Saved palettes for koaibo's modern Settings, tray, and mascot menus. */
final class AppearancePalettes
{
    static final String ACTIVE_KEY = "AppearancePalette";
    static final String CUSTOM_KEY = "custom";
    private static final String CUSTOM_PREFIX = "AppearancePalette.Custom.";
    static final String[] ROLES = { "Background", "Sidebar", "Surface", "Input", "Outline",
            "Selection", "Accent", "Text", "Muted text" };
    private static final String[] SUFFIXES = { "Root", "Rail", "Card", "Field", "Outline",
            "Selected", "Accent", "Text", "Muted" };

    static final Palette DARK = palette( "dark", "Koaibo Dark",
            "#141B26", "#19222F", "#202A37", "#131C27", "#364758",
            "#294755", "#8CE5F5", "#ECF3FA", "#9DAEC1" );
    static final Palette VIOLET = palette( "violet", "Midnight Violet",
            "#181523", "#221B30", "#30263E", "#191426", "#564768",
            "#4D3864", "#CDA4F7", "#F7F0FF", "#B7AAC9" );
    static final Palette ARCTIC = palette( "arctic", "Arctic Blue",
            "#10212D", "#182D3B", "#223C4A", "#142732", "#496879",
            "#315969", "#85E4FC", "#F0FAFF", "#A5C0CD" );
    static final Palette LIGHT = palette( "light", "Light",
            "#EDF4F8", "#DDEAF2", "#FFFFFF", "#F3F8FC", "#B4C8D5",
            "#C5E8F2", "#167D9B", "#193244", "#4E6B7B" );
    static final List<Palette> PRESETS = List.of( DARK, VIOLET, ARCTIC, LIGHT );

    private AppearancePalettes() { }

    static Palette palette( final String id, final String name, final String... colors )
    {
        final Color[] parsed = new Color[ SUFFIXES.length ];
        for( int i = 0; i < parsed.length; i++ ) parsed[i] = Color.decode( colors[i] );
        return new Palette( id, name, parsed );
    }

    static Palette custom( final Properties properties )
    {
        final Color[] colors = DARK.colors();
        for( int i = 0; i < colors.length; i++ )
        {
            try { colors[i] = Color.decode( properties.getProperty(
                    CUSTOM_PREFIX + SUFFIXES[i], hex( colors[i] ) ) ); }
            catch( final NumberFormatException ignored ) { /* Invalid saved value: use default. */ }
        }
        return new Palette( CUSTOM_KEY, "Custom", colors );
    }

    static Palette active( final Properties properties )
    {
        final String id = properties.getProperty( ACTIVE_KEY, DARK.id() );
        if( CUSTOM_KEY.equalsIgnoreCase( id ) ) return custom( properties );
        for( final Palette preset : PRESETS )
            if( preset.id().equalsIgnoreCase( id ) ) return preset;
        return DARK;
    }

    static void store( final Properties properties, final Palette selected, final Palette custom )
    {
        properties.setProperty( ACTIVE_KEY, selected.id() );
        final Color[] colors = custom.colors();
        for( int i = 0; i < colors.length; i++ )
            properties.setProperty( CUSTOM_PREFIX + SUFFIXES[i], hex( colors[i] ) );
    }

    static String hex( final Color color )
    {
        return String.format( java.util.Locale.ROOT, "#%02X%02X%02X",
                color.getRed(), color.getGreen(), color.getBlue() );
    }

    static final class Palette
    {
        private final String id;
        private final String name;
        private final Color[] colors;

        private Palette( final String id, final String name, final Color[] colors )
        {
            this.id = id;
            this.name = name;
            this.colors = colors.clone();
        }

        String id() { return id; }
        String name() { return name; }
        Color get( final int index ) { return colors[index]; }
        Color[] colors() { return colors.clone(); }
        Palette with( final int index, final Color color )
        {
            final Color[] updated = colors();
            updated[index] = color;
            return new Palette( CUSTOM_KEY, "Custom", updated );
        }
        @Override public String toString() { return name; }
    }
}

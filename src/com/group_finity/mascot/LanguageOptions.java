package com.group_finity.mascot;

import java.util.List;
import java.util.Locale;

/** Languages supported by the existing tray picker and translations. */
public final class LanguageOptions
{
    public record Option( String tag, String label )
    {
        @Override public String toString() { return label; }
    }

    private static final List<Option> OPTIONS = List.of(
            new Option( "en-GB", "English" ),
            new Option( "ar-SA", "العربية" ),
            new Option( "ca-ES", "Català" ),
            new Option( "de-DE", "Deutsch" ),
            new Option( "es-ES", "Español" ),
            new Option( "fr-FR", "Français" ),
            new Option( "hr-HR", "Hrvatski" ),
            new Option( "it-IT", "Italiano" ),
            new Option( "nl-NL", "Nederlands" ),
            new Option( "pl-PL", "Polski" ),
            new Option( "pt-PT", "Português" ),
            new Option( "pt-BR", "Português Brasileiro" ),
            new Option( "ru-RU", "Русский" ),
            new Option( "ro-RO", "Română" ),
            new Option( "sr-RS", "Srpski" ),
            new Option( "fi-FI", "Suomi" ),
            new Option( "vi-VN", "Tiếng Việt" ),
            new Option( "zh-CN", "简体中文" ),
            new Option( "zh-TW", "繁體中文" ),
            new Option( "ko-KR", "한국어" ),
            new Option( "ja-JP", "日本語" ) );

    private LanguageOptions() { }

    public static List<Option> all() { return OPTIONS; }

    /** Retain an unfamiliar existing tag rather than silently resetting it. */
    public static Option forTag( final String tag )
    {
        final String value = tag == null || tag.isBlank() ? "en-GB" : tag;
        for( final Option option : OPTIONS )
            if( option.tag().equalsIgnoreCase( value ) ) return option;
        final Locale locale = Locale.forLanguageTag( value );
        return new Option( value, locale.getDisplayName( locale ) );
    }
}

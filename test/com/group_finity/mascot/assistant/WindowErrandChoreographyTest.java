package com.group_finity.mascot.assistant;

import java.nio.file.Files;
import java.nio.file.Path;

public final class WindowErrandChoreographyTest
{
    private static void check( final boolean result, final String why )
    {
        if( !result ) throw new AssertionError( why );
    }

    public static void main( final String[] args ) throws Exception
    {
        final WindowErrandChoreography base = WindowErrandChoreography.defaults();
        check( "Jumping".equals( base.leg( "Press" ).action ), "default press" );
        check( "Walk".equals( base.leg( "Carry" ).action ), "default carry" );
        check( base.leg( "BeforePress" ).action.isEmpty(), "no default press animation" );
        check( base.beforePressMs() == 0, "default delay" );
        check( "Jumping".equals( WindowErrandChoreography.load( "../other" ).leg( "Press" ).action ), "unsafe image set" );

        final Path file = Files.createTempFile( "koaibo-errands-", ".xml" );
        try
        {
            Files.writeString( file, "<WindowErrands><Leg Stage=\"Press\" Action=\"FancyJump\" TimeoutMs=\"2500\"/>"
                + "<Leg Stage=\"BeforePress\" Action=\"ButtonPush\"/>"
                + "<Leg Stage=\"BeforePressMinimize\" Action=\"ShrinkPush\"/>"
                + "<PressTiming BeforeMs=\"80\"/></WindowErrands>" );
            WindowErrandChoreography loaded = WindowErrandChoreography.loadFile( file );
            check( "FancyJump".equals( loaded.leg( "Press" ).action ), "custom action" );
            check( loaded.leg( "Press" ).timeoutMs == 2500, "custom timeout" );
            check( "Walk".equals( loaded.leg( "Carry" ).action ), "unmodified fallback" );
            check( "ButtonPush".equals( loaded.leg( "BeforePress" ).action ), "press animation" );
            check( "ShrinkPush".equals( loaded.pressLeg( "BeforePress", WindowControl.Op.MINIMIZE ).action ), "minimize-specific press" );
            check( "ButtonPush".equals( loaded.pressLeg( "BeforePress", WindowControl.Op.MAXIMIZE ).action ), "press fallback" );
            check( loaded.beforePressMs() == 80, "timing" );

            Files.writeString( file, "<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]><WindowErrands/>" );
            loaded = WindowErrandChoreography.loadFile( file );
            check( "Jumping".equals( loaded.leg( "Press" ).action ), "reject external entities" );

            Files.writeString( file, "<WindowErrands><PressTiming BeforeMs=\"100000\"/></WindowErrands>" );
            loaded = WindowErrandChoreography.loadFile( file );
            check( loaded.beforePressMs() == 0, "invalid value falls back" );
        }
        finally { Files.deleteIfExists( file ); }
        System.out.println( "WindowErrandChoreographyTest OK" );
    }
}

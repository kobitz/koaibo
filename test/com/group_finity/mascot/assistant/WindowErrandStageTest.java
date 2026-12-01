package com.group_finity.mascot.assistant;

import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.behavior.ErrandLeg;
import com.group_finity.mascot.config.Configuration;

/** Animations are optional decoration: only the user stopping the errand may stop the window operation. */
public final class WindowErrandStageTest
{
    private static void check( final boolean result, final String why )
    {
        if( !result ) throw new AssertionError( why );
    }

    private static final class Windows implements WindowControl
    {
        final List<Op> applied = new ArrayList<>();
        @Override public List<Info> list() { return List.of(); }
        @Override public boolean apply( final Info w, final Op op ) { applied.add( op ); return true; }
        @Override public Info current( final long h ) { return new Info( h, "t", new Rectangle( 0, 0, 100, 100 ), false ); }
        @Override public boolean moveTo( final Info w, final int x, final int y ) { return true; }
    }

    private static final class Host implements AssistantHost
    {
        volatile boolean dragging, disposed;
        Consumer<ErrandLeg> onLeg = l -> { };
        @Override public String getImageSet() { return "Fake"; }
        @Override public Rectangle getBounds() { return new Rectangle( 0, 0, 10, 10 ); }
        @Override public boolean isDragging() { return dragging; }
        @Override public boolean isDisposed() { return disposed; }
        @Override public Configuration getConfiguration() { return new Configuration(); }
        @Override public void setBehavior( final Behavior b ) { onLeg.accept( (ErrandLeg) b ); }
        @Override public AssistantBubble timerBubble() { return null; }
        @Override public AssistantBubble assistantBubble() { return null; }
        @Override public void setAssistantBubble( final AssistantBubble b ) { }
        @Override public AssistantInputDialog activeDialog() { return null; }
        @Override public void setActiveDialog( final AssistantInputDialog d ) { }
        @Override public String lastActiveWindowTitle() { return ""; }
        @Override public List<AssistantBubble> activeBubbles() { return new ArrayList<>(); }
        @Override public void handleReply( final String t, final AssistantBubble.Message m ) { }
    }

    /** The action fails: the empty configuration cannot build it. */
    private static void fail( final ErrandLeg leg ) { leg.init( null ); }

    private static void grab( final ErrandLeg leg )
    {
        try { leg.mousePressed( new MouseEvent( new Component() { }, MouseEvent.MOUSE_PRESSED, 0, InputEvent.BUTTON1_DOWN_MASK, 0, 0, 1, false, MouseEvent.BUTTON1 ) ); }
        catch( final Throwable ignored ) { /* no Dragged behaviour in the empty configuration */ }
    }

    private static boolean press( final WindowErrandChoreography c, final Host host, final Windows windows )
    {
        final WindowErrandPlan.Step step = new WindowErrandPlan.Step( WindowErrandPlan.Kind.PRESS,
            WindowControl.Op.MINIMIZE, new Point( 5, 5 ), false, false, 0, null );
        return new WindowErrandStage( host, windows, 1, c ).press( step );
    }

    public static void main( final String[] args ) throws Exception
    {
        final Path file = Files.createTempFile( "koaibo-errands-", ".xml" );
        try
        {
            Files.writeString( file, "<WindowErrands><Leg Stage=\"Press\" Action=\"Leap\" TimeoutMs=\"200\"/>"
                + "<Leg Stage=\"BeforePress\" Action=\"Push\" TimeoutMs=\"200\"/>"
                + "<Leg Stage=\"BeforePressMinimize\" Action=\"Typo\"/>"
                + "<Leg Stage=\"Carry\" Action=\"Typo\" TimeoutMs=\"200\"/></WindowErrands>" );
            final WindowErrandChoreography custom = WindowErrandChoreography.loadFile( file );

            final WindowErrandChoreography some = custom.checked( "Fake", n -> n.equals( "Push" ) );
            check( "Jumping".equals( some.leg( "Press" ).action ), "missing action uses default" );
            check( "Walk".equals( some.leg( "Carry" ).action ) && some.leg( "Carry" ).timeoutMs == 60000, "default leg and timeout" );
            check( "Push".equals( some.pressLeg( "BeforePress", WindowControl.Op.MINIMIZE ).action ), "per-operation falls back to general" );
            check( custom.checked( "Fake", n -> false ).leg( "BeforePress" ).action.isEmpty(), "missing BeforePress is skipped" );

            Windows w = new Windows();
            Host h = new Host();
            h.onLeg = WindowErrandStageTest::fail;
            check( press( custom, h, w ) && w.applied.size() == 1, "failed animations still operate" );

            w = new Windows();
            check( press( custom, new Host(), w ) && w.applied.size() == 1, "timed out animations still operate" );

            for( final String during : new String[] { "Leap", "Typo" } )   // the jump, then the button animation
            {
                w = new Windows();
                h = new Host();
                h.onLeg = l -> { if( l.toString().contains( during ) ) grab( l ); else fail( l ); };
                check( !press( custom, h, w ) && w.applied.isEmpty(), "grab cancels during " + during );
            }

            w = new Windows();
            final Host gone = new Host();
            gone.onLeg = l -> gone.disposed = true;
            check( !press( custom, gone, w ) && w.applied.isEmpty(), "dismissal cancels" );

            w = new Windows();
            final Host held = new Host();
            held.dragging = true;
            check( !press( custom, held, w ) && w.applied.isEmpty(), "already held cancels" );
        }
        finally { Files.deleteIfExists( file ); }
        System.out.println( "WindowErrandStageTest OK" );
    }
}

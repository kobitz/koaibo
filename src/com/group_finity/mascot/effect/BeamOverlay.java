package com.group_finity.mascot.effect;

import java.awt.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.swing.*;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.group_finity.mascot.win.jna.User32;

/** A short-lived, non-interactive desktop overlay. All UI work is owned by the EDT. */
public final class BeamOverlay {
    private static final Logger LOG=Logger.getLogger(BeamOverlay.class.getName());
    private static final int NO_ACTIVATE=0x08000000;
    // Bound native surfaces if many clones cast simultaneously. EDT owns these counters.
    private static int activeWindows;
    private boolean ownsSlot;
    private record Sample(BeamEffect.Frame frame,long time) { }
    private final AtomicReference<Sample> newest=new AtomicReference<>();
    private volatile boolean closed;
    private boolean started; // only the mascot tick thread calls offer()
    private JWindow window;
    private Timer timer;
    private volatile BeamEffect.Frame displayed;
    private Rectangle bounds;

    public boolean isClosed(){return closed;}
    public BeamEffect.Frame getDisplayedFrame(){return closed ? null : displayed;}
    public void offer(BeamEffect.Frame frame) {
        if(closed) return;
        newest.set(new Sample(frame,System.nanoTime()));
        if(!started) {
            started=true;
            EventQueue.invokeLater(this::open);
        }
    }
    private static boolean setClickThrough(JWindow w) {
        if (com.sun.jna.Platform.isLinux()) return LinuxOverlay.clickThrough(w);
        Pointer hwnd=Native.getComponentPointer(w);
        int mask=User32.WS_EX_LAYERED|User32.WS_EX_TRANSPARENT|User32.WS_EX_TOOLWINDOW|NO_ACTIVATE;
        int style=User32.INSTANCE.GetWindowLongW(hwnd,User32.GWL_EXSTYLE);
        User32.INSTANCE.SetWindowLongW(hwnd,User32.GWL_EXSTYLE,style|mask);
        return (User32.INSTANCE.GetWindowLongW(hwnd,User32.GWL_EXSTYLE)&mask)==mask;
    }
    private void open() {
        if(closed) return;
        try {
            if((!com.sun.jna.Platform.isWindows() && !com.sun.jna.Platform.isLinux()) || GraphicsEnvironment.isHeadless()) {closeOnEdt();return;}
            Sample sample=newest.get();
            if(sample==null || expired(sample)) {closeOnEdt();return;}
            Rectangle b=sample.frame.bounds();
            if(!valid(b)) {closeOnEdt();return;}
            if(activeWindows>=4){closeOnEdt();return;}
            activeWindows++;ownsSlot=true;
            window=com.group_finity.mascot.effect.WaylandOverlay.create();
            window.setType(Window.Type.UTILITY);
            window.setFocusableWindowState(false);window.setAutoRequestFocus(false);
            window.setBackground(new Color(0,0,0,0));window.setAlwaysOnTop(true);
            JComponent canvas=new JComponent(){
                @Override protected void paintComponent(Graphics graphics){
                    Graphics2D g=(Graphics2D)graphics.create();
                    try {
                        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,getWidth(),getHeight());
                        g.setComposite(AlphaComposite.SrcOver);
                        if(displayed!=null && bounds!=null){g.translate(-bounds.x,-bounds.y);BeamEffect.paint(g,displayed);}
                    }finally{g.dispose();}
                }
            };
            canvas.setOpaque(false);window.setContentPane(canvas);
            bounds=b;window.setBounds(bounds);
            window.addNotify();
            // Never show an overlay if the click-through native style cannot be established.
            if(!setClickThrough(window)){closeOnEdt();return;}
            window.setVisible(true);
            if(!setClickThrough(window)){closeOnEdt();return;}
            displayed=sample.frame;
            canvas.repaint();
            timer=new Timer(33,e->refresh());timer.setCoalesce(true);timer.start();
        }catch(RuntimeException|LinkageError e){LOG.warning("Beam overlay unavailable: "+e);closeOnEdt();}
    }
    private static boolean expired(Sample s){return System.nanoTime()-s.time>400_000_000L;}
    private static boolean valid(Rectangle r){return r.width>0&&r.height>0&&r.width<=8192&&r.height<=8192&&(long)r.width*r.height<=16_000_000L;}
    private void refresh(){
        Sample s=newest.get();
        if(closed||s==null||expired(s)){closeOnEdt();return;}
        if(s.frame==displayed)return;
        Rectangle next=s.frame.bounds();if(!valid(next)){closeOnEdt();return;}
        // Fixed geometry during a stationary cast; only resize when the caster actually moves.
        if(!next.equals(bounds)){bounds=next;window.setBounds(bounds);if(!setClickThrough(window)){closeOnEdt();return;}}
        displayed=s.frame;window.getContentPane().repaint();
    }
    public void close(){if(closed)return;closed=true;newest.set(null);EventQueue.invokeLater(this::closeOnEdt);}
    private void closeOnEdt(){closed=true;newest.set(null);if(timer!=null){timer.stop();timer=null;}if(window!=null){window.dispose();window=null;}displayed=null;if(ownsSlot){activeWindows--;ownsSlot=false;}}
}

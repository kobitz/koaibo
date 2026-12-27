package com.group_finity.mascot;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import com.group_finity.mascot.assistant.AssistantSupport;
import com.group_finity.mascot.environment.ScreenLight;
import java.awt.Color;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.JWindow;

/** Isolated Xvfb only. The test image stays in memory. */
public final class CaptureProbe {
    public static void main(String[] args) throws Exception {
        var bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        Color target = new Color(24, 151, 65);
        JWindow screen = new JWindow();
        EventQueue.invokeAndWait(() -> {
            screen.setFocusableWindowState(false);
            screen.getContentPane().setBackground(target);
            screen.setBounds(bounds);
            screen.setVisible(true);
        });
        try {
            int rgb = -1;
            for (int i = 0; i < 80; i++) {
                rgb = ScreenLight.rgbAt(100, 100);
                if (rgb == (target.getRGB() & 0xffffff)) break;
                Thread.sleep(50);
            }
            if (rgb != (target.getRGB() & 0xffffff))
                throw new AssertionError("Ambient RGB " + Integer.toHexString(rgb));
            byte[] png = Base64.getDecoder().decode(AssistantSupport.captureScreenBase64());
            var captured = ImageIO.read(new ByteArrayInputStream(png));
            if (captured.getWidth() != 768 || captured.getRGB(100, 100) != target.getRGB())
                throw new AssertionError("Assistant screen capture");
            System.out.println("PASS X11 ambient lighting and assistant capture");
            if (!HotkeyManager.ensureHook()) throw new AssertionError("X11 keyboard hook");
            CountDownLatch pressed = new CountDownLatch(1);
            CountDownLatch released = new CountDownLatch(1);
            GlobalScreen.addNativeKeyListener(new NativeKeyListener() {
                public void nativeKeyPressed(NativeKeyEvent e) {
                    if (e.getKeyCode() == NativeKeyEvent.VC_F8 &&
                        (e.getModifiers() & NativeKeyEvent.CTRL_MASK) != 0) pressed.countDown();
                }
                public void nativeKeyReleased(NativeKeyEvent e) {
                    if (e.getKeyCode() == NativeKeyEvent.VC_F8) released.countDown();
                }
                public void nativeKeyTyped(NativeKeyEvent e) {}
            });
            if (new ProcessBuilder("xdotool", "key", "ctrl+F8").start().waitFor() != 0 ||
                    !pressed.await(3, TimeUnit.SECONDS) || !released.await(3, TimeUnit.SECONDS))
                throw new AssertionError("Global shortcut press and release");
            System.out.println("PASS X11 global shortcut press and release");
        } finally {
            EventQueue.invokeAndWait(screen::dispose);
            HotkeyManager.getInstance().shutdown();
        }
        System.exit(0);
    }
}

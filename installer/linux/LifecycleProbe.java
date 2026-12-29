package com.group_finity.mascot;

import java.awt.EventQueue;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import com.group_finity.mascot.assistant.VoiceCommandListener;
import com.group_finity.mascot.invent.Inventor;
import com.group_finity.mascot.invent.Recipe;
import com.group_finity.mascot.invent.Toolbag;

/** Exercise real disposal between ticks, without starting a microphone or AI provider. */
public final class LifecycleProbe {
    public static void main(String[] args) throws Exception {
        Main app = Main.getInstance();
        app.getProperties().setProperty("AssistantMode.koaibo", "false");
        app.getProperties().setProperty("WhisperVoiceEnabled", "false");
        var lang = Main.class.getDeclaredField("languageBundle");
        lang.setAccessible(true);
        lang.set(app, ResourceBundle.getBundle("language", Locale.UK));
        if (!app.loadConfiguration("koaibo")) throw new AssertionError("Missing pack");
        var manager = app.getManager();
        manager.setExitOnLastRemoved(false);
        var tick = Manager.class.getDeclaredMethod("tick");
        tick.setAccessible(true);
        var field = Class.forName("com.group_finity.mascot.assistant.WakeWorker").getDeclaredField("hosts");
        field.setAccessible(true);
        var hosts = (Map<?, ?>) field.get(null);
        var listener = VoiceCommandListener.getInstance();
        for (int n : new int[]{1, 2, 8}) {
            var pets = new ArrayList<Mascot>();
            for (int i = 0; i < n; i++) {
                var pet = new Mascot("koaibo");
                manager.add(pet);
                pet.setAnimating(false);
                pet.getEnvironment().tick();
                listener.registerTarget(pet);
                pets.add(pet);
            }
            tick.invoke(manager);
            if (hosts.size() != n) throw new AssertionError("Missing wake target");
            EventQueue.invokeAndWait(() -> {
                for (Mascot pet : pets) {
                    var recipe = Recipe.parse("name: audit\nstep: pose Sit 1 sign bob hi",
                            Inventor.poses(pet.getConfiguration()), new Toolbag().props().keySet());
                    if (!Inventor.play(pet, recipe) || Inventor.last(pet.getId()) == null)
                        throw new AssertionError("Failed to start invention");
                }
            });
            for (Mascot pet : pets) pet.dispose();
            tick.invoke(manager);
            for (Mascot pet : pets) {
                listener.registerTarget(pet); // a delayed registration must not resurrect a disposed ID
                if (Inventor.last(pet.getId()) != null) throw new AssertionError("Retained last invention");
            }
            if (!manager.getMascotList().isEmpty() || !hosts.isEmpty()) throw new AssertionError("Retained mascot");
            System.out.println("PASS disposed " + n + " clones with no wake targets or last inventions");
        }
        System.exit(0);
    }
}
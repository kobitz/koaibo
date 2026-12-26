package com.group_finity.mascot.assistant;

import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;
import static com.group_finity.mascot.assistant.IntegrationConfig.*;

final class HermesAgent {
    private static final Map<String,String> sessions = new ConcurrentHashMap<>();
    private static final Map<String,HermesAgent> active = new ConcurrentHashMap<>();
    private final AssistantHost host;
    private volatile boolean cancelled;
    private volatile JDialog dialog;

    private HermesAgent(AssistantHost host) { this.host = host; }

    static String session(String character) {
        return sessions.computeIfAbsent(character, k -> "koaibo-" + UUID.randomUUID());
    }

    static void cancelAll() {
        active.values().forEach(HermesAgent::cancel);
    }

    static void reset() {
        cancelAll();
        sessions.clear();
    }

    private void cancel() {
        cancelled = true;
        SwingUtilities.invokeLater(() -> { if (dialog != null) dialog.dispose(); });
    }

    private boolean stopped() {
        return cancelled || host.isDisposed() || !AssistantShared.aiEnabled();
    }

    static boolean dispatch(AssistantHost host, String text, boolean voice) {
        if (!Boolean.parseBoolean(settings().getProperty("HermesEnabled")) || !AssistantShared.aiEnabled()) return false;
        String character = host.getImageSet();
        if (text.isBlank()) return true;
        if ("/stop".equalsIgnoreCase(text.strip())) {
            HermesAgent current = active.get(character);
            if (current != null) current.cancel();
            CloudSpeech.stop();
            return true;
        }
        HermesAgent turn = new HermesAgent(host);
        if (active.putIfAbsent(character, turn) != null) {
            turn.bubble("Hermes is working. Send /stop to cancel.", false);
            return true;
        }
        CloudSpeech.stop();
        ChatLog.append(voice ? "User(voice)" : "User", text);
        turn.bubble(null, false);
        String session = session(character);
        async("hermes-run", () -> {
            try {
                HermesClient client = new HermesClient(settings().getProperty("HermesUrl", HermesClient.DEFAULT),
                    key("HERMES_API_KEY", keys()));
                String result = client.run(text, session, turn::stopped,
                    () -> turn.bubble("Working…  /stop to cancel", false), turn::prompt);
                if (!turn.stopped()) {
                    ChatLog.append(character, result);
                    turn.bubble(result, false);
                    CloudSpeech.speak(character, result, voice);
                }
            } catch (CancellationException e) {
                turn.bubble("Cancelled", false);
            } catch (Exception e) {
                String detail = e instanceof java.io.IOException && e.getMessage() != null
                    ? e.getMessage() : "Check the gateway, address and API key.";
                turn.bubble("Hermes · " + detail, true);
            } finally { active.remove(character, turn); }
        });
        return true;
    }

    private void bubble(String text, boolean error) {
        SwingUtilities.invokeLater(() -> {
            if (host.isDisposed()) return;
            if (text == null || host.assistantBubble() == null || host.assistantBubble().isFullyDespawned())
                new AssistantSupport(host).ensureFreshBubble();
            if (text == null) host.assistantBubble().showThinking(host.getBounds());
            else if (error) host.assistantBubble().showError(text, host.getBounds());
            else host.assistantBubble().showResponse(text, host.getBounds());
        });
    }

    private String prompt(boolean approval, String message) throws Exception {
        FutureTask<String> task = new FutureTask<>(() -> {
            if (stopped()) return null;
            JTextArea body = new JTextArea(message, 9, 46);
            body.setEditable(false);
            body.setLineWrap(true);
            body.setWrapStyleWord(true);
            JTextField input = new JTextField();
            Object[] buttons = approval ? new Object[]{"Deny","Allow once"} : new Object[]{"Cancel","Send"};
            JOptionPane pane = new JOptionPane(new Object[]{new JScrollPane(body), approval ? "" : input},
                JOptionPane.QUESTION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, buttons, buttons[0]);
            dialog = pane.createDialog(null, approval ? "Hermes requests approval" : "Hermes needs clarification");
            try {
                dialog.setAlwaysOnTop(true);
                dialog.setVisible(true);
                boolean yes = buttons[1].equals(pane.getValue());
                return approval ? (yes ? "once" : "deny") : (yes ? input.getText() : null);
            } finally { dialog.dispose(); dialog = null; }
        });
        SwingUtilities.invokeLater(task);
        try { return task.get(5, TimeUnit.MINUTES); }
        catch (TimeoutException e) { cancel(); throw new CancellationException(); }
    }
}

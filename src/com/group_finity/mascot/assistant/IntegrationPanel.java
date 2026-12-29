package com.group_finity.mascot.assistant;

import java.awt.*;
import java.io.IOException;
import java.util.*;
import javax.swing.*;
import static com.group_finity.mascot.assistant.IntegrationConfig.*;

/** Edits a draft until Settings is saved. Tests use the draft, except the live microphone test. */
public final class IntegrationPanel extends JPanel {
    private final Map<String,JTextField> fields = new LinkedHashMap<>();
    private final Map<String,JPasswordField> passwords = new LinkedHashMap<>();
    private final Properties initial;
    private final Properties stored = new Properties();
    private final JCheckBox hermes = new JCheckBox("Use Hermes Agent for direct requests");
    private final JCheckBox wake = new JCheckBox("Require openWakeWord instead of mascot names");
    private final JCheckBox typed = new JCheckBox("Also speak typed replies");
    private final JComboBox<String> provider = new JComboBox<>(new String[]{"Off",CloudSpeech.FISH,CloudSpeech.ELEVEN});
    private final JSlider volume = new JSlider(0,100);
    private final JSlider threshold = new JSlider(1,99);
    private final JSpinner timeout = new JSpinner(new SpinnerNumberModel(5,1,12,1));
    private final JLabel connection = new JLabel("Not tested");
    private final JLabel detector = new JLabel();
    private final JLabel playback = new JLabel("Only final reply text goes to the voice provider.");
    private final JTextArea overrides = new JTextArea(3,32);
    private boolean canSaveKeys = true;

    public IntegrationPanel(Properties p) {
        initial = p;
        setLayout(new BoxLayout(this,BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(10,10,12,10));
        try { stored.putAll(keys()); }
        catch (IOException e) { canSaveKeys = false; connection.setText("Cannot read local credentials"); }
        hermes.setSelected(Boolean.parseBoolean(p.getProperty("HermesEnabled")));
        JPanel agent = section("Hermes Agent");
        row(agent,hermes);
        row(agent,new JLabel("Hermes uses its own tools and approval policy. Send /stop to cancel."));
        field(agent,"Gateway URL","HermesUrl",HermesClient.DEFAULT);
        password(agent,"API key","HERMES_API_KEY");
        row(agent,button("Test connection",this::check),
            button("Cancel runs",HermesAgent::cancelAll),
            button("Reset sessions",() -> { HermesAgent.reset(); connection.setText("New sessions on next request"); }));
        row(agent,connection);

        JPanel mic = section("Wake word");
        wake.setSelected(Boolean.parseBoolean(p.getProperty("OpenWakeWord")));
        row(mic,wake);
        row(mic,new JLabel("Enable or mute the microphone in Voice using the Whisper checkbox."));
        field(mic,"ONNX path (blank for Hey Jarvis)","WakeModel","");
        field(mic,"Mascot folder (blank for first active)","WakeTarget","");
        threshold.setValue((int)Math.round(100 * number("WakeThreshold",0.5)));
        timeout.setValue(Math.max(1,Math.min(12,(int)number("WakeTimeout",5))));
        JLabel score = new JLabel();
        threshold.addChangeListener(e -> score.setText(threshold.getValue()+"%"));
        score.setText(threshold.getValue()+"%");
        row(mic,new JLabel("Detection threshold"),threshold,score,new JLabel("Timeout (s)"),timeout);
        row(mic,button("Test saved wake word",WakeWorker::test),detector);
        javax.swing.Timer timer = new javax.swing.Timer(400,e -> detector.setText(WakeWorker.currentStatus()));
        addHierarchyListener(e -> { if (isShowing()) timer.start(); else timer.stop(); });

        JPanel voice = section("Cloud speech");
        if (com.sun.jna.Platform.isLinux()) provider.addItem(CloudSpeech.LOCAL);
        provider.setSelectedItem(p.getProperty("SpeechProvider","Off"));
        typed.setSelected(Boolean.parseBoolean(p.getProperty("SpeakTyped")));
        volume.setValue((int)number("SpeechVolume",80));
        row(voice,provider,typed);
        row(voice,new JLabel("Volume"),volume,button("Preview",this::preview),button("Stop",CloudSpeech::stop));
        row(voice,playback);
        for (String prefix : new String[]{"Fish","Eleven"}) {
            boolean fish = prefix.equals("Fish");
            password(voice,fish ? "Fish Audio API key" : "ElevenLabs API key",fish ? "FISH_API_KEY" : "ELEVENLABS_API_KEY");
            field(voice,"Model",prefix+"Model",fish ? "s3-pro" : "eleven_flash_v2_5");
            field(voice,fish ? "Reference voice ID" : "Voice ID",prefix+"Voice","");
        }
        row(voice,new JLabel("Character overrides, one per line (FishVoice.koaibo=ID or ElevenVoice.koaibo=ID)"));
        p.stringPropertyNames().stream().filter(IntegrationPanel::override).sorted()
            .forEach(k -> overrides.append(k+"="+p.getProperty(k)+"\n"));
        row(voice,new JScrollPane(overrides));
    }

    private double number(String key,double fallback) {
        try { return Double.parseDouble(initial.getProperty(key)); }
        catch (RuntimeException e) { return fallback; }
    }

    private JPanel section(String title) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel,BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createTitledBorder(title));
        add(panel);
        return panel;
    }

    private void row(JPanel parent,JComponent... items) {
        JPanel line = new JPanel(new FlowLayout(FlowLayout.LEFT,6,2));
        for (var item : items) line.add(item);
        parent.add(line);
    }

    private JButton button(String label,Runnable action) {
        JButton b = new JButton(label);
        b.addActionListener(e -> action.run());
        return b;
    }

    private void field(JPanel parent,String label,String key,String fallback) {
        JTextField f = new JTextField(initial.getProperty(key,fallback),26);
        fields.put(key,f);
        row(parent,new JLabel(label),f);
    }

    private void password(JPanel parent,String label,String key) {
        JPasswordField f = new JPasswordField(stored.getProperty(key,""),22);
        f.setEnabled(canSaveKeys);
        passwords.put(key,f);
        row(parent,new JLabel(label),f,new JLabel(System.getenv(key)==null ? "" : "Environment override"));
    }

    private Properties secrets() {
        Properties p = new Properties();
        passwords.forEach((k,f) -> p.setProperty(k,new String(f.getPassword()).strip()));
        return p;
    }

    private void check() {
        String url = fields.get("HermesUrl").getText();
        String token = key("HERMES_API_KEY",secrets());
        connection.setText("Connecting…");
        async("hermes-check",() -> {
            try {
                new HermesClient(url,token).check();
                SwingUtilities.invokeLater(() -> connection.setText("Connected"));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> connection.setText("Unavailable · check URL, API key and gateway"));
            }
        });
    }

    private void preview() {
        playback.setText("Generating preview…");
        CloudSpeech.play(draft(),secrets(),"","Hello, I’m ready to help.",
            s -> SwingUtilities.invokeLater(() -> playback.setText(s)));
    }

    private static boolean override(String k) {
        return k.startsWith("FishVoice.") || k.startsWith("ElevenVoice.");
    }

    private Properties draft() {
        Properties p = new Properties();
        fields.forEach((k,v) -> p.setProperty(k,v.getText().strip()));
        p.setProperty("HermesEnabled",String.valueOf(hermes.isSelected()));
        p.setProperty("OpenWakeWord",String.valueOf(wake.isSelected()));
        p.setProperty("WakeThreshold",String.valueOf(threshold.getValue()/100.0));
        p.setProperty("WakeTimeout",timeout.getValue().toString());
        p.setProperty("SpeechVolume",String.valueOf(volume.getValue()));
        p.setProperty("SpeakTyped",String.valueOf(typed.isSelected()));
        p.setProperty("SpeechProvider",provider.getSelectedItem().toString());
        for (String line : overrides.getText().split("\\R")) {
            String[] pair = line.split("=",2);
            if (pair.length==2 && override(pair[0].strip()) && !pair[1].isBlank())
                p.setProperty(pair[0].strip(),pair[1].strip());
        }
        return p;
    }

    public void store(Properties p) {
        Properties next = draft();
        if (!hermes.isSelected() || !next.getProperty("HermesUrl").equals(p.getProperty("HermesUrl",HermesClient.DEFAULT))
            || !secrets().getProperty("HERMES_API_KEY").equals(stored.getProperty("HERMES_API_KEY","")))
            HermesAgent.reset();
        if (canSaveKeys) try {
            Properties updated = secrets();
            if (!updated.equals(stored) && (!stored.isEmpty() || updated.values().stream().anyMatch(v -> !v.toString().isEmpty()))) {
                IntegrationConfig.save(updated);
                stored.clear();
                stored.putAll(updated);
            }
        } catch (IOException e) { JOptionPane.showMessageDialog(this,"Could not save local credentials."); }
        p.keySet().removeIf(k -> override(k.toString()));
        p.putAll(next);
        CloudSpeech.stop();
        VoiceCommandListener.getInstance().suspend();
        WakeWorker.status = "Inactive";
    }
}

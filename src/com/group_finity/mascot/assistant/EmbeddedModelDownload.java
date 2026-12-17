package com.group_finity.mascot.assistant;

import java.awt.Component;
import java.awt.BorderLayout;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import javax.swing.*;

/** Explicit, user-initiated download of the official default GGUF files. */
public final class EmbeddedModelDownload {
    private static final String BASE = "https://huggingface.co/google/gemma-4-E2B-it-qat-q4_0-gguf/resolve/675cff42a74c774d6cb76f76d8eacb49b48c9b93/";
    private EmbeddedModelDownload() {}

    /** Called by the installer in the installation directory after Java is ready. */
    public static void main(String[] args) {
        try {
            System.out.println("Downloading Gemma 4 E2B IT QAT and its vision projector (up to 4.34 GB).");
            final int[] lastStep = {-1};
            downloadDefault(progress -> {
                final int step = progress / 10;
                if (step != lastStep[0]) {
                    lastStep[0] = step;
                    System.out.println(step * 10 + "%");
                }
            }, () -> false);
            System.out.println("Local AI files are ready. Open Settings > Chat & AI to choose your provider.");
        } catch (Exception error) {
            System.err.println("Could not download the local AI model: " + error.getMessage());
            System.exit(1);
        }
    }

    private static void downloadDefault(IntConsumer progress, BooleanSupplier cancelled) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(30))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        download(client, Path.of(AiSettings.DEFAULT_EMBEDDED_MODEL), progress, cancelled);
        download(client, Path.of(AiSettings.DEFAULT_EMBEDDED_PROJECTOR), progress, cancelled);
    }

    private static void download(HttpClient client, Path target, IntConsumer progress,
            BooleanSupplier cancelled) throws Exception {
        String name = target.getFileName().toString();
        if (Files.isRegularFile(target)) return;
        progress.accept(0);
        Path absolute = target.toAbsolutePath();
        Files.createDirectories(absolute.getParent());
        Path part = Files.createTempFile(absolute.getParent(), name, ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + name + "?download=true")).GET().build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body(); var out = Files.newOutputStream(part)) {
                if (response.statusCode() != 200) throw new IOException("Download returned HTTP " + response.statusCode());
                long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                byte[] buffer = new byte[1024 * 1024];
                long total = 0;
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (cancelled.getAsBoolean()) throw new InterruptedException();
                    out.write(buffer, 0, n);
                    total += n;
                    if (length > 0) progress.accept((int)Math.min(100, total * 100 / length));
                }
                if (length >= 0 && total != length) throw new IOException("Incomplete download.");
            }
            try (InputStream in = Files.newInputStream(part)) {
                if (!java.util.Arrays.equals(in.readNBytes(4), new byte[]{'G','G','U','F'}))
                    throw new IOException("Downloaded file is not GGUF.");
            }
            String expected = name.equals("gemma-4-E2B_q4_0-it.gguf")
                ? "fa401b55b07ee70a54c6dae3903c783a6e65064312529ea57175cb5f8dec6634"
                : "021059cce659fe7f9170d5599761d7bbaf644b798dab9503aca30dc43e6beb14";
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            try (InputStream in = new java.security.DigestInputStream(Files.newInputStream(part), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            if (!java.util.HexFormat.of().formatHex(digest.digest()).equals(expected))
                throw new IOException("Downloaded model failed its SHA-256 check.");
            if (cancelled.getAsBoolean()) throw new InterruptedException();
            Files.move(part, absolute);
        } finally { Files.deleteIfExists(part); }
    }

    public static void start(Component parent, Runnable onComplete) {
        int answer = JOptionPane.showConfirmDialog(parent,
            "Download the official Gemma 4 E2B QAT model and vision projector (about 4.34 GB)?\n"
            + "Files already present will be kept. Google distributes these files under Apache 2.0.",
            "Download local model", JOptionPane.OK_CANCEL_OPTION);
        if (answer != JOptionPane.OK_OPTION) return;
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(parent), "Downloading local model",
                java.awt.Dialog.ModalityType.MODELESS);
        JProgressBar progress = new JProgressBar(0, 100);
        progress.setStringPainted(true);
        JLabel label = new JLabel("Preparing download...");
        JButton cancel = new JButton("Cancel");
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(label, BorderLayout.NORTH);
        panel.add(progress, BorderLayout.CENTER);
        panel.add(cancel, BorderLayout.SOUTH);
        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.setSize(420, 135);
        dialog.setLocationRelativeTo(parent);
        SwingWorker<Void, String> worker = new SwingWorker<>() {
            @Override protected Void doInBackground() throws Exception {
                downloadDefault(this::setProgress, this::isCancelled);
                return null;
            }
            @Override protected void done() {
                dialog.dispose();
                if (isCancelled()) return;
                try { get(); onComplete.run(); }
                catch (Exception e) {
                    JOptionPane.showMessageDialog(parent, "Download failed: " + (e.getCause() == null ? e : e.getCause()),
                        "Local model", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.addPropertyChangeListener(e -> {
            if ("progress".equals(e.getPropertyName())) progress.setValue((Integer)e.getNewValue());
        });
        cancel.addActionListener(e -> worker.cancel(true));
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { worker.cancel(true); }
        });
        worker.execute();
        dialog.setVisible(true);
    }
}

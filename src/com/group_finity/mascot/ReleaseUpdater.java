package com.group_finity.mascot;

import com.group_finity.mascot.shop.MiniJson;
import com.group_finity.mascot.shop.ShopDownloader;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;
import javax.swing.*;

/** Manual checks only. Only an exact installer from Koaibo's stable release is eligible. */
final class ReleaseUpdater {
    static final String REPO = "kobitz/koaibo";
    static final String HOME = "https://github.com/" + REPO;
    static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String VERSION = ReleaseUpdater.class.getPackage().getImplementationVersion();
    private static final Pattern VERSION_NUMBER = Pattern.compile("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");

    record Update(String version, String filename, String url, String sha256, long size) {}

    private ReleaseUpdater() {}

    static int compare(String a, String b) throws IOException {
        if (a == null || b == null || !VERSION_NUMBER.matcher(a).matches() || !VERSION_NUMBER.matcher(b).matches())
            throw new IOException("Cannot determine the release version.");
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i=0; i<3; i++) {
            int result = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (result != 0) return result;
        }
        return 0;
    }

    static Update parse(String json, String installed) throws IOException {
        if (!(MiniJson.parse(json) instanceof Map<?,?> release) ||
            !Boolean.FALSE.equals(release.get("draft")) || !Boolean.FALSE.equals(release.get("prerelease")) ||
            !(release.get("tag_name") instanceof String tag) || !tag.startsWith("v"))
            throw new IOException("GitHub did not return a stable release.");
        String version = tag.substring(1);
        if (compare(version, installed) <= 0) return null;
        String filename = "koaibo-Setup-" + version + ".exe";
        String url = HOME + "/releases/download/" + tag + "/" + filename;
        if (release.get("assets") instanceof List<?> assets) {
            for (Object asset : assets) {
                if (asset instanceof Map<?,?> file && filename.equals(file.get("name")) &&
                    url.equals(file.get("browser_download_url")) && "uploaded".equals(file.get("state")) &&
                    file.get("size") instanceof Number n && n.longValue()>0 && n.longValue()<=400L*1024*1024 &&
                    file.get("digest") instanceof String digest && digest.matches("sha256:[A-Fa-f0-9]{64}"))
                    return new Update(version,filename,url,digest.substring(7),n.longValue());
            }
        }
        throw new IOException("The release has no verified Windows installer. Try again later.");
    }

    static Update check(String installed) throws IOException {
        return parse(ShopDownloader.fetchText(LATEST), installed);
    }

    static void checkFrom(JButton button) {
        button.setEnabled(false);
        String label = button.getText();
        button.setText("Checking…");
        new SwingWorker<Update,Void>() {
            protected Update doInBackground() throws Exception { return check(VERSION); }
            protected void done() {
                button.setText(label);
                button.setEnabled(true);
                if (!button.isShowing()) return;
                try {
                    Update update = get();
                    if (update == null) {
                        JOptionPane.showMessageDialog(button,"Koaibo " + VERSION + " is up to date.");
                        return;
                    }
                    String question = "Koaibo " + update.version() + " is available on GitHub.\n"
                        + "Installed version: " + VERSION + "\nDownload the Windows installer ("
                        + Math.max(1,Math.round(update.size()/1048576.0)) + " MB)?";
                    if (JOptionPane.showConfirmDialog(button,question,"Update available",
                            JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION) download(button,update);
                } catch (Exception e) { error(button,e); }
            }
        }.execute();
    }

    private static void error(JButton button, Exception e) {
        Throwable cause = e instanceof ExecutionException ? e.getCause() : e;
        String reason = cause instanceof IOException ? cause.getMessage() : "Unexpected response from GitHub.";
        JOptionPane.showMessageDialog(button,"Update unavailable. " + reason +
            "\nYour installation is unchanged.\n" + HOME + "/releases/latest","Koaibo",JOptionPane.WARNING_MESSAGE);
    }

    private static void download(JButton button, Update update) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(button),"Downloading " + update.version(),
            Dialog.ModalityType.APPLICATION_MODAL);
        JProgressBar progress = new JProgressBar(0,100);
        progress.setStringPainted(true);
        JButton cancel = new JButton("Cancel");
        JPanel content = new JPanel(new BorderLayout(12,12));
        content.setBorder(BorderFactory.createEmptyBorder(16,16,16,16));
        content.add(new JLabel(update.filename()), BorderLayout.NORTH);
        content.add(progress, BorderLayout.CENTER);
        content.add(cancel, BorderLayout.EAST);
        dialog.setContentPane(content);
        dialog.pack();
        dialog.setLocationRelativeTo(button);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

        class Download extends SwingWorker<Path,Void> {
            volatile boolean aborted;
            void abort() {
                aborted = true;
                cancel.setEnabled(false);
                cancel.setText("Stopping…");
            }
            protected Path doInBackground() throws IOException {
                Path dir = Files.createTempDirectory("koaibo-update-");
                Path file = dir.resolve(update.filename());
                boolean verified = false;
                try {
                    ShopDownloader.downloadVerified(update.url(),file,update.sha256(),bytes -> {
                        if (aborted) throw new CancellationException();
                        setProgress((int)Math.min(99,bytes*100/update.size()));
                    });
                    if (Files.size(file)!=update.size()) throw new IOException("Installer size mismatch.");
                    verified = true;
                    return file;
                } finally {
                    if (!verified) discard(file);
                }
            }
            protected void done() {
                dialog.dispose();
                Path file = null;
                boolean started = false;
                try {
                    file = get();
                    if (aborted) return;
                    String question = "The SHA-256 checksum matches GitHub.\nClose Koaibo and start setup for "
                        + update.version() + "?\n\nClose Mascot Editor first. Unsaved settings will be lost.\n"
                        + "Portable users will get a separate Windows installation.";
                    if (JOptionPane.showConfirmDialog(button,question,"Install update",
                            JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION) return;
                    new ProcessBuilder(file.toAbsolutePath().toString()).directory(file.getParent().toFile()).start();
                    started = true;
                    Main.getInstance().exit();
                } catch (Exception e) {
                    if (!aborted) error(button,e);
                } finally {
                    if (!started && file != null) discard(file);
                }
            }
        }
        Download worker = new Download();
        worker.addPropertyChangeListener(e -> {
            if ("progress".equals(e.getPropertyName())) progress.setValue(worker.getProgress());
        });
        cancel.addActionListener(e -> worker.abort());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { worker.abort(); }
        });
        worker.execute();
        dialog.setVisible(true);
    }

    private static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
        } catch (IOException ignored) { /* A scanner may still have the temporary file open. */ }
    }
}

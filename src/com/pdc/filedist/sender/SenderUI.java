package com.pdc.filedist.sender;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;
import com.pdc.filedist.discovery.DiscoveryClient;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Sender window. Auto-discovers receivers (with a manual-add fallback),
 * lets you pick a file and how many parallel streams to use, then sends the
 * file to every ticked receiver at the same time.
 */
public class SenderUI extends JFrame implements SenderCore.ProgressListener {

    /** One receiver's row: tick box, progress bar and status label. */
    private static class ReceiverRow {
        final PeerInfo peer;
        final JCheckBox check;
        final JProgressBar bar = new JProgressBar(0, 100);
        final JLabel status = new JLabel("Ready");
        ReceiverRow(PeerInfo peer) {
            this.peer = peer;
            this.check = new JCheckBox(peer.toString(), true);
            bar.setStringPainted(true);
        }
    }

    private final JLabel fileLabel = new JLabel("No file chosen.");
    private final JButton chooseFileButton = new JButton("Choose File…");
    private final JButton refreshButton = new JButton("Refresh (Auto-Discover)");
    private final JButton addManualButton = new JButton("Add Manually…");
    private final JButton sendButton = new JButton("Send to Selected");
    private final JSpinner streamsSpinner =
            new JSpinner(new SpinnerNumberModel(Protocol.DEFAULT_CONNECTIONS, 1, 32, 1));
    private final JPanel receiversPanel = new JPanel();
    private final JTextArea logArea = new JTextArea(8, 40);

    private final Map<String, ReceiverRow> rows = new LinkedHashMap<>();
    private Path selectedFile;

    public SenderUI() {
        super("Parallel File Distributor — Sender");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenterPanel(), BorderLayout.CENTER);
        add(buildLogPanel(), BorderLayout.SOUTH);

        chooseFileButton.addActionListener(e -> chooseFile());
        refreshButton.addActionListener(e -> discover());
        addManualButton.addActionListener(e -> addManual());
        sendButton.addActionListener(e -> send());
        sendButton.setEnabled(false);

        pack();
        setLocationByPlatform(true);
        setMinimumSize(new Dimension(600, 560));
    }

    private JPanel buildTopPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("File & Settings"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;

        c.gridx = 0; c.gridy = 0; panel.add(chooseFileButton, c);
        c.gridx = 1; c.gridwidth = 3; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1;
        panel.add(fileLabel, c);

        c.gridx = 0; c.gridy = 1; c.gridwidth = 1; c.fill = GridBagConstraints.NONE; c.weightx = 0;
        panel.add(new JLabel("Parallel streams:"), c);
        c.gridx = 1; panel.add(streamsSpinner, c);
        c.gridx = 2; panel.add(new JLabel("(try 1, then 4, then 8 to see speedup)"), c);

        return panel;
    }

    private JPanel buildCenterPanel() {
        JPanel wrapper = new JPanel(new BorderLayout(4, 4));
        wrapper.setBorder(BorderFactory.createTitledBorder("Receivers"));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        buttons.add(refreshButton);
        buttons.add(addManualButton);
        buttons.add(sendButton);
        wrapper.add(buttons, BorderLayout.NORTH);

        receiversPanel.setLayout(new BoxLayout(receiversPanel, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(receiversPanel);
        scroll.setPreferredSize(new Dimension(580, 220));
        wrapper.add(scroll, BorderLayout.CENTER);
        return wrapper;
    }

    private JScrollPane buildLogPanel() {
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createTitledBorder("Log"));
        return scroll;
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile().toPath();
            long size = chooser.getSelectedFile().length();
            fileLabel.setText(selectedFile.getFileName() + "   (" + Util.humanSize(size) + ")");
            updateSendEnabled();
        }
    }

    private void discover() {
        refreshButton.setEnabled(false);
        log("Searching for receivers on the network…");
        new Thread(() -> {
            java.util.List<PeerInfo> peers = new DiscoveryClient().discover(1500);
            SwingUtilities.invokeLater(() -> {
                for (PeerInfo peer : peers) addRow(peer);
                log("Found " + peers.size() + " receiver(s).");
                if (peers.isEmpty()) {
                    log("None found. Check same WiFi, or use 'Add Manually'.");
                }
                refreshButton.setEnabled(true);
                updateSendEnabled();
            });
        }, "discover").start();
    }

    private void addManual() {
        JTextField ip = new JTextField(15);
        JTextField port = new JTextField(String.valueOf(Protocol.DEFAULT_TCP_PORT), 6);
        JTextField name = new JTextField("Manual", 10);
        JPanel form = new JPanel(new GridLayout(0, 2, 4, 4));
        form.add(new JLabel("Name:"));  form.add(name);
        form.add(new JLabel("IP address:")); form.add(ip);
        form.add(new JLabel("Port:")); form.add(port);

        int result = JOptionPane.showConfirmDialog(this, form,
                "Add Receiver by IP", JOptionPane.OK_CANCEL_OPTION);
        if (result == JOptionPane.OK_OPTION) {
            try {
                PeerInfo peer = new PeerInfo(
                        name.getText().trim().isEmpty() ? "Manual" : name.getText().trim(),
                        ip.getText().trim(),
                        Integer.parseInt(port.getText().trim()));
                addRow(peer);
                updateSendEnabled();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Port must be a number.");
            }
        }
    }

    /** Add a receiver row, unless we already have one for that IP:port. */
    private void addRow(PeerInfo peer) {
        if (rows.containsKey(peer.id())) return;
        ReceiverRow row = new ReceiverRow(peer);

        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
        panel.add(row.check, BorderLayout.NORTH);
        panel.add(row.bar, BorderLayout.CENTER);
        panel.add(row.status, BorderLayout.EAST);

        rows.put(peer.id(), row);
        receiversPanel.add(panel);
        receiversPanel.revalidate();
        receiversPanel.repaint();
    }

    private void send() {
        if (selectedFile == null) return;
        int streams = (Integer) streamsSpinner.getValue();
        int chunkSize = Protocol.DEFAULT_CHUNK_SIZE;

        int targets = 0;
        for (ReceiverRow row : rows.values()) {
            if (!row.check.isSelected()) continue;
            targets++;
            row.bar.setValue(0);
            row.status.setText("Starting…");
            row.status.setForeground(Color.BLACK);

            final PeerInfo peer = row.peer;
            SenderCore core = new SenderCore(selectedFile, chunkSize, streams, this);
            // Each receiver gets its own thread, so all receivers are served at once.
            new Thread(() -> core.sendTo(peer), "send-to-" + peer.getIp()).start();
        }

        if (targets == 0) {
            JOptionPane.showMessageDialog(this, "Tick at least one receiver first.");
        } else {
            log("Sending '" + selectedFile.getFileName() + "' to " + targets
                    + " receiver(s) using " + streams + " streams each.");
        }
    }

    private void updateSendEnabled() {
        sendButton.setEnabled(selectedFile != null && !rows.isEmpty());
    }

    private void log(String line) {
        logArea.append(line + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    // --- SenderCore.ProgressListener (marshalled onto the UI thread) ---

    @Override
    public void onProgress(String receiverId, int sentChunks, int totalChunks) {
        SwingUtilities.invokeLater(() -> {
            ReceiverRow row = rows.get(receiverId);
            if (row != null) {
                row.bar.setValue((int) (sentChunks * 100L / totalChunks));
                row.status.setText(sentChunks + "/" + totalChunks);
            }
        });
    }

    @Override
    public void onDone(String receiverId, boolean ok, String message) {
        SwingUtilities.invokeLater(() -> {
            ReceiverRow row = rows.get(receiverId);
            if (row != null) {
                row.status.setText((ok ? "✔ " : "✖ ") + message);
                row.status.setForeground(ok ? new Color(0, 140, 0) : Color.RED);
                if (ok) row.bar.setValue(100);
            }
            log((row != null ? row.peer.getName() : receiverId) + " — " + message);
        });
    }

    @Override
    public void onLog(String line) {
        SwingUtilities.invokeLater(() -> log(line));
    }

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new SenderUI().setVisible(true));
    }
}

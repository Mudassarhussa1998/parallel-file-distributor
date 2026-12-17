package com.pdc.filedist.app;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;
import com.pdc.filedist.discovery.DiscoveryClient;
import com.pdc.filedist.receiver.ReceiverServer;
import com.pdc.filedist.sender.SenderCore;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One window that does BOTH jobs: a "Receive" tab and a "Send" tab.
 *
 * <p>Each PC runs this single app. It can listen for incoming files and send
 * files at the same time, reusing the same {@link ReceiverServer} and
 * {@link SenderCore} engine as the two separate apps. The two engines report
 * progress through small adapter listeners so their updates stay separate.</p>
 */
public class MainUI extends JFrame {

    // ---------------- Receive tab ----------------
    private final JTextField nameField =
            new JTextField(System.getProperty("user.name", "MyPC"), 12);
    private final JTextField portField =
            new JTextField(String.valueOf(Protocol.DEFAULT_TCP_PORT), 6);
    private final JLabel rStatus = new JLabel("Not listening yet.");
    private final JLabel folderLabel = new JLabel();
    private final JButton startButton = new JButton("Start Listening");
    private final JButton openFolderButton = new JButton("Open Folder");
    private final JPanel transfersPanel = new JPanel();
    private final JTextArea rLog = new JTextArea(6, 40);
    private final Map<String, JProgressBar> inBars = new HashMap<>();
    private final Map<String, JLabel> inStatuses = new HashMap<>();
    private ReceiverServer server;
    private Path saveFolder = Paths.get(System.getProperty("user.home"), "PDC_Received");

    // ---------------- Send tab ----------------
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
    private final JTextArea sLog = new JTextArea(6, 40);
    private final Map<String, ReceiverRow> rows = new LinkedHashMap<>();
    private Path selectedFile;

    public MainUI() {
        super("Parallel File Distributor");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Receive", buildReceiveTab());
        tabs.addTab("Send", buildSendTab());
        add(tabs, BorderLayout.CENTER);

        wireActions();
        folderLabel.setText("Save to: " + saveFolder);
        openFolderButton.setEnabled(false);
        sendButton.setEnabled(false);

        pack();
        setLocationByPlatform(true);
        setMinimumSize(new Dimension(640, 600));
    }

    // ============================ RECEIVE TAB ============================

    private JPanel buildReceiveTab() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new GridBagLayout());
        top.setBorder(BorderFactory.createTitledBorder("This Receiver"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0; c.gridy = 0; top.add(new JLabel("Name:"), c);
        c.gridx = 1; top.add(nameField, c);
        c.gridx = 2; top.add(new JLabel("Port:"), c);
        c.gridx = 3; top.add(portField, c);
        c.gridx = 4; top.add(startButton, c);
        c.gridx = 0; c.gridy = 1; c.gridwidth = 5;
        rStatus.setFont(rStatus.getFont().deriveFont(Font.BOLD));
        top.add(rStatus, c);
        JPanel folderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton changeFolder = new JButton("Change…");
        changeFolder.addActionListener(e -> chooseFolder());
        folderRow.add(folderLabel);
        folderRow.add(changeFolder);
        folderRow.add(openFolderButton);
        c.gridy = 2; top.add(folderRow, c);
        root.add(top, BorderLayout.NORTH);

        transfersPanel.setLayout(new BoxLayout(transfersPanel, BoxLayout.Y_AXIS));
        JScrollPane center = new JScrollPane(transfersPanel);
        center.setBorder(BorderFactory.createTitledBorder("Incoming Files"));
        center.setPreferredSize(new Dimension(600, 200));
        root.add(center, BorderLayout.CENTER);

        root.add(logPanel(rLog), BorderLayout.SOUTH);
        return root;
    }

    // ============================= SEND TAB =============================

    private JPanel buildSendTab() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new GridBagLayout());
        top.setBorder(BorderFactory.createTitledBorder("File & Settings"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0; c.gridy = 0; top.add(chooseFileButton, c);
        c.gridx = 1; c.gridwidth = 3; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1;
        top.add(fileLabel, c);
        c.gridx = 0; c.gridy = 1; c.gridwidth = 1; c.fill = GridBagConstraints.NONE; c.weightx = 0;
        top.add(new JLabel("Parallel streams:"), c);
        c.gridx = 1; top.add(streamsSpinner, c);
        c.gridx = 2; top.add(new JLabel("(try 1, then 4, then 8 to see speedup)"), c);
        root.add(top, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout(4, 4));
        mid.setBorder(BorderFactory.createTitledBorder("Receivers"));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        buttons.add(refreshButton);
        buttons.add(addManualButton);
        buttons.add(sendButton);
        mid.add(buttons, BorderLayout.NORTH);
        receiversPanel.setLayout(new BoxLayout(receiversPanel, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(receiversPanel);
        scroll.setPreferredSize(new Dimension(600, 200));
        mid.add(scroll, BorderLayout.CENTER);
        root.add(mid, BorderLayout.CENTER);

        root.add(logPanel(sLog), BorderLayout.SOUTH);
        return root;
    }

    private JScrollPane logPanel(JTextArea area) {
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createTitledBorder("Log"));
        return scroll;
    }

    private void wireActions() {
        startButton.addActionListener(e -> toggleListening());
        openFolderButton.addActionListener(e -> openFolder());
        chooseFileButton.addActionListener(e -> chooseFile());
        refreshButton.addActionListener(e -> discover());
        addManualButton.addActionListener(e -> addManual());
        sendButton.addActionListener(e -> send());
    }

    // ---------------- Receive actions ----------------

    private void toggleListening() {
        if (server == null) {
            try {
                int port = Integer.parseInt(portField.getText().trim());
                String name = nameField.getText().trim();
                if (name.isEmpty()) name = "MyPC";
                server = new ReceiverServer(name, port, saveFolder, receiverListener());
                server.start();
                rStatus.setText("Listening  —  My IP: " + Util.getLocalIp() + "   Port: " + port);
                nameField.setEnabled(false);
                portField.setEnabled(false);
                startButton.setText("Stop");
                openFolderButton.setEnabled(true);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Could not start: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
                server = null;
            }
        } else {
            server.stop();
            server = null;
            rStatus.setText("Stopped.");
            nameField.setEnabled(true);
            portField.setEnabled(true);
            startButton.setText("Start Listening");
        }
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setSelectedFile(saveFolder.toFile());
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            saveFolder = chooser.getSelectedFile().toPath();
            folderLabel.setText("Save to: " + saveFolder);
            if (server != null) server.setSaveFolder(saveFolder);
        }
    }

    private void openFolder() {
        try {
            Path folder = server != null ? server.getSaveFolder() : saveFolder;
            Desktop.getDesktop().open(folder.toFile());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not open folder: " + ex.getMessage());
        }
    }

    private void addIncomingRow(String sessionId, String fileName, long size, int totalChunks) {
        JPanel row = new JPanel(new BorderLayout(6, 2));
        row.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        row.add(new JLabel(fileName + "   (" + Util.humanSize(size) + ", " + totalChunks + " chunks)"),
                BorderLayout.NORTH);
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(true);
        JLabel status = new JLabel("Receiving…");
        row.add(bar, BorderLayout.CENTER);
        row.add(status, BorderLayout.SOUTH);
        transfersPanel.add(row);
        transfersPanel.revalidate();
        inBars.put(sessionId, bar);
        inStatuses.put(sessionId, status);
    }

    /** Adapter so receiver progress updates the Receive tab only. */
    private ReceiverServer.Listener receiverListener() {
        return new ReceiverServer.Listener() {
            public void onTransferStart(String id, String file, long size, int total) {
                SwingUtilities.invokeLater(() -> addIncomingRow(id, file, size, total));
            }
            public void onProgress(String id, int received, int total) {
                SwingUtilities.invokeLater(() -> {
                    JProgressBar bar = inBars.get(id);
                    if (bar != null) bar.setValue((int) (received * 100L / total));
                });
            }
            public void onTransferDone(String id, String file, boolean ok, String message) {
                SwingUtilities.invokeLater(() -> {
                    JLabel st = inStatuses.get(id);
                    if (st != null) {
                        st.setText((ok ? "✔ " : "✖ ") + message);
                        st.setForeground(ok ? new Color(0, 140, 0) : Color.RED);
                    }
                    JProgressBar bar = inBars.get(id);
                    if (bar != null && ok) bar.setValue(100);
                    rl(file + " — " + message);
                });
            }
            public void onLog(String line) {
                SwingUtilities.invokeLater(() -> rl(line));
            }
        };
    }

    // ---------------- Send actions ----------------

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
        sl("Searching for receivers on the network…");
        new Thread(() -> {
            java.util.List<PeerInfo> peers = new DiscoveryClient().discover(1500);
            SwingUtilities.invokeLater(() -> {
                String myIp = Util.getLocalIp();
                int myPort = server != null ? server.getTcpPort() : -1;
                int added = 0;
                for (PeerInfo peer : peers) {
                    if (peer.getPort() == myPort && peer.getIp().equals(myIp)) continue; // skip self
                    addReceiverRow(peer);
                    added++;
                }
                sl("Found " + peers.size() + " receiver(s)" +
                        (added < peers.size() ? " (hid this PC)" : "") + ".");
                if (added == 0) sl("No other receivers. Use 'Add Manually' or start one on another PC.");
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
        form.add(new JLabel("Name:")); form.add(name);
        form.add(new JLabel("IP address:")); form.add(ip);
        form.add(new JLabel("Port:")); form.add(port);
        if (JOptionPane.showConfirmDialog(this, form, "Add Receiver by IP",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            try {
                addReceiverRow(new PeerInfo(
                        name.getText().trim().isEmpty() ? "Manual" : name.getText().trim(),
                        ip.getText().trim(), Integer.parseInt(port.getText().trim())));
                updateSendEnabled();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Port must be a number.");
            }
        }
    }

    private void addReceiverRow(PeerInfo peer) {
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
        int targets = 0;
        for (ReceiverRow row : rows.values()) {
            if (!row.check.isSelected()) continue;
            targets++;
            row.bar.setValue(0);
            row.status.setText("Starting…");
            row.status.setForeground(Color.BLACK);
            final PeerInfo peer = row.peer;
            SenderCore core = new SenderCore(selectedFile, Protocol.DEFAULT_CHUNK_SIZE, streams, senderListener());
            new Thread(() -> core.sendTo(peer), "send-to-" + peer.getIp()).start();
        }
        if (targets == 0) {
            JOptionPane.showMessageDialog(this, "Tick at least one receiver first.");
        } else {
            sl("Sending '" + selectedFile.getFileName() + "' to " + targets
                    + " receiver(s) using " + streams + " streams each.");
        }
    }

    /** Adapter so sender progress updates the Send tab only. */
    private SenderCore.ProgressListener senderListener() {
        return new SenderCore.ProgressListener() {
            public void onProgress(String receiverId, int sentChunks, int totalChunks) {
                SwingUtilities.invokeLater(() -> {
                    ReceiverRow row = rows.get(receiverId);
                    if (row != null) {
                        row.bar.setValue((int) (sentChunks * 100L / totalChunks));
                        row.status.setText(sentChunks + "/" + totalChunks);
                    }
                });
            }
            public void onDone(String receiverId, boolean ok, String message) {
                SwingUtilities.invokeLater(() -> {
                    ReceiverRow row = rows.get(receiverId);
                    if (row != null) {
                        row.status.setText((ok ? "✔ " : "✖ ") + message);
                        row.status.setForeground(ok ? new Color(0, 140, 0) : Color.RED);
                        if (ok) row.bar.setValue(100);
                    }
                    sl((row != null ? row.peer.getName() : receiverId) + " — " + message);
                });
            }
            public void onLog(String line) {
                SwingUtilities.invokeLater(() -> sl(line));
            }
        };
    }

    private void updateSendEnabled() {
        sendButton.setEnabled(selectedFile != null && !rows.isEmpty());
    }

    // ---------------- logging ----------------

    private void rl(String line) {
        rLog.append(line + "\n");
        rLog.setCaretPosition(rLog.getDocument().getLength());
    }
    private void sl(String line) {
        sLog.append(line + "\n");
        sLog.setCaretPosition(sLog.getDocument().getLength());
    }

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new MainUI().setVisible(true));
    }
}

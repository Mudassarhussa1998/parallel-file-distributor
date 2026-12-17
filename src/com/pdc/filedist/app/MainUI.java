package com.pdc.filedist.app;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;
import com.pdc.filedist.discovery.DiscoveryClient;
import com.pdc.filedist.receiver.ReceiverServer;
import com.pdc.filedist.sender.SenderCore;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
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
 * {@link SenderCore} engine through separate adapter listeners.</p>
 */
public class MainUI extends JFrame {

    // ---- theme ----
    private static final Color ACCENT      = new Color(37, 99, 164);
    private static final Color ACCENT_DARK = new Color(26, 45, 82);
    private static final Color BG          = new Color(245, 247, 250);
    private static final Color CARD        = Color.WHITE;
    private static final Color OK_GREEN    = new Color(21, 128, 61);
    private static final Color MUTED       = new Color(90, 100, 115);
    private static final Font  UI_FONT     = new Font("Segoe UI", Font.PLAIN, 13);

    // ---------------- Receive tab ----------------
    private final JTextField nameField =
            new JTextField(System.getProperty("user.name", "MyPC"), 12);
    private final JTextField portField =
            new JTextField(String.valueOf(Protocol.DEFAULT_TCP_PORT), 6);
    private final JLabel rStatus = new JLabel("Idle — not listening yet.");
    private final JLabel folderLabel = new JLabel();
    private final JButton startButton = new JButton("Start Listening");
    private final JButton openFolderButton = new JButton("Open Folder");
    private final JPanel transfersPanel = new JPanel();
    private final JTextArea rLog = new JTextArea(5, 40);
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
    private final JTextArea sLog = new JTextArea(5, 40);
    private final Map<String, ReceiverRow> rows = new LinkedHashMap<>();
    private Path selectedFile;

    public MainUI() {
        super("Parallel File Distributor");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setIconImage(makeIcon());
        setLayout(new BorderLayout());
        getContentPane().setBackground(BG);

        add(buildHeader(), BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UI_FONT.deriveFont(Font.BOLD, 13f));
        tabs.addTab("  ↓  Receive  ", buildReceiveTab());
        tabs.addTab("  ↑  Send  ", buildSendTab());
        tabs.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
        add(tabs, BorderLayout.CENTER);

        wireActions();
        folderLabel.setText("Save to:  " + saveFolder);
        openFolderButton.setEnabled(false);
        sendButton.setEnabled(false);

        pack();
        setLocationByPlatform(true);
        setMinimumSize(new Dimension(680, 640));
    }

    // ============================== HEADER ==============================

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ACCENT_DARK);
        header.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));

        JLabel title = new JLabel("Parallel File Distributor");
        title.setForeground(Color.WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 20));

        JLabel subtitle = new JLabel("Send a file over your LAN using parallel streams — one app, both roles.");
        subtitle.setForeground(new Color(200, 214, 235));
        subtitle.setFont(UI_FONT);

        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        text.add(title);
        text.add(subtitle);
        header.add(text, BorderLayout.WEST);
        return header;
    }

    // ============================ RECEIVE TAB ============================

    private JPanel buildReceiveTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = card("This Receiver");
        top.setLayout(new GridBagLayout());
        GridBagConstraints c = gbc();
        c.gridx = 0; c.gridy = 0; top.add(new JLabel("Name:"), c);
        c.gridx = 1; top.add(nameField, c);
        c.gridx = 2; top.add(new JLabel("Port:"), c);
        c.gridx = 3; top.add(portField, c);
        c.gridx = 4; top.add(primary(startButton), c);
        c.gridx = 0; c.gridy = 1; c.gridwidth = 5;
        rStatus.setFont(UI_FONT.deriveFont(Font.BOLD));
        rStatus.setForeground(MUTED);
        top.add(rStatus, c);
        JPanel folderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        folderRow.setOpaque(false);
        folderLabel.setForeground(MUTED);
        JButton changeFolder = new JButton("Change…");
        changeFolder.addActionListener(e -> chooseFolder());
        folderRow.add(folderLabel);
        folderRow.add(changeFolder);
        folderRow.add(openFolderButton);
        c.gridy = 2; top.add(folderRow, c);
        root.add(top, BorderLayout.NORTH);

        transfersPanel.setLayout(new BoxLayout(transfersPanel, BoxLayout.Y_AXIS));
        transfersPanel.setBackground(BG);
        JScrollPane center = new JScrollPane(transfersPanel);
        center.setBorder(titled("Incoming Files"));
        center.getViewport().setBackground(BG);
        center.setPreferredSize(new Dimension(640, 220));
        root.add(center, BorderLayout.CENTER);

        root.add(logPanel(rLog), BorderLayout.SOUTH);
        return root;
    }

    // ============================= SEND TAB =============================

    private JPanel buildSendTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = card("File & Settings");
        top.setLayout(new GridBagLayout());
        GridBagConstraints c = gbc();
        c.gridx = 0; c.gridy = 0; top.add(chooseFileButton, c);
        c.gridx = 1; c.gridwidth = 3; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1;
        fileLabel.setForeground(MUTED);
        top.add(fileLabel, c);
        c.gridx = 0; c.gridy = 1; c.gridwidth = 1; c.fill = GridBagConstraints.NONE; c.weightx = 0;
        top.add(new JLabel("Parallel streams:"), c);
        c.gridx = 1; top.add(streamsSpinner, c);
        c.gridx = 2; c.gridwidth = 2;
        JLabel hint = new JLabel("try 1, then 4, then 8 to see speedup");
        hint.setForeground(MUTED);
        top.add(hint, c);
        root.add(top, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout(6, 6));
        mid.setBackground(BG);
        mid.setBorder(titled("Receivers"));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        buttons.setOpaque(false);
        buttons.add(refreshButton);
        buttons.add(addManualButton);
        buttons.add(primary(sendButton));
        mid.add(buttons, BorderLayout.NORTH);
        receiversPanel.setLayout(new BoxLayout(receiversPanel, BoxLayout.Y_AXIS));
        receiversPanel.setBackground(BG);
        JScrollPane scroll = new JScrollPane(receiversPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(BG);
        scroll.setPreferredSize(new Dimension(640, 200));
        mid.add(scroll, BorderLayout.CENTER);
        root.add(mid, BorderLayout.CENTER);

        root.add(logPanel(sLog), BorderLayout.SOUTH);
        return root;
    }

    // ---------------- styling helpers ----------------

    private GridBagConstraints gbc() {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 6, 5, 6);
        c.anchor = GridBagConstraints.WEST;
        return c;
    }

    /** A white "card" panel with a soft border and a bold accent title. */
    private JPanel card(String title) {
        JPanel p = new JPanel();
        p.setBackground(CARD);
        p.setBorder(BorderFactory.createCompoundBorder(titled(title),
                BorderFactory.createEmptyBorder(4, 8, 8, 8)));
        return p;
    }

    private Border titled(String title) {
        TitledBorder tb = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(222, 228, 236)), title);
        tb.setTitleFont(UI_FONT.deriveFont(Font.BOLD, 13f));
        tb.setTitleColor(ACCENT_DARK);
        return tb;
    }

    /** Make a button look like a primary action (accent background, white text). */
    private JButton primary(JButton b) {
        b.setBackground(ACCENT);
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setFont(UI_FONT.deriveFont(Font.BOLD));
        b.setOpaque(true);
        b.setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
        return b;
    }

    private JScrollPane logPanel(JTextArea area) {
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBackground(new Color(252, 252, 253));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(titled("Log"));
        return scroll;
    }

    /** Small app icon drawn in code (two arrows), used for the window/dock. */
    private Image makeIcon() {
        int s = 64;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(ACCENT_DARK);
        g.fillRoundRect(2, 2, s - 4, s - 4, 16, 16);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        // up arrow (send)
        g.drawLine(22, 44, 22, 20); g.drawLine(22, 20, 14, 28); g.drawLine(22, 20, 30, 28);
        // down arrow (receive)
        g.drawLine(42, 20, 42, 44); g.drawLine(42, 44, 34, 36); g.drawLine(42, 44, 50, 36);
        g.dispose();
        return img;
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
                rStatus.setText("●  Listening  —  My IP: " + Util.getLocalIp() + "   Port: " + port);
                rStatus.setForeground(OK_GREEN);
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
            rStatus.setForeground(MUTED);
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
            folderLabel.setText("Save to:  " + saveFolder);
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
        row.setBackground(CARD);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(228, 232, 238)),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 80));
        JLabel title = new JLabel(fileName + "    (" + Util.humanSize(size) + ", " + totalChunks + " chunks)");
        title.setFont(UI_FONT.deriveFont(Font.BOLD));
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(true);
        bar.setForeground(ACCENT);
        JLabel status = new JLabel("Receiving…");
        status.setForeground(MUTED);
        row.add(title, BorderLayout.NORTH);
        row.add(bar, BorderLayout.CENTER);
        row.add(status, BorderLayout.SOUTH);
        transfersPanel.add(row);
        transfersPanel.add(Box.createVerticalStrut(6));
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
                        st.setForeground(ok ? OK_GREEN : Color.RED);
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
            fileLabel.setText(selectedFile.getFileName() + "    (" + Util.humanSize(size) + ")");
            fileLabel.setForeground(ACCENT_DARK);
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
        row.bar.setForeground(ACCENT);
        row.status.setForeground(MUTED);
        JPanel panel = new JPanel(new BorderLayout(8, 2));
        panel.setBackground(CARD);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(228, 232, 238)),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 78));
        panel.add(row.check, BorderLayout.NORTH);
        panel.add(row.bar, BorderLayout.CENTER);
        panel.add(row.status, BorderLayout.EAST);
        rows.put(peer.id(), row);
        receiversPanel.add(panel);
        receiversPanel.add(Box.createVerticalStrut(6));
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
            row.status.setForeground(MUTED);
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
                        row.status.setForeground(ok ? OK_GREEN : Color.RED);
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
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) { UIManager.setLookAndFeel(info.getClassName()); break; }
            }
        } catch (Exception ignored) {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored2) { }
        }
        SwingUtilities.invokeLater(() -> new MainUI().setVisible(true));
    }
}

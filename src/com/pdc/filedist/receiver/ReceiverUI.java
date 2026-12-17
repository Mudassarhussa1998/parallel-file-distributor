package com.pdc.filedist.receiver;

import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * The Receiver window. Shows this PC's name, IP and port, lets you pick a save
 * folder, then listens. Each incoming file gets its own progress bar.
 */
public class ReceiverUI extends JFrame implements ReceiverServer.Listener {

    private final JTextField nameField = new JTextField(System.getProperty("user.name", "Receiver"), 12);
    private final JTextField portField = new JTextField(String.valueOf(Protocol.DEFAULT_TCP_PORT), 6);
    private final JLabel statusLabel = new JLabel("Not listening yet.");
    private final JLabel folderLabel = new JLabel();
    private final JButton startButton = new JButton("Start Listening");
    private final JButton openFolderButton = new JButton("Open Folder");
    private final JPanel transfersPanel = new JPanel();
    private final JTextArea logArea = new JTextArea(7, 40);

    private final Map<String, JProgressBar> bars = new HashMap<>();
    private final Map<String, JLabel> statuses = new HashMap<>();

    private ReceiverServer server;
    private Path saveFolder = Paths.get(System.getProperty("user.home"), "PDC_Received");

    public ReceiverUI() {
        super("Parallel File Distributor — Receiver");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenterPanel(), BorderLayout.CENTER);
        add(buildLogPanel(), BorderLayout.SOUTH);

        folderLabel.setText("Save to: " + saveFolder);
        openFolderButton.setEnabled(false);

        startButton.addActionListener(e -> toggleListening());
        openFolderButton.addActionListener(e -> openFolder());

        pack();
        setLocationByPlatform(true);
        setMinimumSize(new Dimension(560, 520));
    }

    private JPanel buildTopPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("This Receiver"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;

        c.gridx = 0; c.gridy = 0; panel.add(new JLabel("Name:"), c);
        c.gridx = 1; panel.add(nameField, c);
        c.gridx = 2; panel.add(new JLabel("Port:"), c);
        c.gridx = 3; panel.add(portField, c);
        c.gridx = 4; panel.add(startButton, c);

        c.gridx = 0; c.gridy = 1; c.gridwidth = 5;
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD));
        panel.add(statusLabel, c);

        JPanel folderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton changeFolder = new JButton("Change…");
        changeFolder.addActionListener(e -> chooseFolder());
        folderRow.add(folderLabel);
        folderRow.add(changeFolder);
        folderRow.add(openFolderButton);
        c.gridy = 2; panel.add(folderRow, c);

        return panel;
    }

    private JScrollPane buildCenterPanel() {
        transfersPanel.setLayout(new BoxLayout(transfersPanel, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(transfersPanel);
        scroll.setBorder(BorderFactory.createTitledBorder("Incoming Files"));
        scroll.setPreferredSize(new Dimension(540, 220));
        return scroll;
    }

    private JScrollPane buildLogPanel() {
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createTitledBorder("Log"));
        return scroll;
    }

    private void toggleListening() {
        if (server == null) {
            try {
                int port = Integer.parseInt(portField.getText().trim());
                String name = nameField.getText().trim();
                if (name.isEmpty()) name = "Receiver";

                server = new ReceiverServer(name, port, saveFolder, this);
                server.start();

                statusLabel.setText("Listening  —  My IP: " + Util.getLocalIp()
                        + "   Port: " + port);
                nameField.setEnabled(false);
                portField.setEnabled(false);
                startButton.setText("Stop");
                openFolderButton.setEnabled(true);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                        "Could not start: " + ex.getMessage(),
                        "Error", JOptionPane.ERROR_MESSAGE);
                server = null;
            }
        } else {
            server.stop();
            server = null;
            statusLabel.setText("Stopped.");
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

    /** Adds a new row (progress bar + status) for an incoming file. */
    private void addTransferRow(String sessionId, String fileName, long size, int totalChunks) {
        JPanel row = new JPanel(new BorderLayout(6, 2));
        row.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JLabel title = new JLabel(fileName + "   (" + Util.humanSize(size)
                + ", " + totalChunks + " chunks)");
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(true);
        JLabel status = new JLabel("Receiving…");

        row.add(title, BorderLayout.NORTH);
        row.add(bar, BorderLayout.CENTER);
        row.add(status, BorderLayout.SOUTH);

        transfersPanel.add(row);
        transfersPanel.revalidate();
        bars.put(sessionId, bar);
        statuses.put(sessionId, status);
    }

    private void log(String line) {
        logArea.append(line + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    // --- ReceiverServer.Listener (always marshalled onto the UI thread) ---

    @Override
    public void onTransferStart(String sessionId, String fileName, long size, int totalChunks) {
        SwingUtilities.invokeLater(() -> addTransferRow(sessionId, fileName, size, totalChunks));
    }

    @Override
    public void onProgress(String sessionId, int received, int total) {
        SwingUtilities.invokeLater(() -> {
            JProgressBar bar = bars.get(sessionId);
            if (bar != null) bar.setValue((int) (received * 100L / total));
        });
    }

    @Override
    public void onTransferDone(String sessionId, String fileName, boolean ok, String message) {
        SwingUtilities.invokeLater(() -> {
            JLabel status = statuses.get(sessionId);
            if (status != null) {
                status.setText((ok ? "✔ " : "✖ ") + message);
                status.setForeground(ok ? new Color(0, 140, 0) : Color.RED);
            }
            JProgressBar bar = bars.get(sessionId);
            if (bar != null && ok) bar.setValue(100);
            log(fileName + " — " + message);
        });
    }

    @Override
    public void onLog(String line) {
        SwingUtilities.invokeLater(() -> log(line));
    }

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new ReceiverUI().setVisible(true));
    }
}

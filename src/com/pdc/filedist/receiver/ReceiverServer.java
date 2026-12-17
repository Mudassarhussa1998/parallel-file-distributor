package com.pdc.filedist.receiver;

import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;
import com.pdc.filedist.discovery.DiscoveryResponder;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The heart of the receiver. It:
 *   1. starts a UDP responder so senders can auto-discover it, and
 *   2. accepts TCP connections and handles each one on its own thread.
 *
 * <p>A transfer uses one META connection (file details) followed by several
 * DATA connections (the actual chunks, in parallel). Chunks are written
 * straight to the correct position in the output file, so the file is
 * effectively reassembled as it arrives.</p>
 */
public class ReceiverServer {

    /** The UI implements this to show progress and messages. */
    public interface Listener {
        void onTransferStart(String sessionId, String fileName, long size, int totalChunks);
        void onProgress(String sessionId, int received, int total);
        void onTransferDone(String sessionId, String fileName, boolean ok, String message);
        void onLog(String line);
    }

    private final String name;
    private final int tcpPort;
    private Path saveFolder;
    private final Listener listener;

    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private ServerSocket serverSocket;
    private DiscoveryResponder responder;
    private volatile boolean running = false;

    public ReceiverServer(String name, int tcpPort, Path saveFolder, Listener listener) {
        this.name = name;
        this.tcpPort = tcpPort;
        this.saveFolder = saveFolder;
        this.listener = listener;
    }

    public void setSaveFolder(Path folder) { this.saveFolder = folder; }

    /** Starts listening. Returns once the server socket is open. */
    public void start() throws IOException {
        Files.createDirectories(saveFolder);
        serverSocket = new ServerSocket(tcpPort);
        running = true;

        // Auto-discovery responder on its own thread.
        responder = new DiscoveryResponder(name, tcpPort);
        Thread discoveryThread = new Thread(responder, "discovery-responder");
        discoveryThread.setDaemon(true);
        discoveryThread.start();

        // Accept loop on its own thread so the UI stays responsive.
        Thread acceptThread = new Thread(this::acceptLoop, "accept-loop");
        acceptThread.setDaemon(true);
        acceptThread.start();

        listener.onLog("Listening on TCP " + tcpPort + ", saving to " + saveFolder);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                Thread handler = new Thread(() -> handleConnection(socket), "conn-handler");
                handler.setDaemon(true);
                handler.start();
            } catch (IOException e) {
                if (running) listener.onLog("Accept error: " + e.getMessage());
            }
        }
    }

    private void handleConnection(Socket socket) {
        try (socket;
             DataInputStream in = new DataInputStream(
                     new java.io.BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(
                     new java.io.BufferedOutputStream(socket.getOutputStream()))) {

            String role = in.readUTF();
            if (Protocol.ROLE_META.equals(role)) {
                handleMeta(in, out);
            } else if (Protocol.ROLE_DATA.equals(role)) {
                handleData(in);
            }
        } catch (IOException e) {
            listener.onLog("Connection error: " + e.getMessage());
        }
    }

    /** First connection: read the file details and create the output file. */
    private void handleMeta(DataInputStream in, DataOutputStream out) throws IOException {
        String sessionId   = in.readUTF();
        String fileName    = sanitize(in.readUTF());
        long fileSize      = in.readLong();
        int chunkSize      = in.readInt();
        int totalChunks    = in.readInt();
        String expectedSha = in.readUTF();

        Path outputPath = uniquePath(saveFolder.resolve(fileName));
        RandomAccessFile raf = new RandomAccessFile(outputPath.toFile(), "rw");
        raf.setLength(fileSize); // pre-size so parallel writers can seek anywhere

        Session session = new Session(sessionId, fileName, fileSize, chunkSize,
                totalChunks, expectedSha, outputPath, raf);
        sessions.put(sessionId, session);

        listener.onTransferStart(sessionId, outputPath.getFileName().toString(),
                fileSize, totalChunks);
        listener.onLog("Incoming: " + outputPath.getFileName()
                + " (" + Util.humanSize(fileSize) + ", " + totalChunks + " chunks)");

        out.writeUTF(Protocol.ACK_OK);
        out.flush();
    }

    /** A data connection: write every chunk it carries at the right offset. */
    private void handleData(DataInputStream in) throws IOException {
        String sessionId = in.readUTF();
        Session session = awaitSession(sessionId);
        if (session == null) {
            listener.onLog("No session for data connection " + sessionId);
            return;
        }

        while (true) {
            int index = in.readInt();
            if (index == Protocol.END_OF_STREAM) break;

            int length = in.readInt();
            byte[] data = new byte[length];
            in.readFully(data);

            long position = (long) index * session.chunkSize;
            session.channel.write(ByteBuffer.wrap(data), position);

            int done = session.receivedChunks.incrementAndGet();
            listener.onProgress(sessionId, done, session.totalChunks);

            if (done == session.totalChunks) {
                finish(session);
            }
        }
    }

    /** Close the file and check it arrived uncorrupted. */
    private void finish(Session session) {
        try {
            session.channel.force(true);
            session.raf.close();
        } catch (IOException e) {
            listener.onLog("Close error: " + e.getMessage());
        }
        sessions.remove(session.sessionId);

        boolean ok;
        String message;
        try {
            String actual = Util.sha256(session.outputPath);
            ok = actual.equalsIgnoreCase(session.expectedSha);
            message = ok ? "Complete and verified."
                         : "WARNING: checksum mismatch, file may be corrupt.";
        } catch (IOException e) {
            ok = false;
            message = "Saved, but could not verify: " + e.getMessage();
        }
        listener.onTransferDone(session.sessionId,
                session.outputPath.getFileName().toString(), ok, message);
    }

    /** A DATA connection may arrive a hair before its session map entry; wait briefly. */
    private Session awaitSession(String sessionId) {
        for (int i = 0; i < 50; i++) {
            Session s = sessions.get(sessionId);
            if (s != null) return s;
            try { Thread.sleep(100); } catch (InterruptedException e) { return null; }
        }
        return sessions.get(sessionId);
    }

    public void stop() {
        running = false;
        if (responder != null) responder.stop();
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) { }
    }

    public String getName() { return name; }
    public int getTcpPort() { return tcpPort; }
    public Path getSaveFolder() { return saveFolder; }

    // --- small file-name helpers ---

    /** Strip any path pieces so a sender can't write outside the save folder. */
    private static String sanitize(String name) {
        String base = name.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        if (base.isEmpty()) base = "received.bin";
        return base;
    }

    /** If "video.mp4" exists, use "video (1).mp4", etc. */
    private static Path uniquePath(Path desired) {
        if (!Files.exists(desired)) return desired;
        String fileName = desired.getFileName().toString();
        String stem = fileName;
        String ext = "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) { stem = fileName.substring(0, dot); ext = fileName.substring(dot); }
        for (int i = 1; ; i++) {
            Path candidate = desired.resolveSibling(stem + " (" + i + ")" + ext);
            if (!Files.exists(candidate)) return candidate;
        }
    }
}

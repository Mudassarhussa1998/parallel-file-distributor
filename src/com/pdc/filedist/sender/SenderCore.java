package com.pdc.filedist.sender;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Protocol;
import com.pdc.filedist.common.Util;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The engine that sends ONE file to ONE receiver using several parallel
 * TCP streams.
 *
 * <p>How the parallel part works: all chunk indices (0,1,2,...) go into one
 * shared queue. We start {@code connections} worker threads; each opens its
 * own TCP connection and keeps pulling the next index from the queue and
 * sending that chunk, until the queue is empty. Faster links naturally send
 * more chunks — a simple, self-balancing design.</p>
 */
public class SenderCore {

    /** The UI implements this to receive progress updates. */
    public interface ProgressListener {
        void onProgress(String receiverId, int sentChunks, int totalChunks);
        void onDone(String receiverId, boolean ok, String message);
        void onLog(String line);
    }

    private final Path file;
    private final int chunkSize;
    private final int connections;
    private final ProgressListener listener;

    public SenderCore(Path file, int chunkSize, int connections, ProgressListener listener) {
        this.file = file;
        this.chunkSize = chunkSize;
        this.connections = Math.max(1, connections);
        this.listener = listener;
    }

    /**
     * Sends the file to one receiver. Blocking: run this on a background thread.
     * Each receiver can therefore be given its own thread so all receivers are
     * served in parallel too.
     */
    public void sendTo(PeerInfo peer) {
        String receiverId = peer.id();
        long start = System.currentTimeMillis();
        try {
            long fileSize = java.nio.file.Files.size(file);
            int totalChunks = (int) Math.max(1, (fileSize + chunkSize - 1) / chunkSize);
            String sessionId = UUID.randomUUID().toString();
            String sha = Util.sha256(file);

            listener.onLog("[" + peer.getName() + "] hashing done, "
                    + totalChunks + " chunks over " + connections + " streams");

            // 1) META connection — tell the receiver what is coming.
            sendMeta(peer, sessionId, fileSize, totalChunks, sha);

            // 2) Fill the shared work queue with every chunk index.
            ConcurrentLinkedQueue<Integer> queue = new ConcurrentLinkedQueue<>();
            for (int i = 0; i < totalChunks; i++) queue.add(i);

            AtomicInteger sent = new AtomicInteger(0);

            // 3) Start the worker threads (the parallel streams).
            Thread[] workers = new Thread[connections];
            final boolean[] failed = { false };
            for (int w = 0; w < connections; w++) {
                workers[w] = new Thread(() ->
                        runWorker(peer, sessionId, queue, sent, totalChunks, failed),
                        "send-" + peer.getIp() + "-" + w);
                workers[w].start();
            }
            for (Thread worker : workers) worker.join();

            if (failed[0]) {
                listener.onDone(receiverId, false, "One or more streams failed.");
                return;
            }

            double seconds = (System.currentTimeMillis() - start) / 1000.0;
            double mbps = (fileSize / (1024.0 * 1024.0)) / Math.max(0.001, seconds);
            listener.onDone(receiverId, true, String.format(
                    "Sent in %.2fs  (%.1f MB/s, %d streams)", seconds, mbps, connections));

        } catch (Exception e) {
            listener.onDone(receiverId, false, "Failed: " + e.getMessage());
        }
    }

    private void sendMeta(PeerInfo peer, String sessionId, long fileSize,
                          int totalChunks, String sha) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(peer.getIp(), peer.getPort()), 5000);
            DataOutputStream out = new DataOutputStream(
                    new java.io.BufferedOutputStream(socket.getOutputStream()));
            DataInputStream in = new DataInputStream(socket.getInputStream());

            out.writeUTF(Protocol.ROLE_META);
            out.writeUTF(sessionId);
            out.writeUTF(file.getFileName().toString());
            out.writeLong(fileSize);
            out.writeInt(chunkSize);
            out.writeInt(totalChunks);
            out.writeUTF(sha);
            out.flush();

            String ack = in.readUTF();
            if (!Protocol.ACK_OK.equals(ack)) {
                throw new IOException("Receiver did not accept the transfer");
            }
        }
    }

    /** One parallel stream: pull chunk indices from the queue and send them. */
    private void runWorker(PeerInfo peer, String sessionId,
                           ConcurrentLinkedQueue<Integer> queue, AtomicInteger sent,
                           int totalChunks, boolean[] failed) {
        try (Socket socket = new Socket();
             FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {

            socket.connect(new InetSocketAddress(peer.getIp(), peer.getPort()), 5000);
            DataOutputStream out = new DataOutputStream(
                    new java.io.BufferedOutputStream(socket.getOutputStream()));

            out.writeUTF(Protocol.ROLE_DATA);
            out.writeUTF(sessionId);

            ByteBuffer buffer = ByteBuffer.allocate(chunkSize);
            Integer index;
            while ((index = queue.poll()) != null) {
                long position = (long) index * chunkSize;
                buffer.clear();
                int read = channel.read(buffer, position); // positional, thread-safe
                if (read <= 0) read = 0;

                out.writeInt(index);
                out.writeInt(read);
                out.write(buffer.array(), 0, read);

                int done = sent.incrementAndGet();
                listener.onProgress(peer.id(), done, totalChunks);
            }

            out.writeInt(Protocol.END_OF_STREAM);
            out.flush();

        } catch (IOException e) {
            failed[0] = true;
            listener.onLog("[" + peer.getName() + "] stream error: " + e.getMessage());
        }
    }
}

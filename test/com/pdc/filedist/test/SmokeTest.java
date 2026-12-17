package com.pdc.filedist.test;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Util;
import com.pdc.filedist.discovery.DiscoveryClient;
import com.pdc.filedist.receiver.ReceiverServer;
import com.pdc.filedist.sender.SenderCore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Headless end-to-end test (no GUI). Starts a real ReceiverServer, makes a
 * random test file, sends it with SenderCore over the loopback network, then
 * checks the received copy is byte-identical. Also tries auto-discovery and
 * prints a mini speedup table for different stream counts.
 */
public class SmokeTest {

    private static final int PORT = 50606;         // a free-ish test port
    private static final int CHUNK = 1 << 20;      // 1 MB chunks

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("pdc_test");
        Path saveFolder = tmp.resolve("received");
        Files.createDirectories(saveFolder);

        // --- make an ~8 MB random source file ---
        Path source = tmp.resolve("sample.bin");
        int sizeBytes = 8 * 1024 * 1024;
        byte[] data = new byte[sizeBytes];
        new Random(42).nextBytes(data);
        Files.write(source, data);
        String sourceHash = Util.sha256(source);
        System.out.println("Source file: " + Util.humanSize(sizeBytes) + "  sha=" + sourceHash.substring(0, 12) + "…");

        // --- start the receiver ---
        final CountDownLatch[] done = { new CountDownLatch(1) };
        final AtomicBoolean ok = new AtomicBoolean(false);
        final String[] lastMsg = { "" };
        final String[] lastFile = { "" };

        ReceiverServer server = new ReceiverServer("TestReceiver", PORT, saveFolder,
                new ReceiverServer.Listener() {
                    public void onTransferStart(String id, String file, long size, int total) { }
                    public void onProgress(String id, int received, int total) { }
                    public void onTransferDone(String id, String file, boolean good, String msg) {
                        lastFile[0] = file; lastMsg[0] = msg; ok.set(good); done[0].countDown();
                    }
                    public void onLog(String line) { }
                });
        server.start();
        System.out.println("Receiver started on port " + PORT);

        // --- TEST 1: auto-discovery ---
        System.out.println("\n[1] Auto-discovery…");
        List<PeerInfo> peers = new DiscoveryClient().discover(1500);
        boolean discovered = peers.stream().anyMatch(p -> p.getPort() == PORT);
        System.out.println("    found " + peers.size() + " peer(s); our receiver "
                + (discovered ? "WAS discovered  ✓" : "was NOT discovered (broadcast may be blocked here)"));

        // --- TEST 2: transfer + verify ---
        System.out.println("\n[2] Transfer + checksum verify (4 streams)…");
        PeerInfo target = new PeerInfo("local", "127.0.0.1", PORT);
        sendAndWait(source, target, 4, done, ok, lastMsg);

        Path received = saveFolder.resolve(lastFile[0].isEmpty() ? "sample.bin" : lastFile[0]);
        String receivedHash = Files.exists(received) ? Util.sha256(received) : "(missing)";
        boolean identical = sourceHash.equals(receivedHash);
        System.out.println("    receiver said: " + lastMsg[0]);
        System.out.println("    hashes match : " + (identical ? "YES  ✓" : "NO  ✗"));

        // --- TEST 3: mini speedup across stream counts ---
        System.out.println("\n[3] Speedup across stream counts (same file, loopback):");
        for (int streams : new int[] { 1, 2, 4, 8 }) {
            done[0] = new CountDownLatch(1);
            long t0 = System.nanoTime();
            sendAndWait(source, target, streams, done, ok, lastMsg);
            double ms = (System.nanoTime() - t0) / 1_000_000.0;
            System.out.printf("    %2d stream(s): %7.1f ms%n", streams, ms);
        }

        server.stop();
        System.out.println("\nResult: " + (identical ? "PASS ✓ — file transferred and verified." : "FAIL ✗"));
        System.exit(identical ? 0 : 1);
    }

    private static void sendAndWait(Path source, PeerInfo target, int streams,
                                    CountDownLatch[] done, AtomicBoolean ok, String[] lastMsg)
            throws InterruptedException {
        SenderCore core = new SenderCore(source, CHUNK, streams, new SenderCore.ProgressListener() {
            public void onProgress(String receiverId, int sent, int total) { }
            public void onDone(String receiverId, boolean good, String message) { }
            public void onLog(String line) { }
        });
        Thread t = new Thread(() -> core.sendTo(target));
        t.start();
        boolean finished = done[0].await(30, TimeUnit.SECONDS);
        if (!finished) System.out.println("    (timed out waiting for receiver)");
        t.join(2000);
    }
}

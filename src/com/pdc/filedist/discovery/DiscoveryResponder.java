package com.pdc.filedist.discovery;

import com.pdc.filedist.common.Protocol;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;

/**
 * Runs on the RECEIVER. Sits quietly on a UDP port and waits. When a sender
 * broadcasts "who is out there?", this replies "here I am, name + port".
 *
 * <p>This is the auto-discovery half: the receiver announces itself so the
 * sender never has to type an IP address.</p>
 */
public class DiscoveryResponder implements Runnable {

    private final String myName;
    private final int myTcpPort;
    private volatile boolean running = true;
    private DatagramSocket socket;

    public DiscoveryResponder(String myName, int myTcpPort) {
        this.myName = myName;
        this.myTcpPort = myTcpPort;
    }

    @Override
    public void run() {
        try {
            socket = new DatagramSocket(Protocol.DISCOVERY_PORT);
            socket.setBroadcast(true);
            byte[] buffer = new byte[256];

            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);   // waits for a sender's broadcast

                String message = new String(
                        packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8).trim();

                if (Protocol.DISCOVER_MSG.equals(message)) {
                    String reply = Protocol.RESPONSE_PREFIX + "|" + myName + "|" + myTcpPort;
                    byte[] out = reply.getBytes(StandardCharsets.UTF_8);
                    DatagramPacket response = new DatagramPacket(
                            out, out.length, packet.getAddress(), packet.getPort());
                    socket.send(response);
                }
            }
        } catch (Exception e) {
            if (running) {
                System.err.println("Discovery responder stopped: " + e.getMessage());
            }
        }
    }

    /** Stops the responder (e.g. when the app closes). */
    public void stop() {
        running = false;
        if (socket != null) socket.close();
    }
}

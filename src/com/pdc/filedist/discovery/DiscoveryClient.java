package com.pdc.filedist.discovery;

import com.pdc.filedist.common.PeerInfo;
import com.pdc.filedist.common.Protocol;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs on the SENDER. Broadcasts "who is out there?" to the whole WiFi and
 * collects the replies for a short while, returning the list of receivers.
 */
public class DiscoveryClient {

    /**
     * Broadcasts a discovery request and listens for {@code timeoutMs}
     * milliseconds, then returns every receiver that answered.
     */
    public List<PeerInfo> discover(int timeoutMs) {
        Set<PeerInfo> found = new LinkedHashSet<>(); // keeps order, drops duplicates

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            socket.setSoTimeout(timeoutMs);

            byte[] request = Protocol.DISCOVER_MSG.getBytes(StandardCharsets.UTF_8);

            // Shout to every broadcast address we can find, plus the global one.
            for (InetAddress target : broadcastAddresses()) {
                try {
                    socket.send(new DatagramPacket(
                            request, request.length, target, Protocol.DISCOVERY_PORT));
                } catch (Exception ignored) {
                    // some interfaces refuse broadcast; skip them
                }
            }

            // Collect replies until the timeout runs out.
            long deadline = System.currentTimeMillis() + timeoutMs;
            byte[] buffer = new byte[256];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    PeerInfo peer = parse(packet);
                    if (peer != null) found.add(peer);
                } catch (java.net.SocketTimeoutException e) {
                    break; // no more replies
                }
            }
        } catch (Exception e) {
            System.err.println("Discovery failed: " + e.getMessage());
        }

        return new ArrayList<>(found);
    }

    private PeerInfo parse(DatagramPacket packet) {
        String msg = new String(
                packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8).trim();
        String[] parts = msg.split("\\|");
        if (parts.length == 3 && Protocol.RESPONSE_PREFIX.equals(parts[0])) {
            String name = parts[1];
            int port = Integer.parseInt(parts[2]);
            String ip = packet.getAddress().getHostAddress();
            return new PeerInfo(name, ip, port);
        }
        return null;
    }

    /** Every usable broadcast address, plus the catch-all 255.255.255.255. */
    private List<InetAddress> broadcastAddresses() {
        List<InetAddress> list = new ArrayList<>();
        try {
            list.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception ignored) { }

        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InterfaceAddress ia : nic.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b != null) list.add(b);
                }
            }
        } catch (Exception ignored) { }

        return list;
    }
}

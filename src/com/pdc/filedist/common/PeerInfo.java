package com.pdc.filedist.common;

import java.util.Objects;

/**
 * A receiver that the sender has found (or that was added by hand).
 * Holds just the three things the sender needs: a friendly name, the IP
 * address, and the TCP port to connect to.
 */
public class PeerInfo {

    private final String name;
    private final String ip;
    private final int port;

    public PeerInfo(String name, String ip, int port) {
        this.name = name;
        this.ip = ip;
        this.port = port;
    }

    public String getName() { return name; }
    public String getIp()   { return ip; }
    public int getPort()    { return port; }

    /** Stable id used as a map key and in the UI. */
    public String id() { return ip + ":" + port; }

    @Override
    public String toString() {
        return name + "  (" + ip + ":" + port + ")";
    }

    /** Two peers are "the same" if they share an IP and port. */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PeerInfo)) return false;
        PeerInfo other = (PeerInfo) o;
        return port == other.port && Objects.equals(ip, other.ip);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ip, port);
    }
}

package com.pdc.filedist.common;

/**
 * Shared constants for the Parallel File Distributor.
 *
 * <p>Everything both the Sender and the Receiver must agree on lives here:
 * the network ports, the little text messages used for discovery, and the
 * default sizes used when splitting a file into chunks.</p>
 */
public final class Protocol {

    private Protocol() { } // no instances

    /** UDP port the receivers listen on so the sender can auto-discover them. */
    public static final int DISCOVERY_PORT = 50505;

    /** Default TCP port a receiver listens on for the actual file chunks. */
    public static final int DEFAULT_TCP_PORT = 50506;

    /** The sender broadcasts this text; receivers recognise it and reply. */
    public static final String DISCOVER_MSG = "PDC_DISCOVER_V1";

    /** Receivers reply with:  PDC_HERE_V1|<name>|<tcpPort>  */
    public static final String RESPONSE_PREFIX = "PDC_HERE_V1";

    /** Default chunk size: 1 MB. A file is cut into pieces of this size. */
    public static final int DEFAULT_CHUNK_SIZE = 1 << 20;

    /** Default number of parallel TCP streams per receiver. */
    public static final int DEFAULT_CONNECTIONS = 4;

    // --- Connection "roles" announced as the first word on a TCP connection ---

    /** First connection of a transfer: carries the file metadata. */
    public static final String ROLE_META = "META";

    /** A data connection: carries a stream of chunks. */
    public static final String ROLE_DATA = "DATA";

    /** Receiver's answer once a META connection has set up the session. */
    public static final String ACK_OK = "OK";

    /** Marker an index of -1 ends a data stream. */
    public static final int END_OF_STREAM = -1;
}

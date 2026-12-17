package com.pdc.filedist.receiver;

import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Everything the receiver needs to remember for ONE incoming file while its
 * chunks are still arriving over several connections at once.
 *
 * <p>The {@link FileChannel} is written to by many handler threads at the same
 * time, each at a different position, which is exactly what positional writes
 * allow — no locking needed because the ranges never overlap.</p>
 */
public class Session {

    final String sessionId;
    final String fileName;
    final long fileSize;
    final int chunkSize;
    final int totalChunks;
    final String expectedSha;

    final RandomAccessFile raf;
    final FileChannel channel;
    final java.nio.file.Path outputPath;

    /** How many chunks have been written so far (updated from many threads). */
    final AtomicInteger receivedChunks = new AtomicInteger(0);

    Session(String sessionId, String fileName, long fileSize, int chunkSize,
            int totalChunks, String expectedSha,
            java.nio.file.Path outputPath, RandomAccessFile raf) {
        this.sessionId = sessionId;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.chunkSize = chunkSize;
        this.totalChunks = totalChunks;
        this.expectedSha = expectedSha;
        this.outputPath = outputPath;
        this.raf = raf;
        this.channel = raf.getChannel();
    }

    boolean isComplete() {
        return receivedChunks.get() >= totalChunks;
    }
}

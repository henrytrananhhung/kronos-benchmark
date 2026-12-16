package com.kronos.benchmark.worker.lock;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.worker.exception.RefusedException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The global lock of the worker. The operating system releases it when the process ends, and only then. A paused or
 * hanging worker still holds it, so nothing else can prove that a worker has stopped.
 *
 * <p>Never open the lock file a second time in the same process: closing that second handle would release the lock.
 */
public final class WorkerLock implements AutoCloseable {

    private final FileChannel channel;
    private final FileLock lock;

    private WorkerLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    public static WorkerLock acquire(Path stateDirectory) {
        FileChannel channel = null;
        try {
            Files.createDirectories(stateDirectory);
            channel = FileChannel.open(stateDirectory.resolve("worker.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock = channel.tryLock();
            if (lock != null) {
                return new WorkerLock(channel, lock);
            }
            channel.close();
        } catch (OverlappingFileLockException e) {
            closeQuietly(channel);
        } catch (IOException e) {
            closeQuietly(channel);
            throw new KronosException("This file system cannot provide the worker lock, so nothing was started", e);
        }
        throw new RefusedException("Another worker is running. Wait for it or stop its container; "
                + "there is no way to override its lock");
    }

    public boolean isHeld() {
        return lock.isValid();
    }

    @Override
    public void close() {
        closeQuietly(channel);
    }

    private static void closeQuietly(FileChannel channel) {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException e) {
                // The operating system releases the lock when the process ends.
            }
        }
    }
}

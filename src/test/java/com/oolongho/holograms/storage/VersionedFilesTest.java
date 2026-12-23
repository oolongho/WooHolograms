package com.oolongho.holograms.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class VersionedFilesTest {
    @TempDir Path directory;
    private final VersionedFiles files = new VersionedFiles();
    private final AtomicInteger confirmed = new AtomicInteger();

    private VersionedFiles.Write queue(String contents) {
        var write = new VersionedFiles.Write(directory.resolve("shop.yml"), contents, confirmed::incrementAndGet);
        files.enqueue(write);
        return write;
    }

    @Test void newerSnapshotSupersedesQueuedWrite() throws Exception {
        var first = queue("first");
        var last = queue("last");
        files.commit(first);
        assertFalse(Files.exists(first.path()));
        files.commit(last);
        assertEquals("last", Files.readString(last.path()));
        assertEquals(1, confirmed.get());
        assertFalse(files.changed(last.path()));
    }

    @Test void deletingCancelsPendingAndRetainsBackup() throws Exception {
        files.commit(queue("original"));
        var pending = queue("new");
        files.delete(pending.path());
        files.commit(pending);
        assertFalse(Files.exists(pending.path()));
        assertEquals("original", Files.readString(directory.resolve("shop.yml.bak")));
        assertEquals(1, confirmed.get());
        files.commit(queue("recreated"));
        assertEquals("recreated", Files.readString(pending.path()));
    }

    @Test void externalEditCannotBeOverwrittenOrDeleted() throws Exception {
        files.commit(queue("first"));
        var next = queue("local");
        Files.writeString(next.path(), "external");
        assertThrows(IOException.class, () -> files.commit(next));
        assertThrows(IOException.class, () -> files.delete(next.path()));
        assertEquals("external", Files.readString(next.path()));
        assertEquals(1, confirmed.get());
        files.observed(next.path(), "external");
        files.commit(queue("merged"));
        assertEquals("external", Files.readString(directory.resolve("shop.yml.bak")));
    }

    @Test void serializationHappensInWorkerAndOnlyForLatestRevision() {
        ArrayList<Runnable> jobs = new ArrayList<>();
        files.enqueue(new VersionedFiles.Write(directory.resolve("shop.yml"), () -> fail("obsolete"), confirmed::incrementAndGet));
        files.schedule(jobs::add, error -> fail(error));
        queue("newer");
        files.schedule(jobs::add, error -> fail(error));
        assertEquals(1, jobs.size());
        assertEquals(0, confirmed.get());
        jobs.getFirst().run();
        assertEquals(1, confirmed.get());
        assertEquals(0, files.size());
    }

    @Test void deletionSerializesWithAnInFlightEncoder() throws Exception {
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var path = directory.resolve("shop.yml");
        var first = new VersionedFiles.Write(path, () -> {
            started.countDown();
            try {
                assertTrue(release.await(5, java.util.concurrent.TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            return "initial";
        }, confirmed::incrementAndGet);
        files.enqueue(first);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var writer = pool.submit(() -> { files.commit(first); return true; });
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
            var newer = queue("obsolete");
            var deleting = pool.submit(() -> files.delete(path));
            release.countDown();
            assertTrue(writer.get());
            assertTrue(deleting.get());
            files.commit(newer);
        }
        assertFalse(Files.exists(path));
        assertEquals(1, confirmed.get());
    }

    @Test void schedulingAndEncodingFailuresDoNotMarkSaved() {
        files.enqueue(new VersionedFiles.Write(directory.resolve("shop.yml"), () -> { throw new IllegalArgumentException(); }, confirmed::incrementAndGet));
        assertThrows(IllegalStateException.class, () -> files.schedule(job -> { throw new IllegalStateException(); }, error -> fail(error)));
        var failures = new ArrayList<IOException>();
        files.schedule(Runnable::run, failures::add);
        assertEquals(1, failures.size());
        assertEquals(0, confirmed.get());
        queue("retry");
        files.schedule(Runnable::run, error -> fail(error));
        assertEquals(1, confirmed.get());
    }
}

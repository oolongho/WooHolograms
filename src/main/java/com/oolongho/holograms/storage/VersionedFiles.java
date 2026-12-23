package com.oolongho.holograms.storage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class VersionedFiles {
    public record Write(Path path, java.util.function.Supplier<String> encode, Runnable completed, Runnable failed) {
        public Write(Path path, java.util.function.Supplier<String> encode, Runnable completed) {
            this(path, encode, completed, () -> {});
        }
        public Write(Path path, String contents, Runnable completed) {
            this(path, () -> contents, completed);
        }
    }

    private final Object[] locks = java.util.stream.Stream.generate(Object::new).limit(64).toArray();
    private Object lock(Path path) { return locks[Math.floorMod(path.hashCode(), locks.length)]; }
    private final Map<Path, Write> pending = new java.util.LinkedHashMap<>();
    private final Map<Path, String> baseline = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean();

    public void observed(Path path, String contents) {
        synchronized (lock(path)) { baseline.put(path, contents); }
    }

    public boolean changed(Path path) throws IOException {
        synchronized (lock(path)) {
            return !Objects.equals(baseline.get(path), Files.exists(path) ? Files.readString(path) : null);
        }
    }

    public synchronized void enqueue(Write write) {
        pending.put(write.path(), write);
    }

    public void schedule(Consumer<Runnable> scheduler, Consumer<IOException> failure) {
        if (!running.compareAndSet(false, true)) return;
        Runnable worker = () -> {
            try {
                while (true) {
                    Write write;
                    synchronized (this) {
                        if (pending.isEmpty()) break;
                        write = pending.values().iterator().next();
                    }
                    try {
                        commit(write);
                    } catch (RuntimeException error) {
                        failure.accept(new IOException("Cannot encode " + write.path(), error));
                    } catch (IOException error) {
                        failure.accept(error);
                    }
                }
            } finally {
                running.set(false);
                synchronized (this) {
                    if (!pending.isEmpty()) schedule(scheduler, failure);
                }
            }
        };
        try {
            scheduler.accept(worker);
        } catch (RuntimeException failureToSchedule) {
            running.set(false);
            throw failureToSchedule;
        }
    }

    public void commit(Write write) throws IOException {
        Path path = write.path();
        synchronized (lock(path)) {
            synchronized (this) {
                if (!pending.remove(path, write)) return;
            }
            try {
                store(path, write.encode().get());
            } catch (IOException | RuntimeException failure) {
                write.failed().run();
                throw failure;
            }
            write.completed().run();
        }
    }

    private void store(Path path, String contents) throws IOException {
        if (changed(path)) throw new IOException("File changed on disk: " + path);
        Path temp = Files.createTempFile(path.getParent(), ".woo-", ".tmp");
        try {
            Files.writeString(temp, contents);
            if (Files.exists(path)) {
                Path backup = path.resolveSibling(path.getFileName() + ".bak");
                Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
            baseline.put(path, contents);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void forget(Path path) {
        synchronized (lock(path)) {
            synchronized (this) { pending.remove(path); }
            baseline.remove(path);
        }
    }

    public boolean delete(Path path) throws IOException {
        synchronized (lock(path)) {
            if (changed(path)) throw new IOException("File changed on disk: " + path);
            if (Files.exists(path)) {
                Files.move(path, path.resolveSibling(path.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            }
            forget(path);
            return true;
        }
    }

    public synchronized int size() {
        return pending.size();
    }
}

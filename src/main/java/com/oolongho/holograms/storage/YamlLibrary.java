package com.oolongho.holograms.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public final class YamlLibrary {
    private static final Object WRITE_LOCK = new Object();
    private final Path directory;
    private final boolean animation;

    public YamlLibrary(Path root, String kind) {
        if (!List.of("styles", "animations", "templates").contains(kind)) throw new IllegalArgumentException();
        directory = root.resolve(kind);
        animation = kind.equals("animations");
    }

    public boolean valid(String name) {
        return name != null && (animation ? name.matches("[a-zA-Z0-9_]{1,64}") : name.matches("[\\w\\p{L}-]{1,64}"));
    }

    private Path file(String name) throws IOException {
        if (!valid(name)) throw new IllegalArgumentException();
        Path result = directory.resolve(name + ".yml");
        if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(result)) throw new IOException("Symbolic link not allowed");
        return result;
    }

    public List<String> names() throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (var entries = Files.list(directory)) {
            return entries.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".yml")).map(name -> name.substring(0, name.length() - 4)).filter(this::valid).sorted().toList();
        }
    }

    public String read(String name) throws IOException {
        Path path = file(name);
        if (Files.size(path) > 2097152) throw new IOException("File too large: " + name);
        return Files.readString(path);
    }

    public void rename(String original, String previous, String name, String next) throws IOException {
        synchronized (WRITE_LOCK) {
            if (previous == null || !previous.equals(read(original))) throw new IOException("File changed: " + original);
            store(name, null, next);
            try {
                store(original, previous, null);
            } catch (IOException failure) {
                try { store(name, next, null); }
                catch (IOException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    public void store(String name, String previous, String next) throws IOException {
        synchronized (WRITE_LOCK) {
            Path path = file(name);
            Files.createDirectories(directory);
            if (next != null && next.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 2097152) throw new IOException("File too large");
            if (!Objects.equals(previous, Files.exists(path) ? read(name) : null)) throw new IOException("File changed: " + name);
            VersionedFiles writer = new VersionedFiles();
            if (previous != null) writer.observed(path, previous);
            if (next == null) {
                if (previous == null) throw new IOException("Missing file");
                writer.delete(path);
            } else {
                var write = new VersionedFiles.Write(path, next, () -> {});
                writer.enqueue(write);
                writer.commit(write);
            }
        }
    }
}

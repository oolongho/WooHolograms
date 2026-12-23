package com.oolongho.holograms.nms.versions;

import org.bukkit.Bukkit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

public class EntityIdGenerator {
    private static final IntSupplier ALLOCATE = allocator();

    private static IntSupplier allocator() {
        try {
            org.bukkit.UnsafeValues.class.getMethod("nextEntityId");
            return Bukkit.getUnsafe()::nextEntityId;
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            Bukkit.getLogger().warning("[WooHolograms] Server entity ID allocator unavailable; using high-range IDs");
            AtomicInteger standalone = new AtomicInteger(1_000_000_000);
            return standalone::getAndIncrement;
        }
    }

    public int getFreeEntityId() {
        return ALLOCATE.getAsInt();
    }
}

package com.oolongho.holograms.nms.versions;

import net.minecraft.network.syncher.EntityDataAccessor;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class NmsAccessorRegistry {

    private record Key(Class<?> holder, List<String> names) {}

    private static final ConcurrentMap<Key, Optional<EntityDataAccessor<?>>> ACCESSORS = new ConcurrentHashMap<>();

    private NmsAccessorRegistry() {}

    public static <T> EntityDataAccessor<T> staticEntityDataAccessor(Class<?> holder, String... fieldNames) {
        EntityDataAccessor<T> accessor = optionalEntityDataAccessor(holder, fieldNames);
        if (accessor == null) {
            throw new IllegalStateException("Unable to resolve NMS entity metadata accessor "
                    + holder.getName() + " " + Arrays.toString(fieldNames));
        }
        return accessor;
    }

    public static <T> EntityDataAccessor<T> optionalEntityDataAccessor(Class<?> holder, String... fieldNames) {
        if (holder == null || fieldNames == null || fieldNames.length == 0) {
            throw new IllegalArgumentException("holder and fieldNames are required");
        }
        Key key = new Key(holder, List.copyOf(Arrays.asList(fieldNames)));
        Optional<EntityDataAccessor<?>> resolved = ACCESSORS.computeIfAbsent(key,
                ignored -> Optional.ofNullable(resolve(holder, fieldNames)));
        @SuppressWarnings("unchecked")
        EntityDataAccessor<T> accessor = (EntityDataAccessor<T>) resolved.orElse(null);
        return accessor;
    }

    private static EntityDataAccessor<?> resolve(Class<?> holder, String[] fieldNames) {
        for (String fieldName : fieldNames) {
            for (Class<?> current = holder; current != null; current = current.getSuperclass()) {
                try {
                    Field field = current.getDeclaredField(fieldName);
                    if (!field.trySetAccessible()) {
                        throw new IllegalAccessException("Field is not accessible");
                    }
                    Object value = field.get(null);
                    if (value instanceof EntityDataAccessor<?> accessor) {
                        return accessor;
                    }
                    throw new IllegalStateException("Field is not an EntityDataAccessor");
                } catch (NoSuchFieldException ignored) {
                    continue;
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    throw new IllegalStateException("Unable to resolve NMS entity metadata accessor "
                            + holder.getName() + "." + fieldName, failure);
                }
            }
        }
        return null;
    }
}

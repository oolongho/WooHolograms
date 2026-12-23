package com.oolongho.holograms.nms.versions.adapter;

import java.util.Objects;

public record NmsCapabilities(
        boolean modernTeleport,
        boolean interactionDispatch,
        boolean interactionEntityIdAccessor,
        boolean attackPacket,
        boolean displayInterpolation
) {

    private static final NmsCapabilities CURRENT = detect();

    public static NmsCapabilities current() {
        return CURRENT;
    }

    public String summary() {
        return "teleport=" + (modernTeleport ? "modern" : "legacy")
                + ", interaction=" + (interactionDispatch ? "dispatch" : "codec")
                + ", id=" + (interactionEntityIdAccessor ? "accessor" : "codec")
                + ", attack=" + (attackPacket ? "separate" : "interact")
                + ", interpolation=" + displayInterpolation;
    }

    private static NmsCapabilities detect() {
        Class<?> interact = load("net.minecraft.network.protocol.game.ServerboundInteractPacket");
        Class<?> handler = load("net.minecraft.network.protocol.game.ServerboundInteractPacket$Handler");
        return new NmsCapabilities(
                load("net.minecraft.world.entity.PositionMoveRotation") != null,
                hasMethod(interact, "dispatch", handler),
                hasMethod(interact, "getEntityId") || hasMethod(interact, "entityId"),
                load("net.minecraft.network.protocol.game.ServerboundAttackPacket") != null,
                hasAnyField("net.minecraft.world.entity.Display",
                        "DATA_POS_ROT_INTERPOLATION_DURATION_ID", "DATA_INTERPOLATION_DURATION_ID")
        );
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, NmsCapabilities.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }

    private static boolean hasMethod(Class<?> type, String name, Class<?>... parameters) {
        if (type == null || Objects.requireNonNull(parameters).length > 0 && containsNull(parameters)) {
            return false;
        }
        try {
            type.getMethod(name, parameters);
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean containsNull(Class<?>[] values) {
        for (Class<?> value : values) {
            if (value == null) return true;
        }
        return false;
    }

    private static boolean hasField(String className, String fieldName) {
        Class<?> type = load(className);
        if (type == null) return false;
        try {
            type.getDeclaredField(fieldName);
            return true;
        } catch (NoSuchFieldException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean hasAnyField(String className, String... fieldNames) {
        for (String fieldName : fieldNames) {
            if (hasField(className, fieldName)) return true;
        }
        return false;
    }
}

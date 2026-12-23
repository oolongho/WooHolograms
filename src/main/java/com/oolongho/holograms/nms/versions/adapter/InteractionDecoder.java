package com.oolongho.holograms.nms.versions.adapter;

import com.oolongho.holograms.nms.versions.FriendlyByteBufWrapper;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class InteractionDecoder {
    public record Hit(int action, Float height, boolean offhand) {
        public Hit(int action, Float height) { this(action, height, false); }
    }
    private static final NmsCapabilities CAPABILITIES = NmsCapabilities.current();
    private static final MethodHandle ENTITY_ID = entityIdAccessor();
    private static volatile boolean nativeDispatch = CAPABILITIES.interactionDispatch();

    private InteractionDecoder() {}

    private static MethodHandle entityIdAccessor() {
        if (!CAPABILITIES.interactionEntityIdAccessor()) return null;
        for (String name : new String[]{"getEntityId", "entityId"}) {
            try {
                return MethodHandles.publicLookup().findVirtual(ServerboundInteractPacket.class, name, MethodType.methodType(int.class));
            } catch (ReflectiveOperationException ignored) {}
        }
        return null;
    }

    public static String capabilities() {
        return CAPABILITIES.summary();
    }

    public static int entityId(ServerboundInteractPacket packet) {
        if (ENTITY_ID != null) {
            try {
                return (int) ENTITY_ID.invokeExact(packet);
            } catch (Throwable failure) {
                throw new IllegalStateException(failure);
            }
        }
        return encode(packet).readVarInt();
    }

    private static FriendlyByteBufWrapper encode(ServerboundInteractPacket packet) {
        var buffer = FriendlyByteBufWrapper.getInstance();
        ServerboundInteractPacket.STREAM_CODEC.encode(buffer.getSerializer(), packet);
        return buffer;
    }

    public static Hit decode(ServerboundInteractPacket packet) {
        return decode(packet, false);
    }

    public static Hit decode(ServerboundInteractPacket packet, boolean allowOffhand) {
        Hit hit = decodeHand(packet);
        return hit != null && (allowOffhand || !hit.offhand()) ? hit : null;
    }

    private static Hit decodeHand(ServerboundInteractPacket packet) {
        if (nativeDispatch) {
            try {
                return Handler.read(packet);
            } catch (LinkageError unsupported) {
                nativeDispatch = false;
            }
        }
        var buffer = encode(packet);
        buffer.readVarInt();
        int action = buffer.readVarInt();
        if (action == 1) return new Hit(1, null);
        Float height = null;
        if (action == 2) {
            buffer.readFloat();
            height = buffer.readFloat();
            buffer.readFloat();
        } else if (action != 0) return null;
        int hand = buffer.readVarInt();
        return hand == 0 || hand == 1 ? new Hit(action, height, hand == 1) : null;
    }

    private static final class Handler implements ServerboundInteractPacket.Handler {
        private Hit hit;

        static Hit read(ServerboundInteractPacket packet) {
            Handler handler = new Handler();
            packet.dispatch(handler);
            return handler.hit;
        }

        @Override public void onAttack() { hit = new Hit(1, null); }
        @Override public void onInteraction(InteractionHand hand) {
            hit = new Hit(0, null, hand == InteractionHand.OFF_HAND);
        }
        @Override public void onInteraction(InteractionHand hand, Vec3 point) {
            hit = new Hit(2, (float) point.y, hand == InteractionHand.OFF_HAND);
        }
    }
}

package com.oolongho.holograms.nms.versions;

import com.mojang.datafixers.util.Pair;
import com.oolongho.holograms.nms.util.HologramPosition;
import com.oolongho.holograms.nms.versions.adapter.EntityPacketHelper;
import com.oolongho.holograms.nms.versions.adapter.EntityPacketHelperFactory;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.CraftEquipmentSlot;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 实体数据包构建器
 * 用于构建和发送实体相关的数据包
 *
 * 
 * 
 */
public class EntityPacketsBuilder {

    private static final Set<net.minecraft.world.entity.Relative> EMPTY_RELATIVES = Set.of();
    private static final EntityPacketHelper PACKET_HELPER = EntityPacketHelperFactory.getInstance();
    private static final ThreadLocal<Batch> ACTIVE_BATCH = new ThreadLocal<>();

    private final List<Packet<?>> packets;
    private it.unimi.dsi.fastutil.ints.IntArrayList removals;
    private boolean consumed;
    private boolean onlyRemovals = true;

    private void flushRemovals() {
        if (removals == null) return;
        packets.add(new ClientboundRemoveEntitiesPacket(removals.toIntArray()));
        removals = null;
    }

    private void append(Packet<?> packet) {
        onlyRemovals = false;
        flushRemovals();
        packets.add(packet);
    }

    private EntityPacketsBuilder() {
        this.packets = new ArrayList<>();
    }

    /**
     * 发送所有数据包给玩家
     *
     * @param player 目标玩家
     */
    public void sendTo(Player player) {
        Batch activeBatch = ACTIVE_BATCH.get();
        if (activeBatch != null && activeBatch.accepts(player)) {
            activeBatch.add(this);
            return;
        }
        sendPacketsTo(player, consumePackets());
    }

    private List<Packet<?>> consumePackets() {
        if (consumed) return List.of();
        consumed = true;
        flushRemovals();
        if (packets.isEmpty()) return List.of();
        return List.copyOf(packets);
    }

    private List<Packet<?>> consumePackets(it.unimi.dsi.fastutil.ints.IntArrayList mergedRemovals) {
        if (consumed) return List.of();
        if (onlyRemovals && removals != null) {
            consumed = true;
            for (int index = 0; index < removals.size(); index++) {
                mergedRemovals.add(removals.getInt(index));
            }
            removals = null;
            return List.of();
        }
        return consumePackets();
    }

    private static void sendPacketsTo(Player player, List<Packet<?>> packets) {
        if (player == null || packets.isEmpty()) return;
        if (com.oolongho.holograms.util.SchedulerUtil.isFolia() && !org.bukkit.Bukkit.isOwnedByCurrentRegion(player)) {
            com.oolongho.holograms.util.SchedulerUtil.onPlayer(player, () -> sendNow(player, packets));
            return;
        }
        sendNow(player, packets);
    }

    private static void sendNow(Player player, List<Packet<?>> packets) {
        var connection = ((CraftPlayer) player).getHandle().connection;
        if (connection == null) return;
        com.oolongho.holograms.util.Profiler.getInstance().count("nms.packets", packets.size());
        for (Packet<?> packet : packets) connection.send(packet);
    }

    /**
     * 生成实体
     *
     * @param entityId 实体 ID
     * @param type     实体类型
     * @param position 位置
     * @return this
     */
    public EntityPacketsBuilder withSpawnEntity(int entityId, EntityType type, HologramPosition position) {
        Packet<?> packet = PACKET_HELPER.createSpawnPacket(
                entityId,
                UUID.randomUUID(),
                position.getX(),
                position.getY(),
                position.getZ(),
                position.getPitch(),
                position.getYaw(),
                EntityTypeRegistry.findEntityTypes(type),
                type == EntityType.ITEM ? 1 : 0,
                Vec3.ZERO,
                position.getYaw()
        );

        append(packet);
        return this;
    }

    /**
     * 生成实体（带自定义朝向）
     *
     * @param entityId 实体 ID
     * @param type     实体类型
     * @param position 位置
     * @param yaw      偏航角
     * @param pitch    俯仰角
     * @return this
     */
    public EntityPacketsBuilder withSpawnEntity(int entityId, EntityType type, HologramPosition position, float yaw, float pitch) {
        Packet<?> packet = PACKET_HELPER.createSpawnPacket(
                entityId,
                UUID.randomUUID(),
                position.getX(),
                position.getY(),
                position.getZ(),
                pitch,
                yaw,
                EntityTypeRegistry.findEntityTypes(type),
                type == EntityType.ITEM ? 1 : 0,
                Vec3.ZERO,
                yaw
        );

        append(packet);
        return this;
    }

    /**
     * 设置实体元数据
     *
     * @param entityId 实体 ID
     * @param items    元数据项列表
     * @return this
     */
    public EntityPacketsBuilder withEntityMetadata(int entityId, List<SynchedEntityData.DataItem<?>> items) {
        List<SynchedEntityData.DataValue<?>> cs = new ArrayList<>(items.size());
        for (SynchedEntityData.DataItem<?> item : items) {
            cs.add(item.value());
        }

        ClientboundSetEntityDataPacket packet = new ClientboundSetEntityDataPacket(entityId, cs);
        append(packet);
        return this;
    }

    /**
     * 设置头盔
     *
     * @param entityId  实体 ID
     * @param itemStack 物品
     * @return this
     */
    public EntityPacketsBuilder withHelmet(int entityId, ItemStack itemStack) {
        Pair<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.ItemStack> equipmentPair = new Pair<>(
                CraftEquipmentSlot.getNMS(EquipmentSlot.HEAD),
                itemStackToNms(itemStack)
        );
        ClientboundSetEquipmentPacket packet = new ClientboundSetEquipmentPacket(
                entityId,
                Collections.singletonList(equipmentPair)
        );
        append(packet);
        return this;
    }

    /**
     * 传送实体
     *
     * @param entityId 实体 ID
     * @param position 位置
     * @return this
     */
    public EntityPacketsBuilder withTeleportEntity(int entityId, HologramPosition position) {
        Packet<?> packet = PACKET_HELPER.createTeleportPacket(
                entityId,
                position.getX(),
                position.getY(),
                position.getZ(),
                position.getYaw(),
                position.getPitch(),
                EMPTY_RELATIVES,
                false
        );
        append(packet);
        return this;
    }

    /**
     * 设置乘客
     *
     * @param entityId  载具实体 ID
     * @param passenger 乘客实体 ID
     * @return this
     */
    public EntityPacketsBuilder withPassenger(int entityId, int passenger) {
        return updatePassenger(entityId, passenger);
    }

    /**
     * 移除乘客
     *
     * @param entityId 载具实体 ID
     * @return this
     */
    public EntityPacketsBuilder withRemovePassenger(int entityId) {
        return updatePassenger(entityId, new int[0]);
    }

    private EntityPacketsBuilder updatePassenger(int entityId, int... passengers) {
        FriendlyByteBufWrapper buf = FriendlyByteBufWrapper.getInstance();
        buf.writeVarInt(entityId);
        buf.writeIntArray(passengers);
        ClientboundSetPassengersPacket packet = ClientboundSetPassengersPacket.STREAM_CODEC.decode(buf.getSerializer());
        append(packet);
        return this;
    }

    /**
     * 移除实体
     *
     * @param entityId 实体 ID
     * @return this
     */
    public EntityPacketsBuilder withRemoveEntity(int entityId) {
        if (removals == null) removals = new it.unimi.dsi.fastutil.ints.IntArrayList();
        removals.add(entityId);
        return this;
    }


    private net.minecraft.world.item.ItemStack itemStackToNms(ItemStack itemStack) {
        return CraftItemStack.asNMSCopy(itemStack);
    }

    /**
     * 创建一个新的构建器
     *
     * @return 新的构建器实例
     */
    public static EntityPacketsBuilder create() {
        return new EntityPacketsBuilder();
    }

    public static Batch batch(Player player) {
        return new Batch(player);
    }

    public static final class Batch {
        private final Player player;
        private final List<EntityPacketsBuilder> builders = new ArrayList<>();
        private final it.unimi.dsi.fastutil.ints.IntArrayList removals = new it.unimi.dsi.fastutil.ints.IntArrayList();
        private boolean sent;

        private Batch(Player player) {
            this.player = player;
        }

        public Batch add(EntityPacketsBuilder builder) {
            if (!sent && builder != null) builders.add(builder);
            return this;
        }

        public Batch withRemoveEntity(int entityId) {
            if (!sent) removals.add(entityId);
            return this;
        }

        public void run(Runnable task) {
            if (task == null || sent) return;
            Batch previous = ACTIVE_BATCH.get();
            ACTIVE_BATCH.set(this);
            try {
                task.run();
            } finally {
                if (previous == null) ACTIVE_BATCH.remove();
                else ACTIVE_BATCH.set(previous);
            }
        }

        private boolean accepts(Player candidate) {
            return candidate != null && player != null
                    && candidate.getUniqueId().equals(player.getUniqueId());
        }

        private void mergeInto(Batch target) {
            if (sent || target == this) return;
            target.builders.addAll(builders);
            for (int index = 0; index < removals.size(); index++) {
                target.removals.add(removals.getInt(index));
            }
            sent = true;
        }

        public void send() {
            if (sent) return;
            Batch activeBatch = ACTIVE_BATCH.get();
            if (activeBatch != null && activeBatch != this && activeBatch.accepts(player)) {
                mergeInto(activeBatch);
                return;
            }
            sent = true;
            List<Packet<?>> combined = new ArrayList<>();
            it.unimi.dsi.fastutil.ints.IntArrayList mergedRemovals = new it.unimi.dsi.fastutil.ints.IntArrayList();
            for (EntityPacketsBuilder builder : builders) {
                combined.addAll(builder.consumePackets(mergedRemovals));
            }
            for (int index = 0; index < removals.size(); index++) {
                mergedRemovals.add(removals.getInt(index));
            }
            if (!mergedRemovals.isEmpty()) {
                combined.add(new ClientboundRemoveEntitiesPacket(mergedRemovals.toIntArray()));
            }
            sendPacketsTo(player, combined.isEmpty() ? List.of() : List.copyOf(combined));
        }
    }
}

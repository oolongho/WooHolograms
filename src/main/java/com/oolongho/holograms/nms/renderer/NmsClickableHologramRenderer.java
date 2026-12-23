package com.oolongho.holograms.nms.renderer;

import com.oolongho.holograms.nms.NmsHologramRenderer;
import com.oolongho.holograms.nms.util.HologramPosition;
import com.oolongho.holograms.nms.versions.EntityMetadataBuilder;
import com.oolongho.holograms.nms.versions.EntityPacketsBuilder;
import org.bukkit.entity.EntityType;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

/**
 * 可点击全息图渲染器
 * 用于全息图中的点击检测
 *
 * 
 * 
 */
public interface NmsClickableHologramRenderer extends NmsHologramRenderer {

    /**
     * 生成可点击实体（带自定义尺寸，用于 Interaction 实体）
     *
     * @param player   为其生成实体的玩家
     * @param position 生成实体的位置
     * @param width    实体宽度
     * @param height   实体高度
     */
    void display(Player player, HologramPosition position, float width, float height);

    /**
     * 生成可点击实体（使用默认尺寸 1.0 x 1.0）
     * 保留为 default 方法以保持向后兼容
     *
     * @param player   为其生成实体的玩家
     * @param position 生成实体的位置
     */
    default void display(Player player, HologramPosition position) {
        display(player, position, 1.0f, 1.0f);
    }

    default void display(EntityPacketsBuilder.Batch batch, HologramPosition position, float width, float height) {
        batch.add(EntityPacketsBuilder.create()
                .withSpawnEntity(getEntityId(), EntityType.INTERACTION, position)
                .withEntityMetadata(getEntityId(), EntityMetadataBuilder.create()
                        .withInvisible()
                        .withNoGravity()
                        .withSilent()
                        .withInteractionWidth(width)
                        .withInteractionHeight(height)
                        .withInteractionResponse(false)
                        .toWatchableObjects()));
    }

    /**
     * 移动可点击实体
     *
     * @param player   为其移动实体的玩家
     * @param position 移动到的位置
     */
    void move(Player player, HologramPosition position);

    default void move(EntityPacketsBuilder.Batch batch, HologramPosition position) {
        batch.add(EntityPacketsBuilder.create().withTeleportEntity(getEntityId(), position));
    }

    /**
     * 隐藏可点击实体
     *
     * @param player 为其隐藏实体的玩家
     */
    void hide(Player player);

    default void hide(EntityPacketsBuilder.Batch batch) {
        batch.withRemoveEntity(getEntityId());
    }

    /**
     * 获取可点击实体的 ID
     *
     * @return 可点击实体的 ID
     */
    int getEntityId();
    
    /**
     * 获取实体 ID 列表（默认实现）
     * 
     * @return 实体 ID 列表
     */
    @Override
    default List<Integer> getEntityIds() {
        return Collections.singletonList(getEntityId());
    }
    
    /**
     * 渲染全息图行给指定玩家（默认实现）
     */
    @Override
    default void render(Player player, Location location, com.oolongho.holograms.hologram.HologramLine line) {
        // 可点击渲染器不需要渲染内容
    }
    
    /**
     * 渲染全息图行给多个玩家（默认实现）
     */
    @Override
    default void render(java.util.Collection<Player> players, Location location, com.oolongho.holograms.hologram.HologramLine line) {
        // 可点击渲染器不需要渲染内容
    }
    
    /**
     * 更新全息图行的文本（默认实现）
     */
    @Override
    default void updateText(Player player, com.oolongho.holograms.hologram.HologramLine line) {
        // 可点击渲染器不需要更新文本
    }
    
    /**
     * 更新全息图行的文本给多个玩家（默认实现）
     */
    @Override
    default void updateText(java.util.Collection<Player> players, com.oolongho.holograms.hologram.HologramLine line) {
        // 可点击渲染器不需要更新文本
    }
    
    /**
     * 销毁全息图行（对指定玩家）
     */
    @Override
    default void destroy(Player player) {
        hide(player);
    }

    default void destroy(EntityPacketsBuilder.Batch batch) {
        hide(batch);
    }
    
    /**
     * 销毁全息图行（对多个玩家）
     */
    @Override
    default void destroy(java.util.Collection<Player> players) {
        for (Player player : players) {
            hide(player);
        }
    }
    
    /**
     * 传送全息图行到新位置（默认实现）
     */
    @Override
    default void teleport(Player player, Location location) {
        move(player, HologramPosition.fromLocation(location));
    }
    
    /**
     * 传送全息图行到新位置（对多个玩家）
     */
    @Override
    default void teleport(java.util.Collection<Player> players, Location location) {
        HologramPosition position = HologramPosition.fromLocation(location);
        for (Player player : players) {
            move(player, position);
        }
    }
    
    /**
     * 检查渲染器是否已销毁（默认实现）
     */
    @Override
    default boolean isDestroyed() {
        return false;
    }
}

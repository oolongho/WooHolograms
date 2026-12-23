package com.oolongho.holograms.listener;
import com.oolongho.holograms.api.hologram.EnumFlag;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.api.action.ClickType;
import com.oolongho.holograms.api.event.HologramActionExecuteEvent;
import com.oolongho.holograms.api.event.HologramClickEvent;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramLine;
import com.oolongho.holograms.hologram.HologramPage;
import com.oolongho.holograms.nms.versions.adapter.InteractionDecoder;
import com.oolongho.holograms.nms.versions.adapter.NmsCapabilities;
import com.oolongho.holograms.util.SchedulerUtil;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据包监听器
 * 监听玩家交互数据包以检测全息图点击
 * 使用直接 NMS 引用实现
 */
public class PacketListener {

    private static final String HANDLER_NAME = "wooholograms_packet";
    /** 26.1+ 将 ATTACK 动作从 ServerboundInteractPacket 拆分为的独立攻击包类名 */
    private static final String ATTACK_PACKET_CLASS = "net.minecraft.network.protocol.game.ServerboundAttackPacket";

    private final WooHolograms plugin;
    private final Map<java.util.UUID, Channel> playerChannels;

    /** 26.1+ 的攻击包类（运行时反射解析；1.21.x 上不存在则为 null，左键走 InteractPacket 旧路径） */
    private final Class<?> attackPacketClass;
    /** 攻击包的 entityId() 访问器（record 访问器） */
    private final java.lang.reflect.Method attackEntityIdAccessor;

    public PacketListener(WooHolograms plugin) {
        this.plugin = plugin;
        this.playerChannels = new ConcurrentHashMap<>();
        plugin.getLogger().info("NMS capabilities: " + NmsCapabilities.current().summary());

        Class<?> cls = null;
        java.lang.reflect.Method accessor = null;
        if (NmsCapabilities.current().attackPacket()) {
            try {
            cls = Class.forName(ATTACK_PACKET_CLASS, false, PacketListener.class.getClassLoader());
            try {
                accessor = cls.getMethod("entityId");
            } catch (NoSuchMethodException ignored) {
                accessor = cls.getMethod("getEntityId");
            }
        } catch (ClassNotFoundException ignored) {
            // 1.21.x：ATTACK 仍在 ServerboundInteractPacket 中（actionOrdinal=1），无需本分支
        } catch (LinkageError unavailable) {
            plugin.getLogger().warning("ServerboundAttackPacket could not be linked; using interact packet fallback");
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning(() -> "解析 ServerboundAttackPacket 失败: " + e.getMessage());
            }
        }
        this.attackPacketClass = cls;
        this.attackEntityIdAccessor = accessor;
    }

    /**
     * 注册监听器，为所有在线玩家注入数据包处理器
     */
    public void register() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            inject(player);
        }
    }

    /**
     * 注销监听器，移除所有玩家的数据包处理器
     */
    public void unregister() {
        for (Player player : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            uninject(player);
        }
        playerChannels.clear();
    }

    /**
     * 为玩家注入数据包处理器
     *
     * @param player 玩家
     */
    public void inject(Player player) {
        Channel channel = getChannel(player);
        if (channel == null) {
            return;
        }

        ChannelDuplexHandler handler = new ChannelDuplexHandler() {
            @Override
            public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                if (msg instanceof ServerboundInteractPacket packet) {
                    if (handleInteractPacket(player, packet)) {
                        return; // 取消数据包
                    }
                } else if (attackPacketClass != null && attackPacketClass.isInstance(msg)) {
                    // 26.1+：左键攻击为独立数据包，原生左键路由
                    handleAttackPacket(player, msg);
                }
                super.channelRead(ctx, msg);
            }
        };

        // 在 Netty EventLoop 中执行管道操作和 map 记录，确保线程安全
        if (channel.eventLoop().inEventLoop()) {
            injectHandler(player, channel, handler);
        } else {
            channel.eventLoop().execute(() -> injectHandler(player, channel, handler));
        }
    }

    /**
     * 在管道中注入处理器，成功后记录到 playerChannels
     * 幂等：若处理器已存在则直接返回，不修改 playerChannels
     */
    private void injectHandler(Player player, Channel channel, ChannelDuplexHandler handler) {
        try {
            if (channel.pipeline().get(HANDLER_NAME) != null) {
                return;
            }
            channel.pipeline().addBefore("packet_handler", HANDLER_NAME, handler);
            playerChannels.putIfAbsent(player.getUniqueId(), channel);
        } catch (Exception e) {
            if (plugin.getConfigManager().isDebug()) {
                plugin.getLogger().warning(() -> "注入数据包处理器失败: " + e.getMessage());
            }
        }
    }

    /**
     * 为玩家移除数据包处理器
     * 在 EventLoop 中执行 map 移除和 handler 移除，避免与 inject 竞态
     *
     * @param player 玩家
     */
    public void uninject(Player player) {
        Channel channel = playerChannels.get(player.getUniqueId());
        if (channel == null) {
            return;
        }

        if (channel.eventLoop().inEventLoop()) {
            playerChannels.remove(player.getUniqueId(), channel);
            removeHandler(channel);
        } else {
            channel.eventLoop().execute(() -> {
                playerChannels.remove(player.getUniqueId(), channel);
                removeHandler(channel);
            });
        }
    }

    /**
     * 从管道中移除处理器
     */
    private void removeHandler(Channel channel) {
        try {
            if (channel.pipeline().get(HANDLER_NAME) != null) {
                channel.pipeline().remove(HANDLER_NAME);
            }
        } catch (RuntimeException e) {
            if (plugin.getConfigManager().isDebug()) {
                plugin.getLogger().warning(() -> "移除数据包处理器失败: " + e.getMessage());
            }
        }
    }

    /**
     * 获取玩家的 Netty Channel
     * 通过 CraftPlayer -> ServerPlayer -> ServerGamePacketListenerImpl -> Connection -> Channel 链路获取
     */
    private Channel getChannel(Player player) {
        try {
            CraftPlayer craftPlayer = (CraftPlayer) player;
            ServerGamePacketListenerImpl connection = craftPlayer.getHandle().connection;
            if (connection == null) {
                return null;
            }
            // ServerCommonPacketListenerImpl 持有 Connection 字段
            Connection nmConnection = ((ServerCommonPacketListenerImpl) connection).connection;
            return nmConnection.channel;
        } catch (Exception e) {
            if (plugin.getConfigManager().isDebug()) {
                plugin.getLogger().warning(() -> "获取 Channel 失败: " + e.getMessage());
            }
            return null;
        }
    }

    /**
     * 处理实体交互数据包
     * 使用 STREAM_CODEC 解码数据包获取实体 ID、动作类型和交互坐标
     * 仅在 Netty 线程提取数据，所有 Bukkit API 调用调度到主线程
     *
     * 数据包格式:
     *   VarInt entityId
     *   VarInt actionOrdinal (0=INTERACT, 1=ATTACK, 2=INTERACT_AT)
     *   [Float targetX, Float targetY, Float targetZ] — 仅 INTERACT_AT
     *   [VarInt hand] — 仅 INTERACT 和 INTERACT_AT
     *   Boolean sneaking
     *
     * @param player 玩家
     * @param packet 交互数据包
     * @return 是否取消数据包
     */
    private boolean handleInteractPacket(Player player, ServerboundInteractPacket packet) {
        try {
            if (!plugin.getConfigManager().isInteractionEnabled()) return false;
            int entityId = InteractionDecoder.entityId(packet);
            var target = plugin.getHologramManager().target(entityId);
            if (target == null) return false;
            var hit = InteractionDecoder.decode(packet, target.page().getParent().interaction().flag("offhand", false));
            if (hit == null || hit.height() != null && !Float.isFinite(hit.height())) return false;
            SchedulerUtil.runTask(player, () -> {
                if (target != plugin.getHologramManager().target(entityId)) return;
                handleClick(player, entityId, mapActionToClickType(player, hit.action()), hit.height());
            });
            return false;
        } catch (Exception e) {
            if (plugin.getConfigManager().isDebug()) {
                plugin.getLogger().warning(() -> "处理交互数据包时出错: " + e.getMessage());
            }
            return false;
        }
    }

    /**
     * 将 NMS 动作序号映射为 ClickType
     * 参考: https://minecraft.wiki/w/Java_Edition_protocol#Interact
     *
     * @param player        玩家（用于判断是否潜行）
     * @param actionOrdinal 动作序号 (0=INTERACT, 1=ATTACK, 2=INTERACT_AT)
     * @return 点击类型
     */
    private ClickType mapActionToClickType(Player player, int actionOrdinal) {
        return switch (actionOrdinal) {
            case 1 -> player.isSneaking() ? ClickType.SHIFT_LEFT : ClickType.LEFT;
            case 0, 2 -> player.isSneaking() ? ClickType.SHIFT_RIGHT : ClickType.RIGHT;
            default -> ClickType.RIGHT;
        };
    }

    /**
     * 处理攻击数据包（26.1+ 原生左键路由）
     *
     * 26.1 起 Minecraft 将 ATTACK 动作从 ServerboundInteractPacket 拆分为独立的
     * ServerboundAttackPacket（record，仅含 entityId）。客户端对 Interaction
     * 实体（含数据包虚拟实体）的左键即发此包。1.21.x 运行时无此类，
     * 左键仍由 {@link #handleInteractPacket} 的 actionOrdinal=1 旧路径处理。
     *
     * 包内不含点击坐标，hitY 由 handleClick 内的射线回退计算；
     * 潜行状态在主线程处理时实时读取（与旧路径 mapActionToClickType 一致）。
     *
     * @param player 玩家
     * @param packet ServerboundAttackPacket 实例（运行时类型，编译期不可见）
     */
    private void handleAttackPacket(Player player, Object packet) {
        try {
            int entityId = (int) attackEntityIdAccessor.invoke(packet);
            if (entityId < 0) {
                return;
            }

            var target = plugin.getHologramManager().target(entityId);
            if (target == null || !plugin.getConfigManager().isInteractionEnabled()) return;
            final int finalEntityId = entityId;
            plugin.debug(() -> String.format(
                    "[Debug.click] packet-received(attack), player=%s, entityId=%d",
                    player.getName(), finalEntityId));

            SchedulerUtil.runTask(player, () -> {
                if (target != plugin.getHologramManager().target(entityId)) return;
                ClickType clickType = mapActionToClickType(player, 1);
                handleClick(player, finalEntityId, clickType, null);
            });
        } catch (Exception e) {
            if (plugin.getConfigManager().isDebug()) {
                plugin.getLogger().warning(() -> "处理攻击数据包时出错: " + e.getMessage());
            }
        }
    }

    /**
     * 处理全息图点击
     * 在主线程执行
     *
     * @param player    玩家
     * @param entityId  实体 ID
     * @param clickType 点击类型
     * @param hitY      点击位置相对于实体原点的 Y 坐标（仅 INTERACT_AT 时有值）
     */
    public boolean handleClick(Player player, int entityId, ClickType clickType, Float hitY) {
        if (!player.isOnline()) {
            return false;
        }

        // interaction.enabled = false 时全局禁用点击交互
        if (!plugin.getConfigManager().isInteractionEnabled()) {
            return false;
        }

        Hologram hologram = findHologramByEntityId(player, entityId);
        if (hologram == null) {
            // 点击路由：hologram 未找到
            plugin.debug(() -> String.format(
                    "[Debug.click] hologram-not-found, player=%s, entityId=%d, clickType=%s",
                    player.getName(), entityId, clickType));
            return false;
        }

        // 检查是否禁用动作
        if (hologram.hasFlag(com.oolongho.holograms.api.hologram.EnumFlag.DISABLE_ACTIONS)) {
            return false;
        }

        var target = plugin.getHologramManager().target(entityId);
        HologramPage page = hologram.getPage(player);
        if (target == null || page == null || !page.isClickable() || page != target.page() || !page.available(player) || !hologram.allowed(player)
                || page.hasFlag(com.oolongho.holograms.api.hologram.EnumFlag.DISABLE_ACTIONS)) return false;
        if (target.line() == null && !page.getPageTextRenderer().shown(player, entityId)) return false;
        if (hitY == null && target.line() == null) hitY = page.calculateHitYFromRay(player, entityId);
        HologramLine line = target.line() != null ? target.line() : page.getLineByEntityId(entityId, hitY);
        if (line == null || target.line() != null && !line.isVisible(player) || !line.isEnabled() || !line.canShow(player)
                || line.hasFlag(com.oolongho.holograms.api.hologram.EnumFlag.DISABLE_ACTIONS)) return false;
        org.bukkit.Location origin = line.getLocation();
        var settings = hologram.interaction();
        if (!settings.flag("attack", true) && (clickType == ClickType.LEFT || clickType == ClickType.SHIFT_LEFT)) return false;
        var policy = settings.policy(plugin.getConfigManager().getClickPolicy());
        if (origin == null || player.getWorld() != origin.getWorld()
                || player.getEyeLocation().distanceSquared(origin) > policy.reach() * policy.reach()) return false;
        if (!settings.flag("through", true)) {
            var eye = player.getEyeLocation();
            var direction = origin.toVector().subtract(eye.toVector());
            double distance = direction.length();
            if (SchedulerUtil.isFolia() && !Bukkit.isOwnedByCurrentRegion(eye, (int) Math.ceil(distance / 16))) return false;
            if (distance > 0.01 && player.getWorld().rayTraceBlocks(eye, direction.normalize(), distance - 0.01,
                    org.bukkit.FluidCollisionMode.NEVER, true) != null) return false;
        }
        String key = policy.key(hologram.getName(), page.getIndex(), page.getLines().indexOf(line), clickType);
        if (plugin.getHologramManager().checkAndSetCooldown(player, key, settings.cooldown(plugin.getConfigManager().getClickCooldownTicks()) * 50L)) return false;
        HologramClickEvent event = new HologramClickEvent(hologram, page, line, player, clickType, entityId);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return false;
        HologramActionExecuteEvent actionEvent = new HologramActionExecuteEvent(player, hologram, page, line, clickType);
        Bukkit.getPluginManager().callEvent(actionEvent);
        if (actionEvent.isCancelled() || target != plugin.getHologramManager().target(entityId)
                || hologram.getPage(player) != page || !hologram.allowed(player) || !page.available(player) || !line.canShow(player)) return false;
        boolean route = settings.flag("line-routing", true);
        boolean match = route && (!line.getActions(clickType).isEmpty() || !line.getActions(ClickType.ANY).isEmpty());
        if (match) line.executeActions(player, clickType);
        if (policy.executePage(route && line.hasActions(), match) && hologram.getPage(player) == page && hologram.allowed(player)) {
            page.executeActions(player, clickType);
        }
        return true;
    }

    private Hologram findHologramByEntityId(Player player, int entityId) {
        Hologram hologram = plugin.getHologramManager().getHologramByEntityId(entityId);
        if (hologram != null && hologram.isEnabled() && hologram.isVisible(player)) {
            return hologram;
        }
        return null;
    }
}

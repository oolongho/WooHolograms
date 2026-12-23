package com.oolongho.holograms.hologram;
import com.oolongho.holograms.api.action.ClickType;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.api.event.HologramCreateEvent;
import com.oolongho.holograms.api.event.HologramDeleteEvent;
import com.oolongho.holograms.api.event.HologramsLoadedEvent;
import com.oolongho.holograms.storage.HologramStorage;
import com.oolongho.holograms.storage.EditHistory;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import com.oolongho.holograms.util.SchedulerUtil;
import com.oolongho.holograms.util.SchedulerUtil.TaskHandle;

import java.util.*;
import com.oolongho.holograms.visibility.SpatialIndex;
import com.oolongho.holograms.visibility.ViewerSession;
import com.oolongho.holograms.storage.YamlHologramStorage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 全息图管理器
 * 负责全息图的创建、删除、存储和更新
 * 参考 DecentHolograms 的 HologramManager 实现
 * 
 */
public class HologramManager implements com.oolongho.holograms.api.hologram.HologramRegistry {

    private final SpatialIndex<Hologram> index = new SpatialIndex<>();
    private final Map<UUID, ViewerSession> sessions = new ConcurrentHashMap<>();
    private volatile ViewerSession.Settings settings;
    private long ticks;

    public void reindex(Hologram hologram) {
        if (holograms.get(hologram.getName()) != hologram) return;
        Location origin = hologram.getLocation();
        if (origin == null || origin.getWorld() == null || !hologram.isEnabled()) index.remove(hologram);
        else index.put(hologram, origin.getWorld().getName(), origin.getX(), origin.getZ(), hologram.getDisplayRange());
    }

    public void track(Player player, Hologram hologram, boolean shown) {
        if (shown) sessions.computeIfAbsent(player.getUniqueId(), ignored -> new ViewerSession()).track(hologram, true);
        else {
            ViewerSession session = sessions.get(player.getUniqueId());
            if (session != null) session.track(hologram, false);
        }
    }

    public void resetTimers(Hologram hologram) {
        for (UUID viewer : hologram.getViewers()) {
            ViewerSession session = sessions.get(viewer);
            if (session != null) session.track(hologram, true);
        }
    }

    public long entityCount(Hologram hologram) {
        return entityIdIndex.values().stream().filter(entry -> entry.page().getParent() == hologram).count();
    }

    public int entityCount() { return entityIdIndex.size(); }

    public int sessions() {
        return sessions.size();
    }

    public void deleteIfCurrent(Hologram hologram) {
        deleteIfCurrent(hologram, -1);
    }
    private static final int MAX_NAME_LENGTH = 50;

    private final WooHolograms plugin;
    private final HologramStorage storage;
    private final EditHistory history;

    public EditHistory history() { return history; }

    private final Map<String, Hologram> holograms;

    private final Map<String, List<Hologram>> hologramsByWorld;

    public record Target(HologramPage page, HologramLine line) {}
    private final Map<Integer, Target> entityIdIndex;

    private final Map<UUID, Map<String, Long>> clickCooldowns = new ConcurrentHashMap<>();

    // 更新任务
    private TaskHandle updateTaskHandle;
    private TaskHandle flushTaskHandle;

    /*
     * 构造函数
     */

    /**
     * 创建全息图管理器
     * 
     * @param plugin 插件实例
     * @param storage 存储器
     */
    public HologramManager(WooHolograms plugin, HologramStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
        this.history = new EditHistory(this);
        this.holograms = new ConcurrentHashMap<>();
        this.hologramsByWorld = new ConcurrentHashMap<>();
        this.entityIdIndex = new ConcurrentHashMap<>();
    }

    /*
     * 创建方法
     */

    /**
     * 创建全息图
     * 
     * @param name 名称
     * @param location 位置
     * @return 创建的全息图，如果名称已存在则返回 null
     */
    public Hologram createHologram(String name, Location location) {
        return createHologram(name, location, true);
    }

    /**
     * 创建全息图
     * 
     * @param name 名称
     * @param location 位置
     * @param saveToFile 是否保存到文件
     * @return 创建的全息图，如果名称已存在则返回 null
     */
    /**
     * 创建流式构建器（HologramRegistry API）
     */
    @Override
    public com.oolongho.holograms.api.hologram.HologramBuilder builder(String name, Location location) {
        return new com.oolongho.holograms.api.hologram.HologramBuilder(this, name, location);
    }

    public Hologram createHologram(String name, Location location, boolean saveToFile) {
        if (!isValidName(name) || exists(name) || saveToFile && storage.exists(name)) {
            return null;
        }

        if (location == null || location.getWorld() == null) {
            return null;
        }

        int maxPerWorld = plugin.getConfigManager().getMaxHologramsPerWorld();
        if (maxPerWorld > 0) {
            int currentCount = getHologramsInWorld(location.getWorld().getName()).size();
            if (currentCount >= maxPerWorld) {
                return null;
            }
        }

        Hologram hologram = new Hologram(name, location, saveToFile);
        hologram.setStorage(storage);

        // 触发事件
        HologramCreateEvent event = new HologramCreateEvent(hologram);
        Bukkit.getPluginManager().callEvent(event);

        if (event.isCancelled() || holograms.putIfAbsent(name, hologram) != null) {
            hologram.destroy();
            return null;
        }

        addToWorldCache(hologram);
        hologram.save();
        showToNearby(hologram);

        return hologram;
    }

    public boolean importHologram(Hologram candidate) {
        String id = candidate.getName();
        Location location = candidate.getLocation();
        int maximum = plugin.getConfigManager().getMaxHologramsPerWorld();
        if (location == null || location.getWorld() == null || !isValidName(id) || exists(id) || storage.exists(id)
                || maximum > 0 && getHologramsInWorld(location.getWorld().getName()).size() >= maximum) return false;
        HologramCreateEvent event = new HologramCreateEvent(candidate);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled() || holograms.putIfAbsent(id, candidate) != null) return false;
        candidate.save();
        if (!storage.save(candidate)) {
            holograms.remove(id, candidate);
            return false;
        }
        addToWorldCache(candidate);
        return true;
    }

    public Hologram cloneHologram(String sourceName, String targetName, Location location, boolean temp) {
        return cloneHologram(holograms.get(sourceName), targetName, location, temp, null);
    }

    public Hologram preview(Hologram source, Player viewer, Location location) {
        Hologram preview = cloneHologram(source, "preview_" + UUID.randomUUID(), location, true, viewer);
        if (preview != null) scheduleDeletion(preview, 200);
        return preview;
    }

    private Hologram cloneHologram(Hologram source, String targetName, Location location, boolean temp, Player viewer) {
        if (source == null) {
            return null;
        }

        if (location == null) {
            location = source.getLocation();
        }

        if (!isValidName(targetName) || location == null || location.getWorld() == null || exists(targetName) || !temp && storage.exists(targetName)
                || plugin.getConfigManager().getMaxHologramsPerWorld() > 0
                && getHologramsInWorld(location.getWorld().getName()).size() >= plugin.getConfigManager().getMaxHologramsPerWorld()) return null;
        Hologram cloned = source.clone(targetName, location, temp);
        if (viewer != null) {
            cloned.setDefaultVisibleState(false);
            cloned.addFlags(com.oolongho.holograms.api.hologram.EnumFlag.DISABLE_ACTIONS);
            cloned.setShowPlayer(viewer);
        }
        cloned.setStorage(storage);

        HologramCreateEvent event = new HologramCreateEvent(cloned);
        Bukkit.getPluginManager().callEvent(event);

        if (event.isCancelled() || holograms.putIfAbsent(targetName, cloned) != null) {
            cloned.destroy();
            return null;
        }

        cloned.save();
        addToWorldCache(cloned);
        showToNearby(cloned);

        return cloned;
    }
    
    /**
     * 验证全息图名称是否合法
     * 
     * @param name 名称
     * @return 是否合法
     */
    public boolean isValidName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        
        if (name.length() > MAX_NAME_LENGTH) {
            return false;
        }
        
        if (name.contains(" ") || name.contains("\n") || name.contains("\t")) {
            return false;
        }
        
        for (char c : name.toCharArray()) {
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-') {
                return false;
            }
        }
        
        return true;
    }

    /*
     * 获取方法
     */

    /**
     * 获取全息图
     * 
     * @param name 名称
     * @return 全息图，如果不存在返回 null
     */
    public Hologram getHologram(String name) {
        return holograms.get(name);
    }

    /**
     * 获取所有全息图
     *
     * @return 全息图集合
     */
    public Collection<Hologram> getHolograms() {
        return Collections.unmodifiableCollection(holograms.values());
    }

    /**
     * 获取所有全息图（HologramRegistry API 桥接方法，等价于 {@link #getHolograms()}）
     *
     * @return 全息图集合
     */
    @Override
    public Collection<Hologram> getAllHolograms() {
        return getHolograms();
    }

    /**
     * 获取全息图数量
     * 
     * @return 数量
     */
    public int getHologramCount() {
        return holograms.size();
    }

    /**
     * 检查全息图是否存在
     * 
     * @param name 名称
     * @return 是否存在
     */
    public boolean containsHologram(String name) {
        return holograms.containsKey(name);
    }

    /**
     * 获取指定世界的全息图
     * 
     * @param worldName 世界名称
     * @return 全息图列表
     */
    public List<Hologram> getHologramsInWorld(String worldName) {
        List<Hologram> cached = hologramsByWorld.get(worldName);
        return cached != null ? Collections.unmodifiableList(cached) : Collections.emptyList();
    }

    /**
     * 获取所有全息图名称
     * 
     * @return 名称集合
     */
    public Set<String> getHologramNames() {
        return Collections.unmodifiableSet(holograms.keySet());
    }

    /*
     * 删除方法
     */

    /**
     * 删除全息图
     * 
     * @param name 名称
     * @return 是否成功删除
     */
    public boolean deleteHologram(String name) {
        Hologram hologram = holograms.get(name);
        return hologram != null && deleteIfCurrent(hologram, -1);
    }

    public boolean deleteIfCurrent(Hologram hologram, long revision) {
        String name = hologram.getName();
        synchronized (hologram.getStateLock()) {
            if (holograms.get(name) != hologram || revision >= 0 && revision != hologram.revision()) return false;
            if (hologram.isSaveToFile() && !storage.delete(name)) return false;
            if (!holograms.remove(name, hologram)) return false;
            if (hologram.isPersistent()) history.forget(name);
        }

        removeFromWorldCache(hologram);

        HologramDeleteEvent event = new HologramDeleteEvent(hologram);
        Bukkit.getPluginManager().callEvent(event);

        hologram.destroy();

        return true;
    }

    /**
     * 计划延迟删除全息图（HologramRegistry API，临时全息图定时销毁）
     * 全息图被提前删除时任务自动跳过
     */
    @Override
    public void scheduleDeletion(com.oolongho.holograms.api.hologram.Hologram hologram, long delayTicks) {
        if (hologram == null || delayTicks < 0) {
            return;
        }
        String name = hologram.getName();
        SchedulerUtil.runTaskLater(() -> {
            com.oolongho.holograms.api.hologram.Hologram current = holograms.get(name);
            // 仅当仍是同一实例时删除（期间可能已被删除并重建同名全息图）
            if (current == hologram) {
                deleteHologram(name);
            }
        }, delayTicks);
    }

    /**
     * 移除全息图（不删除文件）
     * 
     * @param name 名称
     * @return 被移除的全息图
     */
    public Hologram removeHologram(String name) {
        Hologram hologram = holograms.remove(name);
        if (hologram != null) {
            removeFromWorldCache(hologram);
            hologram.destroy();
        }
        return hologram;
    }

    /*
     * 加载/保存方法
     */

    /**
     * 加载所有全息图
     */
    public void loadAll() {
        Map<String, Hologram> loaded = storage.loadAll();

        for (Map.Entry<String, Hologram> entry : loaded.entrySet()) {
            String name = entry.getKey();
            Hologram hologram = entry.getValue();

            holograms.put(name, hologram);
            addToWorldCache(hologram);

            showToNearby(hologram);
        }

        // 触发加载完成事件
        HologramsLoadedEvent event = new HologramsLoadedEvent(new ArrayList<>(loaded.values()));
        Bukkit.getPluginManager().callEvent(event);

        // 启动更新任务
        startUpdateTask();
        startFlushTask();
    }

    /**
     * 立即同步保存所有 dirty 全息图（停服用）
     *
     * 注意：只保存 isDirty==true 的 hologram，避免对未变更的 hologram 进行无差别覆盖，
     * 保留用户在停服期间对 yml 的手动编辑。
     */
    public void flushAllSync() {
        int count = 0;
        for (Hologram hologram : holograms.values()) {
            if (!hologram.isDirty()) continue;
            if (storage.save(hologram)) count++;
            else if (storage instanceof YamlHologramStorage yaml) yaml.recover(hologram);
        }
        int finalCount = count;
        plugin.getLogger().info(() -> "已保存 " + finalCount + " 个全息图");
    }

    /**
     * 启动 flush 后台任务（dirty 全息图延迟批量保存）
     * 周期由 settings.auto-save-interval（秒）驱动，0 表示禁用自动保存
     */
    private void startFlushTask() {
        if (flushTaskHandle != null) {
            flushTaskHandle.cancel();
            flushTaskHandle = null;
        }
        long intervalTicks = plugin.getConfigManager().getAutoSaveInterval() * 20L;
        if (intervalTicks <= 0) {
            return;
        }
        flushTaskHandle = SchedulerUtil.runAtFixedRate(this::flushDirty, intervalTicks, intervalTicks);
    }

    /**
     * 停止 flush 后台任务
     */
    private void stopFlushTask() {
        if (flushTaskHandle != null) {
            flushTaskHandle.cancel();
            flushTaskHandle = null;
        }
    }

    /**
     * 异步批量保存所有 dirty 全息图
     */
    private void flushDirty() {
        for (Hologram hologram : holograms.values()) {
            if (hologram.isDirty()) storage.saveAsync(hologram);
        }
    }

    public void reload() {
        reload(null);
    }

    public List<String> reload(String only) {
        YamlHologramStorage yaml = (YamlHologramStorage) storage;
        List<String> failed = new ArrayList<>();
        Set<String> ids = new TreeSet<>();
        if (only == null) {
            ids.addAll(yaml.ids());
            ids.addAll(holograms.keySet());
        } else ids.add(only);
        for (String id : ids) {
            try {
                Hologram old = holograms.get(id);
                if (!isValidName(id)) throw new IllegalArgumentException(id);
                if (old != null && !old.isSaveToFile()) continue;
                if (old != null && old.isDirty() && !storage.save(old)) {
                    failed.add(id);
                    continue;
                }
                if (old != null && !yaml.changed(id)) continue;
                if (!storage.exists(id)) {
                    yaml.forget(id);
                    history.forget(id);
                    if (old != null) removeHologram(id);
                    else failed.add(id);
                    continue;
                }
                Hologram next = storage.load(id);
                if (next == null) {
                    if (old == null && yaml.defer(id)) continue;
                    failed.add(id);
                    continue;
                }
                replace(next);
            } catch (Exception failure) {
                failed.add(id);
                plugin.getLogger().warning(id + ": " + failure);
            }
        }
        Bukkit.getPluginManager().callEvent(new HologramsLoadedEvent(new ArrayList<>(holograms.values())));
        restartTasks();
        return failed;
    }

    public void replace(Hologram next) {
        removeHologram(next.getName());
        next.setStorage(storage);
        holograms.put(next.getName(), next);
        addToWorldCache(next);
        showToNearby(next);
    }

    public void restartTasks() {
        startUpdateTask();
        startFlushTask();
        sessions.values().forEach(ViewerSession::invalidate);
    }

    /**
     * 清除所有全息图
     */
    public void clear() {
        stopUpdateTask();
        stopFlushTask();

        for (Hologram hologram : holograms.values()) {
            hologram.destroy();
        }

        holograms.clear();
        hologramsByWorld.clear();
        entityIdIndex.clear();
        clickCooldowns.clear();
        sessions.clear();
        index.clear();
    }

    /*
     * 显示方法
     */

    /**
     * 显示全息图给附近玩家
     * 
     * @param hologram 全息图
     */
    private void showToNearby(Hologram hologram) {
        if (hologram.isEnabled() && hologram.getPages().stream().anyMatch(page -> !page.isEmpty())) {
            sessions.values().forEach(ViewerSession::invalidate);
        }
    }

    public void onPlayerJoin(Player player) {
        if (player.isOnline()) sessions.computeIfAbsent(player.getUniqueId(), ignored -> new ViewerSession()).invalidate();
    }

    public void onPlayerQuit(Player player) {
        sessions.remove(player.getUniqueId());
        for (Hologram hologram : holograms.values()) hologram.onQuit(player);
        clickCooldowns.remove(player.getUniqueId());
        com.oolongho.holograms.util.PlaceholderUtil.clear(player.getUniqueId());
    }

    public void onPlayerTeleport(Player player) {
        for (Hologram hologram : getVisibleHolograms(player)) hologram.hide(player);
        onPlayerJoin(player);
    }

    public void onWorldLoad(String worldName) {
        // 加载因世界未加载而暂存的全息图
        if (storage instanceof com.oolongho.holograms.storage.YamlHologramStorage yamlStorage) {
            Map<String, Hologram> pending = yamlStorage.loadPendingForWorld(worldName);
            for (Map.Entry<String, Hologram> entry : pending.entrySet()) {
                String name = entry.getKey();
                Hologram hologram = entry.getValue();
                if (holograms.putIfAbsent(name, hologram) == null) {
                    addToWorldCache(hologram);
                }
            }
            if (!pending.isEmpty()) {
                plugin.getLogger().info(() -> "世界 " + worldName + " 加载后，恢复了 " + pending.size() + " 个暂存全息图");
            }
        }

        // 统一显示该世界所有全息图（包括刚恢复的 pending 和世界重载后需要重新显示的）
        var world = Bukkit.getWorld(worldName);
        if (world == null) return;
        for (Hologram hologram : getHologramsInWorld(worldName)) {
            hologram.worldLoaded(world);
        }
    }

    /**
     * 世界卸载时隐藏全息图
     * 
     * @param worldName 世界名称
     */
    public void onWorldUnload(String worldName) {
        for (Hologram hologram : getHologramsInWorld(worldName)) {
            hologram.bind(null);
            if (hologram.isDirty() && !storage.save(hologram) && storage instanceof YamlHologramStorage yaml) yaml.recover(hologram);
            index.remove(hologram);
            hologram.hideAll();
        }
    }

    /*
     * 更新任务
     */

    /**
     * 启动更新任务
     */
    private void startUpdateTask() {
        if (updateTaskHandle != null) {
            updateTaskHandle.cancel();
            updateTaskHandle = null;
        }

        var config = plugin.getConfig();
        double movement = Math.max(0, config.getDouble("visibility.movement-threshold", 0.5));
        settings = new ViewerSession.Settings(Math.max(1, config.getInt("visibility.check-interval", 5)),
                Math.max(1, config.getInt("visibility.stationary-check-interval", 40)), movement * movement,
                Math.max(0, config.getDouble("visibility.hide-distance-buffer", 3)));
        long interval = Math.max(1, plugin.getConfigManager().getUpdateInterval());

        if (interval <= 0) {
            return;
        }

        updateTaskHandle = SchedulerUtil.runAtFixedRate(this::updateTick, interval, interval);
    }

    /**
     * 停止更新任务
     */
    private void stopUpdateTask() {
        if (updateTaskHandle != null) {
            updateTaskHandle.cancel();
            updateTaskHandle = null;
        }
    }

    /**
     * 更新 tick 逻辑
     * 负责更新动画和占位符，以及视距检测
     */
    private void updateTick() {
        int step = (int) Math.max(1, plugin.getConfigManager().getUpdateInterval());
        plugin.getAnimationManager().tick(step);
        long now = ticks += step;
        com.oolongho.holograms.util.PlaceholderUtil.tick(now);
        if (holograms.isEmpty()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            ViewerSession session = sessions.computeIfAbsent(id, ignored -> new ViewerSession());
            if (!session.due(now, index.revision()) || !session.pending.compareAndSet(false, true)) continue;
            SchedulerUtil.onPlayer(player, () -> {
                try {
                    if (sessions.get(id) == session) session.tick(player, index, now, settings);
                } catch (RuntimeException failure) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Viewer " + id, failure);
                } finally {
                    session.pending.set(false);
                }
            });
        }
    }

    private void addToWorldCache(Hologram hologram) {
        reindex(hologram);
        Location loc = hologram.getLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        hologramsByWorld.computeIfAbsent(loc.getWorld().getName(), k -> new CopyOnWriteArrayList<>()).add(hologram);
    }

    private void removeFromWorldCache(Hologram hologram) {
        index.remove(hologram);
        Location loc = hologram.getLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        hologramsByWorld.computeIfPresent(loc.getWorld().getName(), (k, list) -> {
            list.remove(hologram);
            return list.isEmpty() ? null : list;
        });
    }

    public void updateWorldCache(Hologram hologram, String oldWorldName) {
        if (oldWorldName != null) {
            List<Hologram> list = hologramsByWorld.get(oldWorldName);
            if (list != null) {
                list.remove(hologram);
                if (list.isEmpty()) {
                    hologramsByWorld.remove(oldWorldName);
                }
            }
        }
        addToWorldCache(hologram);
    }

    /*
     * 点击处理
     */

    /**
     * 处理玩家点击
     * 
     * @param player 玩家
     * @param entityId 实体 ID
     * @param clickType 点击类型
     * @return 是否处理成功
     */
    public boolean handleClick(Player player, int entityId, com.oolongho.holograms.api.action.ClickType clickType) {
        Hologram hologram = getHologramByEntityId(entityId);
        if (hologram != null && hologram.isVisible(player)) {
            return hologram.onClick(player, entityId, clickType);
        }
        return false;
    }

    public Target target(int entityId) {
        return entityIdIndex.get(entityId);
    }

    public void registerEntityId(int entityId, HologramPage page, HologramLine line) {
        entityIdIndex.put(entityId, new Target(page, line));
    }

    public void unregisterEntityId(int entityId) {
        entityIdIndex.remove(entityId);
    }

    public void unregisterHologramEntityIds(Hologram hologram) {
        entityIdIndex.values().removeIf(target -> target.page().getParent() == hologram);
    }

    public Hologram getHologramByEntityId(int entityId) {
        Target target = target(entityId);
        return target == null ? null : target.page().getParent();
    }

    public boolean checkAndSetCooldown(Player player) {
        return checkAndSetCooldown(player, "*");
    }

    public boolean checkAndSetCooldown(Player player, String key) {
        return checkAndSetCooldown(player, key, plugin.getConfigManager().getClickCooldownMs());
    }

    public boolean checkAndSetCooldown(Player player, String key, long duration) {
        if (duration <= 0) return false;
        long now = System.nanoTime() / 1_000_000;
        Map<String, Long> times = clickCooldowns.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>());
        synchronized (times) {
            if (times.getOrDefault(key, Long.MIN_VALUE) > now) return true;
            if (times.size() >= 64) times.values().removeIf(expiry -> expiry <= now);
            times.put(key, now + duration);
            return false;
        }
    }

    /*
     * 工具方法
     */

    /**
     * 获取存储器
     * 
     * @return 存储器
     */
    public HologramStorage getStorage() {
        return storage;
    }

    /**
     * 获取玩家可见的全息图数量
     * 
     * @param player 玩家
     * @return 数量
     */
    public int getVisibleHologramCount(Player player) {
        int count = 0;
        for (Hologram hologram : holograms.values()) {
            if (hologram.isVisible(player)) {
                count++;
            }
        }
        return count;
    }

    /**
     * 获取玩家可见的全息图
     * 
     * @param player 玩家
     * @return 全息图列表
     */
    public List<Hologram> getVisibleHolograms(Player player) {
        List<Hologram> result = new ArrayList<>();
        for (Hologram hologram : holograms.values()) {
            if (hologram.isVisible(player)) {
                result.add(hologram);
            }
        }
        return result;
    }

    /**
     * 检查全息图是否存在（兼容旧方法）
     * 
     * @param id 全息图 ID
     * @return 是否存在
     */
    public boolean exists(String id) {
        return holograms.containsKey(id);
    }

    @Override
    public String toString() {
        return "HologramManager{" +
                "holograms=" + holograms.size() +
                '}';
    }
}

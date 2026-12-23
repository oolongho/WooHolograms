package com.oolongho.holograms.hologram;
import com.oolongho.holograms.api.hologram.EnumFlag;
import com.oolongho.holograms.api.hologram.HologramType;
import com.oolongho.holograms.api.hologram.Brightness;
import com.oolongho.holograms.api.hologram.TextAlignment;
import com.oolongho.holograms.api.hologram.Billboard;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.api.action.ClickType;
import com.oolongho.holograms.api.event.HologramMoveEvent;
import com.oolongho.holograms.api.event.HologramPageSwitchEvent;
import com.oolongho.holograms.storage.HologramStorage;
import com.oolongho.holograms.util.LocationUtil;
import com.oolongho.holograms.util.Profiler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import com.oolongho.holograms.util.SchedulerUtil;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * 全息图核心类
 * 表示一个完整的全息图对象，包含多页、多行数据
 * 参考 DecentHolograms 的 Hologram 实现
 * 
 */
public class Hologram implements com.oolongho.holograms.api.hologram.Hologram {

    /*
     * 字段
     */

    // 基本信息
    private final String name;
    private Location location;
    private volatile boolean enabled;
    private boolean saveToFile;
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persisted = new AtomicLong();
    private volatile boolean destroyed;
    private io.papermc.paper.threadedregions.scheduler.ScheduledTask followTask;

    public void bind(org.bukkit.entity.Entity entity) {
        synchronized (visibilityMutex) {
            if (followTask != null) followTask.cancel();
            followTask = null;
            if (entity == null || destroyed) return;
            WooHolograms plugin = WooHolograms.getInstance();
            followTask = entity.getScheduler().runAtFixedRate(plugin, task -> {
                synchronized (visibilityMutex) {
                    if (destroyed || followTask != task) { task.cancel(); return; }
                    Location next = entity.getLocation().add(0, entity.getHeight() + 0.35, 0);
                    if (location == null || location.getWorld() != next.getWorld() || location.distanceSquared(next) > 0.0025) {
                        teleport(next);
                    }
                }
            }, null, 1, Math.max(1, plugin.getConfig().getInt("render.follow-interval", 3)));
        }
    }
    private int batchDepth;
    private boolean rebuild;
    private boolean metadata;
    private boolean layout;
    private boolean structure;
    private boolean modified;

    @Override
    public void batch(Runnable changes) {
        synchronized (visibilityMutex) {
            beginBatch();
            try {
                changes.run();
            } finally {
                endBatch();
            }
        }
    }

    public void beginBatch() {
        batchDepth++;
    }

    public boolean batching() {
        return batchDepth > 0;
    }

    public void structureChanged() {
        structure = true;
        save();
    }

    public void endBatch() {
        if (batchDepth <= 0) throw new IllegalStateException("No active batch");
        if (--batchDepth != 0) return;
        boolean refreshStructure = structure;
        boolean refreshLayout = layout;
        boolean refreshAll = rebuild;
        boolean refreshMetadata = metadata;
        if (modified) save();
        modified = rebuild = metadata = layout = structure = false;
        if (refreshStructure) {
            for (HologramPage page : pages) page.onLoadComplete();
        } else {
            if (refreshLayout) realignLines();
            if (refreshAll) refreshAllViewers();
            else if (refreshMetadata) updateDisplayPropertiesAllViewers();
        }
    }

    public boolean isDestroyed() {
        return destroyed;
    }

    private void invalidateVisibility() {
        if (storage != null && !destroyed) WooHolograms.getInstance().getHologramManager().reindex(this);
    }

    // 显示设置
    private volatile double displayRange;
    private volatile double updateRange;
    private int updateInterval;
    /** 自动刷新节流剩余 tick（tickUpdate 用） */
    private int updateTicksRemaining;
    private Billboard billboard = Billboard.CENTER;
    private float facing;
    private Float pitch = null; // null 表示不覆盖（pitch 硬编码为 0）
    private boolean doubleSided = false;
    private TextAlignment alignment = TextAlignment.CENTER;
    private int backgroundAlpha;
    private int backgroundColor;
    private int lineWidth;

    // Display Entity 全局默认属性
    private float scaleX = 1.0f;
    private float scaleY = 1.0f;
    private float scaleZ = 1.0f;
    private double translationX;
    private double translationY;
    private double translationZ;
    private float shadowRadius;
    private float shadowStrength = 1.0f;
    private int glowColor = -1; // -1 表示不覆盖
    private Brightness brightness; // null 表示不覆盖（继承默认）

    // Chroma 彩虹色
    private boolean chromaBackground = false;
    private boolean chromaGlow = false;

    // 全息图类型和显示属性
    private HologramType type;
    private volatile boolean visible;
    private boolean persistent;
    private volatile double lineHeight;

    // 权限
    private volatile com.oolongho.holograms.action.InteractionSettings interaction = com.oolongho.holograms.action.InteractionSettings.DEFAULT;
    public com.oolongho.holograms.action.InteractionSettings interaction() { return interaction; }
    public void interaction(com.oolongho.holograms.action.InteractionSettings value) {
        interaction = value;
        if (storage != null) structureChanged();
    }

    private int moveDuration = -1;
    public int moveDuration() { return moveDuration; }
    public void moveDuration(int ticks) { moveDuration = Math.clamp(ticks, -1, 59); }

    private java.util.List<java.util.Map<?, ?>> conditions = java.util.List.of();

    public void conditions(java.util.List<java.util.Map<?, ?>> rules) { conditions = rules; }
    public java.util.List<java.util.Map<?, ?>> conditions() { return conditions; }
    private int rotationTicks;
    @Override public int rotationTicks() { return rotationTicks; }
    @Override public void rotateEvery(int interval) {
        rotationTicks = Math.max(0, interval);
        if (storage != null) WooHolograms.getInstance().getHologramManager().resetTimers(this);
        save();
    }
    private String permission;

    // 标志
    private final Set<EnumFlag> flags;

    // 页面
    private final List<HologramPage> pages;

    // 观看者
    private final Set<UUID> viewers;
    private final Map<UUID, Integer> viewerPages;

    // 显示/隐藏状态
    private final Set<UUID> hidePlayers;
    private final Set<UUID> showPlayers;
    private boolean defaultVisibleState;

    protected final Object visibilityMutex = new Object();

    /**
     * 获取状态锁（与所有状态修改方法使用的 visibilityMutex 相同）
     * 外部（如存储层）读取 Hologram 状态时应同步获取此锁以保证一致性
     *
     * @return 状态锁对象
     */
    public Object getStateLock() {
        return visibilityMutex;
    }

    // 存储器
    private HologramStorage storage;

    /*
     * 构造函数
     */

    /**
     * 创建全息图（保存到文件）
     * 
     * @param name 名称
     * @param location 位置
     */
    public Hologram(String name, Location location) {
        this(name, location, true);
    }

    /**
     * 创建全息图
     * 
     * @param name 名称
     * @param location 位置
     * @param saveToFile 是否保存到文件
     */
    public Hologram(String name, Location location, boolean saveToFile) {
        this.name = name;
        this.location = location != null ? location.clone() : null;
        this.saveToFile = saveToFile;
        this.enabled = true;
        
        WooHolograms plugin = WooHolograms.getInstance();
        this.displayRange = plugin.getConfigManager().getDefaultDisplayRange();
        this.updateRange = plugin.getConfigManager().getDefaultUpdateRange();
        this.backgroundAlpha = plugin.getConfigManager().getDefaultBackgroundAlpha();
        this.backgroundColor = plugin.getConfigManager().getDefaultBackgroundColor();
        this.lineWidth = plugin.getConfigManager().getDefaultLineWidth();
        this.updateInterval = plugin.getConfigManager().getDefaultUpdateInterval();
        this.lineHeight = plugin.getConfigManager().getDefaultLineHeight();
        
        this.scaleX = plugin.getConfigManager().getDefaultScaleX();
        this.scaleY = plugin.getConfigManager().getDefaultScaleY();
        this.scaleZ = plugin.getConfigManager().getDefaultScaleZ();
        this.translationX = plugin.getConfigManager().getDefaultTranslationX();
        this.translationY = plugin.getConfigManager().getDefaultTranslationY();
        this.translationZ = plugin.getConfigManager().getDefaultTranslationZ();
        this.shadowRadius = plugin.getConfigManager().getDefaultShadowRadius();
        this.shadowStrength = plugin.getConfigManager().getDefaultShadowStrength();
        this.glowColor = plugin.getConfigManager().getDefaultGlowColor();
        this.chromaBackground = plugin.getConfigManager().isDefaultChromaBackground();
        this.chromaGlow = plugin.getConfigManager().isDefaultChromaGlow();
        
        this.facing = 0.0f;
        this.type = HologramType.TEXT;
        this.visible = true;
        this.persistent = saveToFile;
        this.permission = null;
        this.flags = ConcurrentHashMap.newKeySet();
        this.pages = new CopyOnWriteArrayList<>();
        this.viewers = ConcurrentHashMap.newKeySet();
        this.viewerPages = new ConcurrentHashMap<>();
        this.hidePlayers = ConcurrentHashMap.newKeySet();
        this.showPlayers = ConcurrentHashMap.newKeySet();
        this.defaultVisibleState = true;

        // 添加默认页（直接创建，避免在构造函数中调用可覆盖的方法）
        pages.add(new HologramPage(this, 0));
    }

    /*
     * 基本方法
     */

    /**
     * 获取名称
     * 
     * @return 名称
     */
    public String getName() {
        return name;
    }
    
    /**
     * 获取 ID（别名方法）
     * 
     * @return ID
     */
    public String getId() {
        return name;
    }

    /**
     * 获取位置
     * 
     * @return 位置
     */
    public Location getLocation() {
        return location != null ? location.clone() : null;
    }

    /**
     * 设置位置
     * 
     * @param location 新位置
     */
    public void setLocation(Location location) {
        teleport(location);
    }

    /**
     * 是否启用
     * 
     * @return 是否启用
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置启用状态
     * 
     * @param enabled 是否启用
     */
    public void setEnabled(boolean enabled) {
        if (enabled) {
            enable();
        } else {
            disable();
        }
    }

    /**
     * 是否保存到文件
     * 
     * @return 是否保存到文件
     */
    public boolean isSaveToFile() {
        return saveToFile;
    }

    /**
     * 设置是否保存到文件
     * 
     * @param saveToFile 是否保存到文件
     */
    public void setSaveToFile(boolean saveToFile) {
        this.saveToFile = saveToFile;
        save();
    }

    /*
     * 显示设置方法
     */

    /**
     * 获取显示范围
     * 
     * @return 显示范围
     */
    public double getDisplayRange() {
        return displayRange;
    }

    /**
     * 设置显示范围
     * 
     * @param displayRange 显示范围
     */
    public void setDisplayRange(double displayRange) {
        if (!Double.isFinite(displayRange) || displayRange < 0) throw new IllegalArgumentException("display-range");
        this.displayRange = displayRange;
        invalidateVisibility();
        save();
    }

    /**
     * 获取更新范围
     * 
     * @return 更新范围
     */
    public double getUpdateRange() {
        return updateRange;
    }

    /**
     * 设置更新范围
     * 
     * @param updateRange 更新范围
     */
    public void setUpdateRange(double updateRange) {
        if (!Double.isFinite(updateRange) || updateRange < 0) throw new IllegalArgumentException("update-range");
        this.updateRange = updateRange;
        save();
    }

    /**
     * 获取更新间隔
     * 
     * @return 更新间隔（tick）
     */
    public int getUpdateInterval() {
        return updateInterval;
    }

    /**
     * 设置更新间隔
     *
     * @param updateInterval 更新间隔（tick，0 = 禁用自动刷新）
     */
    public void setUpdateInterval(int updateInterval) {
        if (updateInterval < 0) throw new IllegalArgumentException("update-interval");
        this.updateInterval = updateInterval;
        // 重置节流计时，新间隔立即生效
        this.updateTicksRemaining = 0;
        if (storage != null) WooHolograms.getInstance().getHologramManager().resetTimers(this);
        save();
    }

    /**
     * 由全局更新任务推进自动刷新计时，到期触发动画/占位符刷新。
     *
     * <p>每全息图 update-interval 节流：&gt;0 按各自周期触发（低频全息图省性能），
     * 0 禁用自动刷新。命令/GUI 的强制刷新不受此节流影响。</p>
     *
     * @param deltaTicks 距上次推进经过的 tick 数（= 全局任务周期）
     */
    public void tickUpdate(int deltaTicks) {
        if (updateInterval <= 0) {
            return;
        }
        updateTicksRemaining -= deltaTicks;
        if (updateTicksRemaining > 0) {
            return;
        }
        updateTicksRemaining = updateInterval;
        updateAnimationsAll();
    }

    /**
     * 获取朝向
     * 
     * @return 朝向
     */
    public float getFacing() {
        return facing;
    }

    /**
     * 设置朝向
     *
     * @param facing 朝向
     */
    public void setFacing(float facing) {
        synchronized (visibilityMutex) {
            this.facing = facing;
            refreshAllViewers();
        }
        save();
    }

    /**
     * 获取垂直倾斜角度（pitch）
     * null 表示不覆盖（沿用渲染器默认值 0）
     *
     * @return 垂直倾斜角度，或 null
     */
    public Float getPitch() {
        return pitch;
    }

    /**
     * 设置垂直倾斜角度（pitch）
     * 传入 null 表示清除覆盖，恢复默认值 0
     *
     * @param pitch 垂直倾斜角度（-90~90），或 null
     */
    public void setPitch(Float pitch) {
        synchronized (visibilityMutex) {
            this.pitch = pitch;
            refreshAllViewers();
        }
        save();
    }

    /**
     * 获取 Billboard 模式
     * 
     * @return Billboard 模式
     */
    public Billboard getBillboard() {
        return billboard;
    }

    /**
     * 设置 Billboard 模式
     * 
     * @param billboard Billboard 模式
     */
    public void setBillboard(Billboard billboard) {
        synchronized (visibilityMutex) {
            this.billboard = billboard;
            refreshAllViewers();
        }
        save();
    }

    /**
     * 是否双面显示
     * 
     * @return 是否双面显示
     */
    public boolean isDoubleSided() {
        return doubleSided;
    }

    /**
     * 设置双面显示
     * 
     * @param doubleSided 是否双面显示
     */
    public void setDoubleSided(boolean doubleSided) {
        synchronized (visibilityMutex) {
            this.doubleSided = doubleSided;
            refreshAllViewers();
        }
        save();
    }

    public TextAlignment getAlignment() {
        return alignment;
    }

    public void setAlignment(TextAlignment alignment) {
        synchronized (visibilityMutex) {
            this.alignment = alignment != null ? alignment : TextAlignment.LEFT;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public int getBackgroundAlpha() {
        return backgroundAlpha;
    }

    public void setBackgroundAlpha(int backgroundAlpha) {
        synchronized (visibilityMutex) {
            this.backgroundAlpha = Math.max(0, Math.min(255, backgroundAlpha));
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public int getBackgroundColor() {
        return backgroundColor;
    }

    public void setBackgroundColor(int backgroundColor) {
        synchronized (visibilityMutex) {
            this.backgroundColor = backgroundColor & 0xFFFFFF; // 只保留 RGB 部分
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public int getLineWidth() {
        return lineWidth;
    }

    public void setLineWidth(int lineWidth) {
        synchronized (visibilityMutex) {
            this.lineWidth = Math.max(1, lineWidth);
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    // ==================== Display Entity 全局属性方法 ====================

    public float getScaleX() {
        return scaleX;
    }

    public float getScaleY() {
        return scaleY;
    }

    public float getScaleZ() {
        return scaleZ;
    }

    public void setScale(float x, float y, float z) {
        synchronized (visibilityMutex) {
            this.scaleX = x;
            this.scaleY = y;
            this.scaleZ = z;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public double getTranslationX() {
        return translationX;
    }

    public double getTranslationY() {
        return translationY;
    }

    public double getTranslationZ() {
        return translationZ;
    }

    public void setTranslation(double x, double y, double z) {
        synchronized (visibilityMutex) {
            this.translationX = x;
            this.translationY = y;
            this.translationZ = z;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public float getShadowRadius() {
        return shadowRadius;
    }

    public void setShadowRadius(float shadowRadius) {
        synchronized (visibilityMutex) {
            this.shadowRadius = shadowRadius;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public float getShadowStrength() {
        return shadowStrength;
    }

    public void setShadowStrength(float shadowStrength) {
        synchronized (visibilityMutex) {
            this.shadowStrength = shadowStrength;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public int getGlowColor() {
        return glowColor;
    }

    public void setGlowColor(int glowColor) {
        synchronized (visibilityMutex) {
            this.glowColor = glowColor;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public Brightness getBrightness() {
        return brightness;
    }

    public void setBrightness(Brightness brightness) {
        synchronized (visibilityMutex) {
            this.brightness = brightness;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public boolean isChromaBackground() {
        return chromaBackground;
    }

    public void setChromaBackground(boolean chromaBackground) {
        synchronized (visibilityMutex) {
            pages.forEach(HologramPage::invalidateDynamic);
            this.chromaBackground = chromaBackground;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    public boolean isChromaGlow() {
        return chromaGlow;
    }

    public void setChromaGlow(boolean chromaGlow) {
        synchronized (visibilityMutex) {
            pages.forEach(HologramPage::invalidateDynamic);
            this.chromaGlow = chromaGlow;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    /**
     * 同时设置 Chroma 背景和发光
     *
     * @param enabled 是否启用
     */
    public void setChroma(boolean enabled) {
        synchronized (visibilityMutex) {
            pages.forEach(HologramPage::invalidateDynamic);
            this.chromaBackground = enabled;
            this.chromaGlow = enabled;
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    /**
     * 刷新所有观看者的全息图显示
     * 重新渲染所有行和可点击实体（完整 hide+show，用于类型变化等需要重建的场景）
     */
    public void refreshAllViewers() {
        if (batching()) { rebuild = true; return; }
        synchronized (visibilityMutex) {
            if (!enabled) {
                return;
            }

            List<Player> viewerList = new ArrayList<>(getViewerPlayers());
            for (Player player : viewerList) {
                int pageIndex = getPlayerPage(player);
                HologramPage page = getPage(pageIndex);
                if (page != null) {
                    page.hideFromPlayer(player);
                    page.showTo(player);
                }
            }

            hideClickableEntitiesAll();
            showClickableEntitiesAll();
        }
    }

    /**
     * 即时更新所有观看者的 Display Entity 属性（metadata update，无闪烁）
     * 用于属性编辑后即时刷新，避免 hide+show 的性能开销和闪烁
     */
    public void updateDisplayPropertiesAllViewers() {
        if (batching()) { metadata = true; return; }
        synchronized (visibilityMutex) {
            if (!enabled) {
                return;
            }

            List<Player> viewerList = new ArrayList<>(getViewerPlayers());
            for (Player player : viewerList) {
                int pageIndex = getPlayerPage(player);
                HologramPage page = getPage(pageIndex);
                if (page != null) {
                    page.updateDisplayProperties(player);
                }
            }
        }
    }

    /*
     * 权限方法
     */

    /**
     * 获取权限
     * 
     * @return 权限
     */
    public String getPermission() {
        return permission;
    }

    /**
     * 设置权限
     * 
     * @param permission 权限
     */
    public void setPermission(String permission) {
        this.permission = permission;
        invalidateVisibility();
        save();
    }

    /**
     * 检查玩家是否有权限查看
     * 
     * @param player 玩家
     * @return 是否有权限
     */
    public boolean hasPermission(Player player) {
        return permission == null || permission.isEmpty() || player.hasPermission(permission);
    }

    /**
     * 检查是否可以显示给玩家
     * 
     * @param player 玩家
     * @return 是否可以显示
     */
    public boolean canShow(Player player) {
        return hasPermission(player) && com.oolongho.holograms.visibility.Conditions.matches(conditions, player);
    }
    
    /*
     * 类型和显示属性方法
     */
    
    /**
     * 获取全息图类型
     * 
     * @return 全息图类型
     */
    public HologramType getType() {
        return type != null ? type : HologramType.TEXT;
    }
    
    /**
     * 设置全息图类型
     * 类型变化需要完整重建实体（不同类型使用不同的 Display Entity），因此使用 refreshAllViewers
     *
     * @param type 全息图类型
     */
    public void setType(HologramType type) {
        synchronized (visibilityMutex) {
            this.type = type != null ? type : HologramType.TEXT;
            refreshAllViewers();
        }
        save();
    }
    
    /**
     * 是否可见
     * 
     * @return 是否可见
     */
    public boolean isVisible() {
        return visible;
    }
    
    /**
     * 设置可见性
     * 
     * @param visible 是否可见
     */
    public void setVisible(boolean visible) {
        synchronized (visibilityMutex) {
            this.visible = visible;
            invalidateVisibility();
            if (visible) {
                showAll();
            } else {
                hideAll();
            }
        }
        save();
    }
    
    /**
     * 是否持久化
     * 
     * @return 是否持久化
     */
    public boolean isPersistent() {
        return persistent;
    }
    
    /**
     * 设置持久化
     * 
     * @param persistent 是否持久化
     */
    public void setPersistent(boolean persistent) {
        this.persistent = persistent;
        save();
    }
    
    /**
     * 获取行高
     * 
     * @return 行高
     */
    public double getLineHeight() {
        return lineHeight;
    }
    
    /**
     * 设置行高
     * 
     * @param lineHeight 行高
     */
    public void setLineHeight(double lineHeight) {
        synchronized (visibilityMutex) {
            if (!Double.isFinite(lineHeight) || lineHeight <= 0) throw new IllegalArgumentException("line-height");
            this.lineHeight = lineHeight;
            realignLines();
            updateDisplayPropertiesAllViewers();
        }
        save();
    }

    /*
     * 标志方法
     */

    /**
     * 检查是否有指定标志
     * 
     * @param flag 标志
     * @return 是否有该标志
     */
    public boolean hasFlag(EnumFlag flag) {
        return flags.contains(flag);
    }

    /**
     * 添加标志
     * 
     * @param flags 标志数组
     */
    public void addFlags(EnumFlag... flags) {
        boolean disabled = hasFlag(EnumFlag.DISABLE_ACTIONS);
        if (flags != null) {
            for (EnumFlag flag : flags) {
                if (flag != null) {
                    this.flags.add(flag);
                }
            }
        }
        if (disabled != hasFlag(EnumFlag.DISABLE_ACTIONS)) pages.forEach(HologramPage::onLoadComplete);
        save();
    }

    /**
     * 移除标志
     * 
     * @param flag 标志
     */
    public void removeFlag(EnumFlag flag) {
        if (this.flags.remove(flag) && flag == EnumFlag.DISABLE_ACTIONS) pages.forEach(HologramPage::onLoadComplete);
        save();
    }

    /**
     * 清除所有标志
     */
    public void clearFlags() {
        boolean disabled = hasFlag(EnumFlag.DISABLE_ACTIONS);
        this.flags.clear();
        if (disabled) pages.forEach(HologramPage::onLoadComplete);
        save();
    }

    /**
     * 获取所有标志
     * 
     * @return 标志集合
     */
    public Set<EnumFlag> getFlags() {
        return Collections.unmodifiableSet(flags);
    }

    /*
     * 页面方法
     */

    /**
     * 获取页数
     * 
     * @return 页数
     */
    public int size() {
        return pages.size();
    }

    /**
     * 获取页数（别名方法）
     * 
     * @return 页数
     */
    public int getPageCount() {
        return pages.size();
    }

    /**
     * 获取所有页面
     * 
     * @return 页面列表
     */
    public List<HologramPage> getPages() {
        return Collections.unmodifiableList(pages);
    }

    /**
     * 获取指定页面
     * 
     * @param index 页索引
     * @return 页面，如果不存在返回 null
     */
    public HologramPage getPage(int index) {
        if (index < 0 || index >= pages.size()) {
            return null;
        }
        return pages.get(index);
    }

    /**
     * 获取玩家当前查看的页面
     * 
     * @param player 玩家
     * @return 页面
     */
    public HologramPage getPage(Player player) {
        if (isVisible(player)) {
            return getPage(getPlayerPage(player));
        }
        return null;
    }
    
    /**
     * 获取当前页面（默认第一页）
     * 
     * @return 当前页面
     */
    public HologramPage getCurrentPage() {
        return getPage(0);
    }

    /**
     * 添加新页面
     * 
     * @return 新添加的页面
     */
    public HologramPage addPage() {
        synchronized (visibilityMutex) {
            HologramPage page = new HologramPage(this, pages.size());
            save();
            pages.add(page);
            return page;
        }
    }

    /**
     * 添加新页面（带内容）
     * 
     * @param lines 行内容列表
     * @return 新添加的页面
     */
    public HologramPage addPage(List<String> lines) {
        synchronized (visibilityMutex) {
            HologramPage page = new HologramPage(this, pages.size());
            
            // 添加行
            if (lines != null) {
                for (String line : lines) {
                    if (line != null) {
                        page.addLine(line);
                    }
                }
            }
            
            save();
            pages.add(page);
            return page;
        }
    }

    /**
     * 在指定位置插入页面
     * 
     * @param index 索引
     * @return 新插入的页面
     */
    public HologramPage insertPage(int index) {
        synchronized (visibilityMutex) {
            // 1. 验证索引
            if (index < 0 || index > size()) {
                return null;
            }

            // 2. 创建新页面
            HologramPage page = new HologramPage(this, index);
            save();
            pages.add(index, page);

            // 3. 更新其他页面的索引
            for (int i = index + 1; i < pages.size(); i++) {
                pages.get(i).setIndex(i);
            }

            // 4. 更新观看者的页码
            viewerPages.replaceAll((uuid, pageIndex) -> {
                if (pageIndex >= index) {
                    return pageIndex + 1;
                }
                return pageIndex;
            });

            return page;
        }
    }

    /**
     * 在指定位置插入页面（带内容）
     * 
     * @param index 索引
     * @param lines 行内容列表
     * @return 新插入的页面
     */
    public HologramPage insertPage(int index, List<String> lines) {
        synchronized (visibilityMutex) {
            // 1. 验证索引
            if (index < 0 || index > size()) {
                return null;
            }

            // 2. 创建新页面
            HologramPage page = new HologramPage(this, index);
            
            // 3. 添加行
            if (lines != null) {
                for (String line : lines) {
                    if (line != null) {
                        page.addLine(line);
                    }
                }
            }
            
            save();
            pages.add(index, page);

            // 4. 更新其他页面的索引
            for (int i = index + 1; i < pages.size(); i++) {
                pages.get(i).setIndex(i);
            }

            // 5. 更新观看者的页码
            viewerPages.replaceAll((uuid, pageIndex) -> {
                if (pageIndex >= index) {
                    return pageIndex + 1;
                }
                return pageIndex;
            });

            return page;
        }
    }

    /**
     * 移除页面
     * 
     * @param index 页索引
     * @return 被移除的页面
     */
    public HologramPage removePage(int index) {
        synchronized (visibilityMutex) {
            // 1. 验证索引
            if (index < 0 || index >= size()) {
                return null;
            }

            // 2. 移除页面
            save();
            HologramPage page = pages.remove(index);
            if (page == null) {
                return null;
            }

            // 3. 销毁页面
            page.destroy();

            // 4. 更新其他页面的索引
            for (int i = 0; i < pages.size(); i++) {
                pages.get(i).setIndex(i);
            }

            // 5. 更新观看者的页码
            if (!pages.isEmpty()) {
                // 先收集需要修改的条目，避免在迭代中修改 viewerPages
                Map<UUID, Integer> updates = new LinkedHashMap<>();
                for (Map.Entry<UUID, Integer> entry : viewerPages.entrySet()) {
                    UUID uuid = entry.getKey();
                    int currentPage = entry.getValue();

                    if (currentPage == index) {
                        // 当前观看的页面被删除，切换到第一页
                        Player player = Bukkit.getPlayer(uuid);
                        if (player != null && player.isOnline()) {
                            updates.put(uuid, -1); // 标记需要 show(player, 0)
                        } else {
                            updates.put(uuid, 0);
                        }
                    } else if (currentPage > index) {
                        // 当前观看的页面索引需要减一
                        updates.put(uuid, currentPage - 1);
                    }
                }

                // 应用修改
                for (Map.Entry<UUID, Integer> update : updates.entrySet()) {
                    UUID uuid = update.getKey();
                    int newPage = update.getValue();
                    if (newPage == -1) {
                        Player viewer = Bukkit.getPlayer(uuid);
                        viewers.remove(uuid);
                        viewerPages.remove(uuid);
                        if (viewer != null) {
                            WooHolograms.getInstance().getHologramManager().track(viewer, this, false);
                            SchedulerUtil.onPlayer(viewer, () -> showFirstAvailable(viewer));
                        }
                    } else {
                        viewerPages.put(uuid, newPage);
                    }
                }
            } else {
                // pages 已全部销毁（page.destroy 内部清理 Interaction 实体），无需额外操作
                viewerPages.clear();
                viewers.clear();
            }

            return page;
        }
    }

    /**
     * 清空所有页面
     */
    public void clearPages() {
        synchronized (visibilityMutex) {
            // 1. 隐藏所有观看者
            hideAll();

            // 2. 销毁所有页面（page.destroy 内部清理 Interaction 实体）
            for (HologramPage page : pages) {
                page.destroy();
            }
            save();
            pages.clear();

            viewerPages.clear();
            viewers.clear();
        }
        save();
    }

    /**
     * 交换两个页面
     * 
     * @param index1 第一页索引
     * @param index2 第二页索引
     * @return 是否成功
     */
    public boolean swapPages(int index1, int index2) {
        synchronized (visibilityMutex) {
            // 1. 验证索引
            if (index1 == index2 || index1 < 0 || index1 >= size() || index2 < 0 || index2 >= size()) {
                return false;
            }

            // 2. 交换页面
            save();
            Collections.swap(pages, index1, index2);

            // 3. 交换索引
            HologramPage page1 = getPage(index1);
            HologramPage page2 = getPage(index2);
            int temp = page1.getIndex();
            page1.setIndex(page2.getIndex());
            page2.setIndex(temp);

            viewerPages.replaceAll((viewer, current) -> current == index1 ? index2 : current == index2 ? index1 : current);

            return true;
        }
    }

    /*
     * 页面切换方法
     */

    /**
     * 切换到下一页
     * 
     * @param player 玩家
     * @return 是否成功
     */
    public boolean nextPage(Player player) {
        return cycle(player, 1);
    }

    public void duplicatePage(int index) {
        synchronized (visibilityMutex) {
            HologramPage copy = pages.get(index).clone(this, pages.size());
            copy.preferred(false);
            pages.add(copy);
            structureChanged();
        }
    }

    public boolean rotatePage(Player player) { return cycle(player, 1, true); }

    private boolean cycle(Player player, int step) { return cycle(player, step, false); }

    private boolean cycle(Player player, int step, boolean rotation) {
        int current = getPlayerPage(player);
        int count = size();
        for (int offset = 1; offset < count; offset++) {
            int candidate = Math.floorMod(current + step * offset, count);
            HologramPage page = getPage(candidate);
            if (page != null && (!rotation || page.rotating()) && page.available(player)) return show(player, candidate);
        }
        return false;
    }

    public boolean showFirstAvailable(Player player) {
        for (HologramPage page : pages) {
            if (page.preferred() && page.available(player)) return show(player, page.getIndex());
        }
        for (HologramPage page : pages) {
            if (page.available(player)) return show(player, page.getIndex());
        }
        return false;
    }

    public boolean previousPage(Player player) {
        return cycle(player, -1);
    }

    /**
     * 切换到指定页面
     * 
     * @param player 玩家
     * @param pageIndex 页索引
     * @return 是否成功
     */
    public boolean switchPage(Player player, int pageIndex) {
        synchronized (visibilityMutex) {
            // 验证页面索引
            if (pageIndex < 0 || pageIndex >= size()) {
                return false;
            }
            
            // 如果已经是当前页，则不需要切换
            if (getPlayerPage(player) == pageIndex) {
                return true;
            }
            
            return show(player, pageIndex);
        }
    }

    /**
     * 切换到第一页
     * 
     * @param player 玩家
     * @return 是否成功
     */
    public boolean firstPage(Player player) {
        return switchPage(player, 0);
    }

    /**
     * 切换到最后一页
     * 
     * @param player 玩家
     * @return 是否成功
     */
    public boolean lastPage(Player player) {
        if (size() == 0) {
            return false;
        }
        return switchPage(player, size() - 1);
    }

    /**
     * 检查是否有下一页
     * 
     * @param player 玩家
     * @return 是否有下一页
     */
    public boolean hasNextPage(Player player) {
        int currentPage = getPlayerPage(player);
        return currentPage < size() - 1;
    }

    /**
     * 检查是否有上一页
     * 
     * @param player 玩家
     * @return 是否有上一页
     */
    public boolean hasPreviousPage(Player player) {
        int currentPage = getPlayerPage(player);
        return currentPage > 0;
    }

    /**
     * 获取总页数
     * 
     * @return 总页数
     */
    public int getTotalPages() {
        return size();
    }

    /*
     * 显示/隐藏方法
     */

    /**
     * 显示给玩家（使用玩家当前页码）
     * 
     * @param player 玩家
     * @return 是否成功
     */
    public boolean show(Player player) {
        return show(player, getPlayerPage(player));
    }

    /**
     * 显示给玩家
     * 
     * @param player 玩家
     * @param pageIndex 页索引
     * @return 是否成功
     */
    public boolean allowed(Player player) {
        return !destroyed && enabled && visible && !isHideState(player)
                && (defaultVisibleState || isShowState(player)) && canShow(player);
    }

    public boolean show(Player player, int pageIndex) {
        synchronized (visibilityMutex) {
            if (!allowed(player)) return false;
            HologramPage page = getPage(pageIndex);
            if (page == null || !page.available(player)) {
                return false;
            }


            if (!isInDisplayRange(player)) {
                return false;
            }

            HologramPage currentPage = getPage(player);
            if (currentPage == page) return true;
            if (currentPage != null) {
                // 翻页事件（可取消；玩家首次显示不触发）
                HologramPageSwitchEvent switchEvent = new HologramPageSwitchEvent(player, this, currentPage.getIndex(), pageIndex);
                Bukkit.getPluginManager().callEvent(switchEvent);
                if (switchEvent.isCancelled()) {
                    return false;
                }
                hidePageFrom(player, currentPage);
            }

            showPageTo(player, page, pageIndex);
            return true;
        }
    }

    /**
     * 显示页面给玩家
     */
    private void showPageTo(Player player, HologramPage page, int pageIndex) {
        page.showTo(player);
        viewerPages.put(player.getUniqueId(), pageIndex);
        viewers.add(player.getUniqueId());
        WooHolograms.getInstance().getHologramManager().track(player, this, true);
        showClickableEntities(player);
    }

    /**
     * 从玩家隐藏页面
     */
    private void hidePageFrom(Player player, HologramPage page) {
        page.hideFromPlayer(player);
    }

    /**
     * 显示给所有玩家
     */
    public void showAll() {
        if (batching() || destroyed) return;
        synchronized (visibilityMutex) {
            if (enabled) invalidateVisibility();
        }
    }

    /**
     * 从玩家隐藏
     * 
     * @param player 玩家
     */
    public void hide(Player player) {
        synchronized (visibilityMutex) {
            // 1. 检查玩家是否正在查看
            if (!isVisible(player)) {
                return;
            }

            // 2. 获取当前页面
            HologramPage page = getPage(player);
            if (page != null) {
                // 3. 调用页面的 hide 方法
                hidePageFrom(player, page);
            }

            // 4. 从观看者列表移除
            viewers.remove(player.getUniqueId());
            WooHolograms.getInstance().getHologramManager().track(player, this, false);

            // 5. 清理玩家页面状态
            viewerPages.remove(player.getUniqueId());
        }
    }

    /**
     * 从玩家隐藏（保留页面状态）
     * 
     * @param player 玩家
     * @param keepPageState 是否保留页面状态
     */
    public void hide(Player player, boolean keepPageState) {
        synchronized (visibilityMutex) {
            // 1. 检查玩家是否正在查看
            if (!isVisible(player)) {
                return;
            }

            // 2. 获取当前页面
            HologramPage page = getPage(player);
            if (page != null) {
                // 3. 调用页面的 hide 方法
                hidePageFrom(player, page);
            }

            // 4. 从观看者列表移除
            viewers.remove(player.getUniqueId());
            WooHolograms.getInstance().getHologramManager().track(player, this, false);

            // 5. 根据参数决定是否清理页面状态
            if (!keepPageState) {
                viewerPages.remove(player.getUniqueId());
            }
        }
    }

    /**
     * 从所有玩家隐藏
     */
    public void hideAll() {
        synchronized (visibilityMutex) {
            if (enabled) {
                List<Player> viewerList = new ArrayList<>(getViewerPlayers());
                for (Player player : viewerList) {
                    hide(player);
                }
            }
        }
    }

    /*
     * 更新方法
     */

    /**
     * 更新
     * 
     * @param player 玩家
     */
    public void update(Player player) {
        update(false, player);
    }

    /**
     * 更新
     * 
     * @param force 是否强制更新
     * @param player 玩家
     */
    public void update(boolean force, Player player) {
        synchronized (visibilityMutex) {
            // 1. 检查是否禁用更新
            if (hasFlag(EnumFlag.DISABLE_UPDATING)) {
                return;
            }

            // 2. 执行更新
            performUpdate(force, player);
        }
    }

    /**
     * 更新所有
     */
    public void updateAll() {
        updateAll(false);
    }

    /**
     * 更新所有
     * 
     * @param force 是否强制更新
     */
    public void updateAll(boolean force) {
        synchronized (visibilityMutex) {
            // 1. 检查是否启用
            if (!enabled) {
                return;
            }

            // 2. 检查是否禁用更新
            if (hasFlag(EnumFlag.DISABLE_UPDATING)) {
                return;
            }

            // 3. 更新所有观看者（复制列表避免并发修改）
            List<Player> viewerList = new ArrayList<>(getViewerPlayers());
            for (Player player : viewerList) {
                performUpdate(force, player);
            }
        }
    }

    /**
     * 执行更新
     * 
     * @param force 是否强制更新
     * @param player 玩家
     */
    private void performUpdate(boolean force, Player player) {
        Profiler profiler = Profiler.getInstance();
        if (profiler.isEnabled()) profiler.start("update");
        try {
        // 1. 检查玩家是否正在查看
        if (!isVisible(player)) {
            return;
        }

        // 2. 检查玩家是否在更新范围内
        if (!isInUpdateRange(player)) {
            return;
        }

        // 3. 检查玩家是否在隐藏列表中
        if (isHideState(player)) {
            return;
        }

        // 4. 获取当前页面
        HologramPage page = getPage(player);
        if (page == null) {
            return;
        }

        // 5. 更新文本内容（TEXT行通过PageTextRendererImpl，非TEXT行通过各自渲染器）
        // TEXT 行通过 PageTextRendererImpl 更新
        if (page.getPageTextRenderer() != null) {
            page.getPageTextRenderer().updateText(player);
        }
        // 非 TEXT 行通过各自的渲染器更新
        for (HologramLine line : page.getLines()) {
            if (line.getType() != HologramType.TEXT) {
                line.update(force, player);
            }
        }
        } finally {
            if (profiler.isEnabled()) profiler.stop("update");
        }
    }

    /**
     * 更新动画
     * 
     * @param player 玩家
     */
    public void updateAnimations(Player player) {
        synchronized (visibilityMutex) {
            // 1. 检查是否禁用动画
            if (hasFlag(EnumFlag.DISABLE_UPDATING)) {
                return;
            }

            // 2. 执行动画更新
            performUpdateAnimations(player);
        }
    }
    
    /**
     * 更新文本内容
     */
    public void updateText() {
        synchronized (visibilityMutex) {
            for (HologramPage page : pages) {
                // TEXT 行通过 PageTextRendererImpl 更新
                if (!page.getViewers().isEmpty()) {
                    for (UUID uuid : page.getViewers()) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null) SchedulerUtil.onPlayer(p, () -> page.getPageTextRenderer().updateText(p));
                    }
                }
                // 非 TEXT 行通过各自的渲染器更新
                for (HologramLine line : page.getLines()) {
                    if (line.getType() != HologramType.TEXT) {
                        line.update(true);
                    }
                }
            }
        }
    }
    
    /**
     * 执行动作
     * 
     * @param player 玩家
     * @param clickType 点击类型
     */
    public void executeActions(Player player, ClickType clickType) {
        HologramPage page = getPage(player);
        if (page != null) {
            page.executeActions(player, clickType);
        }
    }

    /**
     * 更新所有动画
     */
    public void updateAnimationsAll() {
        synchronized (visibilityMutex) {
            // 1. 检查是否启用
            if (!enabled) {
                return;
            }

            // 2. 检查是否禁用动画
            if (hasFlag(EnumFlag.DISABLE_UPDATING)) {
                return;
            }

            // 3. 更新所有观看者的动画（复制列表避免并发修改）
            List<Player> viewerList = new ArrayList<>(getViewerPlayers());
            for (Player player : viewerList) {
                performUpdateAnimations(player);
            }
        }
    }

    /**
     * 执行动画更新
     * 
     * @param player 玩家
     */
    private void performUpdateAnimations(Player player) {
        Profiler profiler = Profiler.getInstance();
        if (profiler.isEnabled()) profiler.start("animation");
        try {
        // 1. 检查玩家是否正在查看
        if (!isVisible(player)) {
            return;
        }

        // 2. 检查玩家是否在更新范围内
        if (!isInUpdateRange(player)) {
            return;
        }

        // 3. 检查玩家是否在隐藏列表中
        if (isHideState(player)) {
            return;
        }

        // 4. 获取当前页面
        HologramPage page = getPage(player);
        if (page == null) {
            return;
        }

        if (page.hasFlag(EnumFlag.DISABLE_UPDATING)) return;

        // 5. TEXT 行动画通过 PageTextRendererImpl 更新
        if (page.getPageTextRenderer() != null) {
            page.getPageTextRenderer().updateText(player);
        }

        // 6. 非 TEXT 行动画通过各自的渲染器更新
        for (HologramLine line : page.getLines()) {
            if (line.getType() != HologramType.TEXT && line.dynamic() && line.isVisible(player)) {
                line.updateAnimations(player);
            }
        }
        } finally {
            if (profiler.isEnabled()) profiler.stop("animation");
        }
    }

    /**
     * 重新对齐所有行
     */
    public void realignLines() {
        if (batching()) { layout = true; return; }
        for (HologramPage page : pages) {
            page.realignLines();
        }
    }

    /*
     * 传送方法
     */

    /**
     * 传送全息图到新位置
     * 
     * @param location 新位置
     */
    public void teleport(Location location) {
        teleport(location, true);
    }

    /**
     * 传送全息图到新位置
     * 
     * @param location 新位置
     * @param updateViewers 是否更新观看者
     */
    public void teleport(Location location, boolean updateViewers) {
        synchronized (visibilityMutex) {
            // 移动事件（可取消）
            HologramMoveEvent moveEvent = new HologramMoveEvent(this, this.location, location);
            Bukkit.getPluginManager().callEvent(moveEvent);
            if (moveEvent.isCancelled()) {
                return;
            }

            String oldWorldName = this.location != null && this.location.getWorld() != null
                    ? this.location.getWorld().getName() : null;
            String newWorldName = location != null && location.getWorld() != null
                    ? location.getWorld().getName() : null;

            this.location = location != null ? location.clone() : null;
            save();
            invalidateVisibility();

            if (oldWorldName != null && !oldWorldName.equals(newWorldName)) {
                hideAll();
                WooHolograms.getInstance().getHologramManager().updateWorldCache(this, oldWorldName);
            }

            realignLines();

            if (updateViewers && enabled && !Objects.equals(oldWorldName, newWorldName)) showToNearby();
        }
    }

    /**
     * 传送全息图到新位置（仅对指定玩家）
     * 
     * @param location 新位置
     * @param player 玩家
     */
    public void teleport(Location location, Player player) {
        synchronized (visibilityMutex) {
            // 1. 检查玩家是否正在查看
            if (!isVisible(player)) {
                return;
            }

            // 2. 获取当前页面
            HologramPage page = getPage(player);
            if (page == null) {
                return;
            }

            // 3. 传送可点击实体
            teleportClickableEntities(player);

            // 4. TEXT 行通过 PageTextRendererImpl 传送
            if (page.getPageTextRenderer() != null) {
                page.getPageTextRenderer().teleport(player);
            }

            // 5. 非 TEXT 行更新位置
            for (HologramLine line : page.getLines()) {
                if (line.getType() != HologramType.TEXT) {
                    line.updateLocation(true, player);
                }
            }
        }
    }

    /**
     * 移动全息图（相对偏移）
     * 
     * @param dx X 轴偏移
     * @param dy Y 轴偏移
     * @param dz Z 轴偏移
     */
    public void move(double dx, double dy, double dz) {
        if (location == null) {
            return;
        }

        Location newLocation = location.clone().add(dx, dy, dz);
        teleport(newLocation);
    }

    /*
     * 观看者方法
     */

    /**
     * 检查玩家是否正在查看
     * 
     * @param player 玩家
     * @return 是否正在查看
     */
    public boolean isVisible(Player player) {
        return viewers.contains(player.getUniqueId());
    }

    /**
     * 获取玩家当前页码
     * 
     * @param player 玩家
     * @return 页码
     */
    public int getPlayerPage(Player player) {
        return viewerPages.getOrDefault(player.getUniqueId(), 0);
    }

    /**
     * 获取所有观看者
     * 
     * @return 观看者 UUID 集合
     */
    public Set<UUID> getViewers() {
        return Collections.unmodifiableSet(viewers);
    }

    /**
     * 获取所有观看者玩家
     * 
     * @return 观看者玩家列表
     */
    public List<Player> getViewerPlayers() {
        List<Player> players = new ArrayList<>();
        for (UUID uuid : viewers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                players.add(player);
            }
        }
        return players;
    }

    /**
     * 获取指定页面的观看者
     * 
     * @param pageIndex 页索引
     * @return 观看者玩家集合
     */
    public Set<Player> getViewerPlayers(int pageIndex) {
        Set<Player> players = new HashSet<>();
        viewerPages.forEach((uuid, page) -> {
            if (page == pageIndex) {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null) {
                    players.add(player);
                }
            }
        });
        return players;
    }

    /**
     * 设置玩家页面状态
     * 
     * @param player 玩家
     * @param pageIndex 页索引
     */
    public void setPlayerPage(Player player, int pageIndex) {
        viewerPages.put(player.getUniqueId(), pageIndex);
    }

    /**
     * 设置玩家页面状态（批量）
     * 
     * @param pageIndex 页索引
     */
    public void setPlayerPages(int pageIndex) {
        synchronized (visibilityMutex) {
            for (UUID uuid : viewerPages.keySet()) {
                viewerPages.put(uuid, pageIndex);
            }
        }
    }

    /**
     * 清除玩家页面状态
     * 
     * @param player 玩家
     */
    public void clearPlayerPage(Player player) {
        viewerPages.remove(player.getUniqueId());
    }

    /**
     * 批量设置玩家页面状态
     * 
     * @param playerStates 玩家页面状态映射（UUID -> 页码)
     */
    public void setPlayerPages(Map<UUID, Integer> playerStates) {
        synchronized (visibilityMutex) {
            viewerPages.clear();
            viewerPages.putAll(playerStates);
        }
    }

    /**
     * 获取所有玩家页面状态
     * 
     * @return 玩家页面状态映射
     */
    public Map<UUID, Integer> getAllPlayerPageStates() {
        return Collections.unmodifiableMap(viewerPages);
    }

    /**
     * 获取观看者页面映射
     * @return UUID -> 页码的映射
     */
    public Map<UUID, Integer> getViewerPages() {
        return Collections.unmodifiableMap(viewerPages);
    }

    /**
     * 清除所有玩家页面状态
     */
    public void clearAllPlayerPageStates() {
        viewerPages.clear();
    }

    /*
     * 显示/隐藏状态方法
     */

    /**
     * 获取默认可见状态
     * 
     * @return 默认可见状态
     */
    public boolean isDefaultVisibleState() {
        return defaultVisibleState;
    }

    /**
     * 设置默认可见状态
     * 
     * @param defaultVisibleState 默认可见状态
     */
    public void setDefaultVisibleState(boolean defaultVisibleState) {
        this.defaultVisibleState = defaultVisibleState;
        save();
        invalidateVisibility();
    }

    /**
     * 设置玩家隐藏状态
     * 
     * @param player 玩家
     */
    public void setHidePlayer(Player player) {
        hidePlayers.add(player.getUniqueId());
        SchedulerUtil.onPlayer(player, () -> hide(player));
    }

    /**
     * 移除玩家隐藏状态
     * 
     * @param player 玩家
     */
    public void removeHidePlayer(Player player) {
        if (hidePlayers.remove(player.getUniqueId()) && player.isOnline()) invalidateVisibility();
    }

    /**
     * 检查玩家是否隐藏
     * 
     * @param player 玩家
     * @return 是否隐藏
     */
    public boolean isHideState(Player player) {
        return hidePlayers.contains(player.getUniqueId());
    }

    /**
     * 设置玩家显示状态
     * 
     * @param player 玩家
     */
    public void setShowPlayer(Player player) {
        showPlayers.add(player.getUniqueId());
        invalidateVisibility();
    }

    /**
     * 移除玩家显示状态
     * 
     * @param player 玩家
     */
    public void removeShowPlayer(Player player) {
        if (showPlayers.remove(player.getUniqueId())) invalidateVisibility();
    }

    /**
     * 检查玩家是否显示
     * 
     * @param player 玩家
     * @return 是否显示
     */
    public boolean isShowState(Player player) {
        return showPlayers.contains(player.getUniqueId());
    }

    /*
     * 范围检查方法
     */

    /**
     * 检查玩家是否在显示范围内
     * 
     * @param player 玩家
     * @return 是否在范围内
     */
    public boolean isInDisplayRange(Player player) {
        return isInRange(player, displayRange);
    }

    /**
     * 检查玩家是否在更新范围内
     * 
     * @param player 玩家
     * @return 是否在范围内
     */
    public boolean isInUpdateRange(Player player) {
        return isInRange(player, updateRange);
    }

    /**
     * 检查玩家是否在范围内
     */
    private boolean isInRange(Player player, double range) {
        try {
            if (player.getWorld().equals(location.getWorld())) {
                return player.getLocation().distanceSquared(location) <= range * range;
            }
        } catch (Exception e) {
            if (WooHolograms.getInstance().getConfigManager().isDebug()) {
                String errorMsg = e.getMessage();
                WooHolograms.getInstance().getLogger().warning(() -> "isInRange check failed: " + errorMsg);
            }
        }
        return false;
    }

    /*
     * 可点击实体方法
     */

    /**
     * 显示可点击实体（委托给当前页的 pageTextRenderer）
     *
     * @param player 玩家
     */
    public void showClickableEntities(Player player) {
        HologramPage page = getPage(player);
        if (page == null) return;
        page.showClickableEntities(player);

        // Interaction 显示入口
        final int pageIdx = getPlayerPage(player);
        WooHolograms.getInstance().debug(() -> String.format(
                "[Debug.interaction] show, hologram=%s, player=%s, page=%d, isClickable=%s",
                name, player.getName(), pageIdx, page.isClickable()));
    }

    /**
     * 显示所有可点击实体
     */
    public void showClickableEntitiesAll() {
        if (enabled) {
            getViewerPlayers().forEach(this::showClickableEntities);
        }
    }

    /**
     * 隐藏可点击实体（委托给当前页的 pageTextRenderer）
     *
     * @param player 玩家
     */
    public void hideClickableEntities(Player player) {
        HologramPage page = getPage(player);
        if (page == null) return;
        page.hideClickableEntities(player);
    }

    /**
     * 隐藏所有可点击实体
     */
    public void hideClickableEntitiesAll() {
        if (enabled) {
            getViewerPlayers().forEach(this::hideClickableEntities);
        }
    }

    /**
     * 刷新所有观看者的可点击实体（动作增删后调用）
     * showClickableEntities 内部会检查 isClickable()，自动处理状态切换
     */
    public void refreshClickableEntitiesAll() {
        if (enabled) {
            getViewerPlayers().forEach(p -> {
                hideClickableEntities(p);
                showClickableEntities(p);
            });
        }
    }

    /**
     * 动作变化回调（由 HologramPage / HologramLine 在动作增删时调用）
     */
    public void onActionsChanged() {
        refreshClickableEntitiesAll();
    }

    /**
     * 传送可点击实体（委托给当前页的 pageTextRenderer）
     *
     * @param player 玩家
     */
    public void teleportClickableEntities(Player player) {
        HologramPage page = getPage(player);
        if (page == null) return;
        page.teleportClickableEntities(player);
    }

    /**
     * 传送所有可点击实体
     */
    public void teleportClickableEntitiesAll() {
        if (enabled) {
            getViewerPlayers().forEach(this::teleportClickableEntities);
        }
    }

    /*
     * 点击处理方法
     */

    /**
     * 处理点击
     * 
     * @param player 玩家
     * @param entityId 实体 ID
     * @param clickType 点击类型
     * @return 是否处理成功
     */
    public boolean onClick(Player player, int entityId, ClickType clickType) {
        WooHolograms plugin = WooHolograms.getInstance();
        return plugin.getHologramManager().getHologramByEntityId(entityId) == this
                && plugin.getPacketListener().handleClick(player, entityId, clickType, null);
    }

    /**
     * 检查实体 ID 是否属于此全息图
     * 
     * @param entityId 实体 ID
     * @return 是否属于此全息图
     */
    public boolean hasEntity(int entityId) {
        // 检查所有页面（page.hasEntity 已包含 pageTextRenderer 的所有实体 ID，含 Interaction）
        for (HologramPage page : pages) {
            if (page.hasEntity(entityId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取实体 ID 所属的页面
     * 
     * @param entityId 实体 ID
     * @return 页面，如果不存在返回 null
     */
    public HologramPage getPageByEntityId(int entityId) {
        for (HologramPage page : pages) {
            if (page.hasEntity(entityId)) {
                return page;
            }
        }
        return null;
    }

    /**
     * 处理玩家退出
     * 
     * @param player 玩家
     */
    public void worldLoaded(org.bukkit.World world) {
        synchronized (visibilityMutex) {
            if (location == null || destroyed) return;
            location.setWorld(world);
            realignLines();
            invalidateVisibility();
        }
    }

    public void onQuit(Player player) {
        synchronized (visibilityMutex) {
            hide(player);
            showPlayers.remove(player.getUniqueId());
            hidePlayers.remove(player.getUniqueId());
            viewerPages.remove(player.getUniqueId());
        }
    }

    /*
     * 存储方法
     */

    /**
     * 设置存储器
     * 
     * @param storage 存储器
     */
    public void setStorage(HologramStorage storage) {
        this.storage = storage;
    }

    /**
     * 保存（标记为 dirty，由后台任务批量异步保存）
     */
    public void save() {
        if (!saveToFile || storage == null) {
            return;
        }
        if (batching()) modified = true;
        else if (!destroyed && persistent) revision.incrementAndGet();
    }

    public void markDirty() {
        save();
    }

    public long revision() {
        return revision.get();
    }

    public boolean isDirty() {
        return saveToFile && persistent && !destroyed && revision.get() > persisted.get();
    }

    public void saved(long version) {
        persisted.accumulateAndGet(version, Math::max);
    }

    @Override
    public com.oolongho.holograms.api.hologram.HologramEditor edit() {
        return new HologramEditorImpl(this);
    }

    /**
     * 删除
     */
    public void delete() {
        WooHolograms.getInstance().getHologramManager().deleteIfCurrent(this);
    }

    /**
     * 启用
     */
    public void enable() {
        synchronized (visibilityMutex) {
            enabled = true;
            invalidateVisibility();
            showAll();
        }
        save();
    }

    /**
     * 禁用
     */
    public void disable() {
        synchronized (visibilityMutex) {
            hideAll();
            enabled = false;
            invalidateVisibility();
        }
        save();
    }

    /**
     * 销毁
     */
    public void destroy() {
        synchronized (visibilityMutex) {
            destroyed = true;
            bind(null);
            hideAll();
            enabled = false;
            viewerPages.clear();
            viewers.clear();
            hidePlayers.clear();
            showPlayers.clear();

            for (HologramPage page : pages) {
                page.destroy();
            }
            pages.clear();
        }
    }

    /*
     * 克隆方法
     */

    /**
     * 克隆全息图
     * 
     * @param name 新名称
     * @param location 新位置
     * @param temp 是否为临时全息图
     * @return 克隆的全息图
     */
    public Hologram clone(String name, Location location, boolean temp) {
        Hologram hologram = new Hologram(name, location, !temp);
        hologram.beginBatch();
        hologram.enabled = enabled;
        hologram.visible = visible;
        hologram.type = type;
        hologram.conditions = conditions;
        hologram.moveDuration = moveDuration;
        hologram.interaction = interaction;
        hologram.rotationTicks = rotationTicks;
        hologram.setAlignment(this.alignment);
        hologram.setBackgroundAlpha(this.backgroundAlpha);
        hologram.setBackgroundColor(this.backgroundColor);
        hologram.setLineWidth(this.lineWidth);
        hologram.setPermission(this.permission);
        hologram.setFacing(this.facing);
        hologram.pitch = this.pitch; // 直接字段复制，避免在无观看者的新克隆上触发 refreshAllViewers
        hologram.setDisplayRange(this.displayRange);
        hologram.setUpdateRange(this.updateRange);
        hologram.setUpdateInterval(this.updateInterval);
        hologram.setBillboard(this.billboard);
        hologram.setDoubleSided(this.doubleSided);
        hologram.setLineHeight(this.lineHeight);
        hologram.setScale(this.scaleX, this.scaleY, this.scaleZ);
        hologram.setTranslation(this.translationX, this.translationY, this.translationZ);
        hologram.setShadowRadius(this.shadowRadius);
        hologram.setShadowStrength(this.shadowStrength);
        hologram.setGlowColor(this.glowColor);
        hologram.setChromaBackground(this.chromaBackground);
        hologram.setChromaGlow(this.chromaGlow);
        hologram.setBrightness(this.brightness);
        hologram.addFlags(this.flags.toArray(new EnumFlag[this.flags.size()]));
        hologram.setDefaultVisibleState(this.defaultVisibleState);
        if (!temp) {
            hologram.showPlayers.addAll(this.showPlayers);
            hologram.hidePlayers.addAll(this.hidePlayers);
        }

        for (int i = 0; i < size(); i++) {
            HologramPage page = getPage(i);
            HologramPage clonePage = page.clone(hologram, i);
            if (hologram.pages.size() > i) {
                hologram.pages.set(i, clonePage);
            } else {
                hologram.pages.add(clonePage);
            }
        }

        hologram.endBatch();
        return hologram;
    }

    /*
     * 序列化方法
     */

    /**
     * 序列化为 Map
     * 
     * @return 序列化后的 Map
     */
    public Map<String, Object> serializeToMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("location", LocationUtil.toString(location));
        map.put("enabled", enabled);
        map.put("permission", permission == null || permission.isEmpty() ? null : permission);
        map.put("flags", flags.isEmpty() ? null : flags.stream().map(EnumFlag::name).collect(Collectors.toList()));
        map.put("display-range", displayRange);
        map.put("update-range", updateRange);
        map.put("update-interval", updateInterval);
        map.put("billboard", billboard != Billboard.CENTER ? billboard.getId() : null);
        map.put("facing", facing);
        map.put("alignment", alignment.getId());
        map.put("background-alpha", backgroundAlpha);
        map.put("background-color", backgroundColor);
        map.put("line-width", lineWidth);
        map.put("double-sided", doubleSided);
        map.put("scale-x", scaleX);
        map.put("scale-y", scaleY);
        map.put("scale-z", scaleZ);
        map.put("translation-x", translationX);
        map.put("translation-y", translationY);
        map.put("translation-z", translationZ);
        map.put("shadow-radius", shadowRadius);
        map.put("shadow-strength", shadowStrength);
        map.put("glow-color", glowColor);
        map.put("chroma-background", chromaBackground);
        map.put("chroma-glow", chromaGlow);
        if (brightness != null) {
            map.put("brightness", brightness.getSkyLight() + "," + brightness.getBlockLight());
        }
        map.put("pages", pages.stream().map(HologramPage::serializeToMap).collect(Collectors.toList()));
        return map;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Hologram hologram = (Hologram) o;
        return Objects.equals(name, hologram.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    @Override
    public String toString() {
        return "Hologram{" +
                "name='" + name + '\'' +
                ", enabled=" + enabled +
                ", pages=" + pages.size() +
                ", viewers=" + viewers.size() +
                '}';
    }

    /**
     * 显示给附近玩家
     */
    public void showToNearby() {
        invalidateVisibility();
    }

    /**
     * 从所有玩家隐藏
     */
    public void hideFromAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            hide(player);
        }
    }
}

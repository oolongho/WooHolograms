package com.oolongho.holograms.config;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.bukkit.configuration.file.FileConfiguration;

import com.oolongho.holograms.WooHolograms;

/**
 * 配置管理器
 * 负责加载和管理插件配置
 * 
 * 
 */
public class ConfigManager {

    private final WooHolograms plugin;
    private FileConfiguration config;

    // 基本设置
    private boolean debug;
    private String language;
    private int autoSaveInterval;

    // 默认值设置
    private double defaultDisplayRange;
    private double defaultUpdateRange;
    private int defaultUpdateInterval;
    private double defaultLineHeight;
    private int defaultBackgroundAlpha;
    private int defaultBackgroundColor;
    private int defaultLineWidth;

    // Display Entity 默认值
    private float defaultScaleX;
    private float defaultScaleY;
    private float defaultScaleZ;
    private double defaultTranslationX;
    private double defaultTranslationY;
    private double defaultTranslationZ;
    private float defaultShadowRadius;
    private float defaultShadowStrength;
    private int defaultGlowColor;
    private boolean defaultChromaBackground;
    private boolean defaultChromaGlow;

    // 性能设置
    private long renderInterval;

    // 动画设置
    private boolean animationEnabled;

    // 交互设置
    private boolean interactionEnabled;
    private int clickCooldownTicks;
    private volatile com.oolongho.holograms.action.ClickPolicy clickPolicy;

    public com.oolongho.holograms.action.ClickPolicy getClickPolicy() { return clickPolicy; }

    // 文本渲染设置
    private boolean textComponentRender;

    // 限制设置
    private int maxHologramsPerWorld;
    private int maxLinesPerHologram;

    // 渲染器缓存池设置
    private boolean rendererPoolEnabled;
    private int rendererPoolMaxSize;
    
    // 安全设置
    private List<String> commandBlacklist;
    private int maxInputLength;

    public ConfigManager(WooHolograms plugin) {
        this.plugin = plugin;
    }

    /**
     * 初始化配置
     */
    public void initialize() {
        plugin.saveDefaultConfig();
        config = plugin.getConfig();
        loadValues();
    }

    /**
     * 加载配置值
     */
    private void loadValues() {
        // 基本设置
        debug = config.getBoolean("settings.debug", false);
        language = config.getString("settings.language", "zh-CN");
        // 自动保存间隔（秒），控制 dirty 全息图的批量落盘周期；0 表示禁用自动保存
        autoSaveInterval = Math.max(0, config.getInt("settings.auto-save-interval", 300));

        // 默认值设置
        defaultDisplayRange = config.getDouble("defaults.display-range", 48.0);
        defaultUpdateRange = config.getDouble("defaults.update-range", 48.0);
        defaultUpdateInterval = config.getInt("defaults.update-interval", 0);
        defaultLineHeight = config.getDouble("defaults.line-height", 0.3);
        defaultBackgroundAlpha = config.getInt("defaults.default-background-alpha", 128);
        defaultBackgroundColor = config.getInt("defaults.default-background-color", 0);
        defaultLineWidth = config.getInt("defaults.default-line-width", 300);

        // Display Entity 默认值
        defaultScaleX = (float) config.getDouble("defaults.default-scale-x", 1.0);
        defaultScaleY = (float) config.getDouble("defaults.default-scale-y", 1.0);
        defaultScaleZ = (float) config.getDouble("defaults.default-scale-z", 1.0);
        defaultTranslationX = config.getDouble("defaults.default-translation-x", 0.0);
        defaultTranslationY = config.getDouble("defaults.default-translation-y", 0.0);
        defaultTranslationZ = config.getDouble("defaults.default-translation-z", 0.0);
        defaultShadowRadius = (float) config.getDouble("defaults.default-shadow-radius", 0.0);
        defaultShadowStrength = (float) config.getDouble("defaults.default-shadow-strength", 1.0);
        defaultGlowColor = config.getInt("defaults.default-glow-color", -1);
        defaultChromaBackground = config.getBoolean("defaults.default-chroma-background", false);
        defaultChromaGlow = config.getBoolean("defaults.default-chroma-glow", false);

        // 性能设置
        renderInterval = Math.clamp(config.getLong("performance.render-interval", 2L), 1L, 1200L);
        com.oolongho.holograms.util.PlaceholderUtil.configure(config);

        // 动画设置
        animationEnabled = config.getBoolean("animation.enabled", true);

        // 交互设置
        interactionEnabled = config.getBoolean("interaction.enabled", true);
        // 点击冷却按 tick 配置（20 tick = 1 秒），消费方使用毫秒
        clickPolicy = new com.oolongho.holograms.action.ClickPolicy(config.getString("interaction.cooldown-scope", "PLAYER"),
                config.getBoolean("interaction.fallback-to-page", true), config.getBoolean("interaction.execute-both", false),
                config.getDouble("interaction.max-distance", 6));
        clickCooldownTicks = Math.max(0, config.getInt("interaction.click-cooldown", 10));

        // 文本渲染设置
        textComponentRender = config.getBoolean("text.component-render", true);

        // 限制设置
        maxHologramsPerWorld = Math.max(1, config.getInt("limits.max-holograms-per-world", 100));
        maxLinesPerHologram = Math.max(1, config.getInt("limits.max-lines-per-hologram", 20));

        // 渲染器缓存池设置
        rendererPoolEnabled = config.getBoolean("renderer-pool.enabled", true);
        rendererPoolMaxSize = config.getInt("renderer-pool.max-size", 100);
        
        // 安全设置
        commandBlacklist = config.getStringList("security.command-blacklist");
        if (commandBlacklist.isEmpty()) {
            commandBlacklist = new ArrayList<>(java.util.Arrays.asList(
                    "op", "deop", "stop", "reload", "save-all", "save-off", "save-on",
                    "whitelist", "ban", "ban-ip", "pardon", "pardon-ip", "kick",
                    "execute", "function", "debug", "perf"
            ));
        }
        maxInputLength = config.getInt("security.max-input-length", 256);
    }

    /**
     * 重新加载配置
     */
    public void reload() {
        plugin.reloadConfig();
        config = plugin.getConfig();
        loadValues();
    }

    /**
     * 保存配置
     */
    public void save() {
        try {
            config.save(new File(plugin.getDataFolder(), "config.yml"));
        } catch (IOException e) {
            plugin.getLogger().severe(() -> "无法保存配置文件: " + e.getMessage());
        }
    }

    /*
     * Getter 方法
     */

    public boolean isDebug() {
        return debug;
    }

    public String getLanguage() {
        return language;
    }

    public int getAutoSaveInterval() {
        return autoSaveInterval;
    }

    public double getDefaultDisplayRange() {
        return defaultDisplayRange;
    }

    public double getDefaultUpdateRange() {
        return defaultUpdateRange;
    }

    public int getDefaultUpdateInterval() {
        return defaultUpdateInterval;
    }

    public double getDefaultLineHeight() {
        return defaultLineHeight;
    }

    public int getDefaultBackgroundAlpha() {
        return defaultBackgroundAlpha;
    }

    public int getDefaultBackgroundColor() {
        return defaultBackgroundColor;
    }

    public int getDefaultLineWidth() {
        return defaultLineWidth;
    }

    public float getDefaultScaleX() {
        return defaultScaleX;
    }

    public float getDefaultScaleY() {
        return defaultScaleY;
    }

    public float getDefaultScaleZ() {
        return defaultScaleZ;
    }

    public double getDefaultTranslationX() {
        return defaultTranslationX;
    }

    public double getDefaultTranslationY() {
        return defaultTranslationY;
    }

    public double getDefaultTranslationZ() {
        return defaultTranslationZ;
    }

    public float getDefaultShadowRadius() {
        return defaultShadowRadius;
    }

    public float getDefaultShadowStrength() {
        return defaultShadowStrength;
    }

    public int getDefaultGlowColor() {
        return defaultGlowColor;
    }

    public boolean isDefaultChromaBackground() {
        return defaultChromaBackground;
    }

    public boolean isDefaultChromaGlow() {
        return defaultChromaGlow;
    }

    public long getRenderInterval() {
        return renderInterval;
    }

    public boolean isAnimationEnabled() {
        return animationEnabled;
    }

    public boolean isInteractionEnabled() {
        return interactionEnabled;
    }

    /**
     * 获取点击冷却（tick）
     */
    public int getClickCooldownTicks() {
        return clickCooldownTicks;
    }

    /**
     * 获取点击冷却（毫秒），供基于 System.currentTimeMillis() 的冷却判定使用
     */
    public long getClickCooldownMs() {
        return clickCooldownTicks * 50L;
    }

    /**
     * 是否启用文本 Component 直通渲染（渐变/点击/悬浮/字体标签完整保留，网络包更小）
     */
    public boolean isTextComponentRender() {
        return textComponentRender;
    }

    public int getMaxHologramsPerWorld() {
        return maxHologramsPerWorld;
    }

    public int getMaxLinesPerHologram() {
        return maxLinesPerHologram;
    }

    public boolean isRendererPoolEnabled() {
        return rendererPoolEnabled;
    }

    public int getRendererPoolMaxSize() {
        return rendererPoolMaxSize;
    }
    
    public List<String> getCommandBlacklist() {
        return commandBlacklist;
    }
    
    public int getMaxInputLength() {
        return maxInputLength;
    }
    
    public boolean isCommandBlacklisted(String command) {
        if (command == null || command.isEmpty()) {
            return false;
        }
        String cmd = command.toLowerCase().split(" ")[0].replace("/", "");
        return commandBlacklist.contains(cmd);
    }

    /**
     * 获取全局更新任务间隔（tick），即 performance.render-interval
     * 该任务驱动动画/占位符文本刷新与视距可见性检测
     * @return 更新间隔（tick）
     */
    public long getUpdateInterval() {
        return renderInterval;
    }

    /**
     * 获取可视距离（兼容旧方法）
     * @return 可视距离
     */
    public double getViewDistance() {
        return defaultDisplayRange;
    }

    /**
     * 获取原始配置
     * @return 配置对象
     */
    public FileConfiguration getConfig() {
        return config;
    }

    /**
     * 是否启用 DecentHolograms 伪装层
     * @return true 表示其他插件可将 WooHolograms 识别为 DecentHolograms
     */
    public boolean isDecentHologramsCompatEnabled() {
        return config.getBoolean("compat.decentholograms", true);
    }
}

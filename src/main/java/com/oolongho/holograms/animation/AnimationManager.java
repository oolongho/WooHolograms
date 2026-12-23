package com.oolongho.holograms.animation;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.animation.custom.CustomTextAnimation;
import com.oolongho.holograms.animation.text.BlinkAnimation;
import com.oolongho.holograms.animation.text.GradientAnimation;
import com.oolongho.holograms.animation.text.ScrollAnimation;
import com.oolongho.holograms.animation.text.TypewriterAnimation;
import com.oolongho.holograms.animation.text.WaveAnimation;
import com.oolongho.holograms.util.Profiler;

import java.io.File;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 动画管理器
 * 参考 DecentHolograms 的 AnimationManager 实现
 * 负责动画的注册、管理和文本解析
 * 
 */
public class AnimationManager {

    /**
     * 动画匹配模式
     * 格式: {#ANIM:name:args}text{/#ANIM} 或 <#ANIM:name:args>text</#ANIM>
     */
    private static final Pattern ANIMATION_PATTERN = Pattern.compile("[<{]#?ANIM:(\\w+)(:\\S+)?[}>](.*?)[<{]/#?ANIM[}>]");

    /**
     * 插件实例
     */
    private final WooHolograms plugin;

    /**
     * 动画映射表
     */
    private final Map<String, TextAnimation> animationMap;

    /**
     * 当前步骤计数器
     */
    private final Map<String, TextAnimation> extensions = new ConcurrentHashMap<>();
    private final AtomicLong step;
    private final java.util.Set<String> failed = ConcurrentHashMap.newKeySet();

    /**
     * 构造函数
     * 
     * @param plugin 插件实例
     */
    public AnimationManager(WooHolograms plugin) {
        this.plugin = plugin;
        this.animationMap = new ConcurrentHashMap<>();
        this.step = new AtomicLong(0);
    }

    /**
     * 重载动画管理器
     */
    public synchronized void reload() {
        this.animationMap.clear();

        // 注册内置动画
        registerAnimation(new TypewriterAnimation());
        registerAnimation(new WaveAnimation());
        registerAnimation(new BlinkAnimation());
        registerAnimation(new ScrollAnimation());
        registerAnimation(new GradientAnimation());

        this.step.set(0);
        failed.clear();

        loadCustomAnimations();
        extensions.values().forEach(this::registerAnimation);
    }
    
    /**
     * 加载动画
     */
    public void loadAnimations() {
        reload();
    }
    
    /**
     * 清理动画管理器
     */
    public synchronized void clear() {
        extensions.clear();
        this.animationMap.clear();
    }

    /**
     * 执行一次 tick
     */
    public void tick(int elapsedTicks) {
        step.addAndGet(elapsedTicks);
    }

    /**
     * 获取当前步骤
     * 
     * @return 当前步骤
     */
    public long getStep() {
        return step.get();
    }

    /**
     * 解析文本中的动画
     * 
     * @param string 原始文本
     * @return 解析后的文本
     */
    public String parseTextAnimations(String string) {
        if (string == null || string.isEmpty()) {
            return string;
        }

        // animation.enabled = false 时全局禁用动画，文本原样返回
        if (!plugin.getConfigManager().isAnimationEnabled()) {
            return string;
        }

        Profiler profiler = Profiler.getInstance();
        if (profiler.isEnabled()) profiler.start("animation.parse");
        try {

        Matcher matcher = ANIMATION_PATTERN.matcher(string);
        StringBuilder sb = new StringBuilder();
        boolean found = false;

        while (matcher.find()) {
            found = true;
            String animationName = matcher.group(1);
            String args = matcher.group(2);
            String text = matcher.group(3);

            TextAnimation animation = getAnimation(animationName);
            if (animation != null) {
                String[] argsArray = args == null ? new String[0] : args.substring(1).split(",");
                try {
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(animation.animate(text, getStep(), argsArray)));
                } catch (RuntimeException error) {
                    if (failed.add(animationName)) plugin.getLogger().warning("Animation " + animationName + ": " + error);
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(text));
                }
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group()));
            }
        }

        if (!found) {
            return string;
        }

        matcher.appendTail(sb);
        return sb.toString();

        } finally {
            if (profiler.isEnabled()) profiler.stop("animation.parse");
        }
    }

    /**
     * 检查文本是否包含动画
     * 
     * @param string 文本
     * @return 是否包含动画
     */
    public boolean containsAnimations(String string) {
        if (string == null || string.isEmpty()) {
            return false;
        }
        Matcher matcher = ANIMATION_PATTERN.matcher(string);
        return matcher.find();
    }

    /**
     * 注册动画
     * 
     * @param name 动画名称
     * @param animation 动画实例
     * @return 被替换的动画（如果存在）
     */
    public synchronized TextAnimation registerAnimation(String name, TextAnimation animation) {
        String key = name.toLowerCase(java.util.Locale.ROOT);
        TextAnimation previous = extensions.put(key, animation);
        if (previous != null) animationMap.values().removeIf(value -> value == previous);
        registerAnimation(animation);
        animationMap.put(key, animation);
        return previous;
    }

    /**
     * 注册动画
     * 
     * @param animation 动画实例
     * @return 被替换的动画（如果存在）
     */
    public synchronized void updateCustom(String name, CustomTextAnimation replacement) {
        String key = name.toLowerCase(java.util.Locale.ROOT);
        if (extensions.containsKey(key)) return;
        if (replacement == null) {
            if (animationMap.get(key) instanceof CustomTextAnimation) animationMap.remove(key);
        } else {
            replacement.startAt(getStep());
            registerAnimation(replacement);
        }
    }

    public TextAnimation registerAnimation(TextAnimation animation) {
        for (String alias : animation.getAliases()) {
            animationMap.putIfAbsent(alias.toLowerCase(java.util.Locale.ROOT), animation);
        }
        return animationMap.put(animation.getName().toLowerCase(java.util.Locale.ROOT), animation);
    }

    /**
     * 注销动画
     * 
     * @param name 动画名称
     * @return 被移除的动画
     */
    public synchronized TextAnimation unregisterAnimation(String name) {
        String key = name.toLowerCase(java.util.Locale.ROOT);
        TextAnimation previous = extensions.remove(key);
        if (previous == null) return animationMap.remove(key);
        animationMap.values().removeIf(value -> value == previous);
        return previous;
    }

    /**
     * 获取动画
     * 
     * @param name 动画名称
     * @return 动画实例
     */
    public TextAnimation getAnimation(String name) {
        if (name == null) {
            return null;
        }
        return animationMap.get(name.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * 检查动画是否存在
     * 
     * @param name 动画名称
     * @return 是否存在
     */
    public boolean hasAnimation(String name) {
        return animationMap.containsKey(name.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * 获取所有动画
     * 
     * @return 动画集合
     */
    public Collection<TextAnimation> getAnimations() {
        return java.util.Set.copyOf(animationMap.values());
    }

    /**
     * 获取动画数量
     * 
     * @return 动画数量
     */
    public int getAnimationCount() {
        return getAnimations().size();
    }

    /**
     * 加载自定义动画
     */
    private void loadCustomAnimations() {
        File folder = new File(plugin.getDataFolder(), "animations");
        if (!folder.exists()) {
            folder.mkdirs();
            return;
        }

        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null || files.length == 0) {
            return;
        }

        int counter = 0;
        plugin.getLogger().info("正在加载自定义动画...");

        for (File file : files) {
            String fileName = file.getName();
            try {
                TextAnimation animation = CustomTextAnimation.fromFile(file);
                if (animation != null) {
                    registerAnimation(animation);
                    counter++;
                    plugin.getLogger().info("已加载动画: " + animation.getName());
                }
            } catch (Exception e) {
                plugin.getLogger().warning("无法从文件加载动画 '" + fileName + "': " + e.getMessage());
            }
        }

        if (counter > 0) {
            plugin.getLogger().info("已加载 " + counter + " 个自定义动画");
        }
    }
}

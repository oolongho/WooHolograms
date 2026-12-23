package com.oolongho.holograms.animation;

import com.oolongho.holograms.util.ColorUtil;
import com.oolongho.holograms.util.TextUtil;

import java.util.Map;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 文本动画抽象类
 * 参考 DecentHolograms 的 TextAnimation 实现
 * 用于处理文本相关的动画效果
 *
 */
public abstract class TextAnimation extends Animation implements com.oolongho.holograms.api.animation.TextAnimation {

    /**
     * 预编译帧缓存：key 为 text+args 组合，value 为帧数组
     */
    private record FrameKey(String text, List<String> args) {}
    private final Map<FrameKey, String[]> precompiledFrames = new LinkedHashMap<>(32, 0.75f, true);
    private int cachedCharacters;
    private static final int MAX_CHARACTERS = 262144;

    /**
     * 构造函数
     *
     * @param name 动画名称
     * @param speed 动画速度
     * @param pause 暂停时间
     */
    protected TextAnimation(String name, int speed, int pause) {
        super(name, speed, pause);
    }

    /**
     * 构造函数（带别名）
     *
     * @param name 动画名称
     * @param speed 动画速度
     * @param pause 暂停时间
     * @param aliases 别名数组
     */
    protected TextAnimation(String name, int speed, int pause, String... aliases) {
        super(name, speed, pause, aliases);
    }

    /**
     * 执行动画效果
     *
     * @param string 原始文本
     * @param step 当前步骤
     * @param args 动画参数
     * @return 动画处理后的文本
     */
    public abstract String animate(String string, long step, String... args);


    /**
     * 预编译动画帧
     * 子类实现此方法，将动画所有可能的帧一次性计算并返回
     *
     * @param text 原始文本
     * @param args 动画参数
     * @return 预编译的帧数组
     */
    protected abstract String[] precompile(String text, String... args);

    /**
     * 获取预编译帧
     * 首次调用时触发预编译，后续直接从缓存获取
     *
     * @param text 原始文本
     * @param args 动画参数
     * @return 预编译的帧数组
     */
    public String[] getPrecompiledFrames(String text, String... args) {
        FrameKey key = new FrameKey(text, args == null ? List.of() : List.of(args));
        synchronized (this) {
            String[] cached = precompiledFrames.get(key);
            if (cached != null) return cached;
        }
        String[] frames = precompile(text, args);
        if (frames == null || frames.length == 0) return frames;
        int weight = weight(frames);
        if (weight > MAX_CHARACTERS / 4) return frames;
        synchronized (this) {
            if (precompiledFrames.putIfAbsent(key, frames) == null) cachedCharacters += weight;
            while (cachedCharacters > MAX_CHARACTERS || precompiledFrames.size() > 256) {
                var iterator = precompiledFrames.values().iterator();
                cachedCharacters -= weight(iterator.next());
                iterator.remove();
            }
        }
        return frames;
    }

    private static int weight(String[] frames) {
        int total = frames.length;
        for (String frame : frames) total += frame.length();
        return total;
    }

    public synchronized int cachedTemplates() {
        return precompiledFrames.size();
    }

    /**
     * 清除预编译缓存
     */
    public synchronized void clearPrecompiled() {
        cachedCharacters = 0;
        precompiledFrames.clear();
    }

    /**
     * 移除文本中的特殊颜色代码
     * 
     * @param string 原始文本
     * @return 清理后的文本
     */
    protected String stripSpecialColors(String string) {
        if (string == null) {
            return "";
        }
        return TextUtil.stripColor(string);
    }

    /**
     * 提取文本中的特殊格式代码（加粗、斜体、下划线、删除线、混淆等）
     * 参考 DecentHolograms 的 StripColorUtil.extractSpecialColorsFormatting
     * 
     * @param string 原始文本
     * @return 提取出的格式代码字符串（如 "&l&n"）
     */
    protected String extractFormattingCodes(String string) {
        if (string == null || string.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < string.length(); i++) {
            char c = string.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < string.length()) {
                char next = string.charAt(i + 1);
                if (isFormattingChar(next)) {
                    result.append(c).append(next);
                    i++;
                }
            }
        }
        return result.toString();
    }

    private boolean isFormattingChar(char c) {
        // k=混淆, l=加粗, m=删除线, n=下划线, o=斜体, r=重置
        char lower = Character.toLowerCase(c);
        return lower == 'k' || lower == 'l' || lower == 'm' || lower == 'n' || lower == 'o' || lower == 'r';
    }

    /**
     * 获取文本的实际长度（不包含颜色代码）
     * 
     * @param string 文本
     * @return 实际长度
     */
    protected int getTextLength(String string) {
        return TextUtil.getLength(string);
    }

    /**
     * 处理颜色代码
     * 
     * @param string 文本
     * @return 处理后的文本
     */
    protected String colorize(String string) {
        return ColorUtil.colorize(string);
    }
}

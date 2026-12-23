package com.oolongho.holograms.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 变量替换工具类
 * 支持在行内容中使用变量
 *
 * 
 */
public class PlaceholderUtil {

    private static final com.oolongho.holograms.api.registry.DisplayData DATA = new com.oolongho.holograms.api.registry.DisplayData();

    public static com.oolongho.holograms.api.registry.DisplayData displayData() { return DATA; }
    public static void shutdown() { DATA.clear(); CACHE.clear(); }

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{([^}]+)}|%([^%]+)%");
    
    private static final Map<String, Function<Player, String>> BUILTIN_PLACEHOLDERS = new HashMap<>();
    
    static {
        BUILTIN_PLACEHOLDERS.put("player", Player::getName);
        BUILTIN_PLACEHOLDERS.put("player_name", Player::getName);
        BUILTIN_PLACEHOLDERS.put("player_uuid", p -> p.getUniqueId().toString());
        BUILTIN_PLACEHOLDERS.put("player_displayname", p -> p.getDisplayName());
        BUILTIN_PLACEHOLDERS.put("player_x", p -> String.valueOf(p.getLocation().getBlockX()));
        BUILTIN_PLACEHOLDERS.put("player_y", p -> String.valueOf(p.getLocation().getBlockY()));
        BUILTIN_PLACEHOLDERS.put("player_z", p -> String.valueOf(p.getLocation().getBlockZ()));
        BUILTIN_PLACEHOLDERS.put("player_world", p -> p.getWorld().getName());
        BUILTIN_PLACEHOLDERS.put("player_health", p -> String.valueOf((int) p.getHealth()));
        BUILTIN_PLACEHOLDERS.put("player_max_health", p -> String.valueOf((int) p.getMaxHealth()));
        BUILTIN_PLACEHOLDERS.put("player_level", p -> String.valueOf(p.getLevel()));
        BUILTIN_PLACEHOLDERS.put("player_exp", p -> String.valueOf((int) (p.getExp() * 100)));
        BUILTIN_PLACEHOLDERS.put("player_food", p -> String.valueOf(p.getFoodLevel()));
        BUILTIN_PLACEHOLDERS.put("player_gamemode", p -> p.getGameMode().name());
    }
    
    /**
     * 替换文本中的变量
     *
     * @param text   原始文本
     * @param player 玩家（用于获取玩家相关变量）
     * @return 替换后的文本
     */
    public static String replace(String text, Player player) {
        if (text == null || text.isEmpty()) {
            return text;
        }

        Profiler profiler = Profiler.getInstance();
        if (profiler.isEnabled()) profiler.start("placeholder");
        try {

            if (player == null || text.indexOf('%') < 0 && text.indexOf('{') < 0) return text;
            return compile(text).resolve(player);
        } finally {
            if (profiler.isEnabled()) profiler.stop("placeholder");
        }
    }

    private record Entry(String value, long until) {}
    private record Rule(int interval, boolean shared) {}
    private record Segment(String value, String key) {}
    private static final java.util.UUID GLOBAL = new java.util.UUID(0, 0);
    private static final Map<java.util.UUID, Map<String, Entry>> CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Map<String, Rule> rules = Map.of();
    private static volatile Rule defaultRule = new Rule(1, false);
    private static volatile int limit = 256;
    private static volatile long tick;

    public static void configure(org.bukkit.configuration.Configuration config) {
        CACHE.clear();
        Map<String, Rule> next = new HashMap<>();
        var section = config.getConfigurationSection("placeholders.rules");
        if (section != null) for (String key : section.getKeys(false)) {
            next.put(key, new Rule(Math.max(0, section.getInt(key + ".interval", 1)),
                    "global".equalsIgnoreCase(section.getString(key + ".scope"))));
        }
        rules = Map.copyOf(next);
        limit = Math.max(1, config.getInt("placeholders.cache.max-entries", 256));
        defaultRule = new Rule(Math.max(0, config.getInt("placeholders.default-interval", 1)), false);
    }

    public static void tick(long now) { tick = now; }
    public static void clear(java.util.UUID player) { CACHE.remove(player); }
    public static int entries() { return CACHE.values().stream().mapToInt(Map::size).sum(); }

    public static final class Template {
        private final java.util.List<Segment> parts;
        private Template(java.util.List<Segment> parts) { this.parts = parts; }
        public String resolve(Player player) {
            StringBuilder output = new StringBuilder();
            for (Segment part : parts) output.append(part.key == null ? part.value : resolveToken(part, player));
            return output.toString();
        }
    }

    public static Template compile(String input) {
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(input);
        java.util.List<Segment> parts = new java.util.ArrayList<>();
        int cursor = 0;
        while (matcher.find()) {
            if (cursor < matcher.start()) parts.add(new Segment(input.substring(cursor, matcher.start()), null));
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            parts.add(new Segment(matcher.group(), key.toLowerCase(java.util.Locale.ROOT)));
            cursor = matcher.end();
        }
        if (cursor < input.length()) parts.add(new Segment(input.substring(cursor), null));
        return new Template(java.util.List.copyOf(parts));
    }

    private static String resolveToken(Segment token, Player player) {
        if (token.key.startsWith("board:")) {
            int separator = token.key.lastIndexOf(':');
            if (separator <= 6) return token.value;
            try {
                return DATA.row(token.key.substring(6, separator), Integer.parseInt(token.key.substring(separator + 1)));
            } catch (NumberFormatException invalid) {
                return token.value;
            }
        }
        var builtin = BUILTIN_PLACEHOLDERS.get(token.key);
        if (builtin == null && !token.value.startsWith("%")) return token.value;
        Rule rule = rules.getOrDefault(token.key, defaultRule);
        var owner = rule.shared && builtin == null ? GLOBAL : player.getUniqueId();
        var values = CACHE.computeIfAbsent(owner, ignored -> new java.util.concurrent.ConcurrentHashMap<>());
        long now = tick;
        Entry previous = values.get(token.value);
        if (previous != null && previous.until > now) {
            Profiler.getInstance().count("placeholder.hit", 1);
            return previous.value;
        }
        Profiler.getInstance().count("placeholder.resolve", 1);
        String resolved = token.value;
        if (builtin != null) resolved = builtin.apply(player);
        else if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            resolved = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, token.value);
        }
        if (rule.interval > 0) {
            if (values.size() >= limit) values.clear();
            values.put(token.value, new Entry(resolved, now + rule.interval));
        }
        return resolved;
    }

    /**
     * 检查文本是否包含变量
     *
     * @param text 文本
     * @return 是否包含变量
     */
    public static boolean containsPlaceholder(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return PLACEHOLDER_PATTERN.matcher(text).find();
    }
    
    /**
     * 获取所有内置变量列表（用于 TAB 补全）
     *
     * @return 变量列表
     */
    public static Map<String, String> getBuiltinPlaceholders() {
        Map<String, String> result = new HashMap<>();
        result.put("{player}", "玩家名称");
        result.put("{player_name}", "玩家名称");
        result.put("{player_uuid}", "玩家 UUID");
        result.put("{player_displayname}", "玩家显示名称");
        result.put("{player_x}", "玩家 X 坐标");
        result.put("{player_y}", "玩家 Y 坐标");
        result.put("{player_z}", "玩家 Z 坐标");
        result.put("{player_world}", "玩家所在世界");
        result.put("{player_health}", "玩家生命值");
        result.put("{player_max_health}", "玩家最大生命值");
        result.put("{player_level}", "玩家等级");
        result.put("{player_exp}", "玩家经验值百分比");
        result.put("{player_food}", "玩家饥饿值");
        result.put("{player_gamemode}", "玩家游戏模式");
        return result;
    }
}

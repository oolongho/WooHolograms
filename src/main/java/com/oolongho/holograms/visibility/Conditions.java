package com.oolongho.holograms.visibility;

import com.oolongho.holograms.util.PlaceholderUtil;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Conditions {
    private static final Set<String> TYPES = Set.of("permission", "world", "level", "gamemode", "time", "weather", "sneak", "item", "placeholder");
    private static final Set<String> OPERATORS = Set.of("=", "==", "!=", ">", ">=", "<", "<=", "contains");

    private Conditions() {}

    public static List<Map<?, ?>> read(Object input) {
        return read(input, 0);
    }

    private static List<Map<?, ?>> read(Object input, int depth) {
        if (input == null && depth == 0) return List.of();
        if (depth > 16 || !(input instanceof List<?> list) || (depth > 0 && list.isEmpty())) {
            throw new IllegalArgumentException("Invalid condition group");
        }
        List<Map<?, ?>> result = new java.util.ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> rule)) throw new IllegalArgumentException("Expected condition map");
            String type = type(rule);
            if (Set.of("all", "any", "not").contains(type)) {
                result.add(Map.of(type, read(rule.get(type), depth + 1)));
            } else {
                if (!TYPES.contains(type) || rule.get("value") == null || !OPERATORS.contains(operator(rule))
                        || type.equals("permission") && !Set.of("=", "==", "!=").contains(operator(rule))
                        || type.equals("placeholder") && !(rule.get("key") instanceof String)) {
                    throw new IllegalArgumentException("Invalid condition: " + rule);
                }
                result.add(java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(rule)));
            }
        }
        return List.copyOf(result);
    }

    private static String type(Map<?, ?> rule) {
        if (rule.size() == 1) return rule.keySet().iterator().next().toString();
        return String.valueOf(rule.get("type")).toLowerCase(Locale.ROOT);
    }

    private static String operator(Map<?, ?> rule) {
        return rule.containsKey("op") ? rule.get("op").toString() : "=";
    }

    public static boolean matches(List<Map<?, ?>> rules, Player player) {
        for (Map<?, ?> rule : rules) if (!test(rule, player)) return false;
        return true;
    }

    @SuppressWarnings("unchecked")
    private static boolean test(Map<?, ?> rule, Player player) {
        String type = type(rule);
        if (rule.containsKey(type)) {
            List<Map<?, ?>> children = (List<Map<?, ?>>) rule.get(type);
            return switch (type) {
                case "all" -> matches(children, player);
                case "any" -> children.stream().anyMatch(child -> test(child, player));
                case "not" -> !matches(children, player);
                default -> false;
            };
        }
        String expected = rule.get("value").toString();
        if (type.equals("permission")) return player.hasPermission(expected) != operator(rule).equals("!=");
        String actual = switch (type) {
            case "world" -> player.getWorld().getName();
            case "level" -> Integer.toString(player.getLevel());
            case "gamemode" -> player.getGameMode().name();
            case "time" -> Long.toString(player.getWorld().getTime());
            case "weather" -> player.getWorld().isThundering() ? "thunder" : player.getWorld().hasStorm() ? "rain" : "clear";
            case "sneak" -> Boolean.toString(player.isSneaking());
            case "item" -> player.getInventory().getItemInMainHand().getType().name();
            case "placeholder" -> PlaceholderUtil.replace(rule.get("key").toString(), player);
            default -> null;
        };
        return actual != null && compare(actual, operator(rule), expected);
    }

    static boolean compare(String actual, String operator, String expected) {
        if (operator.equals("!=")) return !actual.equalsIgnoreCase(expected);
        if (operator.equals("=") || operator.equals("==")) return actual.equalsIgnoreCase(expected);
        if (operator.equals("contains")) return actual.contains(expected);
        try {
            double left = Double.parseDouble(actual);
            double right = Double.parseDouble(expected);
            if (!Double.isFinite(left) || !Double.isFinite(right)) return false;
            return switch (operator) {
                case ">" -> left > right;
                case ">=" -> left >= right;
                case "<" -> left < right;
                case "<=" -> left <= right;
                default -> false;
            };
        } catch (NumberFormatException invalid) {
            return false;
        }
    }
}

package com.oolongho.holograms.action;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record InteractionSettings(Map<String, Object> values) {
    public static final List<String> SCOPES = List.of("PLAYER", "HOLOGRAM", "PAGE", "LINE", "CLICK");
    public static final InteractionSettings DEFAULT = new InteractionSettings(Map.of());

    public InteractionSettings {
        values = Map.copyOf(values);
        for (var entry : values.entrySet()) {
            Object value = entry.getValue();
            boolean valid = switch (entry.getKey()) {
                case "enabled", "attack", "offhand", "debug", "both", "fallback", "line-routing", "non-text", "through" -> value instanceof Boolean;
                case "scope" -> SCOPES.contains(value);
                case "cooldown" -> value instanceof Number ticks && ticks.doubleValue() == ticks.intValue() && ticks.intValue() >= 0 && ticks.intValue() <= 72000;
                case "width", "height" -> value instanceof Number size && size.doubleValue() >= 0.01 && size.doubleValue() <= 64;
                case "x", "y", "z" -> value instanceof Number offset && Math.abs(offset.doubleValue()) <= 64;
                default -> true;
            };
            if (!valid) throw new IllegalArgumentException(entry.getKey());
        }
    }

    public InteractionSettings with(String key, Object value) {
        var next = new LinkedHashMap<>(values);
        if (value == null) next.remove(key); else next.put(key, value);
        return new InteractionSettings(next);
    }

    public boolean enabled() { return flag("enabled", true); }
    public boolean flag(String key, boolean fallback) { return (boolean) values.getOrDefault(key, fallback); }
    public float dimension(String key, float fallback) { return ((Number) values.getOrDefault(key, fallback)).floatValue(); }
    public int cooldown(int fallback) { return ((Number) values.getOrDefault("cooldown", fallback)).intValue(); }
    public ClickPolicy policy(ClickPolicy global) {
        if (values.isEmpty()) return global;
        return new ClickPolicy((String) values.getOrDefault("scope", global.scope()), flag("fallback", global.fallback()),
                flag("both", global.both()), global.reach());
    }
}

package com.oolongho.holograms.gui;

import com.oolongho.holograms.visibility.Conditions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class ConditionDraft {
    static final List<String> GROUPS = List.of("all", "any", "not");
    final List<Map<?, ?>> rules = new ArrayList<>();

    ConditionDraft(List<Map<?, ?>> original) {
        for (var rule : original) rules.add(copy(rule));
    }

    static String group(Map<?, ?> rule) {
        for (String key : GROUPS) if (rule.containsKey(key) && rule.size() == 1) return key;
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<Map<?, ?>> children(Map<?, ?> rule) {
        return (List<Map<?, ?>>) rule.get(group(rule));
    }

    static Map<?, ?> copy(Map<?, ?> rule) {
        String key = group(rule);
        return key == null ? new java.util.LinkedHashMap<>(rule) : Map.of(key, new ConditionDraft(children(rule)).rules);
    }

    List<Map<?, ?>> validated() { return Conditions.read(rules); }
}

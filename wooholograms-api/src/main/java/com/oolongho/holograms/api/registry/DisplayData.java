package com.oolongho.holograms.api.registry;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;

public final class DisplayData {
    private final Map<String, List<String>> boards = new ConcurrentHashMap<>();

    public void publish(String name, List<String> rows) {
        if (!name.matches("[a-zA-Z0-9_-]{1,64}") || rows.size() > 1000) throw new IllegalArgumentException(name);
        boards.put(name.toLowerCase(Locale.ROOT), List.copyOf(rows));
    }

    public void remove(String name) { boards.remove(name.toLowerCase(Locale.ROOT)); }
    public void clear() { boards.clear(); }

    public String row(String name, int rank) {
        var rows = boards.get(name.toLowerCase(Locale.ROOT));
        return rows == null || rank <= 0 || rank > rows.size() ? "" : rows.get(rank - 1);
    }
}

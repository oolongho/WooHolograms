package com.oolongho.holograms.visibility;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class SpatialIndex<T> {
    private record Cell(String world, int column, int row) {}
    private final Map<Cell, Set<T>> cells = new HashMap<>();
    private final Map<T, Set<Cell>> memberships = new HashMap<>();
    private volatile long revision;

    public synchronized void put(T value, String world, double positionX, double positionZ, double range) {
        if (!Double.isFinite(positionX) || !Double.isFinite(positionZ) || !Double.isFinite(range) || range < 0) {
            throw new IllegalArgumentException("Invalid spatial bounds");
        }
        remove(value);
        Set<Cell> keys = new HashSet<>();
        if (range > 256) {
            keys.add(new Cell(world, Integer.MIN_VALUE, 0));
        } else {
            for (int column = cell(positionX - range); column <= cell(positionX + range); column++) {
                for (int row = cell(positionZ - range); row <= cell(positionZ + range); row++) {
                    keys.add(new Cell(world, column, row));
                }
            }
        }
        for (Cell key : keys) cells.computeIfAbsent(key, ignored -> new HashSet<>()).add(value);
        memberships.put(value, keys);
        revision++;
    }

    private static int cell(double coordinate) {
        return ((int) Math.floor(coordinate)) >> 5;
    }

    public synchronized void remove(T value) {
        Set<Cell> keys = memberships.remove(value);
        if (keys == null) return;
        for (Cell key : keys) {
            Set<T> values = cells.get(key);
            values.remove(value);
            if (values.isEmpty()) cells.remove(key);
        }
        revision++;
    }

    public synchronized Set<T> near(String world, double positionX, double positionZ) {
        Set<T> candidates = new HashSet<>(cells.getOrDefault(new Cell(world, cell(positionX), cell(positionZ)), Set.of()));
        candidates.addAll(cells.getOrDefault(new Cell(world, Integer.MIN_VALUE, 0), Set.of()));
        return candidates;
    }

    public long revision() {
        return revision;
    }

    public synchronized void clear() {
        cells.clear();
        memberships.clear();
        revision++;
    }
}

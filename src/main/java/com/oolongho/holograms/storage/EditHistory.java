package com.oolongho.holograms.storage;

import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramManager;
import org.bukkit.configuration.InvalidConfigurationException;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;

public final class EditHistory {
    public record Edit(String before, String after, String actor, String operation, java.time.Instant time) {
        public java.util.List<String> diff() {
            var oldLines = before.lines().toList();
            var newLines = after.lines().toList();
            var changes = new java.util.ArrayList<String>();
            for (int index = 0; index < Math.max(oldLines.size(), newLines.size()) && changes.size() < 8; index++) {
                String previous = index < oldLines.size() ? oldLines.get(index) : "";
                String next = index < newLines.size() ? newLines.get(index) : "";
                if (!previous.equals(next)) {
                    changes.add("- " + previous);
                    changes.add("+ " + next);
                }
            }
            return changes;
        }
    }
    private static final class Timeline {
        final ArrayDeque<Edit> undo = new ArrayDeque<>();
        final ArrayDeque<Edit> redo = new ArrayDeque<>();
    }

    private final LinkedHashMap<String, Timeline> edits = new LinkedHashMap<>(64, 0.75f, true);
    private final HologramManager manager;
    private final YamlHologramStorage storage;

    public EditHistory(HologramManager manager) {
        this.manager = manager;
        this.storage = (YamlHologramStorage) manager.getStorage();
    }

    public synchronized void forget(String id) { edits.remove(id); }

    public synchronized void remember(String id, String before, String after) {
        remember(id, before, after, "-", "-");
    }

    public synchronized java.util.List<Edit> list(String id, boolean undo) {
        Timeline timeline = edits.get(id);
        if (timeline == null) return java.util.List.of();
        return java.util.List.copyOf((undo ? timeline.undo : timeline.redo).reversed());
    }

    public synchronized void remember(String id, String before, String after, String actor, String operation) {
        if (before == null || after == null || before.equals(after)) return;
        if (before.length() + after.length() > 262144) { edits.remove(id); return; }
        Timeline timeline = edits.computeIfAbsent(id, ignored -> new Timeline());
        if (edits.size() > 32) edits.pollFirstEntry();
        timeline.redo.clear();
        if (timeline.undo.size() >= 10) timeline.undo.removeFirst();
        timeline.undo.addLast(new Edit(before, after, actor, operation, java.time.Instant.now()));
    }

    public boolean change(Hologram current, boolean undo) throws InvalidConfigurationException {
        return change(current, undo, null);
    }

    public boolean change(Hologram current, boolean undo, Edit selected) throws InvalidConfigurationException {
        synchronized (current.getStateLock()) {
            if (manager.getHologram(current.getName()) != current || current.isDestroyed()) return false;
            synchronized (this) {
                return apply(current, undo, selected);
            }
        }
    }

    private boolean apply(Hologram current, boolean undo, Edit selected) throws InvalidConfigurationException {
        Timeline timeline = edits.get(current.getName());
        if (timeline == null) return false;
        var from = undo ? timeline.undo : timeline.redo;
        Edit edit = from.peekLast();
        if (edit == null || !(undo ? edit.after : edit.before).equals(storage.snapshot(current))) return false;
        if (selected != null) {
            String state = undo ? edit.after : edit.before;
            boolean found = false;
            for (Edit step : from.reversed()) {
                if (!state.equals(undo ? step.after : step.before)) return false;
                state = undo ? step.before : step.after;
                if (step == selected) { found = true; break; }
            }
            if (!found) return false;
            edit = selected;
        }
        Hologram restored = storage.decode(current.getName(), undo ? edit.before : edit.after);
        if (restored == null) return false;
        manager.replace(restored);
        restored.save();
        Edit step;
        do {
            step = from.removeLast();
            (undo ? timeline.redo : timeline.undo).addLast(step);
        } while (step != edit);
        return true;
    }
}

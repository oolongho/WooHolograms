package com.oolongho.holograms.command.subcommand;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.command.Subcommand;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramManager;
import com.oolongho.holograms.storage.EditHistory;
import com.oolongho.holograms.storage.YamlHologramStorage;
import com.oolongho.holograms.util.PlaceholderUtil;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class MaintenanceCommand extends Subcommand {
    public static final List<String> NAMES = List.of("save", "validate", "stats", "restore", "undo", "redo");
    private final WooHolograms plugin;
    private final HologramManager manager;
    private final YamlHologramStorage storage;
    private final EditHistory history;

    public MaintenanceCommand(WooHolograms plugin, String name, EditHistory history) {
        super(name, "cmd.desc-" + name, "wooholograms.admin");
        this.plugin = plugin;
        this.manager = plugin.getHologramManager();
        this.storage = (YamlHologramStorage) manager.getStorage();
        this.history = history;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (getName().equals("stats")) {
            var all = manager.getHolograms();
            plugin.getMessages().send(sender, "cmd.stats-summary", "total", String.valueOf(all.size()),
                    "dirty", String.valueOf(all.stream().filter(Hologram::isDirty).count()),
                    "queued", String.valueOf(storage.queued()), "entities", String.valueOf(manager.entityCount()),
                    "sessions", String.valueOf(manager.sessions()), "tokens", String.valueOf(PlaceholderUtil.entries()));
            return true;
        }
        boolean multiple = getName().equals("save") || getName().equals("validate");
        if ((!multiple && args.length == 0) || args.length > 1 && !(args.length == 2 && getName().equals("restore")
                && args[1].equals("recovery")) || args.length > 0 && !manager.isValidName(args[0])) {
            plugin.getMessages().send(sender, getUsageKey());
            return true;
        }
        Set<String> ids = args.length > 0 ? Set.of(args[0]) : getName().equals("validate") ? storage.ids() : manager.getHologramNames();
        List<String> failed = new ArrayList<>();
        int done = 0;
        for (String id : ids) {
            try {
                Hologram current = manager.getHologram(id);
                if (getName().equals("save") && args.length == 0 && (current == null || !current.isDirty())) continue;
                boolean success = switch (getName()) {
                    case "save" -> current != null && current.isPersistent() && storage.save(current);
                    case "validate" -> validate(id);
                    case "restore" -> restore(id, current, args.length == 2 ? ".recovery" : ".bak");
                    case "undo", "redo" -> current != null && history.change(current, getName().equals("undo"));
                    default -> false;
                };
                if (!success) failed.add(id);
                else done++;
            } catch (Exception failure) {
                failed.add(id);
                plugin.getLogger().warning(getName() + " " + id + ": " + failure);
            }
        }
        plugin.getMessages().send(sender, "cmd.operation-result", "operation", getName(), "count", String.valueOf(done));
        if (!failed.isEmpty()) plugin.getMessages().send(sender, "cmd.failed-ids", "ids", String.join(", ", failed));
        return true;
    }

    private boolean validate(String id) throws Exception {
        Hologram candidate = storage.decode(id, storage.read(id, ""));
        if (candidate == null) return false;
        try {
            for (var page : candidate.getPages()) {
                for (var actions : page.getActions().values()) for (var action : actions) if (!action.resolved()) return false;
                for (var line : page.getLines()) {
                    for (var actions : line.getActions().values()) for (var action : actions) if (!action.resolved()) return false;
                }
            }
            return true;
        } finally {
            candidate.destroy();
        }
    }

    private boolean restore(String id, Hologram current, String suffix) throws Exception {
        if (current != null && (!current.isPersistent() || current.isDirty()) || storage.changed(id)) return false;
        Hologram restored = storage.decode(id, storage.read(id, suffix));
        if (restored == null) return false;
        restored.save();
        if (!storage.save(restored)) {
            restored.destroy();
            return false;
        }
        manager.replace(restored);
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 2 && getName().equals("restore")) return List.of("recovery");
        if (args.length != 1 || getName().equals("stats")) return List.of();
        return manager.getHologramNames().stream().filter(id -> id.startsWith(args[0])).sorted().toList();
    }
}

package com.oolongho.holograms.gui;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.command.HologramCommand;
import com.oolongho.holograms.storage.EditHistory;
import com.oolongho.holograms.storage.YamlHologramStorage;
import org.bukkit.entity.Player;

public final class GuiEditService {
    public record Target(Hologram hologram, long revision) {
        public Target(Hologram hologram) { this(hologram, hologram.revision()); }
    }

    private final WooHolograms plugin;
    private final YamlHologramStorage storage;
    private final EditHistory history;

    GuiEditService(WooHolograms plugin) {
        this.plugin = plugin;
        storage = (YamlHologramStorage) plugin.getStorage();
        history = plugin.getHologramManager().history();
    }

    public EditHistory history() { return history; }

    boolean current(Target target) {
        Hologram hologram = target.hologram();
        return !hologram.isDestroyed() && hologram.revision() == target.revision()
                && plugin.getHologramManager().getHologram(hologram.getName()) == hologram;
    }

    boolean allowed(Player player, String operation) {
        if (player.hasPermission("wooholograms.admin")) return true;
        if (operation.equals("edit")) return player.hasPermission("wooholograms.edit");
        if (operation.equals("animation")) return player.hasPermission("wooholograms.command.animation");
        var root = plugin.getCommand("wooholograms");
        return root != null && root.getExecutor() instanceof HologramCommand commands && commands.allowed(player, operation);
    }

    void execute(Player player, Target target, String permission, String operation, Runnable change) {
        if (!allowed(player, permission)) throw new SecurityException();
        Hologram hologram = target.hologram();
        synchronized (hologram.getStateLock()) {
            if (!current(target) || !hologram.isPersistent() || !hologram.isSaveToFile()) throw new IllegalStateException();
            String before = storage.snapshot(hologram);
            if (before == null) throw new IllegalStateException();
            hologram.batch(() -> {
                change.run();
                hologram.save();
            });
            String after = storage.saveSnapshotAsync(hologram);
            if (after == null) throw new IllegalStateException();
            history.remember(hologram.getName(), before, after, player.getName(), operation);
        }
    }
}

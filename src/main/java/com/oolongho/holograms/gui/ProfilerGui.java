package com.oolongho.holograms.gui;

import com.oolongho.holograms.util.PlaceholderUtil;
import com.oolongho.holograms.util.Profiler;
import org.bukkit.Material;

import java.util.List;

final class ProfilerGui {
    private final GuiSession ui;
    private final Runnable back;

    ProfilerGui(GuiSession ui, Runnable back) {
        this.ui = ui;
        this.back = back;
    }

    void open() {
        boolean control = ui.edits.allowed(ui.player, "profiler");
        if (!control) ui.require("stats");
        var profiler = Profiler.getInstance();
        var panel = ui.new Panel(ui.text("stats"), back);
        var all = ui.manager.getHolograms();
        int dirty = 0;
        int conflicts = 0;
        for (var hologram : all) {
            if (hologram.isDirty()) dirty++;
            if (ui.storage.saveFailed(hologram.getName())) conflicts++;
        }
        panel.info(11, Material.MAP, ui.text("browser") + " · " + all.size(), List.of(
                ui.text("sessions") + ": " + ui.manager.sessions(), ui.text("entities") + ": " + ui.manager.entityCount()));
        panel.info(13, Material.CHEST, ui.text("save"), List.of(ui.text("pending") + ": " + dirty,
                ui.text("queue") + ": " + ui.storage.queued(), ui.text("conflict") + ": " + conflicts));
        panel.info(15, Material.NAME_TAG, ui.text("tokens"), List.of(String.valueOf(PlaceholderUtil.entries())));
        if (control) {
            panel.button(29, profiler.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, ui.text("sampling"), ui.state(profiler.isEnabled()), () -> {
                ui.require("profiler");
                profiler.setEnabled(!profiler.isEnabled());
                open();
            });
            panel.button(31, Material.PAPER, ui.text("report"), "", () -> {
                ui.require("profiler");
                ui.player.closeInventory();
                ui.player.sendMessage(ui.plugin.getMessages().parse(profiler.getReport(ui.plugin.getMessages())));
            });
            panel.button(33, Material.BARRIER, ui.text("reset-stats"), "", () -> ui.confirm(ui.text("reset-stats"), this::open, () -> {
                ui.require("profiler");
                profiler.reset();
                open();
            }));
        }
        panel.button(49, Material.SLIME_BALL, ui.text("refresh"), "", this::open);
        panel.open();
    }
}

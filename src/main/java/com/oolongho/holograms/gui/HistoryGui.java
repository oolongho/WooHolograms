package com.oolongho.holograms.gui;

import com.oolongho.holograms.storage.EditHistory;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;

import java.util.ArrayList;
import java.util.List;

final class HistoryGui {
    private final Editor owner;
    private final GuiSession ui;

    HistoryGui(Editor owner) { this.owner = owner; ui = owner.ui; }

    void open() {
        owner.check();
        var panel = ui.new Panel(owner.name + " › " + ui.text("history"), owner::detail);
        panel.info(4, Material.BOOK, ui.status(owner.hologram), List.of(ui.text("history-limit")));
        for (boolean undo : List.of(true, false)) {
            String key = undo ? "undo" : "redo";
            var changes = ui.edits.history().list(owner.name, undo);
            panel.button(undo ? 1 : 7, Material.ARROW, ui.text(key), String.valueOf(changes.size()), () -> change(undo, null));
            int slot = undo ? 9 : 27;
            for (var entry : changes) {
                var info = new ArrayList<String>();
                info.add(entry.actor() + " · " + java.sql.Timestamp.from(entry.time()));
                info.addAll(entry.diff());
                info.add(ui.text("restore-point"));
                panel.item(slot++, undo ? Material.WRITABLE_BOOK : Material.MAP, ui.text(key) + " · " + entry.operation(), info,
                        () -> ui.confirm(entry.operation(), this::open, () -> change(undo, entry)), null);
            }
        }
        panel.button(46, Material.EMERALD, ui.text("save"), owner.name, () -> { owner.check(); ui.command("save " + owner.name); open(); });
        panel.button(48, Material.SPYGLASS, ui.text("conflict-check"), "", () -> ui.async(() -> ui.storage.changed(owner.name), this::open, changed -> {
            ui.message(changed ? "conflict" : "disk-ok", changed); open();
        }));
        panel.button(50, Material.CHEST, ui.text("restore"), ".bak", () -> restore(false));
        panel.button(52, Material.ENDER_CHEST, ui.text("restore"), ".recovery", () -> restore(true));
        panel.open();
    }

    private void restore(boolean recovery) {
        ui.confirm(owner.name + (recovery ? ".recovery" : ".bak"), this::open, () -> {
            owner.check();
            ui.command("restore " + owner.name + (recovery ? " recovery" : "")); owner.detail();
        });
    }

    private void change(boolean undo, EditHistory.Edit selected) {
        owner.check();
        ui.require(undo ? "undo" : "redo");
        try {
            if (!ui.edits.history().change(owner.hologram, undo, selected)) { ui.message("history-missing", true); return; }
            var restored = ui.manager.getHologram(owner.name);
            if (!ui.storage.saveAsync(restored)) ui.message("io-error", true);
            new HistoryGui(new Editor(ui, restored, owner.index, -1)).open();
        } catch (InvalidConfigurationException invalid) {
            ui.message("io-error", true);
        }
    }
}

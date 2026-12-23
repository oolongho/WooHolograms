package com.oolongho.holograms.gui;

import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramLine;
import com.oolongho.holograms.hologram.HologramPage;
import org.bukkit.Material;

import java.util.function.Consumer;

class Editor {
    final GuiSession ui;
    final Hologram hologram;
    final String name;
    final int index;
    final HologramPage page;
    final HologramLine line;
    final int row;
    GuiEditService.Target target;

    Editor(GuiSession ui, Hologram hologram, int index, int row) {
        this.ui = ui;
        this.hologram = hologram;
        this.name = hologram.getName();
        this.index = Math.clamp(index, 0, Math.max(0, hologram.getPageCount() - 1));
        this.page = hologram.getPage(this.index);
        this.row = row;
        this.line = row < 0 || page == null ? null : page.getLine(row);
        this.target = new GuiEditService.Target(hologram);
    }

    void check() {
        if (!ui.edits.current(target) || page != hologram.getPage(index) || row >= 0 && (line == null || line != page.getLine(row)))
            throw new IllegalStateException();
    }

    void edit(String key, Runnable change) { edit("edit", key, change); }

    void edit(String permission, String key, Runnable change) {
        check();
        ui.edits.execute(ui.player, target, permission, ui.text(key), change);
        target = new GuiEditService.Target(hologram);
    }

    void detail() { ui.detail(name, index); }
    void lines() { new LineListGui(ui, hologram, index).open(Math.max(0, row) / 36); }
    void openLine() { check(); new LineEditGui(ui, hologram, index, row).open(); }
    String pageName() { return "#" + (index + 1) + " " + page.title(); }
    String path() { return name + " › " + (index + 1) + (row < 0 ? "" : " › " + (row + 1)); }

    void field(GuiSession.Panel panel, int slot, Material icon, String key, Object current, String format,
               Runnable back, Consumer<String> change) {
        String value = current == null ? "" : current.toString();
        panel.button(slot, icon, ui.text(key), value, () -> {
            check();
            ui.input(ui.text(key) + " · " + format, value, back, input -> {
                String operation = switch (key) {
                    case "position" -> "moveto";
                    case "permission" -> "setpermission";
                    case "rotation" -> "rotate";
                    case "interval" -> "setinterval";
                    case "display-range", "update-range" -> "setrange";
                    case "offset", "height" -> key;
                    case "scale" -> "setscale";
                    case "glow" -> "setglowcolor";
                    case "shadow" -> "setshadow";
                    default -> "edit";
                };
                edit(operation, key, () -> change.accept(input));
                back.run();
            });
        });
    }

    void preview() {
        check();
        ui.require("preview");
        var viewer = ui.player;
        var position = viewer.getEyeLocation().add(viewer.getLocation().getDirection().multiply(3));
        var clone = ui.manager.preview(hologram, viewer, position);
        if (clone == null || !clone.show(viewer, index)) {
            if (clone != null) clone.delete();
            ui.message("unavailable", true);
            return;
        }
        clone.rotateEvery(0);
        viewer.closeInventory();
        ui.message("preview", false);
    }
}

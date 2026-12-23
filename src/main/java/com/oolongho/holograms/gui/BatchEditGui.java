package com.oolongho.holograms.gui;

import com.oolongho.holograms.storage.YamlLibrary;
import com.oolongho.holograms.hologram.Hologram;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class BatchEditGui {
    private final GuiSession ui;
    private final List<GuiEditService.Target> targets;
    private final Runnable done;
    private final Runnable back;

    BatchEditGui(GuiSession ui, List<GuiEditService.Target> targets, Runnable done, Runnable back) {
        this.ui = ui; this.targets = targets; this.done = done; this.back = back;
    }

    void open() {
        var panel = ui.new Panel(ui.text("batch") + " × " + targets.size(), back);
        panel.info(4, Material.BUNDLE, ui.text("batch"), targets.stream().limit(10).map(target -> target.hologram().getName()).toList());
        panel.button(10, Material.LIME_DYE, ui.text("on"), "", () -> apply("enable", "on", hologram -> hologram.setEnabled(true)));
        panel.button(11, Material.GRAY_DYE, ui.text("off"), "", () -> apply("disable", "off", hologram -> hologram.setEnabled(false)));
        panel.button(12, Material.ENDER_EYE, ui.text("display-range"), "1–4096", () -> ui.input(ui.text("range"), "48", this::open, value -> {
            double distance = GuiValues.number(value, 1, 4096); apply("setrange", "display-range", hologram -> hologram.setDisplayRange(distance));
        }));
        panel.button(13, Material.PAINTING, ui.text("styles"), "", () -> new StyleTemplateGui(ui, this::open).chooseStyle(style -> apply("style", "styles", style)));
        panel.button(14, Material.CLOCK, ui.text("interval"), "0–1200", () -> ui.input(ui.text("interval"), "20", this::open, value -> {
            int ticks = GuiValues.integer(value, 0, 1200); apply("setinterval", "interval", hologram -> hologram.setUpdateInterval(ticks));
        }));
        panel.button(15, Material.COMPASS, ui.text("offset"), "X Y Z", () -> ui.input(ui.text("offset"), "0 0 0", this::open, value -> {
            var xyz = GuiValues.vector(value, 3, -16, 16); apply("nudge", "offset", hologram -> hologram.move(xyz[0], xyz[1], xyz[2]));
        }));
        panel.button(16, Material.BARRIER, ui.text("delete"), "", () -> apply("delete", "delete", null));
        panel.button(31, Material.CHEST, ui.text("export"), "templates/", () -> ui.confirm(ui.text("export") + " × " + targets.size(), this::open, this::export));
        panel.open();
    }

    private void export() {
        ui.require("template");
        var files = new YamlLibrary(ui.plugin.getDataFolder().toPath(), "templates");
        var data = new java.util.LinkedHashMap<String, String>();
        List<String> failures = new ArrayList<>();
        ui.process(targets, back, target -> {
            ui.require("template");
            var hologram = target.hologram();
            synchronized (hologram.getStateLock()) {
                if (!ui.edits.current(target)) { failures.add(hologram.getName()); return; }
                String snapshot = ui.storage.snapshot(hologram);
                if (snapshot == null) failures.add(hologram.getName());
                else data.put(hologram.getName(), snapshot);
            }
        }, () -> ui.async(() -> {
            for (var entry : data.entrySet()) {
                try { files.store(entry.getKey(), null, entry.getValue()); }
                catch (Exception error) { failures.add(entry.getKey()); }
            }
            return failures;
        }, this::open, this::report));
    }

    private void apply(String permission, String key, Consumer<Hologram> change) {
        ui.require(permission);
        ui.confirm(ui.text(key) + " × " + targets.size(), this::open, () -> {
            ui.require(permission);
            List<String> failures = new ArrayList<>();
            ui.process(targets, back, target -> {
                ui.require(permission);
                var hologram = target.hologram();
                try {
                    if (!ui.edits.current(target)) throw new IllegalStateException();
                    if (change != null) ui.edits.execute(ui.player, target, permission, ui.text(key), () -> change.accept(hologram));
                    else if (!ui.manager.deleteIfCurrent(hologram, target.revision())) failures.add(hologram.getName());
                } catch (RuntimeException error) { failures.add(hologram.getName()); }
            }, () -> report(failures));
        });
    }

    private void report(List<String> failures) {
        ui.player.sendMessage(Component.text(ui.text("batch") + ": " + (targets.size() - failures.size()) + " / " + targets.size()));
        if (!failures.isEmpty()) ui.plugin.getMessages().send(ui.player, "cmd.failed-ids", "ids", String.join(", ", failures));
        done.run();
    }
}

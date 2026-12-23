package com.oolongho.holograms.gui;

import com.oolongho.holograms.storage.YamlLibrary;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramStyle;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class StyleTemplateGui {
    private final GuiSession ui;
    private final Runnable back;
    private final YamlLibrary templates;
    private final YamlLibrary styles;
    private final Set<String> selected = new LinkedHashSet<>();
    private Editor owner;
    private Consumer<Consumer<Hologram>> applyStyle;

    StyleTemplateGui(GuiSession ui, Runnable back) {
        this.ui = ui;
        this.back = back;
        templates = new YamlLibrary(ui.plugin.getDataFolder().toPath(), "templates");
        styles = new YamlLibrary(ui.plugin.getDataFolder().toPath(), "styles");
    }

    StyleTemplateGui(Editor owner) {
        this(owner.ui, owner::detail);
        this.owner = owner;
        applyStyle = style -> {
            owner.edit("style", "styles", () -> style.accept(owner.hologram)); owner.detail();
        };
    }

    void chooseStyle(Consumer<Consumer<Hologram>> apply) { applyStyle = apply; styles(0); }

    void styles(int page) {
        ui.require("style");
        ui.async(styles::names, back, names -> {
            var builtins = ui.plugin.getConfig().getConfigurationSection("styles");
            var all = new java.util.ArrayList<String>();
            if (builtins != null) all.addAll(builtins.getKeys(false));
            for (String name : names) if (!all.contains(name)) all.add(name);
            var panel = ui.new Panel(ui.text("styles"), back);
            if (owner != null) panel.button(4, Material.EMERALD, ui.text("save-as"), owner.name, () -> save(false));
            int start = panel.pages(page, all.size(), this::styles);
            for (int index = start; index < Math.min(start + 36, all.size()); index++) {
                String name = all.get(index);
                var preset = builtins == null ? null : builtins.getConfigurationSection(name);
                if (preset != null) panel.button(9 + index - start, Material.PAINTING, name, ui.text("apply"), () -> applyStyle.accept(target -> HologramStyle.apply(target, preset)));
                else panel.item(9 + index - start, Material.ITEM_FRAME, name, List.of(ui.text("apply"), ui.text("right-more")), () ->
                    ui.async(() -> { var yaml = new YamlConfiguration(); yaml.loadFromString(styles.read(name)); return yaml; }, back,
                            yaml -> applyStyle.accept(target -> HologramStyle.apply(target, yaml))), () -> fileMenu(styles, name, () -> styles(page)));
            }
            panel.open();
        });
    }

    private void save(boolean template) {
        ui.require("template");
        ui.input(ui.text("save-as"), owner.name, back, name -> {
            ui.require("template"); owner.check();
            var files = template ? templates : styles;
            if (!files.valid(name) || !template && ui.plugin.getConfig().contains("styles." + name)) throw new IllegalArgumentException();
            String payload = template ? ui.storage.snapshot(owner.hologram) : HologramStyle.capture(owner.hologram);
            ui.async(() -> { files.store(name, null, payload); return name; }, back, saved -> {
                ui.message("saved", false); if (template) templates(0); else styles(0);
            });
        });
    }

    void templates(int page) {
        ui.require("template");
        ui.async(templates::names, back, names -> {
            selected.retainAll(names);
            var panel = ui.new Panel(ui.text("templates"), back);
            if (owner != null) panel.button(2, Material.EMERALD, ui.text("save-as"), owner.name, () -> save(true));
            panel.button(4, Material.BUNDLE, ui.text("import") + " × " + selected.size(), ui.text("open-select"), () -> {
                if (selected.isEmpty()) throw new IllegalArgumentException();
                ui.input(ui.text("prefix"), "copy_", () -> templates(page), prefix -> {
                    if (!ui.manager.isValidName(prefix)) throw new IllegalArgumentException();
                    ui.confirm(prefix + " × " + selected.size(), () -> templates(page), () -> bulk(prefix));
                });
            });
            panel.button(6, Material.SHEARS, ui.text("clear"), "", () -> { selected.clear(); templates(page); });
            int start = panel.pages(page, names.size(), this::templates);
            for (int index = start; index < Math.min(start + 36, names.size()); index++) {
                String name = names.get(index);
                panel.item(9 + index - start, selected.contains(name) ? Material.LIME_DYE : Material.CHEST, name, List.of(ui.text("open-select")),
                        () -> fileMenu(templates, name, () -> templates(page)), () -> {
                            if (!selected.remove(name) && selected.size() < 36) selected.add(name);
                            templates(page);
                        });
            }
            if (names.isEmpty()) panel.info(22, Material.GLASS_BOTTLE, ui.text("empty"), List.of("templates/*.yml"));
            panel.open();
        });
    }

    private void fileMenu(YamlLibrary files, String name, Runnable refresh) {
        ui.require("template");
        ui.async(() -> files.read(name), refresh, content -> {
            var panel = ui.new Panel(name, refresh);
            if (files == templates) {
                panel.button(10, Material.SPYGLASS, ui.text("preview"), name, () -> place(name, content, true));
                panel.button(12, Material.EMERALD, ui.text("place"), "{name} · {creator}", () -> ui.input(ui.text("name"), name, refresh, id -> {
                    place(id, content, false); ui.detail(id, 0);
                }));
            }
            panel.button(14, Material.WRITABLE_BOOK, ui.text("copy"), name, () -> ui.input(ui.text("name"), name + "-copy", refresh, id -> {
                ui.require("template");
                ui.async(() -> { files.store(id, null, content); return id; }, refresh, ignored -> refresh.run());
            }));
            panel.button(16, Material.BARRIER, ui.text("delete"), name, () -> ui.confirm(name, refresh, () -> {
                ui.require("template");
                ui.async(() -> { files.store(name, content, null); return name; }, refresh, ignored -> refresh.run());
            }));
            panel.open();
        });
    }

    private void bulk(String prefix) {
        ui.require("template"); ui.require("create");
        var names = List.copyOf(selected);
        ui.async(() -> {
            var contents = new java.util.LinkedHashMap<String, String>();
            for (String name : names) contents.put(prefix + name, templates.read(name));
            return contents;
        }, back, contents -> {
            var failed = new java.util.ArrayList<String>();
            ui.process(List.copyOf(contents.entrySet()), back, entry -> {
                try { place(entry.getKey(), entry.getValue(), false); }
                catch (IllegalArgumentException invalid) { failed.add(entry.getKey()); }
            }, () -> {
                if (!failed.isEmpty()) ui.plugin.getMessages().send(ui.player, "cmd.failed-ids", "ids", String.join(", ", failed));
                else ui.message("saved", false);
                ui.list();
            });
        });
    }

    private void place(String name, String data, boolean preview) {
        ui.require("template"); ui.require(preview ? "preview" : "create");
        if (!ui.manager.isValidName(name)) throw new IllegalArgumentException();
        try {
            var candidate = ui.storage.instantiateTemplate(name, data, ui.player.getLocation(), ui.player.getName());
            boolean imported = false;
            try {
                if (preview) {
                    var position = ui.player.getEyeLocation().add(ui.player.getLocation().getDirection().multiply(3));
                    var copy = ui.manager.preview(candidate, ui.player, position);
                    if (copy == null || !copy.showFirstAvailable(ui.player)) {
                        if (copy != null) copy.delete();
                        ui.message("unavailable", true);
                        return;
                    }
                    copy.rotateEvery(0);
                    ui.player.closeInventory();
                } else {
                    imported = ui.manager.importHologram(candidate);
                    if (!imported) throw new IllegalArgumentException();
                    candidate.showToNearby();
                }
            } finally { if (!imported) candidate.destroy(); }
        } catch (InvalidConfigurationException invalid) { throw new IllegalArgumentException(invalid); }
    }
}

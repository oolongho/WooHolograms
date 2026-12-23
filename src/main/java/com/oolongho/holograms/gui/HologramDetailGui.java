package com.oolongho.holograms.gui;

import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.util.SchedulerUtil;
import org.bukkit.Material;

import java.util.List;

final class HologramDetailGui extends Editor {
    HologramDetailGui(GuiSession ui, Hologram hologram, int index) { super(ui, hologram, index, -1); }

    void open() {
        var panel = ui.new Panel(ui.text("overview") + " · " + name, ui::list);
        var location = hologram.getLocation();
        if (location == null || !location.isWorldLoaded()) { ui.list(); return; }
        long total = hologram.getPages().stream().mapToLong(entry -> entry.size()).sum();
        String state = ui.status(hologram);
        Long saved = ui.storage.lastSaved(name);
        panel.info(4, Material.NAME_TAG, name, List.of(location.getWorld().getName() + " · " + String.format("%.2f %.2f %.2f", location.getX(), location.getY(), location.getZ()),
                ui.text("pages") + ": " + hologram.getPageCount() + " · " + ui.text("lines") + ": " + total,
                ui.text("viewers") + ": " + hologram.getViewers().size() + " · " + ui.text("entities") + ": " + ui.manager.entityCount(hologram),
                ui.text("range") + ": " + hologram.getDisplayRange() + " / " + hologram.getUpdateRange(),
                ui.text("permission") + ": " + (hologram.getPermission() == null ? "—" : hologram.getPermission()),
                state + (saved == null ? "" : " · " + new java.sql.Timestamp(saved))));
        panel.button(7, hologram.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, ui.text("enabled"), ui.state(hologram.isEnabled()), () -> {
            edit(hologram.isEnabled() ? "disable" : "enable", "enabled", () -> hologram.setEnabled(!hologram.isEnabled())); detail();
        });
        panel.button(8, ui.storage.saveFailed(name) ? Material.REDSTONE_BLOCK : hologram.isDirty() ? Material.GOLD_INGOT : Material.EMERALD,
                ui.text("save"), state, () -> { check(); ui.command("save " + name); detail(); });
        if (page == null) {
            panel.button(22, Material.WRITABLE_BOOK, ui.text("add"), ui.text("pages"), () -> {
                edit("addpage", "add", hologram::addPage);
                detail();
            });
            panel.open();
            return;
        }
        panel.button(10, Material.BOOKSHELF, ui.text("pages"), pageName() + " / " + hologram.getPageCount(), () -> new PageManageGui(ui, hologram, index).open(index / 36));
        panel.button(11, Material.WRITABLE_BOOK, ui.text("lines"), pageName() + " · " + page.size(), this::lines);
        panel.button(12, Material.REDSTONE_TORCH, ui.text("rotation"), hologram.rotationTicks() + " ticks", () -> new PageManageGui(ui, hologram, index).settings());
        panel.button(13, Material.TRIPWIRE_HOOK, ui.text("conditions"), name + " · " + hologram.conditions().size(), () -> ConditionEditorGui.hologram(this));
        panel.button(14, Material.TARGET, ui.text("interaction"), ui.state(hologram.interaction().enabled()), () -> new InteractionSettingsGui(this).open());
        panel.button(15, Material.COMMAND_BLOCK, ui.text("page-actions"), pageName() + " · " + ui.state(page.hasActions()), () -> new ActionEditorGui(this, this::detail).open());
        panel.button(16, Material.CLOCK, ui.text("animation"), ui.state(hologram.getPages().stream().anyMatch(entry -> entry.getLines().stream()
                .anyMatch(item -> ui.plugin.getAnimationManager().containsAnimations(item.getContent())))), () -> new AnimationEditorGui(ui, this::detail, null).library(0));
        for (int offset = 0; offset < Math.min(7, page.size()); offset++) {
            int number = offset;
            var item = page.getLine(number);
            panel.button(19 + offset, LineListGui.icon(item), "#" + (number + 1) + " · " + item.getType(), item.getContent(), () -> {
                check(); new LineEditGui(ui, hologram, index, number).open();
            });
        }
        panel.button(28, Material.ITEM_FRAME, ui.text("display"), "", () -> new DisplaySettingsGui(this, this::detail).open());
        panel.button(29, Material.ENDER_EYE, ui.text("advanced"), ui.text("range") + " · " + ui.text("permission"), this::advanced);
        panel.button(30, Material.COMPASS, ui.text("position"), "XYZ", this::position);
        panel.button(31, Material.PAINTING, ui.text("styles"), "", () -> new StyleTemplateGui(this).styles(0));
        panel.button(32, Material.CHEST, ui.text("templates"), "", () -> new StyleTemplateGui(this).templates(0));
        panel.button(33, Material.SPYGLASS, ui.text("preview"), pageName(), this::preview);
        panel.button(34, Material.RECOVERY_COMPASS, ui.text("history"), state, () -> new HistoryGui(this).open());
        panel.button(46, Material.SLIME_BALL, ui.text("copy"), name, () -> ui.input(ui.text("name"), name + "-copy", this::detail, value -> {
            check(); ui.require("copy");
            var copy = ui.manager.cloneHologram(name, value, null, false);
            if (copy == null) throw new IllegalArgumentException();
            ui.storage.saveAsync(copy); ui.detail(value, index);
        }));
        panel.button(48, Material.REPEATER, ui.text("reload"), name, () -> ui.confirm(name, this::detail, () -> { check(); ui.command("reload hologram " + name); detail(); }));
        panel.button(49, Material.CLOCK, ui.text("refresh"), "", this::detail);
        panel.button(50, Material.COMPARATOR, ui.text("stats"), "", () -> new ProfilerGui(ui, this::detail).open());
        panel.button(52, Material.BARRIER, ui.text("delete"), name, () -> ui.confirm(name, this::detail, () -> {
            check(); ui.require("delete");
            if (!ui.manager.deleteIfCurrent(hologram, target.revision())) ui.message("io-error", true);
            ui.list();
        }));
        panel.open();
    }

    private void advanced() {
        check();
        var panel = ui.new Panel(name + " › " + ui.text("advanced"), this::detail);
        field(panel, 10, Material.ENDER_EYE, "display-range", hologram.getDisplayRange(), "1–4096", this::advanced,
                value -> hologram.setDisplayRange(GuiValues.number(value, 1, 4096)));
        field(panel, 12, Material.COMPASS, "update-range", hologram.getUpdateRange(), "1–4096", this::advanced,
                value -> hologram.setUpdateRange(GuiValues.number(value, 1, 4096)));
        field(panel, 14, Material.CLOCK, "interval", hologram.getUpdateInterval(), "0–1200 ticks", this::advanced,
                value -> hologram.setUpdateInterval(GuiValues.integer(value, 0, 1200)));
        field(panel, 16, Material.TRIPWIRE_HOOK, "permission", hologram.getPermission(), "vip.view / clear", this::advanced, value -> {
            hologram.setPermission(value.equalsIgnoreCase("clear") ? null : value);
        });
        panel.button(31, Material.BOOK, ui.text("validate"), name, () -> ui.command("validate " + name));
        panel.open();
    }

    private void position() {
        check();
        var panel = ui.new Panel(name + " › XYZ", this::detail);
        panel.button(10, Material.ENDER_PEARL, ui.text("teleport"), name, () -> {
            ui.require("teleport"); ui.player.closeInventory(); SchedulerUtil.teleportAsync(ui.player, hologram.getLocation());
        });
        panel.button(12, Material.RECOVERY_COMPASS, ui.text("here"), name, () -> {
            edit("movehere", "here", () -> hologram.setLocation(ui.player.getLocation())); position();
        });
        var loc = hologram.getLocation();
        field(panel, 14, Material.COMPASS, "position", loc.getX() + " " + loc.getY() + " " + loc.getZ(), "X Y Z", this::position, value -> {
            var xyz = GuiValues.vector(value, 3, -30000000, 30000000);
            hologram.setLocation(new org.bukkit.Location(loc.getWorld(), xyz[0], xyz[1], xyz[2]));
        });
        for (int axis = 0; axis < 3; axis++) {
            int coordinate = axis;
            for (int direction : new int[]{-1, 1}) {
                double step = direction * 0.1;
                panel.button(28 + axis * 3 + (direction > 0 ? 1 : 0), direction > 0 ? Material.LIME_DYE : Material.RED_DYE,
                        "XYZ".charAt(axis) + " " + step, "", () -> {
                            edit("nudge", "position", () -> hologram.move(coordinate == 0 ? step : 0, coordinate == 1 ? step : 0, coordinate == 2 ? step : 0)); position();
                        });
            }
        }
        for (String binding : List.of("self", "target", "off")) panel.button(38 + List.of("self", "target", "off").indexOf(binding), Material.LEAD,
                ui.text("bind"), ui.text(binding), () -> { check(); ui.command("bind " + name + " " + binding); detail(); });
        panel.open();
    }
}

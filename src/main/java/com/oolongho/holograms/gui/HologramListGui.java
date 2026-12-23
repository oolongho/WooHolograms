package com.oolongho.holograms.gui;

import com.oolongho.holograms.hologram.Hologram;
import org.bukkit.Location;
import org.bukkit.Material;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class HologramListGui {
    private static final List<String> SORTS = List.of("name", "distance", "enabled", "pages", "lines");
    private static final List<String> FILTERS = List.of("all", "world", "conditions", "animation", "pending", "conflict");
    private final GuiSession ui;
    private final Map<String, GuiEditService.Target> selected = new LinkedHashMap<>();
    private String search = "";
    private int page;
    private int sort;
    private int filter;

    HologramListGui(GuiSession ui) { this.ui = ui; }

    private boolean matches(Hologram hologram, Location eye) {
        if (!hologram.isPersistent() || hologram.isDestroyed() || !hologram.getName().toLowerCase(Locale.ROOT).contains(search)) return false;
        var location = hologram.getLocation();
        if (location == null || !location.isWorldLoaded()) return false;
        return switch (FILTERS.get(filter)) {
            case "world" -> location.getWorld() == eye.getWorld();
            case "pending" -> hologram.isDirty();
            case "conflict" -> ui.storage.saveFailed(hologram.getName());
            case "conditions" -> !hologram.conditions().isEmpty() || hologram.getPages().stream().anyMatch(entry ->
                    !entry.conditions().isEmpty() || entry.getLines().stream().anyMatch(line -> line.conditional()));
            case "animation" -> hologram.getPages().stream().anyMatch(entry -> entry.getLines().stream()
                    .anyMatch(line -> ui.plugin.getAnimationManager().containsAnimations(line.getContent())));
            default -> true;
        };
    }

    private record Row(Hologram hologram, Location location, double distance, int lines) {
        static Row of(Hologram hologram, Location eye, boolean count) {
            Location location = hologram.getLocation();
            return new Row(hologram, location, location.getWorld() == eye.getWorld() ? location.distanceSquared(eye)
                    : Double.POSITIVE_INFINITY, count ? lineCount(hologram) : -1);
        }
        static int lineCount(Hologram hologram) {
            return hologram.getPages().stream().mapToInt(entry -> entry.size()).sum();
        }
    }

    void open() {
        Location eye = ui.player.getLocation();
        Comparator<Row> order = switch (SORTS.get(sort)) {
            case "distance" -> Comparator.comparingDouble(Row::distance);
            case "enabled" -> Comparator.comparing(row -> !row.hologram.isEnabled());
            case "pages" -> Comparator.comparingInt((Row row) -> row.hologram.getPageCount()).reversed();
            case "lines" -> Comparator.comparingInt(Row::lines).reversed();
            default -> (first, second) -> 0;
        };
        var rows = ui.manager.getHolograms().stream().filter(entry -> matches(entry, eye))
                .map(entry -> Row.of(entry, eye, sort == 4)).sorted(order.thenComparing(row -> row.hologram.getName())).toList();
        selected.values().removeIf(target -> !ui.edits.current(target));
        var panel = ui.new Panel(ui.text("browser") + " · " + rows.size(), null);
        panel.item(0, Material.SPYGLASS, ui.text("search"), List.of(search, ui.text("right-clear")), () ->
                ui.input(ui.text("search"), search, this::open, value -> { search = value.toLowerCase(Locale.ROOT); page = 0; open(); }),
                () -> { search = ""; page = 0; open(); });
        panel.button(1, Material.HOPPER, ui.text("filter"), ui.text(filter == 0 ? "show-all" : filter == 1 ? "current-world" : FILTERS.get(filter)), () -> { filter = (filter + 1) % FILTERS.size(); page = 0; open(); });
        panel.button(2, Material.COMPARATOR, ui.text("sort"), ui.text(SORTS.get(sort)), () -> { sort = (sort + 1) % SORTS.size(); page = 0; open(); });
        panel.button(4, Material.EMERALD, ui.text("create"), ui.text("here"), () -> {
            ui.require("create");
            ui.input(ui.text("name"), "", this::open, name -> {
                ui.require("create");
                Hologram created = ui.manager.createHologram(name, ui.player.getLocation());
                if (created == null) throw new IllegalArgumentException();
                created.getPage(0).addLine(ui.plugin.getMessages().getRaw("gui.default-line-text"));
                ui.storage.saveAsync(created);
                ui.detail(name, 0);
            });
        });
        panel.button(5, Material.CHEST, ui.text("templates"), "", () -> new StyleTemplateGui(ui, this::open).templates(0));
        panel.button(6, Material.CLOCK, ui.text("animation"), "", () -> new AnimationEditorGui(ui, this::open, null).library(0));
        panel.button(7, Material.BOOK, ui.text("help"), "", () -> ui.gui.openGui(ui.player, new HelpGui(ui)));
        panel.button(8, Material.REPEATER, ui.text("reload"), "", this::reload);
        int start = panel.pages(page, rows.size(), next -> { page = next; open(); });
        page = start / 36;
        var visible = rows.subList(start, Math.min(start + 36, rows.size()));
        int slot = 9;
        for (Row row : visible) {
            Hologram hologram = row.hologram;
            String name = hologram.getName();
            Location point = row.location;
            String position = point.getWorld().getName() + " · " + point.getBlockX() + " " + point.getBlockY() + " " + point.getBlockZ();
            if (Double.isFinite(row.distance)) position += " · " + (int) Math.sqrt(row.distance) + "m";
            boolean checked = selected.containsKey(name);
            Material icon = checked ? Material.LIME_DYE : ui.storage.saveFailed(name) ? Material.REDSTONE : hologram.isDirty() ? Material.CLOCK : hologram.isEnabled() ? Material.MAP : Material.GRAY_DYE;
            panel.item(slot++, icon, (checked ? "✓ " : "") + name, List.of(position, ui.state(hologram.isEnabled()) + " · " + ui.status(hologram),
                    ui.text("pages") + ": " + hologram.getPageCount() + "  " + ui.text("lines") + ": " + Row.lineCount(hologram), ui.text("open-select")),
                    () -> ui.detail(name, 0), () -> { if (checked) selected.remove(name); else select(hologram); open(); });
        }
        if (visible.isEmpty()) panel.info(22, Material.GLASS_BOTTLE, ui.text("empty"), List.of());
        panel.button(46, Material.WRITABLE_BOOK, ui.text("select-page"), "", () -> { visible.forEach(row -> select(row.hologram)); open(); });
        panel.button(47, Material.SHEARS, ui.text("clear"), "", () -> { selected.clear(); open(); });
        panel.button(48, Material.BUNDLE, ui.text("batch") + " · " + selected.size(), "", () -> {
            if (selected.isEmpty()) throw new IllegalArgumentException();
            new BatchEditGui(ui, List.copyOf(selected.values()), () -> { selected.clear(); open(); }, this::open).open();
        });
        panel.button(50, Material.ENDER_CHEST, ui.text("convert"), "", () -> {
            ui.require("convert");
            ui.gui.openGui(ui.player, new ConvertGui(ui));
        });
        panel.button(51, Material.RECOVERY_COMPASS, ui.text("stats"), ui.manager.entityCount() + " / " + ui.manager.sessions(), ui::stats);
        panel.button(52, Material.SLIME_BALL, ui.text("refresh"), "", this::open);
        panel.open();
    }

    private void reload() {
        ui.require("reload");
        var panel = ui.new Panel(ui.text("reload"), this::open);
        var scopes = List.of("config", "lang", "animations", "holograms", "all");
        var icons = List.of(Material.COMPARATOR, Material.WRITABLE_BOOK, Material.CLOCK, Material.MAP, Material.REPEATER);
        for (int index = 0; index < scopes.size(); index++) {
            String scope = scopes.get(index);
            String title = ui.text("reload-" + scope);
            panel.button(20 + index, icons.get(index), title, "/wh reload " + scope, () ->
                    ui.confirm(title, this::reload, () -> { ui.command("reload " + scope); open(); }));
        }
        panel.open();
    }

    private void select(Hologram hologram) {
        if (selected.size() >= 108 && !selected.containsKey(hologram.getName())) throw new IllegalArgumentException();
        selected.put(hologram.getName(), new GuiEditService.Target(hologram));
    }
}

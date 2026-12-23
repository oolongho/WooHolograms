package com.oolongho.holograms.gui;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class CraftEnginePicker {
    private final GuiSession ui;
    private final boolean block;
    private final Runnable back;
    private final Consumer<String> accept;
    private final List<String> ids;
    private String search = "";

    private CraftEnginePicker(GuiSession ui, boolean block, Runnable back, Consumer<String> accept) {
        ui.require("ce");
        this.ui = ui;
        this.block = block;
        this.back = back;
        this.accept = accept;
        var hook = ui.plugin.getCraftEngineHook();
        ids = (block ? hook.listBlockIds() : hook.listItemIds()).stream().sorted().toList();
    }

    static void buttons(GuiSession ui, GuiSession.Panel panel, Runnable back, Consumer<String> accept) {
        var hook = ui.plugin.getCraftEngineHook();
        if (hook == null || !hook.isReady()) return;
        panel.button(20, Material.ITEM_FRAME, "CraftEngine · ICON", ui.text("search"),
                () -> new CraftEnginePicker(ui, false, back, accept).open(0));
        panel.button(24, Material.GRASS_BLOCK, "CraftEngine · BLOCK", ui.text("search"),
                () -> new CraftEnginePicker(ui, true, back, accept).open(0));
    }

    private void open(int page) {
        String type = block ? "BLOCK" : "ICON";
        var panel = ui.new Panel("CraftEngine · " + type, back);
        var results = search.isEmpty() ? ids : ids.stream().filter(id -> id.toLowerCase(Locale.ROOT).contains(search)).toList();
        panel.item(4, Material.SPYGLASS, ui.text("search"), List.of(search, ui.text("right-clear")), () ->
                ui.input(ui.text("search"), search, () -> open(page), value -> {
                    search = value.toLowerCase(Locale.ROOT);
                    open(0);
                }), () -> { search = ""; open(0); });
        int start = panel.pages(page, results.size(), this::open);
        if (results.isEmpty()) panel.info(22, Material.GLASS_BOTTLE, ui.text("empty"), List.of());
        for (int index = start; index < Math.min(start + 36, results.size()); index++) {
            String id = results.get(index);
            panel.button(9 + index - start, block ? Material.GRASS_BLOCK : Material.ITEM_FRAME, id, type, () -> {
                ui.require("ce");
                var hook = ui.plugin.getCraftEngineHook();
                if (block ? hook.resolveBlockData(id) == null : hook.resolveItem(id) == null) throw new IllegalArgumentException();
                accept.accept("#" + type + ": " + id);
            });
        }
        panel.open();
    }
}

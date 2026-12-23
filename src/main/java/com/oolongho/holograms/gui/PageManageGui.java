package com.oolongho.holograms.gui;

import com.oolongho.holograms.hologram.Hologram;
import org.bukkit.Material;

import java.util.List;

final class PageManageGui extends Editor {
    private int swap = -1;

    PageManageGui(GuiSession ui, Hologram hologram, int index) { super(ui, hologram, index, -1); }

    void open(int requested) {
        check();
        var panel = ui.new Panel(name + " › " + ui.text("pages"), this::detail);
        int start = panel.pages(requested, hologram.getPageCount(), this::open);
        panel.button(2, Material.EMERALD, ui.text("add"), "", () -> {
            edit("addpage", "add", hologram::addPage);
            ui.detail(name, hologram.getPageCount() - 1);
        });
        panel.button(4, Material.CLOCK, ui.text("rotation"), hologram.rotationTicks() + " ticks", this::settings);
        panel.button(6, Material.HOPPER, ui.text("swap"), swap < 0 ? ui.text("right-swap") : "#" + (swap + 1) + " · " + ui.text("cancel"),
                () -> { swap = -1; open(requested); });
        for (int number = start; number < Math.min(start + 36, hologram.getPageCount()); number++) {
            int id = number;
            var entry = hologram.getPage(id);
            var icon = swap == id ? Material.LIME_DYE : entry.preferred() ? Material.ENCHANTED_BOOK : Material.BOOK;
            panel.item(9 + id - start, icon, "#" + (id + 1) + " " + entry.title(), List.of(
                    ui.text("lines") + ": " + entry.size() + " · " + ui.text("conditions") + ": " + entry.conditions().size(),
                    ui.text("page-actions") + ": " + entry.getActions().values().stream().mapToInt(List::size).sum(),
                    ui.text("rotation") + ": " + ui.state(entry.rotating()) + " · " + ui.text("preferred") + ": " + ui.state(entry.preferred()),
                    entry.isEmpty() ? "—" : entry.getLine(0).getContent(), ui.text("right-swap")), () -> {
                        check();
                        if (swap < 0) new PageManageGui(ui, hologram, id).settings();
                        else if (swap != id) {
                            edit("swappage", "swap", () -> hologram.swapPages(swap, id));
                            new PageManageGui(ui, hologram, id).open(requested);
                        }
                    }, () -> { swap = swap == id ? -1 : id; open(requested); });
        }
        panel.button(47, Material.MAP, ui.text("jump"), pageName(), () -> ui.input(ui.text("pages") + " 1–" + hologram.getPageCount(),
                String.valueOf(index + 1), () -> open(requested), value -> ui.detail(name, GuiValues.integer(value, 1, hologram.getPageCount()) - 1)));
        panel.open();
    }

    void settings() {
        check();
        var panel = ui.new Panel(path() + " › " + page.title(), () -> open(index / 36));
        panel.button(4, Material.MAP, ui.text("overview"), pageName(), this::detail);
        field(panel, 10, Material.NAME_TAG, "rename", page.title(), "1–48 / clear", this::settings, value -> {
            if (value.length() > 48) throw new IllegalArgumentException();
            page.title(value.equals("clear") ? "" : value);
        });
        panel.button(11, Material.WRITABLE_BOOK, ui.text("lines"), String.valueOf(page.size()), this::lines);
        panel.button(12, Material.TRIPWIRE_HOOK, ui.text("conditions"), String.valueOf(page.conditions().size()), () -> ConditionEditorGui.page(this, this::settings));
        panel.button(13, Material.COMMAND_BLOCK, ui.text("page-actions"), pageName(), () -> new ActionEditorGui(this, this::settings).open());
        panel.button(14, Material.SPYGLASS, ui.text("preview"), pageName(), this::preview);
        panel.button(15, Material.BOOKSHELF, ui.text("copy"), pageName(), () -> {
            edit("addpage", "copy", () -> hologram.duplicatePage(index)); ui.detail(name, hologram.getPageCount() - 1);
        });
        panel.button(16, Material.NETHER_STAR, ui.text("preferred"), ui.state(page.preferred()), () -> {
            edit("preferred", () -> hologram.getPages().forEach(entry -> entry.preferred(entry == page))); settings();
        });
        field(panel, 29, Material.CLOCK, "rotation", hologram.rotationTicks(), "0 = " + ui.text("off") + " · 1–1728000 ticks", this::settings,
                value -> hologram.rotateEvery(GuiValues.integer(value, 0, 1728000)));
        panel.button(31, Material.REPEATER, ui.text("participate"), ui.state(page.rotating()), () -> {
            edit("participate", () -> page.rotating(!page.rotating())); settings();
        });
        panel.button(33, Material.REDSTONE_TORCH, ui.text("rotation-toggle"), ui.state(hologram.rotationTicks() > 0), () -> {
            edit("rotate", "rotation", () -> hologram.rotateEvery(hologram.rotationTicks() == 0 ? 100 : 0)); settings();
        });
        if (hologram.getPageCount() > 1) panel.button(52, Material.BARRIER, ui.text("delete"), pageName(), () ->
                ui.confirm(path(), this::settings, () -> {
                    edit("removepage", "delete", () -> { if (hologram.getPageCount() <= 1) throw new IllegalStateException(); hologram.removePage(index); });
                    detail();
                }));
        panel.open();
    }
}

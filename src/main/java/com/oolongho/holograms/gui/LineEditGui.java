package com.oolongho.holograms.gui;

import com.oolongho.holograms.api.hologram.HologramType;
import com.oolongho.holograms.hologram.Hologram;
import org.bukkit.Material;

import java.util.List;

final class LineEditGui extends Editor {
    LineEditGui(GuiSession ui, Hologram hologram, int index, int row) { super(ui, hologram, index, row); }

    void open() {
        check();
        var panel = ui.new Panel(path() + " · " + line.getType(), this::lines);
        panel.info(4, LineListGui.icon(line), ui.text("content"), List.of(line.getContent(), ui.state(line.isEnabled())));
        panel.button(10, Material.OAK_SIGN, ui.text("content"), line.getContent(), this::content);
        panel.button(11, Material.ARMOR_STAND, ui.text("transform"), "XYZ", () -> new DisplaySettingsGui(this, this::open).transform());
        panel.button(12, Material.PAINTING, ui.text("display"), "", () -> new DisplaySettingsGui(this, this::open).open());
        panel.button(13, Material.TRIPWIRE_HOOK, ui.text("conditions"), String.valueOf(line.conditions().size()), () -> ConditionEditorGui.lines(this, List.of(line), this::open));
        panel.button(14, Material.COMMAND_BLOCK, ui.text("actions"), ui.state(line.hasActions()), () -> new ActionEditorGui(this, this::open).open());
        if (line.getType() == HologramType.TEXT) panel.button(15, Material.CLOCK, ui.text("animation"), "", () ->
                new AnimationEditorGui(ui, this::open, animation -> AnimationEditorGui.apply(this, List.of(line), animation)).library(0));
        panel.button(16, Material.SPYGLASS, ui.text("preview"), pageName(), this::preview);
        panel.button(28, line.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, ui.text("enabled"), ui.state(line.isEnabled()), () -> {
            edit("enabled", () -> { line.setEnabled(!line.isEnabled()); hologram.structureChanged(); }); open();
        });
        panel.button(30, Material.WRITABLE_BOOK, ui.text("copy"), "", () -> {
            edit("insertline", "copy", () -> {
                if (!page.canAddLine()) throw new IllegalArgumentException();
                page.insertLine(row + 1, line.clone(page, page.getNextLineLocation()));
            });
            new LineEditGui(ui, hologram, index, row + 1).open();
        });
        if (row > 0) panel.button(32, Material.ARROW, ui.text("up"), "", () -> move(-1));
        if (row + 1 < page.size()) panel.button(34, Material.ARROW, ui.text("down"), "", () -> move(1));
        panel.button(49, Material.BOOK, ui.text("overview"), name, this::detail);
        panel.button(52, Material.BARRIER, ui.text("delete"), "", () -> ui.confirm(path(), this::open, () -> {
            edit("removeline", "delete", () -> page.removeLine(row)); lines();
        }));
        panel.open();
    }

    private void move(int delta) {
        edit("swap", () -> page.swapLines(row, row + delta));
        new LineEditGui(ui, hologram, index, row + delta).open();
    }

    private void content() {
        check();
        var panel = ui.new Panel(path() + " › " + ui.text("content"), this::open);
        panel.button(10, Material.OAK_SIGN, ui.text("content"), line.getContent(), () -> ui.rawInput(ui.text("content") + " · MiniMessage / #ICON: DIAMOND",
                line.getContent(), this::content, value -> { edit("setline", "content", () -> line.setContent(value)); open(); }));
        panel.button(12, Material.CHEST, ui.text("hand"), "ItemStack", () -> { String value = LineListGui.hand(ui); edit("setline", "hand", () -> line.setContent(value)); open(); });
        CraftEnginePicker.buttons(ui, panel, this::content, value -> {
            edit("setline", "content", () -> line.setContent(value));
            open();
        });
        if (line.getType() == HologramType.ICON && !line.getContent().contains("stack:")) {
            panel.button(14, Material.NETHER_STAR, ui.text("glow"), "", () -> {
                String value = line.getContent().replaceAll("(?i)[: ]glow", "");
                edit("setline", "glow", () -> line.setContent(value.equals(line.getContent()) ? value + ":glow" : value)); open();
            });
        }
        if (row + 1 < page.size()) panel.button(16, Material.ARROW, ui.text("next-line"), "", () -> { check(); new LineEditGui(ui, hologram, index, row + 1).content(); });
        if (line.getType() == HologramType.TEXT) {
            panel.button(28, Material.INK_SAC, ui.text("text-color"), "#FFAA00", () -> wrap("color", "#FFAA00"));
            panel.button(30, Material.FEATHER, ui.text("font"), "minecraft:default", () -> wrap("font", "minecraft:default"));
            panel.button(32, Material.PAPER, ui.text("append"), "%player_name%", () -> ui.input("PlaceholderAPI", "%player_name%", this::content, value -> {
                edit("setline", "content", () -> line.setContent(line.getContent() + value)); open();
            }));
        }
        panel.open();
    }

    private void wrap(String type, String example) {
        ui.input(type, example, this::content, value -> {
            if (type.equals("color")) GuiValues.color(value);
            else if (!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException();
            edit("setline", "content", () -> line.setContent("<" + type + ":" + value + ">" + line.getContent() + "</" + type + ">")); open();
        });
    }
}

package com.oolongho.holograms.gui;

import com.oolongho.holograms.api.hologram.HologramType;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramLine;
import org.bukkit.Material;

import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class LineListGui extends Editor {
    private final Set<Integer> selected = new LinkedHashSet<>();
    private int current;

    LineListGui(GuiSession ui, Hologram hologram, int index) { super(ui, hologram, index, -1); }

    static Material icon(HologramLine line) {
        return switch (line.getType()) {
            case HEAD, SMALLHEAD -> Material.PLAYER_HEAD;
            case ICON -> Material.ITEM_FRAME;
            case BLOCK -> Material.STONE;
            case ENTITY -> Material.ZOMBIE_HEAD;
            default -> Material.PAPER;
        };
    }

    void open(int requested) {
        check();
        var panel = ui.new Panel(path() + " › " + ui.text("lines"), this::detail);
        int start = panel.pages(requested, page.size(), this::open);
        current = start / 36;
        panel.button(2, Material.EMERALD, ui.text("add"), "", () -> insert(page.size()));
        panel.button(3, Material.HOPPER, ui.text("insert"), "", () -> ui.input(ui.text("insert") + " 1–" + (page.size() + 1), "1", this::refresh,
                value -> insert(GuiValues.integer(value, 1, page.size() + 1) - 1)));
        panel.button(4, Material.BOOK, ui.text("pages"), pageName(), () -> new PageManageGui(ui, hologram, index).settings());
        panel.button(6, Material.BUNDLE, ui.text("batch") + " · " + selected.size(), ui.text("open-select"), this::batch);
        panel.button(7, Material.SHEARS, ui.text("clear"), "", () -> { selected.clear(); refresh(); });
        for (int number = start; number < Math.min(page.size(), start + 36); number++) {
            int id = number;
            var entry = page.getLine(id);
            boolean checked = selected.contains(id);
            panel.item(9 + id - start, checked ? Material.LIME_DYE : icon(entry), "#" + (id + 1) + " · " + entry.getType(), List.of(entry.getContent(),
                    ui.text("conditions") + ": " + entry.conditions().size() + " · " + ui.text("actions") + ": " + ui.state(entry.hasActions()),
                    ui.text("offset") + ": " + entry.getOffsetX() + " " + entry.getOffsetY() + " " + entry.getOffsetZ(), ui.text("open-select")),
                    () -> { check(); new LineEditGui(ui, hologram, index, id).open(); },
                    () -> { if (checked) selected.remove(id); else selected.add(id); refresh(); });
        }
        panel.open();
    }

    private void refresh() { open(current); }

    static String hand(GuiSession ui) {
        ui.require("hand");
        var item = ui.player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) throw new IllegalArgumentException();
        String content = "#ICON: stack:" + Base64.getEncoder().encodeToString(item.serializeAsBytes());
        if (content.length() > 65536) throw new IllegalArgumentException();
        return content;
    }

    private void insert(int id) {
        check();
        if (!page.canAddLine()) { ui.plugin.getMessages().send(ui.player, "edit.line-limit", "max", String.valueOf(ui.plugin.getConfigManager().getMaxLinesPerHologram())); return; }
        var panel = ui.new Panel(path() + " › " + ui.text("add"), this::refresh);
        Consumer<String> create = content -> {
            edit(id == page.size() ? "addline" : "insertline", "insert", () -> {
                if (!page.canAddLine() || !page.insertLine(id, content)) throw new IllegalArgumentException();
            });
            new LineEditGui(ui, hologram, index, id).open();
        };
        var icons = List.of(Material.PAPER, Material.ITEM_FRAME, Material.STONE, Material.PLAYER_HEAD, Material.TURTLE_HELMET, Material.ZOMBIE_HEAD);
        var types = List.of("TEXT", "ICON", "BLOCK", "HEAD", "SMALLHEAD", "ENTITY");
        var examples = List.of("MiniMessage / %player_name%", "DIAMOND / namespace:item", "STONE / namespace:block", "Steve", "Steve", "ZOMBIE");
        for (int number = 0; number < types.size(); number++) {
            String type = types.get(number);
            String example = examples.get(number);
            panel.button(10 + number, icons.get(number), type, example, () -> ui.rawInput(type + " · " + example, "", () -> insert(id),
                    value -> create.accept(type.equals("TEXT") ? value : "#" + type + ": " + value.trim())));
        }
        panel.button(31, Material.CHEST, ui.text("hand"), "ItemStack", () -> create.accept(hand(ui)));
        CraftEnginePicker.buttons(ui, panel, () -> insert(id), create);
        panel.open();
    }

    private void batch() {
        check();
        if (selected.isEmpty()) throw new IllegalArgumentException();
        var targets = selected.stream().map(page::getLine).toList();
        var panel = ui.new Panel(ui.text("batch") + " × " + targets.size(), this::refresh);
        field(panel, 10, Material.STICK, "offset", "0 0 0", "X Y Z", this::refresh, value -> {
            var xyz = GuiValues.vector(value, 3, -1024, 1024);
            targets.forEach(entry -> entry.setOffset(xyz[0], xyz[1], xyz[2]));
            hologram.structureChanged();
        });
        field(panel, 12, Material.RAIL, "height", "0.3", "0.001–256", this::refresh, value -> {
            double height = GuiValues.number(value, 0.001, 256);
            targets.forEach(entry -> entry.setHeight(height)); hologram.structureChanged();
        });
        panel.button(14, Material.TRIPWIRE_HOOK, ui.text("conditions"), ui.text("replace-all"), () ->
                ConditionEditorGui.lines(this, targets, this::refresh));
        panel.button(16, Material.COMMAND_BLOCK, ui.text("actions"), ui.text("append"), () -> new ActionEditorGui(this, this::refresh).append(targets));
        panel.button(30, Material.CLOCK, ui.text("animation"), "TEXT", () -> {
            var texts = targets.stream().filter(entry -> entry.getType() == HologramType.TEXT).toList();
            if (texts.isEmpty()) throw new IllegalArgumentException();
            new AnimationEditorGui(ui, this::refresh, animation -> AnimationEditorGui.apply(this, texts, animation)).library(0);
        });
        String numbers = selected.stream().map(number -> number + 1).sorted().toList().toString();
        panel.button(32, Material.BARRIER, ui.text("delete"), numbers, () -> ui.confirm(numbers, this::batch, () -> {
            edit("removeline", "delete", () -> selected.stream().sorted(java.util.Comparator.reverseOrder()).forEach(page::removeLine));
            selected.clear(); refresh();
        }));
        panel.open();
    }
}

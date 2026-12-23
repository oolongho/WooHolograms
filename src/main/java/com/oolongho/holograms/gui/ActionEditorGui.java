package com.oolongho.holograms.gui;

import com.oolongho.holograms.action.Action;
import com.oolongho.holograms.action.ActionType;
import com.oolongho.holograms.api.action.ClickType;
import com.oolongho.holograms.hologram.HologramLine;
import org.bukkit.Material;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

final class ActionEditorGui {
    private final Editor owner;
    private final GuiSession ui;
    private final Runnable back;
    private ClickType click = ClickType.LEFT;
    private int current;

    ActionEditorGui(Editor owner, Runnable back) { this.owner = owner; this.ui = owner.ui; this.back = back; }

    void open() {
        owner.check();
        var panel = ui.new Panel(owner.path() + " › " + ui.text("actions"), back);
        for (var option : ClickType.values()) {
            panel.button(2 + option.ordinal(), option == click ? Material.LIME_DYE : Material.STONE_BUTTON, option.name(), String.valueOf(actions(option).size()),
                    () -> { click = option; current = 0; open(); });
        }
        List<Action> actions = actions(click);
        int start = panel.pages(current, actions.size(), next -> { current = next; open(); });
        for (int index = start; index < Math.min(actions.size(), start + 36); index++) {
            int id = index;
            var action = actions.get(id);
            panel.button(9 + id - start, action.resolved() ? Material.COMMAND_BLOCK : Material.BARRIER,
                    "#" + (id + 1) + " · " + action.getType().getName(), action.getData(), () -> options(id, action));
        }
        panel.button(47, Material.EMERALD, ui.text("add"), click.name(), () -> choose(0, this::open, action -> {
            owner.edit("addaction", "actions", () -> {
                action.setClickType(click);
                if (owner.line == null) owner.page.addAction(click, action); else owner.line.addAction(click, action);
            }); open();
        }));
        panel.open();
    }

    private List<Action> actions(ClickType type) { return owner.line == null ? owner.page.getActions(type) : owner.line.getActions(type); }

    private void set(int id, Action action) {
        if (owner.line == null) owner.page.setAction(click, id, action); else owner.line.setAction(click, id, action);
    }

    private void options(int id, Action action) {
        owner.check();
        var panel = ui.new Panel(owner.path() + " › " + click.name(), this::open);
        panel.button(10, Material.WRITABLE_BOOK, ui.text("content"), action.toString(), () -> ui.input("TYPE:value", action.toString(), this::open, value -> {
            Action parsed = new Action(value);
            if (!parsed.resolved()) throw new IllegalArgumentException();
            owner.edit("addaction", "actions", () -> set(id, action.edited(parsed.getType(), parsed.getData()))); open();
        }));
        panel.button(12, Material.TRIPWIRE_HOOK, ui.text("conditions"), String.valueOf(action.conditions().size()), () ->
                new ConditionEditorGui(owner, owner.path() + " › " + click, action.conditions(), this::open, rules -> {
                    ui.require("addaction"); set(id, action.withConditions(rules));
                }).open());
        if (id > 0) panel.button(14, Material.ARROW, ui.text("up"), "", () -> swap(id, id - 1));
        if (id + 1 < actions(click).size()) panel.button(15, Material.ARROW, ui.text("down"), "", () -> swap(id, id + 1));
        panel.button(16, Material.BARRIER, ui.text("delete"), action.toString(), () -> ui.confirm(action.toString(), this::open, () -> {
            owner.edit("deleteaction", "delete", () -> {
                if (owner.line == null) owner.page.removeAction(click, id); else owner.line.removeAction(click, id);
            }); open();
        }));
        panel.open();
    }

    private void swap(int first, int second) {
        owner.edit("addaction", "swap", () -> {
            var previous = actions(click).get(first);
            set(first, actions(click).get(second)); set(second, previous);
        }); open();
    }

    void append(List<HologramLine> targets) {
        var panel = ui.new Panel(ui.text("actions") + " × " + targets.size(), back);
        for (var option : ClickType.values()) panel.button(10 + option.ordinal(), Material.STONE_BUTTON, option.name(), "", () ->
                choose(0, back, action -> {
                    owner.edit("addaction", "actions", () -> targets.forEach(line -> line.addAction(option, new Action(action.getType(), action.getData(), option))));
                    back.run();
                }));
        panel.open();
    }

    private void choose(int page, Runnable cancel, Consumer<Action> save) {
        ui.require("addaction");
        var panel = ui.new Panel(owner.path() + " › +", cancel);
        var types = ActionType.getActionTypes().stream().sorted(Comparator.comparing(ActionType::getName)).toList();
        int start = panel.pages(page, types.size(), next -> choose(next, cancel, save));
        for (int index = start; index < Math.min(start + 36, types.size()); index++) {
            var type = types.get(index);
            panel.button(9 + index - start, Material.COMMAND_BLOCK, type.getName(), "", () -> {
                if (type == ActionType.NEXT_PAGE || type == ActionType.PREV_PAGE) save.accept(new Action(type, owner.name));
                else if (type == ActionType.NONE) save.accept(new Action(type, ""));
                else ui.input(type.getName(), type == ActionType.PAGE ? owner.name + ":1" : "", cancel, value -> save.accept(new Action(type, value)));
            });
        }
        panel.open();
    }
}

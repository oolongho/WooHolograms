package com.oolongho.holograms.gui;

import com.oolongho.holograms.hologram.HologramLine;
import com.oolongho.holograms.visibility.Conditions;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class ConditionEditorGui {
    private static final List<String> TYPES = List.of("permission", "world", "level", "gamemode", "time", "weather", "sneak", "item", "placeholder", "balance", "data");
    private static final List<String> EXAMPLES = List.of("vip.view", "world", "10", "SURVIVAL", "12000", "rain", "true", "DIAMOND", "10", "100", "1");
    private final GuiSession ui;
    private final Runnable back;
    private final ConditionDraft draft;
    private final Consumer<List<Map<?, ?>>> apply;
    private final String scope;
    private boolean dirty;

    static void hologram(Editor owner) {
        new ConditionEditorGui(owner, owner.name, owner.hologram.conditions(), owner::detail, owner.hologram::conditions).open();
    }

    static void page(Editor owner, Runnable back) {
        new ConditionEditorGui(owner, owner.path(), owner.page.conditions(), back, owner.page::conditions).open();
    }

    static void lines(Editor owner, List<HologramLine> lines, Runnable back) {
        new ConditionEditorGui(owner, owner.path() + " × " + lines.size(), lines.getFirst().conditions(), back,
                rules -> lines.forEach(line -> line.conditions(rules))).open();
    }

    ConditionEditorGui(Editor owner, String scope, List<Map<?, ?>> original, Runnable back, Consumer<List<Map<?, ?>>> apply) {
        owner.check();
        ui = owner.ui;
        this.scope = scope;
        this.back = back;
        draft = new ConditionDraft(original);
        this.apply = rules -> owner.edit("conditions", () -> {
            apply.accept(rules);
            owner.hologram.structureChanged();
            ui.manager.reindex(owner.hologram);
        });
    }

    void open() {
        group(draft.rules, "all", 0, 0, () -> {
            if (dirty) ui.confirm(ui.text("discard"), this::open, back); else back.run();
        });
    }

    private void group(List<Map<?, ?>> rules, String mode, int depth, int page, Runnable parent) {
        var panel = ui.new Panel(scope + " › " + mode + " · " + depth, parent);
        Runnable refresh = () -> group(rules, mode, depth, page, parent);
        int start = panel.pages(page, rules.size(), next -> group(rules, mode, depth, next, parent));
        panel.button(2, Material.EMERALD, ui.text("add"), ui.text("conditions"), () -> choose(rules, depth, refresh));
        panel.button(4, Material.COMPARATOR, ui.text("test"), ui.player.getName(), () -> {
            boolean result = Conditions.matches(draft.validated(), ui.player);
            ui.message(result ? "pass" : "fail", !result);
        });
        panel.button(6, Material.LIME_CONCRETE, ui.text("apply"), dirty ? ui.text("unsaved") : scope, () -> {
            var result = draft.validated();
            ui.confirm(scope + " · " + ui.text("replace-all"), refresh, () -> { apply.accept(result); back.run(); });
        });
        for (int index = start; index < Math.min(start + 36, rules.size()); index++) {
            int id = index;
            var rule = rules.get(id);
            String key = ConditionDraft.group(rule);
            String title = key == null ? rule.get("type") + " " + (rule.containsKey("op") ? rule.get("op") : "=") + " " + rule.get("value") : key + " · " + ConditionDraft.children(rule).size();
            panel.item(9 + id - start, key == null ? Material.PAPER : Material.BOOK, title,
                    List.of(java.util.Objects.toString(rule.get("key"), ""), ui.text("right-more")), () -> {
                        if (key != null) group(ConditionDraft.children(rule), key, depth + 1, 0, refresh);
                        else leaf(rule.get("type").toString().toLowerCase(java.util.Locale.ROOT), rule, refresh, updated -> rules.set(id, updated));
                    }, () -> options(rules, id, refresh));
        }
        panel.open();
    }

    private void options(List<Map<?, ?>> rules, int id, Runnable back) {
        var panel = ui.new Panel(scope + " › " + (id + 1), back);
        var rule = rules.get(id);
        panel.button(20, Material.WRITABLE_BOOK, ui.text("copy"), "", () -> { rules.add(id + 1, ConditionDraft.copy(rule)); dirty = true; back.run(); });
        panel.button(24, Material.BARRIER, ui.text("delete"), "", () -> ui.confirm(scope, back, () -> { rules.remove(id); dirty = true; back.run(); }));
        if (ConditionDraft.group(rule) != null) for (String key : ConditionDraft.GROUPS) {
            panel.button(30 + ConditionDraft.GROUPS.indexOf(key), Material.BOOK, key, ui.text(key), () -> {
                rules.set(id, Map.of(key, ConditionDraft.children(rule))); dirty = true; back.run();
            });
        }
        panel.open();
    }

    private void choose(List<Map<?, ?>> rules, int depth, Runnable back) {
        var panel = ui.new Panel(ui.text("conditions") + " › +", back);
        for (String type : TYPES) {
            panel.button(10 + TYPES.indexOf(type), Material.PAPER, ui.text(type), EXAMPLES.get(TYPES.indexOf(type)), () -> leaf(type, Map.of(), back, rules::add));
        }
        if (depth < 16) for (String key : ConditionDraft.GROUPS) {
            panel.button(30 + ConditionDraft.GROUPS.indexOf(key), Material.BOOK, key, ui.text(key), () -> {
                List<Map<?, ?>> nested = new ArrayList<>();
                rules.add(Map.of(key, nested)); dirty = true;
                group(nested, key, depth + 1, 0, back);
            });
        }
        panel.open();
    }

    private void leaf(String type, Map<?, ?> original, Runnable back, Consumer<Map<?, ?>> save) {
        var panel = ui.new Panel(scope + " › " + ui.text(type), back);
        List<String> operators = type.equals("permission") ? List.of("=", "!=") : List.of("=", "!=", ">", ">=", "<", "<=", "contains");
        for (String operator : operators) panel.button(10 + operators.indexOf(operator), Material.COMPARATOR, operator, ui.text("operator"), () -> {
            var next = new LinkedHashMap<Object, Object>(original);
            next.put("type", type.equals("balance") || type.equals("data") ? "placeholder" : type);
            next.put("op", operator);
            Runnable value = () -> ui.input(ui.text(type) + " " + operator + " · " + EXAMPLES.get(TYPES.indexOf(type)),
                    original.containsKey("value") ? original.get("value").toString() : "", back, input -> {
                        if (input.isBlank()) throw new IllegalArgumentException();
                        if (type.equals("level") || type.equals("time")) GuiValues.integer(input, 0, Integer.MAX_VALUE);
                        if (type.equals("balance")) GuiValues.number(input, -1e15, 1e15);
                        if (type.equals("sneak") && !input.matches("(?i)true|false")) throw new IllegalArgumentException();
                        next.put("value", input); save.accept(Conditions.read(List.of(next)).getFirst()); dirty = true; back.run();
                    });
            if (type.equals("balance")) next.put("key", "%vault_eco_balance%");
            if (type.equals("placeholder") || type.equals("data")) {
                ui.input(ui.text(type), original.containsKey("key") ? original.get("key").toString() : type.equals("data") ? "{board:top:1}" : "%player_level%", back,
                        input -> { next.put("key", input); value.run(); });
            } else value.run();
        });
        panel.open();
    }
}

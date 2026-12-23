package com.oolongho.holograms.gui;

import com.oolongho.holograms.action.InteractionSettings;
import org.bukkit.Material;

final class InteractionSettingsGui {
    private final Editor owner;
    private final GuiSession ui;

    InteractionSettingsGui(Editor owner) { this.owner = owner; ui = owner.ui; }

    void open() {
        owner.check();
        var settings = owner.hologram.interaction();
        var config = ui.plugin.getConfigManager();
        var policy = settings.policy(config.getClickPolicy());
        var panel = ui.new Panel(owner.name + " › " + ui.text("interaction"), owner::detail);
        panel.info(4, Material.TARGET, ui.text("global") + " · " + ui.state(config.isInteractionEnabled()),
                java.util.List.of(ui.text("range") + ": " + policy.reach(), ui.text("box-hint")));
        toggle(panel, 10, "enabled", true);
        toggle(panel, 11, "attack", true);
        toggle(panel, 12, "offhand", false);
        toggle(panel, 13, "line-routing", true);
        toggle(panel, 14, "fallback", policy.fallback());
        toggle(panel, 15, "both", policy.both());
        toggle(panel, 16, "through", true);
        toggle(panel, 19, "debug", ui.plugin.getConfig().getBoolean("interaction.debug-boxes"));
        toggle(panel, 20, "non-text", ui.plugin.getConfig().getBoolean("interaction.non-text", true));
        panel.button(21, Material.HOPPER, ui.text("scope"), policy.scope(), () -> {
            var modes = InteractionSettings.SCOPES;
            update("scope", modes.get((modes.indexOf(policy.scope()) + 1) % modes.size()));
        });
        owner.field(panel, 22, Material.CLOCK, "cooldown", settings.cooldown(config.getClickCooldownTicks()), "0–72000 ticks", this::open,
                value -> owner.hologram.interaction(settings.with("cooldown", GuiValues.integer(value, 0, 72000))));
        for (String key : java.util.List.of("width", "height")) {
            owner.field(panel, key.equals("width") ? 23 : 24, Material.GLASS, "box-" + key, settings.values().getOrDefault(key, "reset"),
                    "0.01–64 / reset", this::open, value -> owner.hologram.interaction(settings.with(key, value.equals("reset") ? null : GuiValues.number(value, 0.01, 64))));
        }
        String offset = settings.dimension("x", 0) + " " + settings.dimension("y", 0) + " " + settings.dimension("z", 0);
        owner.field(panel, 25, Material.STICK, "box-offset", offset, "X Y Z · -64–64", this::open, value -> {
            var xyz = GuiValues.vector(value, 3, -64, 64);
            owner.hologram.interaction(settings.with("x", xyz[0]).with("y", xyz[1]).with("z", xyz[2]));
        });
        panel.button(30, Material.COMMAND_BLOCK, ui.text("page-actions"), owner.pageName(), () -> new ActionEditorGui(owner, this::open).open());
        panel.button(32, Material.MILK_BUCKET, ui.text("inherit"), ui.text("interaction"), () -> ui.confirm(owner.name, this::open, () -> {
            owner.edit("interaction", () -> owner.hologram.interaction(InteractionSettings.DEFAULT)); open();
        }));
        panel.open();
    }

    private void toggle(GuiSession.Panel panel, int slot, String key, boolean fallback) {
        boolean value = owner.hologram.interaction().flag(key, fallback);
        panel.button(slot, value ? Material.LIME_DYE : Material.GRAY_DYE, ui.text(key), ui.state(value), () -> update(key, !value));
    }

    private void update(String key, Object value) {
        owner.edit(key, () -> owner.hologram.interaction(owner.hologram.interaction().with(key, value)));
        open();
    }
}

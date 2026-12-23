package com.oolongho.holograms.gui;

import com.oolongho.holograms.api.hologram.Billboard;
import com.oolongho.holograms.api.hologram.Brightness;
import com.oolongho.holograms.api.hologram.TextAlignment;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramLine;
import org.bukkit.Material;

import java.util.function.Consumer;

final class DisplaySettingsGui {
    private final Editor owner;
    private final GuiSession ui;
    private final Hologram hologram;
    private final HologramLine line;
    private final Runnable back;

    DisplaySettingsGui(Editor owner, Runnable back) {
        this.owner = owner;
        ui = owner.ui;
        hologram = owner.hologram;
        line = owner.line;
        this.back = back;
    }

    private void toggle(GuiSession.Panel panel, int slot, String key, boolean current, Consumer<Boolean> set) {
        panel.button(slot, current ? Material.LIME_DYE : Material.GRAY_DYE, ui.text(key), ui.state(current), () -> {
            owner.edit(key.equals("double-sided") ? "setdoublesided" : "setchroma", key, () -> set.accept(!current)); open();
        });
    }

    private static String color(Integer value) {
        return value == null || value == -1 ? "reset" : String.format("#%06X", value & 0xffffff);
    }

    private static String xyz(Number first, Number second, Number third) {
        return first == null && second == null && third == null ? "reset" : first + " " + second + " " + third;
    }

    void open() {
        owner.check();
        var panel = ui.new Panel(owner.path() + " › " + ui.text("display"), back);
        panel.button(4, Material.ARMOR_STAND, ui.text("transform"), "XYZ", this::transform);
        var mode = line == null ? hologram.getBillboard() : line.getBillboard();
        panel.button(10, Material.COMPASS, "Billboard", mode == null ? ui.text("inherit") : mode.name(), this::billboard);
        var brightness = line == null ? hologram.getBrightness() : line.getBrightness();
        owner.field(panel, 11, Material.GLOWSTONE, "brightness", brightness == null ? "reset" : brightness.getSkyLight() + " " + brightness.getBlockLight(),
                "sky block · 0–15 / reset", this::open, value -> {
                    Brightness result = null;
                    if (!value.equals("reset")) {
                        String[] parts = value.split(" +");
                        if (parts.length != 2) throw new IllegalArgumentException();
                        result = Brightness.of(GuiValues.integer(parts[0], 0, 15), GuiValues.integer(parts[1], 0, 15));
                    }
                    if (line == null) hologram.setBrightness(result); else line.setBrightness(result);
                });
        owner.field(panel, 12, Material.GLOWSTONE_DUST, "glow", color(line == null ? Integer.valueOf(hologram.getGlowColor()) : line.getGlowColor()),
                "#FFAA00 / reset", this::open, value -> {
                    int result = GuiValues.color(value);
                    if (line == null) hologram.setGlowColor(result); else line.setGlowColor(result == -1 ? null : result);
                });
        String shadow = line == null ? hologram.getShadowRadius() + " " + hologram.getShadowStrength()
                : line.getShadowRadius() == null ? "reset" : line.getShadowRadius() + " " + line.getShadowStrength();
        owner.field(panel, 13, Material.GRAY_DYE, "shadow", shadow, "0–64 0–1 / reset", this::open, value -> {
            if (value.equals("reset") && line != null) { line.setShadowRadius(null); line.setShadowStrength(null); return; }
            var pair = GuiValues.vector(value.equals("reset") ? "0 1" : value, 2, 0, 64);
            if (pair[1] > 1) throw new IllegalArgumentException();
            if (line == null) { hologram.setShadowRadius((float) pair[0]); hologram.setShadowStrength((float) pair[1]); }
            else { line.setShadowRadius((float) pair[0]); line.setShadowStrength((float) pair[1]); }
        });
        toggle(panel, 14, "rainbow-glow", line == null ? hologram.isChromaGlow() : line.isChromaGlow(), value -> {
            if (line == null) hologram.setChromaGlow(value); else line.setChromaGlow(value);
        });
        toggle(panel, 15, "rainbow-bg", line == null ? hologram.isChromaBackground() : line.isChromaBackground(), value -> {
            if (line == null) hologram.setChromaBackground(value); else line.setChromaBackground(value);
        });
        if (line == null) {
            toggle(panel, 16, "double-sided", hologram.isDoubleSided(), hologram::setDoubleSided);
            panel.button(28, Material.REPEATER, ui.text("alignment"), hologram.getAlignment().name(), () -> {
                var values = TextAlignment.values();
                owner.edit("alignment", () -> hologram.setAlignment(values[(hologram.getAlignment().ordinal() + 1) % values.length])); open();
            });
            owner.field(panel, 29, Material.RAIL, "spacing", hologram.getLineHeight(), "0.001–256", this::open,
                    value -> hologram.setLineHeight(GuiValues.number(value, 0.001, 256)));
            owner.field(panel, 30, Material.PAPER, "width", hologram.getLineWidth(), "1–999", this::open,
                    value -> hologram.setLineWidth(GuiValues.integer(value, 1, 999)));
            owner.field(panel, 31, Material.BLACK_STAINED_GLASS_PANE, "background", color(hologram.getBackgroundColor()), "#FFAA00", this::open,
                    value -> hologram.setBackgroundColor(GuiValues.color(value) & 0xffffff));
            owner.field(panel, 32, Material.GLASS, "alpha", hologram.getBackgroundAlpha(), "0–255", this::open,
                    value -> hologram.setBackgroundAlpha(GuiValues.integer(value, 0, 255)));
        } else {
            panel.button(31, Material.MILK_BUCKET, ui.text("inherit"), ui.text("display"), () -> ui.confirm(owner.path(), this::open, () -> {
                owner.edit("inherit", () -> {
                    line.setBillboard(null); line.setChromaBackground(null); line.setChromaGlow(null);
                    line.setGlowColor(null); line.setBrightness(null); line.setShadowRadius(null); line.setShadowStrength(null);
                    line.setCustomYaw(null); line.setCustomPitch(null);
                    line.setScale(null, null, null); line.setTranslation(null, null, null); line.moveDuration(-1);
                    hologram.structureChanged();
                }); open();
            }));
        }
        panel.open();
    }

    private void billboard() {
        var panel = ui.new Panel(owner.path() + " › Billboard", this::open);
        for (var mode : Billboard.values()) panel.button(10 + mode.ordinal(), Material.COMPASS, mode.name(), "", () -> {
            owner.edit("display", () -> { if (line == null) hologram.setBillboard(mode); else line.setBillboard(mode); }); open();
        });
        panel.open();
    }

    void transform() {
        owner.check();
        var panel = ui.new Panel(owner.path() + " › XYZ", back);
        String scale = line == null ? xyz(hologram.getScaleX(), hologram.getScaleY(), hologram.getScaleZ()) : xyz(line.getScaleX(), line.getScaleY(), line.getScaleZ());
        owner.field(panel, 10, Material.SLIME_BALL, "scale", scale, "1 1 1 / reset", this::transform, value -> {
            if (line != null && value.equals("reset")) { line.setScale(null, null, null); return; }
            var xyz = GuiValues.vector(value.equals("reset") ? "1 1 1" : value, 3, 0.001, 256);
            if (line == null) hologram.setScale((float) xyz[0], (float) xyz[1], (float) xyz[2]);
            else line.setScale((float) xyz[0], (float) xyz[1], (float) xyz[2]);
        });
        String translation = line == null ? xyz(hologram.getTranslationX(), hologram.getTranslationY(), hologram.getTranslationZ())
                : xyz(line.getTranslationX(), line.getTranslationY(), line.getTranslationZ());
        owner.field(panel, 12, Material.PISTON, "translation", translation, "0 0 0 / reset", this::transform, value -> {
            if (line != null && value.equals("reset")) { line.setTranslation(null, null, null); return; }
            var xyz = GuiValues.vector(value.equals("reset") ? "0 0 0" : value, 3, -1024, 1024);
            if (line == null) hologram.setTranslation(xyz[0], xyz[1], xyz[2]); else line.setTranslation(xyz[0], xyz[1], xyz[2]);
        });
        Float yaw = line == null ? Float.valueOf(hologram.getFacing()) : line.getCustomYaw();
        Float pitch = line == null ? hologram.getPitch() : line.getCustomPitch();
        owner.field(panel, 14, Material.SPYGLASS, "angle", (yaw == null ? 0 : yaw) + " " + (pitch == null ? 0 : pitch), "yaw pitch · 90 0", this::transform, value -> {
            var angles = GuiValues.vector(value, 2, -360, 360);
            if (Math.abs(angles[1]) > 90) throw new IllegalArgumentException();
            if (line == null) { hologram.setBillboard(Billboard.FIXED_ANGLE); hologram.setFacing((float) angles[0]); hologram.setPitch((float) angles[1]); }
            else { line.setBillboard(Billboard.FIXED_ANGLE); line.setCustomYaw((float) angles[0]); line.setCustomPitch((float) angles[1]); }
        });
        int duration = line == null ? hologram.moveDuration() : line.moveDuration();
        owner.field(panel, 16, Material.CLOCK, "duration", duration, "-1 = " + ui.text("inherit") + " · 0–59 ticks", this::transform, value -> {
            int ticks = GuiValues.integer(value, -1, 59);
            if (line == null) hologram.moveDuration(ticks); else line.moveDuration(ticks);
            hologram.structureChanged();
        });
        if (line != null) {
            owner.field(panel, 30, Material.STICK, "offset", xyz(line.getOffsetX(), line.getOffsetY(), line.getOffsetZ()), "X Y Z", this::transform, value -> {
                var xyz = GuiValues.vector(value, 3, -1024, 1024); line.setOffset(xyz[0], xyz[1], xyz[2]);
            });
            owner.field(panel, 32, Material.RAIL, "height", line.getBaseHeight(), "0.001–256", this::transform, value -> {
                line.setHeight(GuiValues.number(value, 0.001, 256)); hologram.structureChanged();
            });
        }
        panel.open();
    }
}

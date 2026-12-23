package com.oolongho.holograms.gui;

import com.oolongho.holograms.storage.YamlLibrary;
import com.oolongho.holograms.animation.TextAnimation;
import com.oolongho.holograms.animation.custom.AnimationSequence;
import com.oolongho.holograms.animation.custom.AnimationSequence.Frame;
import com.oolongho.holograms.animation.custom.CustomTextAnimation;
import com.oolongho.holograms.hologram.HologramLine;
import com.oolongho.holograms.util.SchedulerUtil;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class AnimationEditorGui {
    private static final Pattern WRAPPER = Pattern.compile("^[<{]#?ANIM:\\w+(:[^>}]+)?[}>](.*)[<{]/#?ANIM[}>]$");
    private final GuiSession ui;
    private final Runnable back;
    private final Consumer<String> apply;
    private final YamlLibrary files;
    private final List<Frame> frames = new ArrayList<>();
    private String name;
    private String previous;
    private YamlConfiguration config;
    private int pause;
    private boolean bounce;
    private int loops;
    private boolean dirty;
    private int current;
    private int previewId;

    AnimationEditorGui(GuiSession ui, Runnable back, Consumer<String> apply) {
        this.ui = ui;
        this.back = back;
        this.apply = apply;
        files = new YamlLibrary(ui.plugin.getDataFolder().toPath(), "animations");
    }

    static void apply(Editor owner, List<HologramLine> lines, String animation) {
        owner.edit("setline", "animation", () -> {
            for (var line : lines) {
                var match = WRAPPER.matcher(line.getContent());
                String content = match.matches() ? match.group(2) : line.getContent();
                line.setContent(animation.isEmpty() ? content : "<#ANIM:" + animation + ">" + content + "</#ANIM>");
            }
        });
    }

    void library(int requested) {
        var panel = ui.new Panel(ui.text("animation"), back);
        var animations = ui.plugin.getAnimationManager().getAnimations().stream().sorted(Comparator.comparing(TextAnimation::getName)).toList();
        int start = panel.pages(requested, animations.size(), this::library);
        current = start / 36;
        panel.button(4, Material.EMERALD, ui.text("create"), "A–Z · 0–9 · _", () -> {
            ui.require("animation");
            ui.input(ui.text("name"), "", this::returnToLibrary, id -> {
                validateName(id);
                load(id, null, new YamlConfiguration(), new AnimationSequence(List.of(new Frame("{text}", 5)), 0, false, 0));
            });
        });
        if (apply != null) panel.button(7, Material.MILK_BUCKET, ui.text("remove-animation"), "", () -> { apply.accept(""); back.run(); });
        for (int index = start; index < Math.min(animations.size(), start + 36); index++) {
            var animation = animations.get(index);
            String id = animation.getName();
            boolean custom = animation instanceof CustomTextAnimation;
            panel.item(9 + index - start, custom ? Material.WRITABLE_BOOK : Material.BOOK, id,
                    List.of(apply == null ? ui.text("play") : ui.text("apply"), ui.text("right-more")), () -> {
                        if (apply == null) preview(animation, panel);
                        else { apply.accept(id); back.run(); }
                    }, () -> options(animation));
        }
        panel.open();
    }

    private void returnToLibrary() { library(current); }

    private void options(TextAnimation animation) {
        String id = animation.getName();
        var panel = ui.new Panel(ui.text("animation") + " › " + id, this::returnToLibrary);
        panel.button(20, Material.SPYGLASS, ui.text("play"), id, () -> preview(animation, panel));
        if (animation instanceof CustomTextAnimation) panel.button(24, Material.WRITABLE_BOOK, ui.text("frames"), id, () -> {
            ui.require("animation");
            ui.async(() -> {
                String raw = files.read(id);
                var yaml = new YamlConfiguration(); yaml.loadFromString(raw);
                var sequence = AnimationSequence.read(yaml);
                return (Runnable) () -> load(id, raw, yaml, sequence);
            }, this::returnToLibrary, Runnable::run);
        });
        panel.open();
    }

    private void preview(TextAnimation animation, GuiScreen panel) {
        preview(animation, panel, 0, ++previewId);
    }

    private void preview(TextAnimation animation, GuiScreen panel, int tick, int id) {
        if (id != previewId || ui.gui.getCurrentGui(ui.player) != panel || tick >= 120) return;
        String output = animation instanceof CustomTextAnimation custom ? custom.previewAt("WooHolograms", tick)
                : animation.animate("WooHolograms", tick);
        ui.player.sendActionBar(ui.plugin.getMessages().parse(output));
        SchedulerUtil.runTaskLater(ui.player, () -> preview(animation, panel, tick + 2, id), 2);
    }

    private void load(String id, String raw, YamlConfiguration yaml, AnimationSequence sequence) {
        name = id; previous = raw; config = yaml; dirty = raw == null;
        frames.clear(); frames.addAll(sequence.frames());
        pause = sequence.pause(); bounce = sequence.bounce(); loops = sequence.loops();
        edit(0);
    }

    private AnimationSequence sequence() { return new AnimationSequence(frames, pause, bounce, loops); }

    private void edit(int page) {
        Runnable refresh = () -> edit(page);
        var panel = ui.new Panel(name + " › " + ui.text("frames") + (dirty ? " *" : ""), () -> {
            if (dirty) ui.confirm(ui.text("discard"), refresh, this::returnToLibrary); else returnToLibrary();
        });
        int start = panel.pages(page, frames.size(), this::edit);
        panel.button(1, Material.EMERALD, ui.text("add"), "{text}", () -> ui.rawInput(ui.text("content"), "{text}", refresh, value -> {
            if (frames.stream().mapToInt(Frame::ticks).sum() > 11995) throw new IllegalArgumentException();
            frames.add(new Frame(value, 5)); dirty = true; edit((frames.size() - 1) / 36);
        }));
        panel.button(2, Material.CLOCK, ui.text("pause"), pause + " ticks", () -> ui.input("0–12000 ticks", String.valueOf(pause), refresh, value -> {
            pause = GuiValues.integer(value, 0, 12000); dirty = true; refresh.run();
        }));
        panel.button(3, Material.REPEATER, ui.text("speed"), ui.text("replace-all"), () -> ui.input("1–12000 ticks", String.valueOf(frames.getFirst().ticks()), refresh, value -> {
            int duration = GuiValues.integer(value, 1, 12000 / frames.size());
            frames.replaceAll(frame -> new Frame(frame.text(), duration)); dirty = true; refresh.run();
        }));
        panel.button(4, Material.COMPARATOR, ui.text("loops"), String.valueOf(loops), () -> ui.input(ui.text("loops"), String.valueOf(loops), refresh, value -> {
            loops = GuiValues.integer(value, 0, 100000); dirty = true; refresh.run();
        }));
        panel.button(5, Material.PISTON, ui.text("bounce"), ui.state(bounce), () -> { bounce = !bounce; dirty = true; refresh.run(); });
        panel.button(6, Material.SPYGLASS, ui.text("play"), "", () -> preview(new CustomTextAnimation(name, sequence()), panel));
        panel.button(8, Material.LIME_CONCRETE, ui.text("save"), name, () -> save(name, false));
        for (int index = start; index < Math.min(start + 36, frames.size()); index++) {
            int id = index;
            Frame frame = frames.get(id);
            panel.button(9 + id - start, Material.PAPER, "#" + (id + 1) + " · " + frame.ticks() + " ticks", frame.text(), () -> frame(id, refresh));
        }
        panel.button(46, Material.WRITABLE_BOOK, ui.text("save-as"), "", () -> ui.input(ui.text("name"), name + "_copy", refresh, id -> save(id, false)));
        if (previous != null) {
            panel.button(47, Material.NAME_TAG, ui.text("rename"), ui.text("reference-warning"), () -> ui.input(ui.text("name"), name, refresh, id -> {
                validateName(id); ui.confirm(ui.text("reference-warning"), refresh, () -> save(id, true));
            }));
            panel.button(52, Material.BARRIER, ui.text("delete"), ui.text("reference-warning"), () -> ui.confirm(name, refresh, () -> {
                ui.require("animation");
                var manager = ui.plugin.getAnimationManager();
                String original = name, old = previous;
                ui.async(() -> { files.store(original, old, null); manager.updateCustom(original, null); return original; }, refresh, ignored -> returnToLibrary());
            }));
        }
        panel.open();
    }

    private void frame(int id, Runnable back) {
        var frame = frames.get(id);
        var panel = ui.new Panel(name + " › " + (id + 1), back);
        panel.button(10, Material.OAK_SIGN, ui.text("content"), frame.text(), () -> ui.rawInput(ui.text("content") + " · <gradient:red:blue>{text}</gradient>", frame.text(), back, value -> {
            frames.set(id, new Frame(value, frame.ticks())); dirty = true; back.run();
        }));
        panel.button(12, Material.CLOCK, ui.text("frame-time"), frame.ticks() + " ticks", () -> ui.input("1–12000 ticks", String.valueOf(frame.ticks()), back, value -> {
            int remaining = 12000 - frames.stream().mapToInt(Frame::ticks).sum() + frame.ticks();
            frames.set(id, new Frame(frame.text(), GuiValues.integer(value, 1, remaining))); dirty = true; back.run();
        }));
        if (id > 0) panel.button(14, Material.ARROW, ui.text("up"), "", () -> { java.util.Collections.swap(frames, id, id - 1); dirty = true; back.run(); });
        if (id + 1 < frames.size()) panel.button(15, Material.ARROW, ui.text("down"), "", () -> { java.util.Collections.swap(frames, id, id + 1); dirty = true; back.run(); });
        if (frames.size() > 1) panel.button(16, Material.BARRIER, ui.text("delete"), "", () -> ui.confirm(frame.text(), back, () -> {
            frames.remove(id); dirty = true; back.run();
        }));
        panel.open();
    }

    private void validateName(String id) {
        if (!files.valid(id) || ui.plugin.getAnimationManager().hasAnimation(id)) throw new IllegalArgumentException();
    }

    private void save(String id, boolean rename) {
        ui.require("animation");
        if (!id.equals(name) || previous == null) validateName(id);
        var sequence = sequence();
        sequence.write(config);
        String output = config.saveToString();
        String original = name, old = previous;
        var manager = ui.plugin.getAnimationManager();
        ui.async(() -> {
            if (rename) files.rename(original, old, id, output);
            else files.store(id, id.equals(original) ? old : null, output);
            manager.updateCustom(id, new CustomTextAnimation(id, sequence));
            if (rename) manager.updateCustom(original, null);
            return id;
        }, () -> edit(0), saved -> { ui.message("saved", false); returnToLibrary(); });
    }
}

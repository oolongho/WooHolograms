package com.oolongho.holograms.gui;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramManager;
import com.oolongho.holograms.storage.YamlHologramStorage;
import com.oolongho.holograms.util.SchedulerUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static com.oolongho.holograms.gui.GuiValues.shortText;

public final class GuiSession {
    final Player player;
    final WooHolograms plugin;
    final GuiManager gui;
    final HologramManager manager;
    final GuiEditService edits;
    final YamlHologramStorage storage;
    final HologramListGui browser;

    public GuiSession(WooHolograms plugin, Player player) {
        this.player = player;
        this.plugin = plugin;
        gui = plugin.getGuiManager();
        manager = plugin.getHologramManager();
        edits = gui.edits();
        storage = (YamlHologramStorage) plugin.getStorage();
        browser = new HologramListGui(this);
    }

    public void list() { browser.open(); }

    public void detail(String name, int page) {
        Hologram hologram = manager.getHologram(name);
        if (hologram == null || hologram.isDestroyed() || !hologram.isPersistent()) { list(); return; }
        new HologramDetailGui(this, hologram, page).open();
    }

    String text(String key) { return plugin.getMessages().getRaw("workbench." + key); }
    String state(boolean value) { return text(value ? "on" : "off"); }
    void require(String operation) {
        if (!edits.allowed(player, operation)) throw new SecurityException();
    }
    void message(String key, boolean error) {
        var feedback = Component.text(text(key), error ? NamedTextColor.RED : NamedTextColor.GREEN);
        player.sendMessage(feedback);
        player.sendActionBar(feedback);
    }

    void run(Runnable task) {
        if (!player.isOnline()) return;
        try {
            require("gui");
            task.run();
        } catch (SecurityException denied) {
            plugin.getMessages().send(player, "gui.msg-no-permission");
            player.sendActionBar(plugin.getMessages().get("gui.msg-no-permission"));
        } catch (IllegalArgumentException invalid) {
            message("invalid", true);
        } catch (IllegalStateException | IndexOutOfBoundsException stale) {
            message("stale", true);
            list();
        }
    }

    void command(String command) {
        String[] arguments = command.split(" ");
        require(arguments[0]);
        var root = plugin.getCommand("wooholograms");
        if (root == null) throw new IllegalStateException();
        root.execute(player, "wh", arguments);
    }

    void stats() { new ProfilerGui(this, this::list).open(); }

    void input(String prompt, String current, Runnable back, Consumer<String> accept) {
        rawInput(prompt, current, back, value -> accept.accept(value.trim()));
    }

    void rawInput(String prompt, String current, Runnable back, Consumer<String> accept) {
        player.closeInventory();
        var label = Component.text(prompt, NamedTextColor.AQUA);
        plugin.getChatInputManager().requestInput(player, label, current, () -> run(back), value -> run(() -> {
            try {
                accept.accept(value);
            } catch (IllegalArgumentException invalid) {
                message("invalid", true);
                rawInput(prompt, value, back, accept);
            }
        }));
    }

    void confirm(String title, Runnable cancel, Runnable accept) {
        Panel panel = new Panel(text("confirm"), cancel);
        panel.button(20, Material.RED_CONCRETE, text("confirm"), title, accept);
        panel.button(24, Material.LIME_CONCRETE, text("cancel"), title, cancel);
        panel.open();
    }

    <Result> void async(Callable<Result> work, Runnable back, Consumer<Result> success) {
        Panel loading = new Panel(text("loading"), back);
        loading.info(22, Material.CLOCK, text("loading"), List.of());
        loading.open();
        SchedulerUtil.runTaskAsynchronously(() -> {
            try {
                Result result = work.call();
                SchedulerUtil.runTask(player, () -> {
                    if (gui.getCurrentGui(player) == loading) run(() -> success.accept(result));
                });
            } catch (Exception error) {
                plugin.getLogger().warning("Workbench: " + error);
                SchedulerUtil.runTask(player, () -> {
                    if (gui.getCurrentGui(player) == loading) { message("io-error", true); run(back); }
                });
            }
        });
    }

    <Entry> void process(List<Entry> entries, Runnable back, Consumer<Entry> operation, Runnable complete) {
        Panel progress = new Panel(text("batch"), back);
        progress.info(22, Material.CLOCK, text("loading"), List.of(text("batch-stop")));
        progress.open();
        new Runnable() {
            int cursor;

            @Override
            public void run() {
                if (!player.isOnline() || gui.getCurrentGui(player) != progress) return;
                GuiSession.this.run(() -> {
                    long started = System.nanoTime();
                    int stop = Math.min(cursor + 4, entries.size());
                    while (cursor < stop) {
                        operation.accept(entries.get(cursor++));
                        if (System.nanoTime() - started >= 2_000_000L) break;
                    }
                    if (cursor == entries.size()) complete.run();
                    else {
                        progress.info(22, Material.CLOCK, cursor + " / " + entries.size(), List.of(text("batch-stop")));
                        SchedulerUtil.runTaskLater(player, this, 1);
                    }
                });
            }
        }.run();
    }

    String status(Hologram hologram) {
        if (storage.saveFailed(hologram.getName())) return text("conflict");
        if (!hologram.isPersistent()) return text("temporary");
        return text(hologram.isDirty() ? "pending" : "saved");
    }

    final class Panel extends GuiScreen {
        Panel(String title, Runnable back) {
            super("workbench", Component.text(shortText(title), NamedTextColor.DARK_AQUA), 54);
            if (back != null) button(0, Material.ARROW, text("back"), "", back);
        }

        void button(int slot, Material material, String title, String value, Runnable action) {
            item(slot, material, title, value == null || value.isEmpty() ? List.of() : List.of(value), action, null);
        }

        void info(int slot, Material material, String title, List<String> lore) {
            item(slot, material, title, lore, null, null);
        }

        void item(int slot, Material material, String title, List<String> lore, Runnable left, Runnable right) {
            String color = switch (material) {
                case RED_CONCRETE, BARRIER, REDSTONE_BLOCK -> "<red>";
                case LIME_CONCRETE, LIME_DYE, EMERALD -> "<green>";
                case ARROW, SPECTRAL_ARROW, COMPASS -> "<yellow>";
                default -> left == null ? "<white>" : "<aqua>";
            };
            var builder = GuiButton.builder(material).name(color + escape(title));
            if (title.startsWith("✓ ")) builder.glow();
            for (String line : lore) if (!line.isEmpty()) builder.lore("<gray>" + escape(line));
            builder.onClick(click -> {
                if (click.getPlayer() != player) return;
                Runnable handler = click.getClickType().isRightClick() ? right : left;
                if (handler != null) run(handler);
            });
            setButton(slot, builder.build());
        }

        private String escape(String value) {
            return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(shortText(value));
        }

        int pages(int requested, int size, IntConsumer jump) {
            int page = GuiValues.page(requested, size, 36);
            int last = GuiValues.page(Integer.MAX_VALUE, size, 36);
            if (page > 0) button(45, Material.SPECTRAL_ARROW, text("previous"), "", () -> jump.accept(page - 1));
            if (page < last) button(53, Material.SPECTRAL_ARROW, text("next"), "", () -> jump.accept(page + 1));
            button(49, Material.COMPASS, (page + 1) + " / " + (last + 1), text("jump"), () ->
                    input(text("jump") + " 1–" + (last + 1), String.valueOf(page + 1), () -> jump.accept(page),
                            value -> jump.accept(GuiValues.integer(value, 1, last + 1) - 1)));
            return page * 36;
        }

        void open() {
            GuiButton border = GuiButton.builder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
            for (int slot = 0; slot < 54; slot++) {
                if ((slot < 9 || slot >= 45) && getButton(slot) == null) setButton(slot, border);
            }
            gui.openGui(player, this);
        }
    }
}

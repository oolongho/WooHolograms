package com.oolongho.holograms.command.subcommand;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.command.Subcommand;
import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.storage.YamlHologramStorage;
import com.oolongho.holograms.storage.YamlLibrary;
import com.oolongho.holograms.util.LocationUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.Base64;
import java.util.List;

public final class DisplayToolsCommand extends Subcommand {
    public static final List<String> NAMES = List.of("preview", "nudge", "style", "template", "hand", "ce", "bind", "rotate");
    private final WooHolograms plugin;

    public DisplayToolsCommand(WooHolograms plugin, String name) {
        super(name, "cmd.desc-" + name, name.equals("template") ? "wooholograms.admin" : "wooholograms.edit");
        this.plugin = plugin;
        setPlayerOnly(List.of("preview", "hand", "template", "bind").contains(name));
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        try {
            if (args.length == 0 || !plugin.getHologramManager().isValidName(args[0])) throw new IllegalArgumentException();
            if (getName().equals("template")) template((Player) sender, args);
            else {
                Hologram target = plugin.getHologramManager().getHologram(args[0]);
                if (target == null) {
                    plugin.getMessages().send(sender, "general.hologram-not-found", "name", args[0]);
                    return true;
                }
                switch (getName()) {
                    case "preview" -> preview((Player) sender, target);
                    case "nudge" -> { nudge(sender, target, args); return true; }
                    case "hand" -> {
                        var held = ((Player) sender).getInventory().getItemInMainHand();
                        if (held.getType().isAir()) throw new IllegalArgumentException();
                        String data = Base64.getEncoder().encodeToString(held.serializeAsBytes());
                        if (data.length() + 6 > 65536) throw new IllegalArgumentException();
                        append(target, "#ICON: stack:" + data);
                    }
                    case "ce" -> {
                        if (args.length != 3) throw new IllegalArgumentException();
                        var hook = plugin.getCraftEngineHook();
                        if (hook == null || !hook.isReady()) throw new IllegalStateException("CraftEngine unavailable");
                        if (args[1].equals("item") && hook.resolveItem(args[2]) != null) append(target, "#ICON: " + args[2]);
                        else if (args[1].equals("block") && hook.resolveBlockData(args[2]) != null) append(target, "#BLOCK: " + args[2]);
                        else throw new IllegalArgumentException();
                    }
                    case "style" -> {
                        if (args.length != 2) throw new IllegalArgumentException();
                        style(target, args[1]);
                    }
                    case "rotate" -> {
                        if (args.length != 2 || Integer.parseInt(args[1]) < 0) throw new IllegalArgumentException();
                        target.rotateEvery(Integer.parseInt(args[1]));
                    }
                    case "bind" -> {
                        if (args.length != 2) throw new IllegalArgumentException();
                        Player player = (Player) sender;
                        Entity entity = switch (args[1]) {
                            case "self" -> player;
                            case "target" -> player.getTargetEntity(8);
                            case "off" -> null;
                            default -> throw new IllegalArgumentException();
                        };
                        if (entity == null && !args[1].equals("off")) throw new IllegalArgumentException();
                        target.bind(entity);
                    }
                    default -> throw new IllegalArgumentException();
                }
            }
            plugin.getMessages().send(sender, "cmd.operation-result", "operation", getName(), "count", "1");
        } catch (IllegalArgumentException invalid) {
            plugin.getMessages().send(sender, getUsageKey());
        } catch (Exception failure) {
            plugin.getLogger().warning(getName() + ": " + failure);
            plugin.getMessages().send(sender, "cmd.failed-ids", "ids", args[0]);
        }
        return true;
    }

    private void append(Hologram target, String content) {
        var page = target.getPage(0);
        if (page == null || !page.canAddLine() || page.addLine(content) == null) throw new IllegalStateException("Line limit");
    }

    private void preview(Player player, Hologram target) {
        var manager = plugin.getHologramManager();
        var location = player.getEyeLocation().add(player.getLocation().getDirection().multiply(3));
        var preview = manager.preview(target, player, location);
        if (preview == null || !preview.showFirstAvailable(player)) {
            if (preview != null) preview.delete();
            throw new IllegalStateException("No visible preview page");
        }
    }

    private void nudge(CommandSender sender, Hologram target, String[] args) {
        if (args.length == 4) {
            double deltaX = delta(args[1]), deltaY = delta(args[2]), deltaZ = delta(args[3]);
            target.move(deltaX, deltaY, deltaZ);
        } else if (args.length != 1) throw new IllegalArgumentException();
        Component controls = Component.text(LocationUtil.format(target.getLocation()) + " ", NamedTextColor.GRAY);
        String[] axes = {"X", "Y", "Z"};
        for (int axis = 0; axis < axes.length; axis++) {
            for (String step : List.of("-0.1", "0.1")) {
                String[] offsets = {"0", "0", "0"};
                offsets[axis] = step;
                String command = "/wh nudge " + target.getName() + " " + String.join(" ", offsets);
                controls = controls.append(Component.text("[" + axes[axis] + (step.startsWith("-") ? "-" : "+") + "] ", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.runCommand(command)));
            }
        }
        sender.sendMessage(controls);
    }

    private double delta(String value) {
        double parsed = Double.parseDouble(value);
        if (!Double.isFinite(parsed) || Math.abs(parsed) > 16) throw new IllegalArgumentException();
        return parsed;
    }

    private void style(Hologram target, String name) throws Exception {
        if (!plugin.getHologramManager().isValidName(name)) throw new IllegalArgumentException();
        var style = plugin.getConfig().getConfigurationSection("styles." + name);
        if (style == null) {
            var files = new YamlLibrary(plugin.getDataFolder().toPath(), "styles");
            var custom = new org.bukkit.configuration.file.YamlConfiguration();
            custom.loadFromString(files.read(name));
            style = custom;
        }
        com.oolongho.holograms.hologram.HologramStyle.apply(target, style);
    }

    private void template(Player player, String[] args) throws Exception {
        var manager = plugin.getHologramManager();
        if (args.length != 3 || !manager.isValidName(args[2])) throw new IllegalArgumentException();
        var storage = (YamlHologramStorage) manager.getStorage();
        var files = new YamlLibrary(plugin.getDataFolder().toPath(), "templates");
        if (args[1].equals("save")) {
            var source = manager.getHologram(args[2]);
            if (source == null || !source.isPersistent()) throw new IllegalArgumentException();
            files.store(args[0], null, storage.snapshot(source));
        } else if (args[1].equals("place")) {
            var candidate = storage.instantiateTemplate(args[2], files.read(args[0]), player.getLocation(), player.getName());
            if (!manager.importHologram(candidate)) {
                candidate.destroy();
                throw new IllegalStateException("Cannot place template");
            }
            candidate.showToNearby();
        } else throw new IllegalArgumentException();
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 0) return List.of();
        java.util.Collection<String> choices = List.of();
        if (args.length == 1) choices = plugin.getHologramManager().getHologramNames();
        else if (args.length == 2) {
            choices = switch (getName()) {
                case "bind" -> List.of("self", "target", "off");
                case "ce" -> List.of("item", "block");
                case "template" -> List.of("save", "place");
                case "style" -> plugin.getConfig().isConfigurationSection("styles")
                        ? plugin.getConfig().getConfigurationSection("styles").getKeys(false) : List.of();
                default -> List.of();
            };
        } else if (args.length == 3 && getName().equals("ce")) {
            var hook = plugin.getCraftEngineHook();
            if (hook != null && hook.isReady()) choices = args[1].equals("item") ? hook.listItemIds() : hook.listBlockIds();
        }
        return choices.stream().filter(name -> name.startsWith(args[args.length - 1])).limit(100).toList();
    }
}

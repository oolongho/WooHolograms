package com.oolongho.holograms.command.subcommand;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.command.Subcommand;
import org.bukkit.command.CommandSender;

import java.util.Locale;
import java.util.List;

public class ReloadCommand extends Subcommand {

    private final WooHolograms plugin;

    public ReloadCommand(WooHolograms plugin) {
        super("reload", "cmd.desc-reload", "cmd.usage-reload", "wooholograms.admin");
        this.plugin = plugin;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        String scope = args.length == 0 ? "all" : args[0].toLowerCase(Locale.ROOT);
        if (!SCOPES.contains(scope) || (scope.equals("hologram") ? args.length != 2 : args.length > 1)) {
            plugin.getMessages().send(sender, getUsageKey());
            return true;
        }
        var manager = plugin.getHologramManager();
        boolean all = scope.equals("all");
        if (all || scope.equals("config")) plugin.getConfigManager().reload();
        if (all || scope.equals("lang")) plugin.getMessages().reload();
        if (all || scope.equals("animations")) plugin.getAnimationManager().reload();
        List<String> failures = List.of();
        if (all || scope.equals("holograms") || scope.equals("hologram")) {
            failures = manager.reload(scope.equals("hologram") ? args[1] : null);
        } else if (scope.equals("config")) manager.restartTasks();
        if (all || scope.equals("config")) {
            for (var hologram : manager.getHolograms()) {
                for (var page : hologram.getPages()) page.onLoadComplete();
            }
        } else if (scope.equals("animations")) {
            manager.getHolograms().forEach(hologram -> hologram.updateText());
        }
        if (failures.isEmpty()) plugin.getMessages().send(sender, "cmd.reload-success");
        else plugin.getMessages().send(sender, "cmd.failed-ids", "ids", String.join(", ", failures));
        return true;
    }

    private static final List<String> SCOPES = List.of("all", "config", "lang", "animations", "holograms", "hologram");

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) return SCOPES.stream().filter(scope -> scope.startsWith(args[0])).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("hologram")) {
            return plugin.getHologramManager().getHologramNames().stream().filter(name -> name.startsWith(args[1])).toList();
        }
        return List.of();
    }
}

package com.oolongho.holograms.command.subcommand;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.command.Subcommand;
import com.oolongho.holograms.hologram.Hologram;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 删除全息图命令
 * /wh delete <名称>
 * 
 */
public class DeleteCommand extends Subcommand {

    private final WooHolograms plugin;

    public DeleteCommand(WooHolograms plugin) {
        super("delete", "cmd.desc-delete", "cmd.usage-delete", "wooholograms.delete");
        this.plugin = plugin;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 1) {
            plugin.getMessages().send(sender, "delete.usage");
            return true;
        }

        String name = args[0];
        Hologram hologram = plugin.getHologramManager().getHologram(name);

        if (hologram == null) {
            plugin.getMessages().send(sender, "general.hologram-not-found", "name", name);
            return true;
        }

        if (plugin.getHologramManager().deleteHologram(name)) plugin.getMessages().send(sender, "delete.success", "name", name);
        else plugin.getMessages().send(sender, "cmd.failed-ids", "ids", name);
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return plugin.getHologramManager().getHologramNames().stream()
                    .filter(name -> name.toLowerCase().startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}

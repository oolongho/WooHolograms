package com.oolongho.holograms.command;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.command.subcommand.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import com.oolongho.holograms.gui.GuiSession;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.oolongho.holograms.storage.EditHistory;
import com.oolongho.holograms.storage.YamlHologramStorage;
import java.util.stream.Collectors;

public class HologramCommand implements CommandExecutor, TabCompleter {

    private final EditHistory history;
    private final WooHolograms plugin;
    private final Map<String, Subcommand> subcommandMap;

    public HologramCommand(WooHolograms plugin) {
        this.plugin = plugin;
        this.history = plugin.getHologramManager().history();
        this.subcommandMap = new LinkedHashMap<>();
        registerSubcommands();
    }

    private void registerSubcommands() {
        register(new CreateCommand(plugin));
        register(new DeleteCommand(plugin));
        register(new CopyCommand(plugin));
        register(new NearCommand(plugin));
        register(new EnableCommand(plugin));
        register(new DisableCommand(plugin));
        register(new ListCommand(plugin));
        register(new InfoCommand(plugin));
        register(new TeleportCommand(plugin));
        register(new MoveHereCommand(plugin));
        register(new MoveToCommand(plugin));
        register(new AddLineCommand(plugin));
        register(new RemoveLineCommand(plugin));
        register(new SetLineCommand(plugin));
        register(new InsertLineCommand(plugin));
        register(new AddPageCommand(plugin));
        register(new RemovePageCommand(plugin));
        register(new SwapPageCommand(plugin));
        register(new SetRangeCommand(plugin));
        register(new SetIntervalCommand(plugin));
        register(new SetPermissionCommand(plugin));
        register(new SetFacingCommand(plugin));
        register(new SetDoubleSidedCommand(plugin));
        register(new AddActionCommand(plugin));
        register(new DeleteActionCommand(plugin));
        register(new ActionsCommand(plugin));
        register(new OffsetCommand(plugin));
        register(new HeightCommand(plugin));
        register(new ReloadCommand(plugin));
        for (String name : DisplayToolsCommand.NAMES) register(new DisplayToolsCommand(plugin, name));
        for (String name : MaintenanceCommand.NAMES) register(new MaintenanceCommand(plugin, name, history));
        register(new SetPageCommand(plugin));
        register(new ConvertCommand(plugin));
        register(new GuiCommand(plugin));
        register(new ProfilerCommand(plugin));
        register(new SetScaleCommand(plugin));
        register(new SetShadowCommand(plugin));
        register(new SetGlowColorCommand(plugin));
        register(new SetChromaCommand(plugin));
        register(new HelpCommand(plugin, subcommandMap));
    }

    private void register(Subcommand subcommand) {
        subcommandMap.put(subcommand.getName().toLowerCase(), subcommand);
    }

    public boolean allowed(CommandSender sender, String name) {
        var command = subcommandMap.get(name);
        return command != null && command.hasPermission(sender);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                if (allowed(player, "gui")) {
                    new GuiSession(plugin, player).list();
                } else {
                    plugin.getMessages().send(sender, "general.no-permission-cmd");
                }
            } else {
                subcommandMap.get("help").execute(sender, new String[0]);
            }
            return true;
        }

        String subcommandName = args[0].toLowerCase();
        Subcommand subcommand = subcommandMap.get(subcommandName);

        if (subcommand == null) {
            plugin.getMessages().send(sender, "general.unknown-command");
            return true;
        }

        if (subcommand.isPlayerOnly() && !(sender instanceof Player)) {
            plugin.getMessages().send(sender, "general.player-only");
            return true;
        }

        if (!subcommand.hasPermission(sender)) {
            plugin.getMessages().send(sender, "general.no-permission-cmd");
            return true;
        }

        String[] subArgs = Arrays.copyOfRange(args, 1, args.length);
        var target = subArgs.length == 0 ? null : plugin.getHologramManager().getHologram(subArgs[0]);
        if (target == null || !target.isPersistent() || subcommand instanceof MaintenanceCommand
                || subcommand instanceof ReloadCommand || !"wooholograms.edit".equals(subcommand.getPermission())) {
            return subcommand.execute(sender, subArgs);
        }
        var storage = (YamlHologramStorage) plugin.getStorage();
        String before = storage.snapshot(target);
        long revision = target.revision();
        boolean result = subcommand.execute(sender, subArgs);
        if (!target.isDestroyed() && target.revision() != revision) {
            history.remember(target.getName(), before, storage.snapshot(target), sender.getName(), "/wh " + subcommandName);
        }
        return result;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return subcommandMap.values().stream()
                    .filter(sub -> sub.hasPermission(sender))
                    .map(Subcommand::getName)
                    .filter(name -> name.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        } else if (args.length > 1) {
            Subcommand subcommand = subcommandMap.get(args[0].toLowerCase());
            if (subcommand != null && subcommand.hasPermission(sender)) {
                String[] subArgs = Arrays.copyOfRange(args, 1, args.length);
                return subcommand.tabComplete(sender, subArgs);
            }
        }
        return Collections.emptyList();
    }
}

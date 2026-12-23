package com.oolongho.holograms.gui;

import com.oolongho.holograms.WooHolograms;
import com.oolongho.holograms.util.SchedulerUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class ChatInputManager implements Listener {
    private static final int TIMEOUT_SECONDS = 120;
    private record Pending(long id, Consumer<String> submit, Runnable cancel, SchedulerUtil.TaskHandle timeout) {}

    private final WooHolograms plugin;
    private final Map<UUID, Pending> inputs = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public ChatInputManager(WooHolograms plugin) { this.plugin = plugin; }

    public void register() { plugin.getServer().getPluginManager().registerEvents(this, plugin); }

    void requestInput(Player player, Component prompt, String prefill, Runnable cancel, Consumer<String> submit) {
        cancelInput(player);
        UUID playerId = player.getUniqueId();
        long id = sequence.incrementAndGet();
        var timeout = SchedulerUtil.runTaskLater(player, () -> {
            Pending pending = inputs.get(playerId);
            if (pending != null && pending.id == id && inputs.remove(playerId, pending))
                plugin.getMessages().send(player, "input.timeout");
        }, TIMEOUT_SECONDS * 20L);
        inputs.put(playerId, new Pending(id, submit, cancel, timeout));
        player.sendMessage(prompt);
        var messages = plugin.getMessages();
        if (prefill != null && !prefill.isEmpty() && prefill.length() <= 256) {
            Component current = messages.get("input.prefill-current", "value",
                    net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(GuiValues.shortText(prefill)));
            Component button = messages.get("input.prefill-button").clickEvent(ClickEvent.suggestCommand(prefill))
                    .hoverEvent(messages.get("input.prefill-hover"));
            player.sendMessage(current.append(Component.space()).append(button));
        }
        Component button = messages.get("input.cancel-button").clickEvent(ClickEvent.callback(audience -> {
            if (audience instanceof Player sender && sender.getUniqueId().equals(playerId))
                SchedulerUtil.runTask(sender, () -> finish(sender, id, "cancel"));
        }, builder -> builder.uses(1).lifetime(Duration.ofSeconds(TIMEOUT_SECONDS + 5))))
                .hoverEvent(messages.get("input.cancel-hover"));
        player.sendMessage(messages.get("input.cancel-hint").append(Component.space()).append(button));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Pending pending = inputs.get(player.getUniqueId());
        if (pending == null) return;
        event.setCancelled(true);
        String value = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        SchedulerUtil.runTask(player, () -> finish(player, pending.id, value));
    }

    private void finish(Player player, long id, String value) {
        UUID playerId = player.getUniqueId();
        Pending pending = inputs.get(playerId);
        if (pending == null || pending.id != id || !player.isOnline()) return;
        boolean cancelled = value.equalsIgnoreCase("cancel") || value.equals("取消");
        int max = plugin.getConfigManager().getMaxInputLength();
        if (!cancelled && (value.isEmpty() || value.length() > max)) {
            plugin.getMessages().send(player, value.isEmpty() ? "input.empty" : "input.too-long", "max", String.valueOf(max));
            return;
        }
        if (!inputs.remove(playerId, pending)) return;
        pending.timeout.cancel();
        if (cancelled) {
            plugin.getMessages().send(player, "input.cancelled");
            pending.cancel.run();
        } else pending.submit.accept(value);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) { cancelInput(event.getPlayer()); }

    public boolean isWaitingInput(Player player) { return inputs.containsKey(player.getUniqueId()); }

    public void cancelInput(Player player) {
        Pending pending = inputs.remove(player.getUniqueId());
        if (pending != null) pending.timeout.cancel();
    }

    public void clear() {
        inputs.values().forEach(pending -> pending.timeout.cancel());
        inputs.clear();
    }
}

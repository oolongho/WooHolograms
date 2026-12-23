package com.oolongho.holograms.visibility;

import com.oolongho.holograms.hologram.Hologram;
import com.oolongho.holograms.hologram.HologramPage;
import com.oolongho.holograms.util.Profiler;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ViewerSession {
    public final AtomicBoolean pending = new AtomicBoolean();
    private final Map<Hologram, Long> visible = new ConcurrentHashMap<>();
    private final Map<Hologram, Long> rotation = new ConcurrentHashMap<>();
    private Location last;
    private long lastCheck;
    private volatile long nextCheck;
    private volatile long generation = -1;

    public boolean due(long now, long revision) {
        return invalidated || !visible.isEmpty() || generation != revision || now >= nextCheck;
    }
    private volatile boolean invalidated = true;

    public void track(Hologram hologram, boolean shown) {
        if (shown) visible.put(hologram, 0L);
        else visible.remove(hologram);
        rotation.remove(hologram);
    }

    public void invalidate() {
        invalidated = true;
    }

    public void tick(Player player, SpatialIndex<Hologram> index, long now, Settings settings) {
        if (!player.isOnline()) return;
        if (invalidated || generation != index.revision() || now >= nextCheck) checkVisibility(player, index, now, settings);
        updateVisible(player, now);
    }

    private void checkVisibility(Player player, SpatialIndex<Hologram> index, long now, Settings settings) {
        nextCheck = now + settings.interval();
        Location position = player.getLocation();
        boolean changed = invalidated || generation != index.revision() || last == null || last.getWorld() != position.getWorld();
        if (changed || now - lastCheck >= settings.stationary() || now - lastCheck >= settings.interval()
                && position.distanceSquared(last) >= settings.thresholdSquared()) {
            invalidated = false;
            generation = index.revision();
            last = position;
            lastCheck = now;
            Set<Hologram> candidates = index.near(player.getWorld().getName(), position.getX(), position.getZ());
            candidates.addAll(visible.keySet());
            Profiler.getInstance().count("visibility.candidates", candidates.size());
            for (Hologram hologram : candidates) {
                Location origin = hologram.getLocation();
                boolean shown = hologram.isVisible(player);
                double range = hologram.getDisplayRange() + (shown ? settings.buffer() : 0);
                boolean show = origin != null && origin.getWorld() == position.getWorld()
                        && origin.distanceSquared(position) <= range * range && hologram.allowed(player);
                if (shown && !show) hologram.hide(player);
                else if (!shown && show) hologram.showFirstAvailable(player);
                else if (shown && hologram.getPage(player) != null) {
                    HologramPage current = hologram.getPage(player);
                    if (!current.available(player)) {
                        if (!hologram.showFirstAvailable(player)) hologram.hide(player);
                        continue;
                    }
                    if (current.getPageTextRenderer().needsRefresh(player)) {
                        current.hideFromPlayer(player);
                        current.showTo(player);
                        current.showClickableEntities(player);
                    }
                    for (var line : current.getLines()) {
                        if (line.getType() != com.oolongho.holograms.api.hologram.HologramType.TEXT) line.updateVisibility(player);
                    }
                }
                if (!hologram.isVisible(player)) track(hologram, false);
            }
        }
    }

    private void updateVisible(Player player, long now) {
        for (var entry : visible.entrySet()) {
            Hologram hologram = entry.getKey();
            if (!hologram.isVisible(player) || hologram.isDestroyed()) {
                track(hologram, false);
                continue;
            }
            HologramPage page = hologram.getPage(player);
            if (page == null) continue;
            int period = hologram.rotationTicks();
            if (period > 0 && now >= rotation.computeIfAbsent(hologram, ignored -> now + period)) {
                rotation.put(hologram, now + period);
                hologram.rotatePage(player);
                page = hologram.getPage(player);
                if (page == null) continue;
            }
            int interval = hologram.getUpdateInterval();
            if (interval <= 0 || now < entry.getValue() || !page.dynamic()) continue;
            visible.replace(hologram, now + interval);
            hologram.updateAnimations(player);
        }
    }

    public record Settings(int interval, int stationary, double thresholdSquared, double buffer) {}
}

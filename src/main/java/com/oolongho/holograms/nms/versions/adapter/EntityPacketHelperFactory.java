package com.oolongho.holograms.nms.versions.adapter;

import com.oolongho.holograms.nms.versions.adapter.v1_21_0.LegacyEntityPacketHelper;
import com.oolongho.holograms.nms.versions.adapter.v1_21_2.ModernEntityPacketHelper;
import org.bukkit.Bukkit;

public final class EntityPacketHelperFactory {

    private static final EntityPacketHelper INSTANCE = create();

    public static EntityPacketHelper getInstance() {
        return INSTANCE;
    }

    private static EntityPacketHelper create() {
        String version = Bukkit.getServer().getBukkitVersion();
        boolean legacy = !NmsCapabilities.current().modernTeleport();

        String adapterType = legacy ? "legacy" : "modern";
        Bukkit.getLogger().info("[WooHolograms] NMS adapter: " + adapterType + " (server version: " + version + ")");

        if (legacy) {
            return new LegacyEntityPacketHelper();
        }
        return new ModernEntityPacketHelper();
    }
}

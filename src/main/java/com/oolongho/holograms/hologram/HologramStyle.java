package com.oolongho.holograms.hologram;

import com.oolongho.holograms.api.hologram.Billboard;
import com.oolongho.holograms.api.hologram.Brightness;
import com.oolongho.holograms.api.hologram.TextAlignment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class HologramStyle {
    private HologramStyle() {}

    public static String capture(Hologram hologram) {
        var yaml = new YamlConfiguration();
        yaml.set("scale-x", hologram.getScaleX());
        yaml.set("scale-y", hologram.getScaleY());
        yaml.set("scale-z", hologram.getScaleZ());
        yaml.set("translation-x", hologram.getTranslationX());
        yaml.set("translation-y", hologram.getTranslationY());
        yaml.set("translation-z", hologram.getTranslationZ());
        yaml.set("shadow-radius", hologram.getShadowRadius());
        yaml.set("shadow-strength", hologram.getShadowStrength());
        yaml.set("teleport-duration", hologram.moveDuration());
        yaml.set("facing", hologram.getFacing());
        yaml.set("pitch", hologram.getPitch() == null ? "reset" : hologram.getPitch());
        var brightness = hologram.getBrightness();
        yaml.set("brightness", brightness == null || brightness.isDefault() ? "reset" : brightness.getSkyLight() + "," + brightness.getBlockLight());
        yaml.set("alignment", hologram.getAlignment().getId());
        yaml.set("billboard", hologram.getBillboard().getId());
        yaml.set("line-height", hologram.getLineHeight());
        yaml.set("line-width", hologram.getLineWidth());
        yaml.set("glow-color", hologram.getGlowColor());
        yaml.set("background-color", hologram.getBackgroundColor());
        yaml.set("background-alpha", hologram.getBackgroundAlpha());
        yaml.set("chroma-background", hologram.isChromaBackground());
        yaml.set("chroma-glow", hologram.isChromaGlow());
        yaml.set("double-sided", hologram.isDoubleSided());
        return yaml.saveToString();
    }

    public static void apply(Hologram target, ConfigurationSection style) {
        double scale = style.getDouble("scale", 1);
        float horizontal = (float) style.getDouble("scale-x", scale);
        float vertical = (float) style.getDouble("scale-y", scale);
        float depth = (float) style.getDouble("scale-z", scale);
        double height = style.getDouble("line-height", target.getLineHeight());
        for (double dimension : new double[]{horizontal, vertical, depth, height}) {
            if (!Double.isFinite(dimension) || dimension <= 0) throw new IllegalArgumentException();
        }
        double translateX = style.getDouble("translation-x", target.getTranslationX());
        double translateY = style.getDouble("translation-y", target.getTranslationY());
        double translateZ = style.getDouble("translation-z", target.getTranslationZ());
        float shadow = (float) style.getDouble("shadow-radius", target.getShadowRadius());
        float strength = (float) style.getDouble("shadow-strength", target.getShadowStrength());
        float facing = (float) style.getDouble("facing", target.getFacing());
        float pitch = (float) style.getDouble("pitch", 0);
        for (double value : new double[]{translateX, translateY, translateZ, shadow, strength, facing, pitch}) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException();
        }
        Brightness light = parseBrightness(style.getString("brightness", "reset"));
        target.batch(() -> {
            if (style.contains("translation-x") || style.contains("translation-y") || style.contains("translation-z"))
                target.setTranslation(translateX, translateY, translateZ);
            if (style.contains("shadow-radius")) target.setShadowRadius(shadow);
            if (style.contains("shadow-strength")) target.setShadowStrength(strength);
            if (style.contains("brightness")) target.setBrightness(light);
            if (style.contains("facing")) target.setFacing(facing);
            if (style.contains("pitch")) target.setPitch("reset".equals(style.getString("pitch")) ? null : pitch);
            if (style.contains("teleport-duration")) {
                target.moveDuration(style.getInt("teleport-duration"));
                target.structureChanged();
            }
            if (style.contains("scale") || style.contains("scale-x")) target.setScale(horizontal, vertical, depth);
            if (style.contains("alignment")) target.setAlignment(TextAlignment.fromId(style.getString("alignment")));
            if (style.contains("billboard")) target.setBillboard(Billboard.fromId(style.getString("billboard")));
            if (style.contains("chroma-background")) target.setChromaBackground(style.getBoolean("chroma-background"));
            if (style.contains("chroma-glow")) target.setChromaGlow(style.getBoolean("chroma-glow"));
            if (style.contains("double-sided")) target.setDoubleSided(style.getBoolean("double-sided"));
            target.setLineHeight(height);
            target.setBackgroundAlpha(Math.clamp(style.getInt("background-alpha", target.getBackgroundAlpha()), 0, 255));
            target.setBackgroundColor(style.getInt("background-color", target.getBackgroundColor()) & 0xffffff);
            target.setLineWidth(Math.max(1, style.getInt("line-width", target.getLineWidth())));
            target.setGlowColor(style.getInt("glow-color", target.getGlowColor()));
        });
    }

    private static Brightness parseBrightness(String text) {
        if (text.equals("reset")) return null;
        String[] parts = text.split(",", -1);
        if (parts.length != 2) throw new IllegalArgumentException();
        int sky = Integer.parseInt(parts[0].trim());
        int block = Integer.parseInt(parts[1].trim());
        if (sky < 0 || sky > 15 || block < 0 || block > 15) throw new IllegalArgumentException();
        return Brightness.of(sky, block);
    }
}

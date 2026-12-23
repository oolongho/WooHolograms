package com.oolongho.holograms.animation.custom;

import org.bukkit.configuration.file.YamlConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record AnimationSequence(List<Frame> frames, int pause, boolean bounce, int loops) {
    public record Frame(String text, int ticks) {
        public Frame {
            if (text == null || ticks < 1 || ticks > 12000) throw new IllegalArgumentException("Invalid animation frame");
        }
    }

    public AnimationSequence {
        frames = List.copyOf(frames);
        if (frames.isEmpty() || frames.stream().mapToLong(Frame::ticks).sum() > 12000 || pause < 0 || loops < 0)
            throw new IllegalArgumentException("Invalid animation or duration exceeds 12000 ticks");
    }

    public static AnimationSequence read(YamlConfiguration config) {
        List<Frame> frames = new ArrayList<>();
        if (config.contains("keyframes")) {
            for (var entry : config.getMapList("keyframes")) {
                if (!(entry.get("text") instanceof String text) || !(entry.get("ticks") instanceof Number ticks)
                        || ticks.doubleValue() != ticks.intValue()) throw new IllegalArgumentException("Invalid keyframe");
                frames.add(new Frame(text, ticks.intValue()));
            }
        } else {
            int speed = Math.max(1, config.getInt("speed", 5));
            for (String frame : config.getStringList("frames")) frames.add(new Frame(frame, speed));
        }
        return new AnimationSequence(frames, Math.max(0, config.getInt("pause")), config.getBoolean("bounce"), config.getInt("loops"));
    }

    public void write(YamlConfiguration config) {
        config.set("frames", null);
        config.set("speed", null);
        config.set("keyframes", frames.stream().map(frame -> Map.of("text", frame.text, "ticks", frame.ticks)).toList());
        config.set("pause", pause);
        config.set("bounce", bounce);
        config.set("loops", loops);
    }
}

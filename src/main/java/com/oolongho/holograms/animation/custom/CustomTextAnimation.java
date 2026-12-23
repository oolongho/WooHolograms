package com.oolongho.holograms.animation.custom;

import com.oolongho.holograms.animation.TextAnimation;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Arrays;
import java.util.List;

public class CustomTextAnimation extends TextAnimation {
    private final List<String> frames;
    private final int[] ends;
    private final int loops;
    private volatile long start;

    public CustomTextAnimation(String name, int speed, int pause, List<String> frames) {
        super(name, speed, pause);
        this.frames = frames == null ? List.of() : List.copyOf(frames);
        ends = null;
        loops = 0;
    }

    public CustomTextAnimation(String name, AnimationSequence sequence) {
        super(name, 1, sequence.pause());
        frames = sequence.frames().stream().map(AnimationSequence.Frame::text).toList();
        loops = sequence.loops();
        int count = frames.size();
        ends = new int[sequence.bounce() && count > 2 ? 2 * count - 2 : count];
        int duration = 0;
        for (int index = 0; index < ends.length; index++) {
            duration += sequence.frames().get(frameIndex(index)).ticks();
            ends[index] = duration;
        }
    }

    public void startAt(long tick) { start = tick; }

    private int frameIndex(int index) { return index < frames.size() ? index : frames.size() * 2 - index - 2; }

    @Override
    public String animate(String text, long step, String... args) {
        return previewAt(text, Math.max(0, step - start), args);
    }

    public String previewAt(String text, long elapsed, String... args) {
        if (frames.isEmpty()) return text;
        String[] compiled = getPrecompiledFrames(text, args);
        if (ends == null) return compiled[getCurrentStep(elapsed, compiled.length)];
        int length = ends[ends.length - 1];
        long cycle = (long) length + getPause();
        if (loops > 0 && elapsed / cycle >= loops) return compiled[frameIndex(ends.length - 1)];
        int tick = (int) Math.min(elapsed % cycle, length - 1L);
        int found = Arrays.binarySearch(ends, tick + 1);
        return compiled[frameIndex(found < 0 ? -found - 1 : found)];
    }

    @Override
    protected String[] precompile(String text, String... args) {
        return frames.stream().map(frame -> frame.replace("{text}", text)).toArray(String[]::new);
    }

    public List<String> getFrames() { return frames; }

    public static CustomTextAnimation fromFile(File file) {
        String name = file.getName().replace(".yml", "");
        var animation = fromConfig(name, YamlConfiguration.loadConfiguration(file));
        if (animation.frames.isEmpty()) throw new IllegalArgumentException("Empty animation " + name);
        return animation;
    }

    public static CustomTextAnimation fromConfig(String name, YamlConfiguration config) {
        if (config.contains("keyframes") || config.getBoolean("bounce") || config.getInt("loops") > 0)
            return new CustomTextAnimation(name, AnimationSequence.read(config));
        return new CustomTextAnimation(name, Math.max(1, config.getInt("speed", 5)), config.getInt("pause"), config.getStringList("frames"));
    }
}

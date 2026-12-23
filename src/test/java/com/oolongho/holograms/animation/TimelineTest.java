package com.oolongho.holograms.animation;

import com.oolongho.holograms.animation.custom.CustomTextAnimation;
import com.oolongho.holograms.animation.text.TypewriterAnimation;
import com.oolongho.holograms.animation.text.WaveAnimation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class TimelineTest {
    @Test void pauseHoldsLastFrameAcrossCycleBoundary() {
        var typewriter = new TypewriterAnimation();
        assertEquals("abcd", typewriter.animate("abcd", 12));
        assertEquals("abcd", typewriter.animate("abcd", 31));
        assertEquals("a|", typewriter.animate("abcd", 32));
        var wave = new WaveAnimation();
        for (long tick : new long[]{0, 10, 11, 1000, Long.MAX_VALUE, Long.MIN_VALUE}) {
            assertNotNull(wave.animate("abcd", tick));
        }
    }

    @Test void boundedCacheAndStructuredArguments() {
        var wave = new WaveAnimation();
        wave.getPrecompiledFrames("same", "a,b", "c");
        wave.getPrecompiledFrames("same", "a", "b,c");
        assertEquals(2, wave.cachedTemplates());
        for (int number = 0; number < 400; number++) wave.getPrecompiledFrames("value-" + number);
        assertTrue(wave.cachedTemplates() <= 256);
        wave.clearPrecompiled();
        assertEquals(0, wave.cachedTemplates());
    }

    @Test void keyframesAllowIndividualDurations() {
        var yaml = new YamlConfiguration();
        yaml.set("keyframes", List.of(Map.of("text", "a{text}", "ticks", 2), Map.of("text", "b", "ticks", 3)));
        var animation = CustomTextAnimation.fromConfig("test", yaml);
        assertEquals("ax", animation.animate("x", 1));
        assertEquals("b", animation.animate("x", 2));
        assertEquals("ax", animation.animate("x", 5));
        yaml.set("keyframes", List.of(Map.of("text", "bad", "ticks", 999999)));
        assertThrows(IllegalArgumentException.class, () -> CustomTextAnimation.fromConfig("test", yaml));
    }
}

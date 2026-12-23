package com.oolongho.holograms.gui;

import com.oolongho.holograms.storage.YamlLibrary;
import com.oolongho.holograms.action.ClickPolicy;
import com.oolongho.holograms.action.InteractionSettings;
import com.oolongho.holograms.animation.custom.AnimationSequence;
import com.oolongho.holograms.animation.custom.AnimationSequence.Frame;
import com.oolongho.holograms.animation.custom.CustomTextAnimation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class WorkbenchTest {
    @Test
    void paginationClampsAfterDeletion() {
        assertEquals(0, GuiValues.page(5, 0, 36));
        assertEquals(0, GuiValues.page(1, 36, 36));
        assertEquals(1, GuiValues.page(1, 37, 36));
        assertEquals(1, GuiValues.page(Integer.MAX_VALUE, 72, 36));
        assertEquals(0, GuiValues.page(-1, 72, 36));
    }

    @Test
    void fieldsRejectInvalidAndNonFiniteValues() {
        assertArrayEquals(new double[]{-2, 0, 3.5}, GuiValues.vector(" -2, 0 3.5 ", 3, -4, 4));
        for (String input : List.of("NaN", "Infinity", "-Infinity", "1e999", "-5", "5"))
            assertThrows(IllegalArgumentException.class, () -> GuiValues.number(input, -4, 4));
        assertThrows(IllegalArgumentException.class, () -> GuiValues.vector("1 2", 3, -4, 4));
        assertThrows(IllegalArgumentException.class, () -> GuiValues.integer("0", 1, 36));
        assertEquals(0xABCDEF, GuiValues.color("#abcdef"));
        assertEquals(-1, GuiValues.color("reset"));
        assertThrows(IllegalArgumentException.class, () -> GuiValues.color("#xyz"));
    }

    @Test
    void nestedDraftDoesNotMutateSavedOrPublishedRules() {
        var leaf = new LinkedHashMap<String, Object>();
        leaf.put("type", "WORLD");
        leaf.put("value", "world");
        leaf.put("extra", null);
        List<Map<?, ?>> original = List.of(Map.of("any", List.of(Map.of("not", List.of(leaf)))));
        var draft = new ConditionDraft(original);
        var children = ConditionDraft.children(ConditionDraft.children(draft.rules.getFirst()).getFirst());
        var published = draft.validated();
        children.clear();
        assertThrows(IllegalArgumentException.class, draft::validated);
        assertEquals(original, published);
        children.add(Map.of("type", "level", "value", 5, "op", ">="));
        assertNotEquals(original, draft.validated());
    }

    @Test
    void libraryChecksVersionAndRetainsBackup(@TempDir Path root) throws IOException {
        var files = new YamlLibrary(root, "templates");
        assertTrue(files.names().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> files.store("../outside", null, "invalid"));
        assertThrows(IllegalArgumentException.class, () -> new YamlLibrary(root, "../other"));
        files.store("大厅", null, "first");
        assertThrows(IOException.class, () -> files.store("大厅", null, "collision"));
        files.store("大厅", "first", "second");
        Path backup = root.resolve("templates/大厅.yml.bak");
        assertEquals("first", Files.readString(backup));
        assertThrows(IOException.class, () -> files.store("大厅", "first", null));
        assertEquals(List.of("大厅"), files.names());
        files.store("大厅", "second", null);
        assertTrue(files.names().isEmpty());
        files.store("大厅", null, Files.readString(backup));
        assertEquals("second", files.read("大厅"));
    }

    @Test
    void renameRefusesStaleSourceAndExistingDestination(@TempDir Path root) throws IOException {
        var files = new YamlLibrary(root, "animations");
        files.store("first", null, "initial");
        files.store("taken", null, "occupied");
        assertThrows(IOException.class, () -> files.rename("first", "stale", "next", "edited"));
        assertThrows(IOException.class, () -> files.rename("first", "initial", "taken", "edited"));
        assertEquals(List.of("first", "taken"), files.names());
        files.rename("first", "initial", "next", "edited");
        assertEquals(List.of("next", "taken"), files.names());
        assertEquals("edited", files.read("next"));
        assertEquals("occupied", files.read("taken"));
        assertEquals("initial", Files.readString(root.resolve("animations/first.yml.bak")));
    }

    @Test
    void truncationKeepsUnicodeCharactersIntact() {
        assertEquals("a".repeat(52) + "🍵…", GuiValues.shortText("a".repeat(52) + "🍵more"));
        assertEquals("🍵".repeat(54), GuiValues.shortText("🍵".repeat(54)));
    }

    @Test
    void interactionOverridesInheritAndRoundTrip() throws Exception {
        var global = new ClickPolicy("PLAYER", true, false, 6);
        var settings = InteractionSettings.DEFAULT.with("attack", false).with("width", 1.25)
                .with("scope", "LINE").with("cooldown", 7);
        assertEquals(new ClickPolicy("LINE", true, false, 6), settings.policy(global));
        assertEquals(global, settings.with("scope", null).policy(global));
        assertFalse(settings.flag("attack", true));
        assertTrue(settings.with("attack", null).flag("attack", true));
        assertEquals(10, settings.with("cooldown", null).cooldown(10));
        var yaml = new YamlConfiguration();
        yaml.createSection("interaction", settings.values());
        var parsed = new YamlConfiguration();
        parsed.loadFromString(yaml.saveToString());
        assertEquals(settings, new InteractionSettings(parsed.getConfigurationSection("interaction").getValues(false)));
    }

    @Test
    void invalidHitboxAndCooldownAreRejected() {
        for (var entry : Map.of("height", 0, "width", Double.NaN, "x", 65, "cooldown", 1.5,
                "scope", "UNKNOWN", "attack", "no").entrySet()) {
            assertThrows(IllegalArgumentException.class, () -> InteractionSettings.DEFAULT.with(entry.getKey(), entry.getValue()));
        }
    }

    @Test
    void legacyAnimationUpgradesWithoutExpandingFrames() throws Exception {
        var config = new YamlConfiguration();
        config.set("frames", List.of("A", "B"));
        config.set("speed", 30);
        var sequence = AnimationSequence.read(config);
        assertEquals(List.of(new Frame("A", 30), new Frame("B", 30)), sequence.frames());
        sequence.write(config);
        assertFalse(config.contains("frames"));
        var parsed = new YamlConfiguration();
        parsed.loadFromString(config.saveToString());
        assertEquals(sequence, AnimationSequence.read(parsed));
        assertThrows(IllegalArgumentException.class, () -> new AnimationSequence(List.of(new Frame("A", 12000), new Frame("B", 1)), 0, false, 0));
        assertThrows(IllegalArgumentException.class, () -> new Frame("A", 0));
    }

    @Test
    void animationHonorsStartBouncePauseAndStop() {
        var sequence = new AnimationSequence(List.of(new Frame("A", 2), new Frame("{text}", 1), new Frame("C", 1)), 1, true, 2);
        var animation = new CustomTextAnimation("example", sequence);
        animation.startAt(500);
        assertEquals("C", animation.previewAt("B", 3));
        assertEquals("A", animation.animate("B", 3));
        assertEquals("AABCBBAABCBBBB", IntStream.range(0, 14).mapToObj(tick -> animation.animate("B", 500 + tick))
                .collect(java.util.stream.Collectors.joining()));
    }

    @Test
    void languageFilesHaveMatchingWorkbenchKeys() throws Exception {
        var chinese = new YamlConfiguration();
        var english = new YamlConfiguration();
        chinese.load("src/main/resources/lang/zh-CN.yml");
        english.load("src/main/resources/lang/en-US.yml");
        var keys = chinese.getConfigurationSection("workbench").getKeys(true);
        assertEquals(keys, english.getConfigurationSection("workbench").getKeys(true));
        assertTrue(keys.containsAll(List.of("on", "off", "overview", "conditions", "animation")));
        for (String key : keys) {
            assertTrue(chinese.isString("workbench." + key), key);
            assertTrue(english.isString("workbench." + key), key);
        }
    }
}

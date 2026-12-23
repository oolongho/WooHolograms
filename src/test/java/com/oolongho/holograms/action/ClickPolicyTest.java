package com.oolongho.holograms.action;

import com.oolongho.holograms.api.action.ClickType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClickPolicyTest {
    @Test void cooldownScopesDoNotShareUnrelatedKeys() {
        var global = new ClickPolicy("player", true, false, 6);
        assertEquals(global.key("a", 1, 2, ClickType.LEFT), global.key("b", 3, 4, ClickType.RIGHT));
        var line = new ClickPolicy("line", true, false, 6);
        assertNotEquals(line.key("a", 1, 2, ClickType.LEFT), line.key("a", 1, 3, ClickType.LEFT));
        assertEquals(line.key("a", 1, 2, ClickType.LEFT), line.key("a", 1, 2, ClickType.RIGHT));
        var click = new ClickPolicy("click", true, false, 6);
        assertNotEquals(click.key("a", 1, 2, ClickType.LEFT), click.key("a", 1, 2, ClickType.RIGHT));
    }

    @Test void fallbackOnlyRunsWhenConfigured() {
        var standard = new ClickPolicy("line", true, false, 6);
        assertTrue(standard.executePage(false, false));
        assertTrue(standard.executePage(true, false));
        assertFalse(standard.executePage(true, true));
        var explicit = new ClickPolicy("line", false, true, Double.NaN);
        assertFalse(explicit.executePage(true, false));
        assertTrue(explicit.executePage(true, true));
        assertEquals(6, explicit.reach());
    }
}

package com.oolongho.holograms.action;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ActionRoundTripTest {
    @Test void lateRegistrationAndUnregistrationResolveWithoutReload() {
        Action action = new Action("WH_TEST:hello:world");
        assertFalse(action.resolved());
        assertEquals("WH_TEST:hello:world", action.toString());
        var registry = new ActionTypeRegistryImpl();
        assertTrue(registry.register("WH_TEST", (player, data) -> true));
        try {
            assertTrue(action.resolved());
            assertSame(ActionType.getByName("WH_TEST"), action.getType());
        } finally {
            registry.unregister("WH_TEST");
        }
        assertFalse(action.resolved());
        assertEquals("WH_TEST", action.getType().getName());
    }

    @Test void yamlKeepsStructuredConditionsAndOrder() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        var definition = Map.of("action", "MESSAGE:hello", "conditions", List.of(Map.of("type", "level", "value", 3, "op", ">=")));
        yaml.set("actions", List.of(Action.read(definition).serialize(), new Action("[CONNECT] lobby").serialize()));
        String first = yaml.saveToString();
        var loaded = new YamlConfiguration();
        loaded.loadFromString(first);
        List<Object> roundTrip = loaded.getList("actions").stream().map(Action::read).map(Action::serialize).toList();
        assertEquals(List.of(definition, "SERVER:lobby"), roundTrip);
        loaded.set("actions", roundTrip);
        assertEquals(first, loaded.saveToString());
    }
}

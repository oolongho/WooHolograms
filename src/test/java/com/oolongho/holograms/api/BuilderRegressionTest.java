package com.oolongho.holograms.api;

import com.oolongho.holograms.api.hologram.Hologram;
import com.oolongho.holograms.api.hologram.HologramBuilder;
import com.oolongho.holograms.api.hologram.HologramLine;
import com.oolongho.holograms.api.hologram.HologramPage;
import com.oolongho.holograms.api.hologram.HologramRegistry;
import com.oolongho.holograms.api.registry.DisplayData;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class BuilderRegressionTest {
    private static <Type> Type stub(Class<Type> type, BiFunction<String, Object[], Object> calls) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, arguments) -> calls.apply(method.getName(), arguments)));
    }

    @Test void linesAfterPageGoToActivePage() {
        List<List<String>> pages = new ArrayList<>();
        Hologram hologram = stub(Hologram.class, (method, arguments) -> {
            if (method.equals("batch")) { ((Runnable) arguments[0]).run(); return null; }
            if (!method.equals("getPage") && !method.equals("addPage")) return null;
            List<String> rows = new ArrayList<>();
            pages.add(rows);
            return stub(HologramPage.class, (operation, data) -> {
                if (operation.equals("addLine")) rows.add((String) data[0]);
                return stub(HologramLine.class, (name, params) -> null);
            });
        });
        HologramRegistry registry = stub(HologramRegistry.class, (method, arguments) -> hologram);
        new HologramBuilder(registry, "test", new Location(null, 0, 0, 0))
                .line("first").page("second").lines("third", "fourth").page().offsetLine("last", 1, 0, 0).create();
        assertEquals(List.of(List.of("first"), List.of("second", "third", "fourth"), List.of("last")), pages);
    }

    @Test void publishedDataIsAnImmutableOneBasedSnapshot() {
        var data = new DisplayData();
        List<String> source = new ArrayList<>(List.of("Alice", "Bob"));
        data.publish("scores", source);
        source.clear();
        assertEquals("Alice", data.row("SCORES", 1));
        assertEquals("", data.row("scores", 0));
        data.remove("Scores");
        assertEquals("", data.row("scores", 1));
    }
}

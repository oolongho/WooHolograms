package com.oolongho.holograms.visibility;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class VisibilityTest {
    @Test void cellsCoverNegativeCoordinatesAndWorldMoves() {
        SpatialIndex<String> index = new SpatialIndex<>();
        index.put("one", "world", -32.5, -0.5, 2);
        assertTrue(index.near("world", -31, 0).contains("one"));
        assertFalse(index.near("world", 0, 0).contains("one"));
        index.put("one", "nether", 10, 10, 1);
        assertTrue(index.near("world", -32.5, -0.5).isEmpty());
        assertEquals(Set.of("one"), index.near("nether", 10, 10));
    }

    @Test void broadRangesAreWorldScopedAndRemovable() {
        SpatialIndex<String> index = new SpatialIndex<>();
        index.put("far", "world", 0, 0, 1000000);
        assertTrue(index.near("world", 800000, 1234).contains("far"));
        assertTrue(index.near("end", 0, 0).isEmpty());
        index.remove("far");
        assertTrue(index.near("world", 0, 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> index.put("bad", "world", 0, 0, Double.NaN));
    }

    @Test void conditionGroupsAreCheckedBeforeUse() {
        var condition = Map.of("type", "level", "op", ">=", "value", 10);
        var rules = List.of(Map.of("any", List.of(condition, Map.of("not", List.of(condition)))));
        assertEquals(rules, Conditions.read(rules));
        assertThrows(IllegalArgumentException.class, () -> Conditions.read(List.of("skip")));
        assertThrows(IllegalArgumentException.class, () -> Conditions.read(List.of(Map.of("any", List.of()))));
        assertThrows(IllegalArgumentException.class, () -> Conditions.read(List.of(Map.of("type", "typo", "value", true))));
    }

    @Test void gridNeverMissesAnInRangeObjectInSparseAndDenseWorlds() {
        record Spot(int id, String world, double positionX, double positionZ, double range) {}
        SpatialIndex<Spot> index = new SpatialIndex<>();
        var random = new java.util.Random(130);
        var objects = new java.util.ArrayList<Spot>();
        for (int id = 0; id < 1000; id++) {
            double extent = id % 3 == 0 ? 80 : 3000;
            Spot spot = new Spot(id, id % 2 == 0 ? "world" : "other", random.nextDouble(-extent, extent),
                    random.nextDouble(-extent, extent), id % 50 == 0 ? 512 : random.nextInt(1, 100));
            objects.add(spot);
            index.put(spot, spot.world, spot.positionX, spot.positionZ, spot.range);
        }
        int checked = 0;
        for (int viewer = 0; viewer < 100; viewer++) {
            double extent = viewer % 3 == 0 ? 80 : 3000;
            double positionX = random.nextDouble(-extent, extent);
            double positionZ = random.nextDouble(-extent, extent);
            Set<Spot> candidates = index.near("world", positionX, positionZ);
            checked += candidates.size();
            for (Spot spot : objects) {
                if (spot.world.equals("world") && Math.hypot(spot.positionX - positionX, spot.positionZ - positionZ) <= spot.range) {
                    assertTrue(candidates.contains(spot));
                }
            }
        }
        assertTrue(checked < 10000);
    }

    @Test void badNumericValuesFailClosed() {
        assertTrue(Conditions.compare("10", ">=", "10"));
        assertTrue(Conditions.compare("CREATIVE", "=", "creative"));
        assertTrue(Conditions.compare("rain", "!=", "clear"));
        assertFalse(Conditions.compare("Infinity", ">", "1"));
        assertFalse(Conditions.compare("%missing%", "<", "1"));
    }
}

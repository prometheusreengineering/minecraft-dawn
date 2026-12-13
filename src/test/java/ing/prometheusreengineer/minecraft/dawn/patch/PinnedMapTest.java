package ing.prometheusreengineer.minecraft.dawn.patch;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PinnedMapTest {
    private static PinnedMap seeded() {
        Map<String, String> seed = new HashMap<>();
        seed.put("me", "server's");
        seed.put("other", "theirs");
        return new PinnedMap(seed);
    }

    @Test
    void startsWithWhatDawnHad() {
        assertEquals("theirs", seeded().get("other"));
    }

    @Test
    void thePinnedEntryOutlivesDawnsWrites() {
        PinnedMap map = seeded();
        map.pin("me", "pinned");
        assertEquals("pinned", map.get("me"));

        map.put("me", "server's again");
        assertEquals("pinned", map.get("me"), "put keeps the pin");
        assertEquals("pinned", map.remove("me"), "remove returns it and keeps it");
        assertEquals("pinned", map.get("me"));
        assertFalse(map.remove("me", "pinned"));
        map.clear();
        assertEquals(Collections.singletonMap("me", "pinned"), new HashMap<>(map), "clear keeps only the pin");
    }

    @Test
    void otherEntriesBehaveAsUsual() {
        PinnedMap map = seeded();
        map.pin("me", "pinned");
        map.put("other", "new");
        assertEquals("new", map.get("other"));
        assertTrue(map.remove("other", "new"));
        map.put("other", "again");
        assertEquals("again", map.remove("other"));
        assertNull(map.get("other"));
    }

    @Test
    void pinningNothingRemovesTheEntryAndStopsHoldingIt() {
        PinnedMap map = seeded();
        map.pin("me", null);
        assertNull(map.get("me"));
        map.put("me", "server's");
        assertEquals("server's", map.get("me"), "not held");

        map.pin(null, null);
        map.clear();
        assertTrue(map.isEmpty());
    }
}

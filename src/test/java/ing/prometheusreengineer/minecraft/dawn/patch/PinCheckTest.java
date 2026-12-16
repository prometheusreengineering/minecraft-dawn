package ing.prometheusreengineer.minecraft.dawn.patch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PinCheckTest {
    private static void install(PinnedMap map) throws ReflectiveOperationException {
        Field field = CosmeticPinner.class.getDeclaredField("equipped");
        field.setAccessible(true);
        field.set(null, map);
    }

    @AfterEach
    void uninstall() throws ReflectiveOperationException {
        install(null);
    }

    @Test
    void holdsAndLeavesDawnsEntries() throws ReflectiveOperationException {
        UUID other = UUID.randomUUID();
        PinnedMap map = new PinnedMap(Collections.singletonMap(other, Collections.singletonList("dawn")));
        install(map);
        PinCheck.run();
        assertEquals(Collections.singletonList("dawn"), map.get(other), "what the clear took is back");
        assertEquals(1, map.size(), "the check's key is released");
    }

    @Test
    void noMapFails() {
        assertThrows(AssertionError.class, PinCheck::run);
    }
}

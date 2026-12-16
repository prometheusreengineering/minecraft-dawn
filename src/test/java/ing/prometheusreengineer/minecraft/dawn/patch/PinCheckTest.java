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
        // apply() may pin the local player again if another test left the pinner installed, so look only for the check's
        assertFalse(map.containsValue(Collections.singletonList("prometheus-pin-check")), "the check's key is released");
    }

    @Test
    void noMapFails() {
        assertThrows(AssertionError.class, PinCheck::run);
    }
}

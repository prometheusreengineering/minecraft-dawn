package ing.prometheusreengineer.minecraft.dawn.patch;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Verity only: on the map installed in Dawn's cosmetics handler, does what the {@code players.tracked} channel does to
 * an entry (replace it, remove it, clear the map) and checks a pinned one holds. Runs on a key no player has, then
 * releases it, puts back what the clear took and pins the local player again. Throws an {@link AssertionError} saying
 * what didn't hold.
 */
public final class PinCheck {
    private PinCheck() {}

    private static final UUID KEY = new UUID(0, 0x5052_4F4DL);

    public static void run() {
        synchronized (CosmeticPinner.class) { // apply() pins the local player under the same lock
            PinnedMap map = CosmeticPinner.map();
            if (map == null) throw new AssertionError("the pinner holds no map");
            Map<Object, Object> others = new HashMap<>(map);
            List<String> pinned = Collections.singletonList("prometheus-pin-check");
            try {
                map.pin(KEY, pinned);
                map.put(KEY, Collections.emptyList());
                expect(pinned, map.get(KEY), "after a put");
                map.remove(KEY);
                expect(pinned, map.get(KEY), "after a remove");
                if (map.remove(KEY, pinned)) throw new AssertionError("a conditional remove took it");
                map.clear();
                expect(pinned, map.get(KEY), "after a clear");
                map.pin(KEY, null);
                expect(null, map.get(KEY), "once released");
            } finally {
                map.pin(KEY, null);
                for (Map.Entry<Object, Object> entry : others.entrySet()) map.putIfAbsent(entry.getKey(), entry.getValue());
                CosmeticPinner.apply();
            }
        }
    }

    private static void expect(Object expected, Object actual, String when) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(when + ": " + actual + " instead of " + expected);
    }
}

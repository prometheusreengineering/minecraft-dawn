package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Another Map<UUID, List<T>> holder, with nothing keyed by slug: not the handler. */
public final class Players {
    final Map<UUID, List<String>> tracked = Collections.emptyMap();
}

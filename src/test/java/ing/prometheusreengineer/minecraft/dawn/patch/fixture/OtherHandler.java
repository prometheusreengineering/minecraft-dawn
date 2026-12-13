package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A second class shaped like the handler: the mapping must refuse to guess between them. */
public final class OtherHandler {
    final Map<UUID, List<Cosmetic>> equipped = Collections.emptyMap();
    final Map<String, Cosmetic> bySlug = Collections.emptyMap();

    static UUID localPlayer() {
        return null;
    }

    List<Cosmetic> resolve(Collection<String> slugs, String reason) {
        return Collections.emptyList();
    }
}

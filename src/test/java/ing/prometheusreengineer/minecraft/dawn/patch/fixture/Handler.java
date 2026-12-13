package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Dawn's cosmetics handler, by shape: who wears what, the cosmetics by slug, the local player and a slug resolver. */
public final class Handler {
    public static volatile UUID local;

    final Map<UUID, List<Cosmetic>> equipped = new ConcurrentHashMap<>();
    final Map<String, Cosmetic> bySlug = new ConcurrentHashMap<>();

    public Handler(String... slugs) {
        for (String slug : slugs) bySlug.put(slug, new Cosmetic(slug));
    }

    static UUID localPlayer() {
        return local;
    }

    List<Cosmetic> resolve(Collection<String> slugs, String reason) {
        List<Cosmetic> found = new ArrayList<>();
        for (String slug : slugs) if (bySlug.containsKey(slug)) found.add(bySlug.get(slug));
        return found;
    }

    /** What the renderer would read for this player. */
    public List<Cosmetic> wornBy(UUID player) {
        return equipped.get(player);
    }

    /** Dawn's websocket reporting the real backend's view. */
    public void serverSays(UUID player, List<Cosmetic> cosmetics) {
        equipped.put(player, cosmetics);
    }
}

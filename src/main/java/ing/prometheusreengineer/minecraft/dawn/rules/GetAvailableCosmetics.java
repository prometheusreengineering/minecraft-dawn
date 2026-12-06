package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Http.Exchange;
import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.jsonproxy.Match;
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Dawn's catalog: every cosmetic in it is answered as owned ({@link GetOwnedCosmetics}). */
public final class GetAvailableCosmetics extends BaseRule {
    static final GetAvailableCosmetics INSTANCE = new GetAvailableCosmetics();
    /** Held while the catalog changes; notified once it arrived. */
    static final Object LOCK = new Object();

    private static final Set<String> cosmetics = new LinkedHashSet<>();
    private static final Map<String, String> types = new ConcurrentHashMap<>();

    private GetAvailableCosmetics() {
        super(Match.get("/cosmetics/catalog"));
    }

    @Override
    public void observe(Exchange exchange) {
        Object json = exchange.responseJson();
        if (json instanceof Map) {
            List<Object> items = Json.array(Json.get(json, "items"));
            synchronized (LOCK) {
                for (Object item : items) {
                    Object id = Json.get(item, "id.value");
                    if (!(id instanceof String)) continue;
                    cosmetics.add((String) id);
                    Object type = Json.get(item, "type");
                    if (type instanceof String) types.put((String) id, (String) type);
                }
                LOCK.notifyAll();
            }
            log.info("catalog: %d cosmetic(s) received, all unlocked", items.size());
        } else {
            log.error("catalog: not a JSON object, nothing unlocked");
        }
        CosmeticPinner.featherReady();
    }

    /** The catalog's cosmetic ids, in its order. */
    public static List<String> cosmetics() {
        synchronized (LOCK) {
            return new ArrayList<>(cosmetics);
        }
    }

    /** Each cosmetic's type (its loadout slot, such as COSMETIC_TYPE_HAT), as the catalog gives it. */
    public static Map<String, String> types() {
        return Collections.unmodifiableMap(types);
    }
}

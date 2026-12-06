package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Http.Req;
import ing.prometheusreengineer.jsonproxy.Http.Res;
import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.jsonproxy.Match;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** The account's owned cosmetics, answered with the whole catalog. */
public final class GetOwnedCosmetics extends BaseRule {
    static final GetOwnedCosmetics INSTANCE = new GetOwnedCosmetics();
    /** Dawn asks for owned cosmetics right after the catalog; it may still be on its way. */
    private static final long CATALOG_WAIT_MS = TimeUnit.SECONDS.toMillis(14);

    private static volatile int answered = -1;

    private GetOwnedCosmetics() {
        super(Match.get("/cosmetics/owned"));
    }

    /** How many cosmetics the last answer said the account owns; -1 until Dawn asks, which it does only signed in. */
    public static int answered() {
        return answered;
    }

    @Override
    public Res transform(Req req, Res res) throws InterruptedException {
        List<String> cosmetics = awaitCatalog();
        if (cosmetics.isEmpty()) log.warn("owned cosmetics: the catalog did not arrive within 14 s, answering with none");

        List<Object> ownerships = new ArrayList<>(cosmetics.size());
        for (String id : cosmetics) ownerships.add(ownership(id));
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("page", Json.map("nextPageToken", "", "totalCount", (long) cosmetics.size()));
        json.put("ownerships", ownerships);
        answered = cosmetics.size();
        log.info("owned cosmetics: answered with all %d", cosmetics.size());
        return res.withJson(json);
    }

    private static List<String> awaitCatalog() throws InterruptedException {
        long until = System.currentTimeMillis() + CATALOG_WAIT_MS;
        synchronized (GetAvailableCosmetics.LOCK) {
            List<String> cosmetics = GetAvailableCosmetics.cosmetics();
            for (long left; cosmetics.isEmpty() && (left = until - System.currentTimeMillis()) > 0; ) {
                GetAvailableCosmetics.LOCK.wait(left);
                cosmetics = GetAvailableCosmetics.cosmetics();
            }
            return cosmetics;
        }
    }

    private static Map<String, Object> ownership(String id) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("userId", value(GetProfile.userId()));
        json.put("cosmeticId", value(id));
        json.put("grantedAt", "1970-01-01T00:00:00.000Z");
        json.put("grantedBy", "GRANT_SOURCE_PURCHASE");
        json.put("sourceRef", "");
        json.put("expiresAt", null);
        return json;
    }
}

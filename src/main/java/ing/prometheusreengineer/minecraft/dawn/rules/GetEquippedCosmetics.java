package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Http.Req;
import ing.prometheusreengineer.jsonproxy.Http.Res;
import ing.prometheusreengineer.jsonproxy.Match;

/** The loadout saved through the proxy, or Dawn's own answer when none was ever saved. */
final class GetEquippedCosmetics extends BaseRule {
    static final GetEquippedCosmetics INSTANCE = new GetEquippedCosmetics();

    private GetEquippedCosmetics() {
        super(Match.get("/cosmetics/equipped"));
    }

    @Override
    public Res respond(Req req) {
        if (!PutEquippedCosmetics.hasLoadout()) {
            log.info("equipped cosmetics: none saved, passing dawn's answer through");
            return null;
        }
        log.info("equipped cosmetics: answered with %d saved slot(s)", PutEquippedCosmetics.slots().size());
        return Res.json(200, PutEquippedCosmetics.json());
    }
}

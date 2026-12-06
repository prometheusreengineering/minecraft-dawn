package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Http.Exchange;
import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.jsonproxy.Match;
import org.jetbrains.annotations.Nullable;

/** The signed-in user's id, which Dawn's owned and equipped answers carry. */
public final class GetProfile extends BaseRule {
    static final GetProfile INSTANCE = new GetProfile();

    private static volatile @Nullable String userId;

    private GetProfile() {
        super(Match.get("/profile/me"));
    }

    /** The signed-in user's id, or null until Dawn has fetched its profile (it does only signed in). */
    public static @Nullable String userId() {
        return userId;
    }

    @Override
    public void observe(Exchange exchange) {
        Object id = Json.get(exchange.responseJson(), "profile.userId.value");
        if (!(id instanceof String)) {
            log.warn("profile: no user id in the answer");
            return;
        }
        userId = (String) id;
        log.info("profile: user %s", id);
    }
}

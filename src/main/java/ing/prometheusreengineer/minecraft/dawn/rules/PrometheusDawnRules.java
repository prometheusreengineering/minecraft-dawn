package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Rule;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The proxy's rules, applied in this order. */
public final class PrometheusDawnRules {
    private PrometheusDawnRules() {}

    public static List<Rule> rules() {
        return Collections.unmodifiableList(Arrays.<Rule>asList(
                DumpAllGets.INSTANCE,
                GetAvailableCosmetics.INSTANCE,
                GetProfile.INSTANCE,
                GetOwnedCosmetics.INSTANCE,
                GetEquippedCosmetics.INSTANCE,
                PutEquippedCosmetics.INSTANCE));
    }
}

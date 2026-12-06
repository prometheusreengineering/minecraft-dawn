package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Captures;
import ing.prometheusreengineer.jsonproxy.Http.Exchange;
import ing.prometheusreengineer.jsonproxy.Match;

/** Every GET Dawn makes, written to {@code captures/}. */
final class DumpAllGets extends BaseRule {
    static final DumpAllGets INSTANCE = new DumpAllGets();

    private DumpAllGets() {
        super(Match.get("/**"));
    }

    @Override
    public void observe(Exchange exchange) {
        log.debug("GET %s: captured", exchange.req().target());
        Captures.record(exchange);
    }
}

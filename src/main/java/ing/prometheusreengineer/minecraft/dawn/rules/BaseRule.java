package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Http.Req;
import ing.prometheusreengineer.jsonproxy.Rule;
import ing.prometheusreengineer.minecraft.log.Log;

import java.util.Collections;
import java.util.Map;
import java.util.function.Predicate;

/** A proxy rule named after its class, logging under {@code dawn/rules}. */
abstract class BaseRule implements Rule {
    protected static final Log log = Log.get("dawn", "rules");

    private final Predicate<Req> match;

    BaseRule(Predicate<Req> match) {
        this.match = match;
    }

    @Override
    public String name() {
        return getClass().getSimpleName();
    }

    @Override
    public final boolean matches(Req req) {
        return match.test(req);
    }

    /** Dawn's id format: {@code {"value": id}}. */
    static Map<String, Object> value(Object id) {
        return Collections.singletonMap("value", id);
    }
}

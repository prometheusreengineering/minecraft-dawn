package ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject;

import java.util.Map;

/** Guice's Injector, shaded into the client's packages: only bindings it already holds. */
public final class Injector {
    private final Map<Class<?>, Object> bindings;

    public Injector(Map<Class<?>, Object> bindings) {
        this.bindings = bindings;
    }

    public Object getExistingBinding(Key key) {
        return bindings.containsKey(key.type) ? key : null;
    }

    public <T> T getInstance(Class<T> type) {
        return type.cast(bindings.get(type));
    }
}

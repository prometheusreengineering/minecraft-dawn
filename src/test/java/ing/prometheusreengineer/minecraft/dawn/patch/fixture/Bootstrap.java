package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Injector;

import java.util.Collections;

/** Dawn's bootstrap injector: asking it for the handler would build a second one, so it must be skipped. */
public final class Bootstrap {
    static Injector injector() {
        return new Injector(Collections.<Class<?>, Object>emptyMap());
    }

    static Injector broken() {
        throw new IllegalStateException("not yet");
    }
}

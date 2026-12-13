package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Injector;

import java.util.Collections;

/** The game's injector, which holds the handler. */
public final class Game {
    public static final Handler HANDLER = new Handler("prom-hat", "prom-cape");

    static Injector injector() {
        return new Injector(Collections.<Class<?>, Object>singletonMap(Handler.class, HANDLER));
    }
}

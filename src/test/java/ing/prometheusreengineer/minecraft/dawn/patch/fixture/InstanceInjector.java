package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Injector;

/** An Injector accessor that isn't static: nothing to call without an instance. */
public final class InstanceInjector {
    Injector injector() {
        return null;
    }
}

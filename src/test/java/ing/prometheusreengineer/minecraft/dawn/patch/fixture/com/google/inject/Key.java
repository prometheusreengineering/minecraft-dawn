package ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject;

/** Guice's Key, shaded into the client's packages, as far as FeatherMapping uses it. */
public final class Key {
    final Class<?> type;

    private Key(Class<?> type) {
        this.type = type;
    }

    public static Key get(Class<?> type) {
        return new Key(type);
    }
}

package ing.prometheusreengineer.minecraft.dawn.patch.fixture;

/** One of the client's cosmetics. */
public final class Cosmetic {
    final String slug;

    Cosmetic(String slug) {
        this.slug = slug;
    }

    @Override
    public String toString() {
        return slug;
    }
}

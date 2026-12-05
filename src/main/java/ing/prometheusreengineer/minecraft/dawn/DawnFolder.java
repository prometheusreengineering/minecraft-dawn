package ing.prometheusreengineer.minecraft.dawn;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Where Dawn's files live: {@code <prometheus folder>/dawn}, set by {@link PrometheusDawn} from the loader before
 * anything reads it. Until then (only outside the loader) it's {@code prometheus/dawn} in the working directory, where
 * they were before.
 */
public final class DawnFolder {
    private DawnFolder() {}

    private static volatile Path folder = Paths.get("prometheus", "dawn");

    public static Path get() {
        return folder;
    }

    public static Path resolve(String first, String... more) {
        return folder.resolve(Paths.get(first, more));
    }

    static void set(Path folder) {
        DawnFolder.folder = folder;
    }
}

package ing.prometheusreengineer.minecraft.dawn;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * The patch's folder for tests: {@code dawn} in surefire's {@code PROMETHEUS_FOLDER} (target/test-prometheus), emptied
 * once per test run. Tests that touch the rules call it before their classes load, since PutEquippedCosmetics reads
 * its file as it loads.
 */
public final class TestFolder {
    private static Path folder;

    private TestFolder() {}

    public static synchronized Path dawn() {
        if (folder != null) return folder;
        String root = System.getenv("PROMETHEUS_FOLDER");
        if (root == null) throw new IllegalStateException("run the tests with Maven: PROMETHEUS_FOLDER isn't set");
        Path dawn = Paths.get(root, "dawn").toAbsolutePath();
        try {
            delete(dawn);
            Files.createDirectories(dawn);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        DawnFolder.set(dawn);
        folder = dawn;
        return dawn;
    }

    public static void delete(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
        }
    }
}

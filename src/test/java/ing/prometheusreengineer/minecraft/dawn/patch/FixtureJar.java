package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Bootstrap;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Cosmetic;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Game;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Handler;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Players;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Injector;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Key;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A jar shaped like Dawn's client, made of the fixture classes: FeatherMapping only reads a jar's constant pools and
 * loads the classes it names from the class loader, which has the fixtures since they're test classes.
 */
final class FixtureJar {
    /** Everything the real client has that FeatherMapping looks at. */
    static final List<Class<?>> CLIENT = Arrays.<Class<?>>asList(
            Handler.class, Cosmetic.class, Players.class, Bootstrap.class, Game.class, Injector.class, Key.class);

    private FixtureJar() {}

    static Path write(Path jar, List<Class<?>> classes, String... markers) throws IOException {
        Files.createDirectories(jar.toAbsolutePath().getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Class<?> type : classes) {
                String name = type.getName().replace('.', '/') + ".class";
                zip.putNextEntry(new ZipEntry(name));
                try (InputStream in = type.getClassLoader().getResourceAsStream(name)) {
                    copy(in, zip);
                }
                zip.closeEntry();
            }
            // entries that only need to exist, like the client's FeatherMod.class
            for (String marker : markers) {
                zip.putNextEntry(new ZipEntry(marker));
                zip.closeEntry();
            }
        }
        return jar;
    }

    static List<Class<?>> with(List<Class<?>> classes, Class<?>... more) {
        List<Class<?>> all = new ArrayList<>(classes);
        all.addAll(Arrays.asList(more));
        return all;
    }

    static List<Class<?>> without(List<Class<?>> classes, Class<?>... less) {
        List<Class<?>> all = new ArrayList<>(classes);
        all.removeAll(Arrays.asList(less));
        return all;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
}

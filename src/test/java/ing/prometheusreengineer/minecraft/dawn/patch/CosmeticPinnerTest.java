package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.minecraft.dawn.TestFolder;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Game;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Handler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Surefire runs the tests in target/test-work, so Dawn Loader's relative dawn-loader/mod is made there. */
class CosmeticPinnerTest {
    private static final Path MOD_DIR = Paths.get("dawn-loader", "mod");
    private static final String FEATHER_MOD = "gg/dawn/feather/FeatherMod.class";

    @TempDir
    Path dir;

    @AfterEach
    void noDawnLoader() throws IOException {
        TestFolder.delete(Paths.get("dawn-loader"));
    }

    // ---- finding the client's jar

    @Test
    void aJarUrlGivesItsFile() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("feather.jar"), FixtureJar.CLIENT, FEATHER_MOD);
        URL inside = new URL("jar:" + jar.toUri() + "!/" + FEATHER_MOD);
        assertEquals(jar, CosmeticPinner.jarOf(inside));
    }

    @Test
    void otherUrlsGiveNoJar() throws Exception {
        assertNull(CosmeticPinner.jarOf(null));
        assertNull(CosmeticPinner.jarOf(dir.toUri().toURL()), "a folder on the class path");
        assertNull(CosmeticPinner.jarOf(new URL("jar:http://example.test/feather.jar!/x.class")), "not a file");
    }

    @Test
    void aModLauncherUnionUrlGivesItsFile() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("feather.jar"), FixtureJar.CLIENT);
        String path = jar.toUri().getRawPath();
        assertEquals(jar, CosmeticPinner.unionJar(path + "%23207!/net/digitalingot/feather/FeatherMod.class"));
        assertEquals(jar, CosmeticPinner.unionJar(path + "!/x"), "without ModLauncher's %23<n>");
        assertNull(CosmeticPinner.unionJar(null));
        assertNull(CosmeticPinner.unionJar(path), "no entry in it");
        assertNull(CosmeticPinner.unionJar(path.replace("feather.jar", "missing.jar") + "%23207!/x"));
    }

    @Test
    void aUnionPathThatIsNotPercentEncodedIsReadAsItIs() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("with space").resolve("feather.jar"), FixtureJar.CLIENT);
        String raw = jar.toUri().getPath(); // decoded: a space, which a URI can't hold
        assertEquals(jar, CosmeticPinner.unionJar(raw + "%23207!/x"));
    }

    @Test
    void theClientIsFoundThroughItsClassLoader() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("feather.jar"), FixtureJar.CLIENT, FEATHER_MOD);
        try (URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null)) {
            assertEquals(jar, CosmeticPinner.featherJar(loader));
        }
    }

    @Test
    void elseDawnLoadersModFolderIsSearched() throws Exception {
        Path jar = FixtureJar.write(MOD_DIR.resolve("1.0").resolve("feather.jar"), FixtureJar.CLIENT,
                "net/digitalingot/feather/FeatherMod.class");
        Files.createDirectories(MOD_DIR.resolve("libs"));
        Files.write(MOD_DIR.resolve("libs").resolve("broken.jar"), new byte[] {1, 2, 3});
        try (URLClassLoader nothing = new URLClassLoader(new URL[0], null)) {
            assertEquals(jar.toAbsolutePath(), CosmeticPinner.featherJar(nothing).toAbsolutePath());
        }
    }

    @Test
    void noClientAnywhereIsAnError() throws Exception {
        try (URLClassLoader nothing = new URLClassLoader(new URL[0], null)) {
            IllegalStateException e = assertThrows(IllegalStateException.class, () -> CosmeticPinner.featherJar(nothing));
            assertEquals("no Feather jar found", e.getMessage());
        }
    }

    // ---- pinning, end to end on the fixture client

    @Test
    void theLoadoutIsPinnedInTheClientsOwnStateAndOutlivesTheServersView() throws Exception {
        TestFolder.dawn(); // the mapping cache
        FixtureJar.write(MOD_DIR.resolve("feather.jar"), FixtureJar.CLIENT, FEATHER_MOD);
        UUID me = UUID.randomUUID();
        Handler.local = me;

        CosmeticPinner.setEquipped(Arrays.asList("prom-hat", "prom-cape"));
        assertFalse(CosmeticPinner.isInstalled(), "nothing before the catalog");
        CosmeticPinner.start();
        CosmeticPinner.start(); // once
        CosmeticPinner.featherReady();

        long until = System.currentTimeMillis() + 15000;
        while (CosmeticPinner.pinned() < 2 && CosmeticPinner.failure() == null && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
        assertNull(CosmeticPinner.failure());
        assertTrue(CosmeticPinner.isInstalled());
        assertEquals(2, CosmeticPinner.pinned());
        assertEquals("[prom-hat, prom-cape]", Game.HANDLER.wornBy(me).toString());

        Game.HANDLER.serverSays(me, Collections.emptyList());
        assertEquals("[prom-hat, prom-cape]", Game.HANDLER.wornBy(me).toString(), "the server's empty view loses");

        CosmeticPinner.setEquipped(Collections.singletonList("prom-cape"));
        assertEquals("[prom-cape]", Game.HANDLER.wornBy(me).toString());

        CosmeticPinner.setEquipped(Collections.<String>emptyList());
        assertNull(Game.HANDLER.wornBy(me), "unequipped");
        assertEquals(0, CosmeticPinner.pinned());

        Handler.local = null; // signed out: nothing to pin on until the next change
        CosmeticPinner.setEquipped(Collections.singletonList("prom-hat"));
        assertEquals(0, CosmeticPinner.pinned());
    }
}

package ing.prometheusreengineer.minecraft.dawn;

import ing.prometheusreengineer.minecraft.patch.PatchContext;
import ing.prometheusreengineer.minecraft.patch.PrometheusPatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.*;

class PrometheusDawnTest {
    @TempDir
    Path dir;

    @AfterEach
    void noOverrides() {
        System.clearProperty("prometheus.dawn.enabled");
        System.clearProperty("prometheus.dawn.launcherIpc");
        System.clearProperty("prometheus.dawn.port");
        System.clearProperty("prometheus.dawn.pin");
        System.clearProperty("prometheus.dawn.upstream");
        System.clearProperty(PrometheusDawn.LAUNCHER_IPC);
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    @Test
    void theLoaderFindsThePatchThroughServiceLoader() {
        List<Class<?>> patches = new ArrayList<>();
        for (PrometheusPatch patch : ServiceLoader.load(PrometheusPatch.class)) patches.add(patch.getClass());
        assertEquals(1, patches.size(), patches.toString());
        assertEquals(PrometheusDawn.class, patches.get(0));
    }

    @Test
    void disabledItOnlyLogs() throws IOException {
        System.setProperty("prometheus.dawn.enabled", "false");
        Path before = DawnFolder.get();
        try {
            new PrometheusDawn().init(new PatchContext("dawn", "fabric", "9.9.9"));
            assertTrue(Files.isRegularFile(DawnFolder.resolve("config.json")), "the config is still written");
        } finally {
            DawnFolder.set(before);
        }
    }

    /**
     * The proxy starts on another port when the configured one is taken, and Dawn's client is pointed at it, through
     * DAWN_API_URL. Pinning is off here: the pinner's own test starts it on the fixture client.
     */
    @Test
    void enabledItStartsTheProxyAndPointsDawnAtIt() throws Exception {
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            System.setProperty("prometheus.dawn.port", String.valueOf(taken.getLocalPort()));
            System.setProperty("prometheus.dawn.pin", "false");
            System.setProperty("prometheus.dawn.upstream", "http://127.0.0.1:9");
            Path before = DawnFolder.get();
            try {
                new PrometheusDawn().init(new PatchContext("dawn", "fabric", "9.9.9"));
            } finally {
                DawnFolder.set(before);
            }
        }
        String url = System.getenv("DAWN_API_URL");
        assertNotNull(url, "set for Dawn's client");
        assertTrue(url.matches("http://localhost:\\d+/v2"), url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url + "/cosmetics/equipped").openConnection();
        connection.setRequestMethod("PUT");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.getOutputStream().write("[]".getBytes(StandardCharsets.UTF_8));
        assertEquals(500, connection.getResponseCode(), "the proxy's own rule answered");
    }

    @Test
    void theOldFolderMovesOverWithoutOverwriting() throws IOException {
        Path old = dir.resolve("instance").resolve("prometheus").resolve("dawn");
        Path folder = dir.resolve("config").resolve("dawn");
        write(old.resolve("equipped.json"), "old loadout");
        write(old.resolve("captures").resolve("1.json"), "capture");
        write(folder.resolve("equipped.json"), "new loadout");

        PrometheusDawn.migrate(old, folder);

        assertEquals("new loadout", read(folder.resolve("equipped.json")));
        assertEquals("capture", read(folder.resolve("captures").resolve("1.json")));
        assertFalse(Files.exists(old));
        assertTrue(Files.isDirectory(old.resolveSibling("dawn.migrated")));

        PrometheusDawn.migrate(old, folder); // nothing left to move
        PrometheusDawn.migrate(folder, folder);
        assertEquals("new loadout", read(folder.resolve("equipped.json")));
    }

    @Test
    void aFolderThatCannotMoveStaysWhereItIs() throws IOException {
        Path old = dir.resolve("old");
        write(old.resolve("equipped.json"), "loadout");
        write(old.resolveSibling("dawn.migrated"), "a file in the way");

        PrometheusDawn.migrate(old, dir.resolve("new"));

        assertTrue(Files.isDirectory(old), "left in place");
        assertEquals("loadout", read(dir.resolve("new").resolve("equipped.json")), "but copied");
    }

    @Test
    void theLaunchersLinkIsTurnedOffUnlessKept() throws IOException {
        TestFolder.dawn();
        assertFalse(PrometheusDawn.unlinkLauncher(PrometheusDawnConfig.load()), "not started by the launcher");

        System.setProperty(PrometheusDawn.LAUNCHER_IPC, "true");
        assertTrue(PrometheusDawn.unlinkLauncher(PrometheusDawnConfig.load()));
        assertEquals("false", System.getProperty(PrometheusDawn.LAUNCHER_IPC));

        System.setProperty(PrometheusDawn.LAUNCHER_IPC, "true");
        System.setProperty("prometheus.dawn.launcherIpc", "true");
        assertTrue(PrometheusDawn.unlinkLauncher(PrometheusDawnConfig.load()));
        assertEquals("true", System.getProperty(PrometheusDawn.LAUNCHER_IPC), "kept");
    }
}

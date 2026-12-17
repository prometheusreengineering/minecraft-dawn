package ing.prometheusreengineer.minecraft.dawn;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Verity only: what the run's own settings don't reach. A saved config.json (every setting changed), an unreadable
 * one and a missing one, read from a scratch folder; the launcher link kept with {@code launcherIpc}; and, with
 * {@code prometheus.verity.oldFolder} set (verity.json copies an old {@code prometheus/dawn} into the game folder),
 * that the old folder moved at launch. Each throws an {@link AssertionError} saying what didn't hold.
 */
public final class FileChecks {
    private FileChecks() {}

    /** Set by verity.json, which seeds the old folder into every game. */
    public static final String OLD_FOLDER = "prometheus.verity.oldFolder";

    public static void config(Path dir) throws IOException {
        Path saved = dir.resolve("config.json");
        Files.write(saved, ("{\"port\": 8199, \"url\": \"http://127.0.0.1:1/v2\", \"upstream\": \"http://127.0.0.1:2\","
                + " \"prefix\": \"/v9\", \"verbose\": true, \"pin\": false, \"launcherIpc\": true}").getBytes(StandardCharsets.UTF_8));
        PrometheusDawnConfig config = PrometheusDawnConfig.load(saved);
        // a -D or environment override wins over the file, so only what the run doesn't set is compared
        expect(8199, config.port(), "port");
        expect("http://127.0.0.1:2", config.upstream(), "upstream");
        expect("/v9", config.prefix(), "prefix");
        expect(true, config.verbose(), "verbose");
        expect(false, config.pin(), "pin");
        expect(true, config.launcherIpc(), "launcherIpc");
        expect("http://127.0.0.1:1/v2", config.url(1), "url");

        Path unreadable = dir.resolve("unreadable.json");
        Files.write(unreadable, "{not json".getBytes(StandardCharsets.UTF_8));
        expect(8099, PrometheusDawnConfig.load(unreadable).port(), "an unreadable file's port");

        Path missing = dir.resolve("missing.json");
        expect(8099, PrometheusDawnConfig.load(missing).port(), "a missing file's port");
        if (!Files.isRegularFile(missing)) throw new AssertionError("the defaults weren't saved");
    }

    /** With launcherIpc, the launcher's link stays as the launcher set it. Restores the property after. */
    public static void launcherLinkKept(Path dir) throws IOException {
        Path file = dir.resolve("ipc.json");
        Files.write(file, "{\"launcherIpc\": true}".getBytes(StandardCharsets.UTF_8));
        String before = System.getProperty(PrometheusDawn.LAUNCHER_IPC);
        try {
            System.setProperty(PrometheusDawn.LAUNCHER_IPC, "true");
            if (!PrometheusDawn.unlinkLauncher(PrometheusDawnConfig.load(file))) throw new AssertionError("not seen as started by the launcher");
            expect("true", System.getProperty(PrometheusDawn.LAUNCHER_IPC), PrometheusDawn.LAUNCHER_IPC);
        } finally {
            if (before == null) System.clearProperty(PrometheusDawn.LAUNCHER_IPC);
            else System.setProperty(PrometheusDawn.LAUNCHER_IPC, before);
        }
    }

    /** The old folder verity.json seeded was moved to the prometheus folder, and its config with it. */
    public static void oldFolderMoved() {
        Path old = Paths.get("prometheus", "dawn").toAbsolutePath();
        if (Files.exists(old)) throw new AssertionError(old + " is still there");
        if (!Files.isDirectory(old.resolveSibling("dawn.migrated"))) throw new AssertionError("no " + old.resolveSibling("dawn.migrated"));
        if (!Files.isRegularFile(DawnFolder.resolve("migrated.txt"))) throw new AssertionError("its files weren't copied to " + DawnFolder.get());
    }

    private static void expect(Object expected, Object actual, String what) {
        if (!expected.equals(actual)) throw new AssertionError(what + ": " + actual + " instead of " + expected);
    }
}

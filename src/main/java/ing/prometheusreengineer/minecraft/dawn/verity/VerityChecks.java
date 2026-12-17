package ing.prometheusreengineer.minecraft.dawn.verity;

import ing.prometheusreengineer.minecraft.dawn.FileChecks;
import ing.prometheusreengineer.minecraft.dawn.PrometheusDawn;
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner;
import ing.prometheusreengineer.minecraft.dawn.patch.PinCheck;
import ing.prometheusreengineer.minecraft.dawn.rules.GetAvailableCosmetics;
import ing.prometheusreengineer.minecraft.util.io.PathUtil;
import ing.prometheusreengineer.verity.api.Verity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.concurrent.TimeUnit;

/**
 * In-game checks for Verity ({@code .github/workflows/verity.yml}), a no-op outside it.
 * <br>
 * Verity plays with an offline account, so Dawn runs without a Dawn login: it fetches its catalog anonymously but never
 * asks for owned or equipped cosmetics. What's checked is what that run does: the patch started, {@code DAWN_API_URL}
 * points at the proxy, the launcher link is off (the game starts with {@code dawn.ipc.enabled=true}, as from Dawn's
 * launcher), the catalog came through the proxy and was unlocked, and the pinner found Dawn's cosmetics map
 * in the Feather build Dawn Loader downloaded (the reflection a Dawn update is most likely to break).
 * <br>
 * With {@code prometheus.verity.dawnUser} set, the run is signed in: {@code verity-replay.json} plays a recorded Dawn
 * session back from minecraft-dawn-data ({@code .github/workflows/verity-replay.yml}), as that user. Then Dawn also
 * asks for the account's profile, owned and equipped cosmetics, and {@link SignedInChecks} checks the wardrobe.
 */
public final class VerityChecks {
    private VerityChecks() {}

    /** Dawn Loader downloads the client (about 200 MB) on first start, before it asks for anything. */
    static final long DEFAULT_TIMEOUT_SEC = 600;
    static final String TIMEOUT = "prometheus.verity.timeout";
    /** The Dawn user the replayed session signs in as; unset for the anonymous runs. */
    static final String DAWN_USER = "prometheus.verity.dawnUser";

    /** The patch is up: checks the environment now, and the rest as Dawn comes up, on a thread of its own. */
    public static void start(String apiUrl, boolean pin, boolean unlinked) {
        if (!Verity.isActive()) return;
        Verity.pass("dawn patch initialized");
        Verity.test("DAWN_API_URL points at the proxy", () -> {
            String actual = System.getenv("DAWN_API_URL");
            if (!apiUrl.equals(actual)) throw new AssertionError("DAWN_API_URL is " + actual + ", not " + apiUrl);
        });
        // verity.json starts the game with dawn.ipc.enabled=true, as Dawn's launcher does
        Verity.test("the launcher link is off, so the wardrobe opens in game", () -> {
            String actual = System.getProperty(PrometheusDawn.LAUNCHER_IPC);
            if (!unlinked || !"false".equals(actual))
                throw new AssertionError(PrometheusDawn.LAUNCHER_IPC + " is " + actual + ", not false");
        });
        checkFiles();
        Thread thread = new Thread(() -> waitForDawn(apiUrl, pin), "prometheus-dawn-verity");
        thread.setDaemon(true);
        thread.start();
    }

    /** What this run's settings don't reach, on files in a scratch folder (FileChecks). */
    private static void checkFiles() {
        if (Boolean.getBoolean(FileChecks.OLD_FOLDER)) Verity.test("the old prometheus/dawn folder moved at launch", FileChecks::oldFolderMoved);
        Path scratch;
        try {
            scratch = Files.createTempDirectory("prometheus-dawn-checks");
        } catch (IOException e) {
            Verity.fail("scratch folder for the file checks", e);
            return;
        }
        try {
            Verity.test("config.json: saved, unreadable and missing", () -> io(() -> FileChecks.config(scratch)));
            Verity.test("the launcher link stays with launcherIpc", () -> io(() -> FileChecks.launcherLinkKept(scratch)));
        } finally {
            try {
                PathUtil.deleteRecursively(scratch);
            } catch (IOException e) {
                Verity.log("could not delete " + scratch + ": " + e);
            }
        }
    }

    private interface IoCheck {
        void run() throws IOException;
    }

    private static void io(IoCheck check) {
        try {
            check.run();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The patch gave up before redirecting anything: nothing else can pass. */
    public static void notStarted(String reason) {
        if (!Verity.isActive()) return;
        Verity.fail("dawn patch initialized", reason);
        Coverage.dump(); // Verity stops the game once it's told
        Verity.finish();
    }

    private static void waitForDawn(String apiUrl, boolean pin) {
        long timeout = Long.getLong(TIMEOUT, DEFAULT_TIMEOUT_SEC);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout);
        try {
            while (catalogSize() == 0) {
                if (System.nanoTime() > deadline) {
                    Verity.fail("catalog unlocked through the proxy",
                            "dawn fetched no catalog through the proxy within " + timeout + " s");
                    return;
                }
                Thread.sleep(1000);
            }
            Verity.pass("catalog unlocked through the proxy: " + catalogSize() + " cosmetic(s)");

            if (!pin) {
                Verity.log("loadout pinning is off (prometheus.dawn.pin=false), not checking the pinner");
            } else if (!waitForPinner(timeout, deadline)) {
                return;
            }

            String user = System.getProperty(DAWN_USER);
            if (user != null && !user.trim().isEmpty()) {
                new SignedInChecks(apiUrl, user, pin, deadline).run();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Verity.fail("dawn checks", e);
        } catch (Throwable t) {
            Verity.fail("dawn checks", t);
        } finally {
            Coverage.dump(); // Verity stops the game once it's told
            Verity.finish();
        }
    }

    /** Whether the pinner got installed; fails the check and returns false if not. */
    private static boolean waitForPinner(long timeout, long deadline) throws InterruptedException {
        while (!CosmeticPinner.isInstalled()) {
            String failure = CosmeticPinner.failure();
            if (failure != null) {
                Verity.fail("pinner installed in Feather's cosmetics handler", failure);
                return false;
            }
            if (System.nanoTime() > deadline) {
                Verity.fail("pinner installed in Feather's cosmetics handler",
                        "not installed within " + timeout + " s");
                return false;
            }
            Thread.sleep(500);
        }
        Verity.pass("pinner installed in Feather's cosmetics handler");
        Verity.test("a pinned entry survives Dawn's put, remove and clear", PinCheck::run);
        return true;
    }

    private static int catalogSize() {
        return GetAvailableCosmetics.cosmetics().size();
    }
}

package dev.cootshk.prometheus.dawn.patch;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import dev.cootshk.prometheus.dawn.DawnFolder;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes the local player's spoofed loadout render in game.
 * <br>
 * Rewriting HTTP is enough for the wardrobe, which is a web UI talking to
 * {@code DAWN_API_URL}. It is not enough for the renderer, which reads a
 * {@code Map<UUID, List<Cosmetic>>} owned by Dawn's cosmetics handler: seeded
 * once from REST, then overwritten by the {@code players.tracked} channel on
 * {@code wss://api.dawn.gg/v2/ws}. That socket is hardcoded, carries no proxy
 * hook, and reports the real backend's view -- nothing equipped. So the local
 * entry is held open in the client's own state instead.
 */
public final class CosmeticPinner {
    private static final Logger logger = LoggerFactory.getLogger(CosmeticPinner.class);
    private CosmeticPinner() {}

    private static Path cache() {
        return DawnFolder.resolve("mappings.json");
    }
    private static final CountDownLatch READY = new CountDownLatch(1);
    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private static volatile List<String> desired = List.of();
    private static volatile Object handler;
    private static volatile Method localUuid, resolveSlugs;
    private static volatile PinnedMap equipped;
    /** How many cosmetics are currently pinned, so a retry only logs on a change. */
    private static volatile int applied = -1;

    /** Begin watching for Dawn to come up. Safe to call before the client exists. */
    public static void start() {
        if (!STARTED.compareAndSet(false, true)) return;
        Thread thread = new Thread(CosmeticPinner::run, "dawn-cosmetic-pin");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Dawn has fetched its cosmetics catalogue, which is the handler's own first
     * request -- so it exists and its injector is wired. Pushed from the
     * catalogue rule rather than polled, to avoid initialising any Dawn class
     * ahead of Dawn's own schedule.
     */
    public static void featherReady() {
        READY.countDown();
    }

    /** The slugs the proxy is reporting as equipped. */
    public static void setEquipped(Collection<String> slugs) {
        desired = List.copyOf(slugs);
        apply();
    }

    private static void run() {
        try {
            if (!READY.await(5, TimeUnit.MINUTES)) {
                logger.atWarn().log("Catalogue was not fetched?");
                return;
            }
            ClassLoader loader = CosmeticPinner.class.getClassLoader();
            Path jar = featherJar();
            FeatherMapping mapping = FeatherMapping.loadOrResolve(jar, cache(), loader);
            logger.atInfo().log("resolved " + mapping + " from " + jar.getFileName());

            Object found = mapping.findHandler(loader);
            if (found == null) {
                logger.atError().log("Dawn's cosmetics handler is not built?");
                return;
            }

            Field field = mapping.field(loader);
            equipped = new PinnedMap((Map<?, ?>) field.get(found));
            field.set(found, equipped);     // a non-static final field is writable once setAccessible succeeds
            localUuid = mapping.uuidMethod(loader);
            resolveSlugs = mapping.slugMethod(loader);
            handler = found;                // published last: apply() only runs against a complete install

            // The proxy taps the catalogue response before Dawn has parsed it, so the slug
            // table may still be filling. Retry briefly rather than pin an empty loadout.
            for (int attempt = 0; attempt < 40 && !apply(); attempt++) Thread.sleep(250);
        } catch (Throwable t) {
            logger.atError().log("unable to pin loadout, cosmetics will not appear in-game: {}", t);
        }
    }

    /** Pins whatever resolves; false while Dawn's catalogue has yet to catch up. */
    private static synchronized boolean apply() {
        if (handler == null) return false; // not installed yet; run() applies once it is
        try {
            Object uuid = localUuid.invoke(null);
            if (uuid == null) return false; // no session yet; the next change re-applies
            List<?> cosmetics = desired.isEmpty()
                    ? List.of() : (List<?>) resolveSlugs.invoke(handler, desired, "Prometheus pin");
            equipped.pin(uuid, cosmetics.isEmpty() ? null : cosmetics);
            if (cosmetics.size() != applied) {
                applied = cosmetics.size();
                logger.atInfo().log("pinned " + cosmetics.size() + " of " + desired.size() + " cosmetic(s) on " + uuid);
            }
            return cosmetics.size() == desired.size();
        } catch (Throwable t) {
            logger.atInfo().log("could not apply the loadout: " + t);
            return true;                    // broken rather than pending; stop retrying
        }
    }

    /** The Feather jar Dawn-Loader injected: whichever one declares Dawn's Fabric entrypoint. */
    private static @NotNull Path featherJar() throws IOException {
        Path modDir = FabricLoader.getInstance().getGameDir().resolve("dawn-loader").resolve("mod");
        try (Stream<Path> walked = Files.isDirectory(modDir) ? Files.walk(modDir) : Stream.empty()) {
            Stream<Path> loaded = FabricLoader.getInstance().getAllMods().stream().flatMap(mod -> paths(mod).stream());
            return Stream.concat(loaded, walked)
                    .filter(CosmeticPinner::declaresEntrypoint)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("no Feather jar found"));
        }
    }

    private static List<Path> paths(ModContainer mod) {
        try {
            return mod.getOrigin().getPaths();
        } catch (Throwable ignored) {
            return List.of(); // nested and in-memory origins have no path
        }
    }

    // FeatherMod.class can be in multiple packages (gg.dawn, net.digitalingot, etc)
    private static boolean declaresEntrypoint(@NotNull Path path) {
        if (!path.toString().endsWith(".jar")) return false;
        try (ZipFile zip = new ZipFile(path.toFile())) {
            return zip.stream().anyMatch(entry -> entry.getName().endsWith("/FeatherMod.class"));
        } catch (Throwable ignored) {
            return false;
        }
    }
}

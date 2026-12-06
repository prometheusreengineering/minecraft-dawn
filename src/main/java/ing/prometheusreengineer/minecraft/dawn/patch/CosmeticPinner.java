package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.minecraft.dawn.DawnFolder;
import ing.prometheusreengineer.minecraft.log.Log;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jetbrains.annotations.NotNull;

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
    private static final Log log = Log.get("dawn", "pinner");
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
    /** Fires Dawn's loadout-changed event, so the wardrobe shows the pinned loadout; null if it wasn't found. */
    private static volatile Runnable changed;
    /** How many cosmetics are currently pinned, so a retry only logs on a change. */
    private static volatile int applied = -1;
    /** Why the pinner gave up, once it has; null while it's waiting or installed. */
    private static volatile String failure;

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

    /** Whether the pinner holds Dawn's cosmetics map: Feather's names resolved and its handler was found. */
    public static boolean isInstalled() {
        return handler != null;
    }

    /** Whether a pinned loadout fires Dawn's loadout-changed event, so the wardrobe shows it at once. */
    public static boolean refreshesWardrobe() {
        return changed != null;
    }

    /** How many cosmetics are pinned on the local player now: 0 until the first loadout resolves. */
    public static int pinned() {
        return Math.max(applied, 0);
    }

    /** Why the pinner gave up, or null while it's waiting or once it's installed. */
    public static String failure() {
        return failure;
    }

    /** The slugs the proxy is reporting as equipped. */
    public static void setEquipped(Collection<String> slugs) {
        desired = List.copyOf(slugs);
        apply();
    }

    private static void run() {
        try {
            if (!READY.await(5, TimeUnit.MINUTES)) {
                failure = "the catalog was not fetched within 5 minutes";
                log.warn("loadout: not pinned, %s", failure);
                return;
            }
            ClassLoader loader = CosmeticPinner.class.getClassLoader();
            Path jar = featherJar();
            FeatherMapping mapping = FeatherMapping.loadOrResolve(jar, cache(), loader);
            log.info("feather mapping: %s, from %s", mapping, jar.getFileName());

            Object found = mapping.findHandler(loader);
            if (found == null) {
                failure = "dawn's cosmetics handler is not built";
                log.error("loadout: not pinned, %s", failure);
                return;
            }

            Field field = mapping.field(loader);
            equipped = new PinnedMap((Map<?, ?>) field.get(found));
            field.set(found, equipped);     // a non-static final field is writable once setAccessible succeeds
            localUuid = mapping.uuidMethod(loader);
            resolveSlugs = mapping.slugMethod(loader);
            changed = FeatherMapping.changeNotifier(found);
            if (changed == null) log.warn("loadout: the wardrobe won't refresh when it changes until the next tab");
            handler = found;                // published last: apply() only runs against a complete install

            // The proxy taps the catalogue response before Dawn has parsed it, so the slug
            // table may still be filling. Retry briefly rather than pin an empty loadout.
            for (int attempt = 0; attempt < 40 && !apply(); attempt++) Thread.sleep(250);
        } catch (Throwable t) {
            failure = t.toString();
            log.error("loadout: not pinned, cosmetics won't show in game", t);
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
            // what Dawn does after it changes a loadout itself: the wardrobe rebuilds its equipped state and preview
            Runnable notify = changed;
            if (notify != null) notify.run();
            if (cosmetics.size() != applied) {
                applied = cosmetics.size();
                log.info("loadout: pinned %d of %d cosmetic(s) on %s", cosmetics.size(), desired.size(), uuid);
            }
            return cosmetics.size() == desired.size();
        } catch (Throwable t) {
            log.warn("loadout: could not apply: %s", t.toString());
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

package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.minecraft.dawn.DawnFolder;
import ing.prometheusreengineer.minecraft.log.Log;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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

    private static volatile List<String> desired = Collections.emptyList();
    private static volatile Object handler;
    private static volatile Method localUuid, resolveSlugs;
    private static volatile PinnedMap equipped;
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
        desired = Collections.unmodifiableList(new ArrayList<>(slugs));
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
            Path jar = featherJar(loader);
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
            handler = found;                // published last: apply() only runs against a complete install

            // The proxy taps the catalogue response before Dawn has parsed it, so the slug
            // table may still be filling. Retry briefly rather than pin an empty loadout.
            for (int attempt = 0; attempt < 40 && !apply(); attempt++) Thread.sleep(250);
        } catch (Throwable t) {
            failure = t.toString();
            log.error("loadout: not pinned, cosmetics won't show in game", t);
        }
    }

    /** The map installed in Dawn's handler, or null until it is. */
    static @Nullable PinnedMap map() {
        return equipped;
    }

    /** Pins whatever resolves; false while Dawn's catalogue has yet to catch up. */
    static synchronized boolean apply() {
        if (handler == null) return false; // not installed yet; run() applies once it is
        try {
            Object uuid = localUuid.invoke(null);
            if (uuid == null) return false; // no session yet; the next change re-applies
            List<?> cosmetics = desired.isEmpty()
                    ? Collections.emptyList() : (List<?>) resolveSlugs.invoke(handler, desired, "Prometheus pin");
            equipped.pin(uuid, cosmetics.isEmpty() ? null : cosmetics);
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

    /**
     * The jar of Dawn's client: whichever one holds {@code FeatherMod}, its entry class. Asked of the class loader that
     * loads Dawn, as a resource, so no Dawn class is loaded early, and it works on every platform: Fabric's mod jars,
     * LaunchWrapper's and ModLauncher's class path alike.
     */
    static @NotNull Path featherJar(ClassLoader loader) throws IOException {
        for (String entry : FEATHER_MOD) {
            Path jar = jarOf(loader.getResource(entry));
            if (jar != null) return jar;
        }
        // a client whose FeatherMod lives in another package: the jars Dawn Loader put on the class path
        for (String path : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
            Path jar = Paths.get(path);
            if (declaresEntrypoint(jar)) return jar;
        }
        Path modDir = Paths.get("dawn-loader", "mod");
        try (Stream<Path> walked = Files.isDirectory(modDir) ? Files.walk(modDir) : Stream.<Path>empty()) {
            return walked.filter(CosmeticPinner::declaresEntrypoint).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no Feather jar found"));
        }
    }

    /** Where FeatherMod has been, across Dawn's builds. */
    private static final String[] FEATHER_MOD = {
            "net/digitalingot/feather/FeatherMod.class", "gg/dawn/feather/FeatherMod.class"};

    /**
     * The jar a resource URL points into: a {@code jar:} URL, or ModLauncher's {@code union:} one
     * ({@code union:/path/feather.jar%23207!/net/...}). Null for anything else.
     */
    static @Nullable Path jarOf(@Nullable URL resource) {
        if (resource == null) return null;
        if ("union".equals(resource.getProtocol())) return unionJar(resource.getPath());
        if (!"jar".equals(resource.getProtocol())) return null;
        try {
            URL jar = ((JarURLConnection) resource.openConnection()).getJarFileURL();
            return "file".equals(jar.getProtocol()) ? Paths.get(jar.toURI()) : null;
        } catch (IOException | URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** The file of a {@code union:} URL's path: before {@code !/}, without ModLauncher's {@code %23<n>}. */
    static @Nullable Path unionJar(@Nullable String path) {
        if (path == null) return null;
        int inside = path.indexOf("!/");
        if (inside < 0) return null;
        String file = path.substring(0, inside);
        int index = file.lastIndexOf("%23");
        if (index >= 0 && file.substring(index + 3).matches("[0-9]+")) file = file.substring(0, index);
        Path jar;
        try {
            jar = Paths.get(new URI("file://" + (file.startsWith("/") ? "" : "/") + file));
        } catch (URISyntaxException | RuntimeException e) {
            // not percent-encoded: the path as it is (on Windows without the slash before the drive)
            try {
                jar = Paths.get(file.matches("/[A-Za-z]:.*") ? file.substring(1) : file);
            } catch (RuntimeException invalid) {
                return null;
            }
        }
        return Files.isRegularFile(jar) ? jar : null;
    }

    // FeatherMod.class can be in several feather packages (gg.dawn.feather, net.digitalingot.feather, ...); Dawn's
    // libraries have other classes named FeatherMod (messaging's gg.dawn.serverapi.messaging.domain.FeatherMod)
    private static boolean declaresEntrypoint(@NotNull Path path) {
        if (!path.toString().endsWith(".jar") || !Files.isRegularFile(path)) return false;
        try (ZipFile zip = new ZipFile(path.toFile())) {
            return zip.stream().anyMatch(entry -> entry.getName().endsWith("/feather/FeatherMod.class"));
        } catch (Throwable ignored) {
            return false;
        }
    }
}

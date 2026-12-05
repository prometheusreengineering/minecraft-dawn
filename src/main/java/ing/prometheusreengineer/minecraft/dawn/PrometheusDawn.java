package ing.prometheusreengineer.minecraft.dawn;

import ing.prometheusreengineer.jsonproxy.Captures;
import ing.prometheusreengineer.jsonproxy.Config;
import ing.prometheusreengineer.jsonproxy.ProxyServer;
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner;
import ing.prometheusreengineer.minecraft.dawn.rules.PrometheusDawnRules;
import ing.prometheusreengineer.minecraft.dawn.verity.VerityChecks;
import ing.prometheusreengineer.minecraft.log.Log;
import ing.prometheusreengineer.minecraft.patch.PatchContext;
import ing.prometheusreengineer.minecraft.patch.PrometheusPatch;
import ing.prometheusreengineer.minecraft.util.io.PathUtil;
import ing.prometheusreengineer.minecraft.util.os.Env;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The patch's entry point, called by the Prometheus loader's core (declared in {@code META-INF/services}). On Fabric
 * the core runs from stage 0's language adapter, before any mod's entrypoint, which is as early as Dawn's own language
 * adapter used to run: Feather must find {@code DAWN_API_URL} pointing at the embedded proxy when it first reads it.
 */
public final class PrometheusDawn implements PrometheusPatch {
    private static final Log log = Log.get("dawn");
    private static final Log proxyLog = Log.get("dawn", "proxy");

    @Override
    public void init(PatchContext context) {
        DawnFolder.set(context.folder());
        migrate(Paths.get("prometheus", "dawn").toAbsolutePath(), context.folder());

        PrometheusDawnConfig config = PrometheusDawnConfig.ConfigFactory.load();
        if (!config.enabled()) {
            log.info("patch: disabled by prometheus.dawn.enabled=false");
            VerityChecks.notStarted("disabled by prometheus.dawn.enabled=false");
            return;
        }
        if (!startEmbedded(config)) {
            log.warn("patch: not redirecting, feather talks to dawn's servers");
            VerityChecks.notStarted("the proxy did not start");
            return;
        }

        try {
            Env.setenv("DAWN_API_URL", config.url());
            log.info("DAWN_API_URL: set to %s", config.url());
        } catch (Exception e) {
            log.error("DAWN_API_URL: could not set, feather talks to dawn's servers", e);
            VerityChecks.notStarted("could not set DAWN_API_URL: " + e);
            return;
        }

        if (config.pin()) {
            CosmeticPinner.start();
        }
        log.info("patch: initialized on %s, core %s, loadout pinning %s", context.platform(), context.coreVersion(),
                config.pin() ? "on" : "off");
        VerityChecks.start(config.url(), config.pin());
    }

    private static boolean startEmbedded(PrometheusDawnConfig config) {
        Captures.writeToDisk(true);
        Captures.directory(DawnFolder.resolve("captures"));

        try {
            ProxyServer proxy = new ProxyServer(new Config()
                .label("prometheus_dawn")
                .port(config.port())
                .upstream(config.upstream())
                .routePrefix(config.prefix())
                .verbose(config.verbose())
                .rules(PrometheusDawnRules.getRules()));
            proxy.start();
            Runtime.getRuntime().addShutdownHook(new Thread(proxy::stop, "prometheus-dawn-proxy-shutdown"));
            proxyLog.info("proxy: listening on port %s, upstream %s", proxy.port(), config.upstream());
            return true;
        } catch (Throwable t) {
            proxyLog.error("proxy: could not start", t);
            return false;
        }
    }

    /**
     * Dawn's files used to live in the instance's working directory; they move to the prometheus folder once, without
     * overwriting anything there, and the old folder is renamed to {@code dawn.migrated}.
     */
    static void migrate(Path old, Path folder) {
        if (!Files.isDirectory(old) || old.equals(folder.toAbsolutePath())) return;
        try {
            PathUtil.copyMissingRecursively(old, folder);
            Files.move(old, old.resolveSibling("dawn.migrated"));
            log.info("old folder: moved %s to %s", old, folder);
        } catch (Exception e) {
            log.warn("old folder: could not move %s to %s: %s", old, folder, e.toString());
        }
    }
}

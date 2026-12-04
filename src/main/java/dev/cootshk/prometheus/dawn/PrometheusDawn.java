package dev.cootshk.prometheus.dawn;

import dev.cootshk.prometheus.dawn.patch.CosmeticPinner;
import dev.cootshk.prometheus.dawn.rules.PrometheusDawnRules;
import ing.prometheusreengineer.jsonproxy.Captures;
import ing.prometheusreengineer.jsonproxy.Config;
import ing.prometheusreengineer.jsonproxy.ProxyServer;
import ing.prometheusreengineer.minecraft.patch.PatchContext;
import ing.prometheusreengineer.minecraft.patch.PrometheusPatch;
import ing.prometheusreengineer.minecraft.util.io.PathUtil;
import ing.prometheusreengineer.minecraft.util.os.Env;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The patch's entry point, called by the Prometheus loader's core (declared in {@code META-INF/services}). On Fabric
 * the core runs from stage 0's language adapter, before any mod's entrypoint, which is as early as Dawn's own language
 * adapter used to run: Feather must find {@code DAWN_API_URL} pointing at the embedded proxy when it first reads it.
 */
public final class PrometheusDawn implements PrometheusPatch {
    private static final Logger logger = LoggerFactory.getLogger(PrometheusDawn.class);

    @Override
    public void init(PatchContext context) {
        DawnFolder.set(context.folder());
        migrate(Paths.get("prometheus", "dawn").toAbsolutePath(), context.folder());

        PrometheusDawnConfig config = PrometheusDawnConfig.ConfigFactory.load();
        if (!config.enabled()) {
            logger.atInfo().log("disabled (prometheus.dawn.enabled=false)");
            return;
        }
        if (!startEmbedded(config)) {
            logger.atWarn().log("not redirecting requests!");
            return;
        }

        try {
            Env.setenv("DAWN_API_URL", config.url());
            logger.atDebug().log("DAWN_API_URL={}", config.url());
        } catch (Exception e) {
            logger.atError().log("env patch failed: {}", e);
            return;
        }

        if (config.pin()) {
            CosmeticPinner.start();
        }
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
            logger.atInfo().log("embedded proxy listening on port {}", proxy.port());
            return true;
        } catch (Throwable t) {
            logger.atError().log("[dawn-proxy] embedded proxy failed to start: {}", t);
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
            logger.atInfo().log("moved {} to {}", old, folder);
        } catch (Exception e) {
            logger.atWarn().log("could not move {} to {}: {}", old, folder, e);
        }
    }
}

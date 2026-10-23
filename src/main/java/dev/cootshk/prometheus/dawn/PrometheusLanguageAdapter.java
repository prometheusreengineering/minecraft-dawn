package dev.cootshk.prometheus.dawn;

import java.nio.file.Path;

import dev.cootshk.jsonproxy.Captures;
import dev.cootshk.jsonproxy.Config;
import dev.cootshk.jsonproxy.Env;
import dev.cootshk.jsonproxy.ProxyServer;
import dev.cootshk.prometheus.dawn.patch.CosmeticPinner;
import dev.cootshk.prometheus.dawn.rules.PrometheusDawnRules;
import static dev.cootshk.prometheus.dawn.PrometheusDawnConfig.ConfigFactory;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PrometheusLanguageAdapter implements LanguageAdapter {
    private static final Logger logger = LoggerFactory.getLogger(PrometheusLanguageAdapter.class);
    private static final PrometheusDawnConfig config = ConfigFactory.load();
    static {
        logger.atInfo().log("Loading as early as possible!");
        onLanguageAdapterLaunch();
    }

    private static void onLanguageAdapterLaunch() {
        if (config.enabled() && !startEmbedded()) {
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

    private static boolean startEmbedded() {
        Captures.writeToDisk(true);
        Captures.directory(Path.of("prometheus/dawn/captures"));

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

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        throw new LanguageAdapterException("prometheus_dawn called as a language adapter!");
    }
}

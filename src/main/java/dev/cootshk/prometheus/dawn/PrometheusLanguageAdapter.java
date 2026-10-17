package dev.cootshk.prometheus.dawn;

import java.nio.file.Path;

import dev.cootshk.jsonproxy.Captures;
import dev.cootshk.jsonproxy.Config;
import dev.cootshk.jsonproxy.Env;
import dev.cootshk.jsonproxy.ProxyServer;
import dev.cootshk.prometheus.dawn.rules.PrometheusDawnRules;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;

public final class PrometheusLanguageAdapter implements LanguageAdapter {
    static {
        System.out.println("[prometheus_dawn] starting");
        onLanguageAdapterLaunch();
    }

    private static void onLanguageAdapterLaunch() {
        DawnConfig config = DawnConfig.load();
        System.out.println("[dawn-proxy] config: " + config);

        // Start listening before repointing Dawn at us. The other order leaves
        // DAWN_API_URL aimed at a dead port whenever startup fails, and every
        // Dawn API call then dies with "Connection refused".
        if (config.embedded && !startEmbedded(config)) {
            System.out.println("[dawn-proxy] not redirecting; Dawn will talk to the real API");
            return;
        }

        try {
            Env.setenv(DawnConfig.ENV_VAR, config.url);
            System.out.println("[dawn-proxy] " + DawnConfig.ENV_VAR + "=" + config.url);
        } catch (Exception e) {
            System.out.println("[dawn-proxy] env patch failed; Dawn will talk to the real API: " + e);
        }
    }

    /**
     * Run the proxy inside the game JVM instead of a second process.
     *
     * @return true if it is listening
     */
    private static boolean startEmbedded(DawnConfig config) {
        Captures.writeToDisk(true);
        Captures.directory(Path.of("prometheus/dawn/captures"));

        try {
            ProxyServer proxy = new ProxyServer(new Config()
                    .label("prometheus_dawn")
                    .port(config.port)
                    .upstream(config.upstream)
                    .routePrefix(config.prefix)
                    .verbose(config.verbose)
                    .rules(PrometheusDawnRules.getRules()));
            proxy.start();
            Runtime.getRuntime().addShutdownHook(new Thread(proxy::stop, "dawn-proxy-shutdown"));
            System.out.println("[dawn-proxy] embedded proxy listening on port " + proxy.port());
            return true;
        } catch (Throwable t) {
            System.out.println("[dawn-proxy] embedded proxy failed to start: " + t);
            return false;
        }
    }

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        throw new LanguageAdapterException("prometheus_dawn called as a language adapter!");
    }
}

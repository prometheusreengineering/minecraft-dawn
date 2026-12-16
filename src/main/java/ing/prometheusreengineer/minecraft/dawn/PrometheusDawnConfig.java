package ing.prometheusreengineer.minecraft.dawn;

import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.minecraft.log.Log;
import ing.prometheusreengineer.minecraft.util.Settings;
import ing.prometheusreengineer.minecraft.util.io.AtomicFiles;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code <prometheus folder>/dawn/config.json}, written with the defaults on first start. Any setting can be overridden
 * with {@code -Dprometheus.dawn.<name>=value} or {@code PROMETHEUS_DAWN_<NAME>=value}; {@code enabled} only that way.
 */
public final class PrometheusDawnConfig {
    private static final Log log = Log.get("dawn");

    private final int port;
    private final @Nullable String url;
    private final String upstream;
    private final String prefix;
    private final boolean verbose;
    private final boolean pin;
    private final boolean launcherIpc;

    private PrometheusDawnConfig(int port, @Nullable String url, String upstream, String prefix, boolean verbose,
                                 boolean pin, boolean launcherIpc) {
        this.port = port;
        this.url = url;
        this.upstream = upstream;
        this.prefix = prefix;
        this.verbose = verbose;
        this.pin = pin;
        this.launcherIpc = launcherIpc;
    }

    private static PrometheusDawnConfig defaults() {
        return new PrometheusDawnConfig(8099, null, "https://api.dawn.gg", "/v2", false, true, false);
    }

    public int port() {
        return property("port", port);
    }

    /** The URL Feather is pointed at: the configured one, else the proxy on {@code port}, where it really listens. */
    public String url(int port) {
        String configured = property("url", url);
        return configured != null ? configured : "http://localhost:" + port + prefix();
    }

    public String upstream() {
        return property("upstream", upstream);
    }

    public String prefix() {
        return property("prefix", prefix);
    }

    public boolean verbose() {
        return property("verbose", verbose);
    }

    public boolean pin() {
        return property("pin", pin);
    }

    /**
     * Keep the game's link to Dawn's launcher. Off by default: with it, the game hands the wardrobe to the launcher,
     * whose wardrobe talks to Dawn's servers, not the proxy.
     */
    public boolean launcherIpc() {
        return property("launcherIpc", launcherIpc);
    }

    /** Not saved: only a property or environment variable turns the patch off. */
    public boolean enabled() {
        return property("enabled", true);
    }

    private Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("port", (long) port);
        json.put("url", url);
        json.put("upstream", upstream);
        json.put("prefix", prefix);
        json.put("verbose", verbose);
        json.put("pin", pin);
        json.put("launcherIpc", launcherIpc);
        return json;
    }

    void save(Path file) throws IOException {
        AtomicFiles.writeString(file, Json.pretty(toJson()));
    }

    @Override
    public String toString() {
        return "PrometheusDawnConfig" + Json.write(toJson());
    }

    private static Path file() {
        return DawnFolder.resolve("config.json");
    }

    /** The saved config; the defaults, saved, when there is none; the defaults when it can't be read. */
    public static PrometheusDawnConfig load() {
        return load(file());
    }

    static PrometheusDawnConfig load(Path file) {
        if (!Files.isRegularFile(file)) {
            PrometheusDawnConfig config = defaults();
            try {
                config.save(file);
            } catch (IOException e) {
                log.warn("config.json: could not write the defaults: %s", e.toString());
            }
            return config;
        }
        Object json;
        try {
            json = Json.parse(Files.readAllBytes(file));
        } catch (IOException | RuntimeException e) {
            log.warn("config.json: unreadable, using the defaults: %s", e.toString());
            return defaults();
        }
        PrometheusDawnConfig d = defaults();
        Map<String, Object> m = Json.object(json);
        return new PrometheusDawnConfig(
                m.get("port") instanceof Number ? ((Number) m.get("port")).intValue() : d.port,
                m.get("url") instanceof String ? (String) m.get("url") : null,
                m.get("upstream") instanceof String ? (String) m.get("upstream") : d.upstream,
                m.get("prefix") instanceof String ? (String) m.get("prefix") : d.prefix,
                m.get("verbose") instanceof Boolean ? (Boolean) m.get("verbose") : d.verbose,
                m.get("pin") instanceof Boolean ? (Boolean) m.get("pin") : d.pin,
                m.get("launcherIpc") instanceof Boolean ? (Boolean) m.get("launcherIpc") : d.launcherIpc);
    }

    /** {@code -Dprometheus.dawn.<name>}, else {@code PROMETHEUS_DAWN_<NAME>}, else the saved value. */
    private static int property(String name, int stored) {
        return Settings.getInt("dawn." + name, stored);
    }

    private static boolean property(String name, boolean stored) {
        return Settings.getBoolean("dawn." + name, stored);
    }

    private static @Nullable String property(String name, @Nullable String stored) {
        return Settings.get("dawn." + name, stored);
    }
}

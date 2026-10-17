package dev.cootshk.prometheus.dawn;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
// TODO: remove this file

/**
 * Settings for both halves, read from &lt;game-dir&gt;/dawn-proxy.properties with
 * -Ddawn.proxy.* overrides. A file is used because the entire point of the
 * bootstrap is that no JVM arguments are available in the game.
 *
 *   url=http://127.0.0.1:8099/v2     what DAWN_API_URL is set to
 *   port=8099                        where the proxy listens
 *   upstream=https://api.dawn.gg     where it forwards
 *   prefix=/v2                       stripped from the path before rules match
 *   embedded=true                    run the proxy inside the game JVM
 *   verbose=false
 */
public final class DawnConfig {
    public static final String ENV_VAR = "DAWN_API_URL";

    public final String url;
    public final int port;
    public final String upstream;
    public final String prefix;
    public final boolean embedded;
    public final boolean verbose;

    private DawnConfig(Properties p) {
        this.port = Integer.parseInt(get(p, "port", "8099"));
        this.prefix = get(p, "prefix", "/v2");
        // The proxy forwards `upstream + the path it was given` and `upstream` is
        // the bare host, so the version prefix has to arrive on the request --
        // which means it has to be part of what Dawn is pointed at.
        this.url = get(p, "url", "http://127.0.0.1:" + port + prefix);
        this.upstream = get(p, "upstream", "https://api.dawn.gg");
        // Defaults to on: the adapter repoints DAWN_API_URL at loopback
        // unconditionally, so something has to be listening there.
        this.embedded = Boolean.parseBoolean(get(p, "embedded", "true"));
        this.verbose = Boolean.parseBoolean(get(p, "verbose", "false"));
    }

    public static DawnConfig load() {
        Properties p = new Properties();
        Path file = Path.of("dawn-proxy.properties");
        if (Files.isRegularFile(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            } catch (IOException e) {
                System.out.println("[dawn-proxy] could not read " + file.toAbsolutePath() + ": " + e);
            }
        }
        return new DawnConfig(p);
    }

    private static String get(Properties p, String key, String fallback) {
        String prop = System.getProperty("dawn.proxy." + key);
        if (prop != null && !prop.isBlank()) return prop.trim();
        return p.getProperty(key, fallback).trim();
    }

    @Override
    public String toString() {
        return "url=" + url + " port=" + port + " upstream=" + upstream
                + " prefix=" + prefix + " embedded=" + embedded + " verbose=" + verbose;
    }
}

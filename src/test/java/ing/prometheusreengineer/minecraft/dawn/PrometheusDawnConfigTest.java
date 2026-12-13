package ing.prometheusreengineer.minecraft.dawn;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PrometheusDawnConfigTest {
    private Path file;

    @BeforeEach
    void noConfig() throws IOException {
        file = TestFolder.dawn().resolve("config.json");
        TestFolder.delete(file);
    }

    @AfterEach
    void noOverrides() throws IOException {
        for (String name : new String[] {"port", "url", "upstream", "prefix", "verbose", "pin", "launcherIpc", "enabled"}) {
            System.clearProperty("prometheus.dawn." + name);
        }
        TestFolder.delete(file);
    }

    private void write(String json) throws IOException {
        Files.write(file, json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void theFirstStartWritesTheDefaults() throws IOException {
        PrometheusDawnConfig config = PrometheusDawnConfig.load();

        assertEquals(8099, config.port());
        assertEquals("http://localhost:8099/v2", config.url(8099));
        assertEquals("https://api.dawn.gg", config.upstream());
        assertEquals("/v2", config.prefix());
        assertFalse(config.verbose());
        assertTrue(config.pin());
        assertFalse(config.launcherIpc());
        assertTrue(config.enabled());
        String saved = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(saved.contains("\"port\": 8099"), saved);
        assertTrue(config.toString().startsWith("PrometheusDawnConfig{"), config.toString());
    }

    @Test
    void theSavedValuesAreUsed() throws IOException {
        write("{\"port\": 9000, \"url\": \"http://example.test/api\", \"upstream\": \"http://up.test\", \"prefix\": \"/v3\","
                + " \"verbose\": true, \"pin\": false, \"launcherIpc\": true}");
        PrometheusDawnConfig config = PrometheusDawnConfig.load();

        assertEquals(9000, config.port());
        assertEquals("http://example.test/api", config.url(9000), "a configured URL wins over the proxy's");
        assertEquals("http://up.test", config.upstream());
        assertEquals("/v3", config.prefix());
        assertTrue(config.verbose());
        assertFalse(config.pin());
        assertTrue(config.launcherIpc());
    }

    @Test
    void wrongTypesFallBackToTheDefaults() throws IOException {
        write("{\"port\": \"9000\", \"url\": 1, \"pin\": \"no\"}");
        PrometheusDawnConfig config = PrometheusDawnConfig.load();

        assertEquals(8099, config.port());
        assertEquals("http://localhost:1234/v2", config.url(1234));
        assertTrue(config.pin());
    }

    @Test
    void anUnreadableFileGivesTheDefaultsAndIsKept() throws IOException {
        write("{not json");
        PrometheusDawnConfig config = PrometheusDawnConfig.load();

        assertEquals(8099, config.port());
        assertEquals("{not json", new String(Files.readAllBytes(file), StandardCharsets.UTF_8), "not overwritten");
    }

    @Test
    void systemPropertiesOverrideTheFile() throws IOException {
        write("{\"port\": 9000, \"pin\": true}");
        System.setProperty("prometheus.dawn.port", "9100");
        System.setProperty("prometheus.dawn.pin", "false");
        System.setProperty("prometheus.dawn.url", "http://override.test");
        System.setProperty("prometheus.dawn.enabled", "false");
        PrometheusDawnConfig config = PrometheusDawnConfig.load();

        assertEquals(9100, config.port());
        assertFalse(config.pin());
        assertEquals("http://override.test", config.url(9100));
        assertFalse(config.enabled());
    }
}

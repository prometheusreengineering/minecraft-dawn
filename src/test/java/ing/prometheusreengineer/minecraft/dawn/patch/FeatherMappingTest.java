package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Bootstrap;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Game;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.Handler;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.InstanceInjector;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.OtherHandler;
import ing.prometheusreengineer.minecraft.dawn.patch.fixture.com.google.inject.Injector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FeatherMappingTest {
    private static final ClassLoader LOADER = FeatherMappingTest.class.getClassLoader();

    @TempDir
    Path dir;

    private Path client() throws IOException {
        return FixtureJar.write(dir.resolve("feather.jar"), FixtureJar.CLIENT);
    }

    @Test
    void theHandlerIsFoundByItsShape() throws Exception {
        FeatherMapping mapping = FeatherMapping.resolve(client(), LOADER);

        assertEquals(Handler.class.getName() + "{equipped: Map<UUID, List<" + Handler.class.getPackage().getName()
                + ".Cosmetic>>, uuid=localPlayer, resolve=resolve}", mapping.toString());
        Field field = mapping.field(LOADER);
        assertEquals("equipped", field.getName());
        Method uuid = mapping.uuidMethod(LOADER);
        Method slugs = mapping.slugMethod(LOADER);
        UUID me = UUID.randomUUID();
        Handler.local = me;
        assertEquals(me, uuid.invoke(null));
        assertEquals("[prom-hat]", slugs.invoke(Game.HANDLER, Arrays.asList("prom-hat", "gone"), "test").toString());
    }

    @Test
    void onlyAnInjectorThatAlreadyHoldsTheHandlerIsAsked() throws Exception {
        FeatherMapping mapping = FeatherMapping.resolve(client(), LOADER);
        assertSame(Game.HANDLER, mapping.findHandler(LOADER));
    }

    @Test
    void noInjectorHoldingTheHandlerMeansItIsNotBuiltYet() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("early.jar"), FixtureJar.without(FixtureJar.CLIENT, Game.class));
        assertNull(FeatherMapping.resolve(jar, LOADER).findHandler(LOADER));
    }

    @Test
    void twoHandlerShapesAreRefusedRatherThanGuessed() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("two.jar"), FixtureJar.with(FixtureJar.CLIENT, OtherHandler.class));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> FeatherMapping.resolve(jar, LOADER));
        assertTrue(e.getMessage().startsWith("expected one cosmetics handler"), e.getMessage());
    }

    @Test
    void aClientWithoutGuiceIsRefused() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("noguice.jar"),
                FixtureJar.without(FixtureJar.CLIENT, Bootstrap.class, Game.class));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> FeatherMapping.resolve(jar, LOADER));
        assertTrue(e.getMessage().startsWith("no Guice Injector accessor"), e.getMessage());
    }

    @Test
    void anInjectorOnlyReachableThroughAnInstanceIsRefused() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("instance.jar"), FixtureJar.with(
                FixtureJar.without(FixtureJar.CLIENT, Bootstrap.class, Game.class), InstanceInjector.class));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> FeatherMapping.resolve(jar, LOADER));
        assertEquals("no static Injector accessor to call", e.getMessage());
    }

    @Test
    void entriesThatAreNotTheClientsAreIgnored() throws Exception {
        Path jar = FixtureJar.write(dir.resolve("extra.jar"), FixtureJar.CLIENT,
                "com/example/Empty.class", "assets/readme.txt");
        assertEquals(Handler.class.getName(), FeatherMapping.resolve(jar, LOADER).toString().split("\\{")[0]);
    }

    // ---- cache

    private Map<String, Object> cached(Path cache) throws IOException {
        return Json.object(Json.parse(new String(Files.readAllBytes(cache), StandardCharsets.UTF_8)));
    }

    @Test
    void theMappingIsCachedForThisJarAndReused() throws Exception {
        Path jar = client();
        Path cache = dir.resolve("mappings.json");
        FeatherMapping first = FeatherMapping.loadOrResolve(jar, cache, LOADER);

        Map<String, Object> saved = cached(cache);
        assertEquals(Handler.class.getName(), saved.get("handlerClass"));
        assertEquals(Injector.class.getName(), saved.get("injectorClass"));
        assertEquals(40, ((String) saved.get("jarSha1")).length());

        // the cache is trusted only while it fits: mark it, and the next load returns it as it is
        saved.put("injectorAccessors", Collections.singletonList(Game.class.getName() + "#injector"));
        Files.write(cache, Json.pretty(saved).getBytes(StandardCharsets.UTF_8));
        FeatherMapping second = FeatherMapping.loadOrResolve(jar, cache, LOADER);
        assertEquals(first.toString(), second.toString());
        assertSame(Game.HANDLER, second.findHandler(LOADER));
        assertEquals(Collections.singletonList(Game.class.getName() + "#injector"), cached(cache).get("injectorAccessors"),
                "not rewritten");
    }

    @Test
    void aCacheForAnotherJarIsRescanned() throws Exception {
        Path jar = client();
        Path cache = dir.resolve("mappings.json");
        FeatherMapping.loadOrResolve(jar, cache, LOADER);
        Map<String, Object> saved = cached(cache);
        saved.put("jarSha1", "0000000000000000000000000000000000000000");
        saved.put("handlerClass", "gone.Handler");
        Files.write(cache, Json.pretty(saved).getBytes(StandardCharsets.UTF_8));

        FeatherMapping.loadOrResolve(jar, cache, LOADER);

        assertEquals(Handler.class.getName(), cached(cache).get("handlerClass"));
    }

    @Test
    void aCacheThatNoLongerFitsTheClientIsRescanned() throws Exception {
        Path jar = client();
        Path cache = dir.resolve("mappings.json");
        FeatherMapping.loadOrResolve(jar, cache, LOADER);
        Map<String, Object> saved = cached(cache);
        saved.put("equippedField", "renamed");
        Files.write(cache, Json.pretty(saved).getBytes(StandardCharsets.UTF_8));

        FeatherMapping.loadOrResolve(jar, cache, LOADER);

        assertEquals("equipped", cached(cache).get("equippedField"));
    }

    @Test
    void aCorruptCacheIsRescanned() throws Exception {
        Path jar = client();
        Path cache = dir.resolve("mappings.json");
        for (String corrupt : new String[] {"{not json", "[]", "{\"jarSha1\": 1}"}) {
            Files.write(cache, corrupt.getBytes(StandardCharsets.UTF_8));
            FeatherMapping.loadOrResolve(jar, cache, LOADER);
            assertEquals(Handler.class.getName(), cached(cache).get("handlerClass"), corrupt);
        }
    }

    @Test
    void aCacheThatCannotBeWrittenStillGivesTheMapping() throws Exception {
        Path cache = Files.createDirectories(dir.resolve("mappings.json").resolve("in-the-way"));
        FeatherMapping mapping = FeatherMapping.loadOrResolve(client(), cache, LOADER);
        assertSame(Game.HANDLER, mapping.findHandler(LOADER));
    }

    @Test
    void theHandlersFieldTakesAPinnedMap() throws Exception {
        FeatherMapping mapping = FeatherMapping.resolve(client(), LOADER);
        Handler handler = new Handler("prom-hat");
        Field field = mapping.field(LOADER);
        PinnedMap pinned = new PinnedMap((Map<?, ?>) field.get(handler));
        field.set(handler, pinned);

        UUID me = UUID.randomUUID();
        List<?> hat = (List<?>) mapping.slugMethod(LOADER).invoke(handler, Collections.singletonList("prom-hat"), "test");
        pinned.pin(me, hat);
        handler.serverSays(me, Collections.emptyList());
        assertEquals(hat, handler.wornBy(me));
    }
}

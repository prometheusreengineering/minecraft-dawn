package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Captures;
import ing.prometheusreengineer.jsonproxy.Http.Exchange;
import ing.prometheusreengineer.jsonproxy.Http.Origin;
import ing.prometheusreengineer.jsonproxy.Http.Req;
import ing.prometheusreengineer.jsonproxy.Http.Res;
import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.jsonproxy.Rule;
import ing.prometheusreengineer.minecraft.dawn.TestFolder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The proxy's rules, on the requests Dawn sends. They keep what they learn in static state (the catalog, the profile,
 * the loadout) as the game needs, so this runs in order, as a session would: nothing equipped yet, the owned list
 * waiting for the catalog, then the profile, then a loadout saved and served.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RulesTest {
    @BeforeAll
    static void folder() {
        TestFolder.dawn(); // before PutEquippedCosmetics loads: it reads its file as it does
    }

    private static Req req(String method, String route, Object json) {
        byte[] body = json == null ? new byte[0] : Json.bytes(json);
        return new Req(method, "/v2" + route, route, "", Collections.<String, List<String>>emptyMap(), body);
    }

    private static Exchange exchange(Req req, Res res) {
        return new Exchange(req, res, res, Origin.UPSTREAM, 1);
    }

    private static List<String> names(List<Rule> rules) {
        List<String> names = new ArrayList<>();
        for (Rule rule : rules) names.add(rule.name());
        return names;
    }

    private static List<String> matching(String method, String route) {
        List<String> names = new ArrayList<>();
        for (Rule rule : PrometheusDawnRules.rules()) if (rule.matches(req(method, route, null))) names.add(rule.name());
        return names;
    }

    @Test
    @Order(1)
    void theProxyGetsEveryRuleInOrder() {
        assertEquals(Arrays.asList("DumpAllGets", "GetAvailableCosmetics", "GetProfile", "GetOwnedCosmetics",
                "GetEquippedCosmetics", "PutEquippedCosmetics"), names(PrometheusDawnRules.rules()));
    }

    @Test
    @Order(2)
    void eachRuleMatchesOnlyItsRequest() {
        assertEquals(Arrays.asList("DumpAllGets", "GetAvailableCosmetics"), matching("GET", "/cosmetics/catalog"));
        assertEquals(Arrays.asList("DumpAllGets", "GetProfile"), matching("GET", "/profile/me"));
        assertEquals(Arrays.asList("DumpAllGets", "GetOwnedCosmetics"), matching("GET", "/cosmetics/owned"));
        assertEquals(Arrays.asList("DumpAllGets", "GetEquippedCosmetics"), matching("GET", "/cosmetics/equipped"));
        assertEquals(Collections.singletonList("PutEquippedCosmetics"), matching("PUT", "/cosmetics/equipped"));
        assertEquals(Collections.singletonList("DumpAllGets"), matching("GET", "/friends"));
        assertEquals(Collections.emptyList(), matching("POST", "/cosmetics/equipped"));
    }

    @Test
    @Order(3)
    void withNothingSavedDawnsEquippedAnswerPassesThrough() throws Exception {
        assertFalse(PutEquippedCosmetics.hasLoadout());
        assertNull(GetEquippedCosmetics.INSTANCE.respond(req("GET", "/cosmetics/equipped", null)));
    }

    @Test
    @Order(4)
    void theOwnedListWaitsForTheCatalogAndOwnsAllOfIt() throws Exception {
        assertEquals(-1, GetOwnedCosmetics.answered(), "not answered yet");
        Map<String, Object> catalog = Json.map("items", Arrays.asList(
                Json.map("id", Json.map("value", "prom-hat"), "type", "HAT"),
                Json.map("id", Json.map("value", "prom-cape")),
                Json.map("id", Json.map("value", 7L))));
        Thread arrives = new Thread(() -> {
            try {
                Thread.sleep(300);
                GetAvailableCosmetics.INSTANCE.observe(exchange(req("GET", "/cosmetics/catalog", null), Res.json(200, catalog)));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        arrives.start();

        Res owned = GetOwnedCosmetics.INSTANCE.transform(req("GET", "/cosmetics/owned", null), Res.json(200, Json.map()));
        arrives.join();

        assertEquals(Arrays.asList("prom-hat", "prom-cape"), GetAvailableCosmetics.cosmetics());
        assertEquals(Collections.singletonMap("prom-hat", "HAT"), GetAvailableCosmetics.types());
        List<Object> ownerships = Json.array(Json.get(owned.json(), "ownerships"));
        assertEquals(2, ownerships.size());
        assertEquals("prom-hat", Json.get(ownerships.get(0), "cosmeticId.value"));
        assertEquals("GRANT_SOURCE_PURCHASE", Json.get(ownerships.get(0), "grantedBy"));
        assertEquals(2L, ((Number) Json.get(owned.json(), "page.totalCount")).longValue());
        assertEquals(2, GetOwnedCosmetics.answered());
    }

    @Test
    @Order(5)
    void aCatalogThatIsNotAnObjectUnlocksNothing() throws Exception {
        GetAvailableCosmetics.INSTANCE.observe(exchange(req("GET", "/cosmetics/catalog", null), Res.text(200, "[1]")));
        assertEquals(2, GetAvailableCosmetics.cosmetics().size());
    }

    @Test
    @Order(6)
    void theProfileGivesTheUserId() throws Exception {
        GetProfile.INSTANCE.observe(exchange(req("GET", "/profile/me", null), Res.json(200, Json.map())));
        assertNull(GetProfile.userId(), "no id, nothing learned");

        GetProfile.INSTANCE.observe(exchange(req("GET", "/profile/me", null),
                Res.json(200, Json.map("profile", Json.map("userId", Json.map("value", "user-1"))))));
        assertEquals("user-1", GetProfile.userId());
    }

    @Test
    @Order(7)
    void aLoadoutIsSavedAndServedInsteadOfDawns() throws Exception {
        Map<String, Object> slots = Json.map("HAT", Json.map("value", "prom-hat"), "CAPE", Json.map("value", "prom-cape"));
        Res put = PutEquippedCosmetics.INSTANCE.respond(req("PUT", "/cosmetics/equipped", Json.map("slots", slots)));

        assertEquals(200, put.status());
        assertEquals("user-1", Json.get(put.json(), "equipped.userId.value"));
        assertTrue(PutEquippedCosmetics.hasLoadout());
        assertEquals(Arrays.asList("prom-hat", "prom-cape"), PutEquippedCosmetics.slugs());
        String saved = new String(Files.readAllBytes(PutEquippedCosmetics.file()), StandardCharsets.UTF_8);
        assertEquals(slots, Json.parse(saved));

        Res served = GetEquippedCosmetics.INSTANCE.respond(req("GET", "/cosmetics/equipped", null));
        assertEquals(slots, Json.get(served.json(), "equipped.slots"));
    }

    @Test
    @Order(8)
    void unequippingSendsTheLoadoutWithoutTheSlot() throws Exception {
        Map<String, Object> slots = Json.map("CAPE", Json.map("value", "prom-cape"), "WINGS", "not an id");
        PutEquippedCosmetics.INSTANCE.respond(req("PUT", "/cosmetics/equipped", Json.map("slots", slots)));

        assertEquals(slots, PutEquippedCosmetics.slots());
        assertEquals(Collections.singletonList("prom-cape"), PutEquippedCosmetics.slugs(), "only real ids are pinned");
    }

    @Test
    @Order(9)
    void aLoadoutDawnDidNotSendIsRefused() throws Exception {
        assertEquals(500, PutEquippedCosmetics.INSTANCE.respond(req("PUT", "/cosmetics/equipped", "text")).status());
        assertEquals(500, PutEquippedCosmetics.INSTANCE.respond(req("PUT", "/cosmetics/equipped", Json.map("x", 1L))).status());
        assertEquals(Collections.singletonList("prom-cape"), PutEquippedCosmetics.slugs(), "unchanged");
    }

    @Test
    @Order(10)
    void requestsAreCapturedForTheVerityChecks() throws Exception {
        Req friends = req("GET", "/friends", null);
        DumpAllGets.INSTANCE.observe(exchange(friends, Res.json(200, Json.map("friends", Collections.emptyList()))));
        Req put = req("PUT", "/cosmetics/equipped", Json.map("slots", Json.map()));
        PutEquippedCosmetics.INSTANCE.observe(exchange(put, Res.json(200, Json.map())));

        assertNotNull(Captures.latest(Captures.slug(friends)));
        assertNotNull(Captures.latest(Captures.slug(put)));
    }
}

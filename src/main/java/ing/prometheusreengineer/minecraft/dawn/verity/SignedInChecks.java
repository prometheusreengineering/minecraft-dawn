package ing.prometheusreengineer.minecraft.dawn.verity;

import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner;
import ing.prometheusreengineer.minecraft.dawn.rules.GetAvailableCosmetics;
import ing.prometheusreengineer.minecraft.dawn.rules.GetOwnedCosmetics;
import ing.prometheusreengineer.minecraft.dawn.rules.GetProfile;
import ing.prometheusreengineer.minecraft.dawn.rules.PutEquippedCosmetics;
import ing.prometheusreengineer.verity.api.Verity;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The wardrobe of a signed-in Dawn, played back from a recording of the test account (minecraft-dawn-data's snapshot):
 * Dawn signed in as the recording's user, the proxy answered its owned cosmetics with the whole catalog, and equipping
 * a cosmetic through the proxy, as the wardrobe does, is answered, saved, read back and pinned on the local player, a
 * second one in another slot is worn with it, and unequipping them undoes all that.
 * <br>
 * Nobody uses the wardrobe in CI, so the checks send the wardrobe's own request, {@code PUT /cosmetics/equipped}, to the
 * proxy at {@code DAWN_API_URL}. Like the wardrobe, each request carries the whole loadout: unequipping sends it without
 * the slot. The account owns only what the recording says; the cosmetics equipped are the first two of the catalog by
 * id with different slots, whatever the account owns.
 */
final class SignedInChecks {
    private static final String SIGNED_IN = "dawn signed in as the replay's user";
    private static final String OWNED = "owned cosmetics answered with the whole catalog";
    private static final String EQUIP = "equipping a cosmetic is answered, saved and read back";
    private static final String PINNED = "the equipped cosmetic is pinned on the local player";
    private static final String SECOND = "equipping a second cosmetic keeps the first";
    private static final String UNEQUIP = "a loadout without them takes them off";
    /** Dawn resolves a slug against its own catalog, which it may still be reading. */
    private static final Duration PIN_TIMEOUT = Duration.ofSeconds(30);

    private final String apiUrl;
    private final String user;
    private final boolean pin;
    private final long deadline;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    SignedInChecks(String apiUrl, String user, boolean pin, long deadline) {
        this.apiUrl = apiUrl;
        this.user = user;
        this.pin = pin;
        this.deadline = deadline;
    }

    void run() throws InterruptedException {
        if (!await(SIGNED_IN, () -> GetProfile.INSTANCE.userIdOrNull() != null,
                "dawn never fetched its profile, so it didn't sign in")) {
            return;
        }
        Verity.test(SIGNED_IN, () -> {
            String actual = GetProfile.INSTANCE.userIdOrNull();
            if (!user.equals(actual)) throw new AssertionError("signed in as " + actual + ", not " + user);
        });

        if (await(OWNED, () -> GetOwnedCosmetics.INSTANCE.getAnswered() >= 0, "dawn never asked for owned cosmetics")) {
            Verity.test(OWNED, () -> {
                int owned = GetOwnedCosmetics.INSTANCE.getAnswered();
                int catalog = GetAvailableCosmetics.INSTANCE.getCosmetics().size();
                if (owned != catalog) throw new AssertionError("answered with " + owned + " of " + catalog);
            });
        }

        // what the proxy holds now, which the checks add to and go back to
        Map<String, Object> base = new LinkedHashMap<>(PutEquippedCosmetics.INSTANCE.getCurrentlyEquipped());
        List<Map.Entry<String, String>> picked = pick(base);
        if (picked.size() < 2) {
            Verity.fail(EQUIP, "the catalog has " + picked.size() + " free loadout slot(s), the checks need 2");
            return;
        }
        String id = picked.get(0).getKey();
        String type = picked.get(0).getValue();
        String second = picked.get(1).getKey();
        String secondType = picked.get(1).getValue();
        Map<String, Object> one = with(base, type, id);
        Map<String, Object> two = with(one, secondType, second);
        Verity.log("equipping " + id + " (" + type + ") through the proxy, then " + second + " (" + secondType + ")");
        int pinnedBefore = CosmeticPinner.pinned();
        if (!Verity.test(EQUIP, () -> {
            Object answer = put(one);
            check(id.equals(Json.get(answer, "equipped.slots." + type + ".value")), "the answer has " + answer);
            check(PutEquippedCosmetics.slugs().contains(id), "the proxy holds " + PutEquippedCosmetics.slugs());
            String saved = read(PutEquippedCosmetics.INSTANCE.getEQUIPPED_FILE());
            check(saved.contains(id), "equipped.json holds " + saved);
            Object read = get();
            check(id.equals(Json.get(read, "equipped.slots." + type + ".value")), "GET answered " + read);
        })) {
            return;
        }
        if (pin) awaitPinned(PINNED, pinnedBefore);

        if (!Verity.test(SECOND, () -> {
            Object answer = put(two);
            check(id.equals(Json.get(answer, "equipped.slots." + type + ".value"))
                    && second.equals(Json.get(answer, "equipped.slots." + secondType + ".value")),
                    "the answer has " + answer);
            check(PutEquippedCosmetics.slugs().containsAll(Arrays.asList(id, second)),
                    "the proxy holds " + PutEquippedCosmetics.slugs());
        })) {
            return;
        }
        if (pin) awaitPinned("both are pinned", pinnedBefore);

        Verity.test(UNEQUIP, () -> {
            Object answer = put(base);
            check(Json.get(answer, "equipped.slots." + type) == null
                    && Json.get(answer, "equipped.slots." + secondType) == null, "the answer has " + answer);
            List<String> slugs = PutEquippedCosmetics.slugs();
            check(!slugs.contains(id) && !slugs.contains(second), "the proxy holds " + slugs);
        });
        if (pin) awaitPinned("taking them off unpins them", pinnedBefore);
    }

    /** Waits until every cosmetic the proxy holds is pinned. */
    private static void awaitPinned(String name, int before) throws InterruptedException {
        int wanted = PutEquippedCosmetics.slugs().size();
        awaitWithin(name, () -> CosmeticPinner.pinned() == wanted, PIN_TIMEOUT,
                () -> "pinned " + CosmeticPinner.pinned() + " of " + wanted + " (" + before + " before)");
    }

    /**
     * The first cosmetics of the catalog by id, one per loadout slot that {@code loadout} leaves free, so equipping
     * them changes nothing already worn.
     */
    private static List<Map.Entry<String, String>> pick(Map<String, Object> loadout) {
        List<Map.Entry<String, String>> picked = new ArrayList<>();
        Set<String> slots = new HashSet<>(loadout.keySet());
        for (Map.Entry<String, String> entry : new TreeMap<>(GetAvailableCosmetics.INSTANCE.getTypes()).entrySet()) {
            String type = entry.getValue();
            if (type.startsWith("COSMETIC_TYPE_") && !type.contains("EMOTE") && slots.add(type)) {
                picked.add(entry);
            }
        }
        return picked;
    }

    private static Map<String, Object> with(Map<String, Object> loadout, String type, String id) {
        Map<String, Object> copy = new LinkedHashMap<>(loadout);
        copy.put(type, Json.map("value", id));
        return copy;
    }

    /** Sends {@code loadout} as the whole loadout, as the wardrobe does. */
    private Object put(Map<String, Object> loadout) {
        String body = Json.write(Json.map("slots", loadout));
        return send(HttpRequest.newBuilder(URI.create(apiUrl + "/cosmetics/equipped"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)));
    }

    private Object get() {
        return send(HttpRequest.newBuilder(URI.create(apiUrl + "/cosmetics/equipped")).GET());
    }

    private Object send(HttpRequest.Builder request) {
        try {
            HttpResponse<byte[]> response =
                    http.send(request.timeout(Duration.ofSeconds(15)).build(), HttpResponse.BodyHandlers.ofByteArray());
            String text = new String(response.body(), StandardCharsets.UTF_8);
            check(response.statusCode() == 200, "the proxy answered " + response.statusCode() + ": " + text);
            return Json.parse(text);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        } catch (IOException e) {
            throw new AssertionError("the proxy didn't answer: " + e, e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new AssertionError("can't read " + file + ": " + e, e);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** Waits for {@code condition} until the run's deadline; fails {@code name} and returns false if it never holds. */
    private boolean await(String name, BooleanSupplier condition, String failure) throws InterruptedException {
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                Verity.fail(name, failure);
                return false;
            }
            Thread.sleep(500);
        }
        return true;
    }

    /** Waits for {@code condition} up to {@code timeout}; passes or fails {@code name}. */
    private static void awaitWithin(String name, BooleanSupplier condition, Duration timeout,
            Supplier<String> failure) throws InterruptedException {
        long until = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) {
                Verity.fail(name, failure.get());
                return;
            }
            Thread.sleep(250);
        }
        Verity.pass(name);
    }
}

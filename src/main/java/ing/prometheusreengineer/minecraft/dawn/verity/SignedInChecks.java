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
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The wardrobe of a signed-in Dawn, played back from a recording of the test account (minecraft-dawn-data's snapshot):
 * Dawn signed in as the recording's user, the proxy answered its owned cosmetics with the whole catalog, and equipping
 * a cosmetic through the proxy, as the wardrobe does, is answered, saved, read back and pinned on the local player, and
 * unequipping it undoes all that.
 * <br>
 * Nobody uses the wardrobe in CI, so the checks send the wardrobe's own request, {@code PUT /cosmetics/equipped}, to the
 * proxy at {@code DAWN_API_URL}. The account owns only what the recording says; the cosmetic equipped is the first of
 * the catalog by id, whatever the account owns.
 */
final class SignedInChecks {
    private static final String SIGNED_IN = "dawn signed in as the replay's user";
    private static final String OWNED = "owned cosmetics answered with the whole catalog";
    private static final String EQUIP = "equipping a cosmetic is answered, saved and read back";
    private static final String PINNED = "the equipped cosmetic is pinned on the local player";
    private static final String UNEQUIP = "equipping it again takes it off";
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

        Map.Entry<String, String> cosmetic = pick();
        if (cosmetic == null) {
            Verity.fail(EQUIP, "the catalog has no cosmetic with a loadout slot");
            return;
        }
        String id = cosmetic.getKey();
        String type = cosmetic.getValue();
        Verity.log("equipping " + id + " (" + type + ") through the proxy");
        int pinnedBefore = CosmeticPinner.pinned();
        if (!Verity.test(EQUIP, () -> {
            Object answer = put(id, type);
            check(id.equals(Json.get(answer, "equipped.slots." + type + ".value")), "the answer has " + answer);
            check(PutEquippedCosmetics.slugs().contains(id), "the proxy holds " + PutEquippedCosmetics.slugs());
            String saved = read(PutEquippedCosmetics.INSTANCE.getEQUIPPED_FILE());
            check(saved.contains(id), "equipped.json holds " + saved);
            Object read = get();
            check(id.equals(Json.get(read, "equipped.slots." + type + ".value")), "GET answered " + read);
        })) {
            return;
        }
        if (pin) {
            int wanted = PutEquippedCosmetics.slugs().size();
            awaitWithin(PINNED, () -> CosmeticPinner.pinned() == wanted, PIN_TIMEOUT,
                    () -> "pinned " + CosmeticPinner.pinned() + " of " + wanted + " (" + pinnedBefore + " before)");
        }

        Verity.test(UNEQUIP, () -> {
            Object answer = put(id, type);
            check(Json.get(answer, "equipped.slots." + type) == null, "the answer has " + answer);
            check(!PutEquippedCosmetics.slugs().contains(id), "the proxy holds " + PutEquippedCosmetics.slugs());
        });
        if (pin) {
            int wanted = PutEquippedCosmetics.slugs().size();
            awaitWithin("taking it off unpins it", () -> CosmeticPinner.pinned() == wanted, PIN_TIMEOUT,
                    () -> "still " + CosmeticPinner.pinned() + " pinned, " + wanted + " wanted");
        }
    }

    /** The first cosmetic of the catalog by id that has a loadout slot and isn't worn. */
    private static Map.Entry<String, String> pick() {
        for (Map.Entry<String, String> entry : new TreeMap<>(GetAvailableCosmetics.INSTANCE.getTypes()).entrySet()) {
            String type = entry.getValue();
            if (type.startsWith("COSMETIC_TYPE_") && !type.contains("EMOTE")
                    && !PutEquippedCosmetics.slugs().contains(entry.getKey())) {
                return entry;
            }
        }
        return null;
    }

    private Object put(String id, String type) {
        String body = Json.write(Json.map("slots", Json.map(type, Json.map("value", id))));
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

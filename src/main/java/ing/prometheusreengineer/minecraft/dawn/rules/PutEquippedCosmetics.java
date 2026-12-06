package ing.prometheusreengineer.minecraft.dawn.rules;

import ing.prometheusreengineer.jsonproxy.Captures;
import ing.prometheusreengineer.jsonproxy.Http.Exchange;
import ing.prometheusreengineer.jsonproxy.Http.Req;
import ing.prometheusreengineer.jsonproxy.Http.Res;
import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.jsonproxy.Match;
import ing.prometheusreengineer.minecraft.dawn.DawnFolder;
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The wardrobe's loadout, kept on this PC ({@code equipped.json}) and never sent to Dawn's servers, which would refuse
 * cosmetics the account doesn't own.
 */
public final class PutEquippedCosmetics extends BaseRule {
    static final PutEquippedCosmetics INSTANCE = new PutEquippedCosmetics();

    /** TYPE -> {"value": ID}, as Dawn's API has it. */
    private static final Map<String, Object> slots = new LinkedHashMap<>();
    private static volatile boolean hasLoadout = Files.exists(file());
    private static volatile Instant updatedAt = Instant.now();

    static {
        if (hasLoadout) {
            try {
                slots.putAll(Json.object(Json.parse(Files.readAllBytes(file()))));
            } catch (IOException | RuntimeException e) {
                log.warn("equipped.json: unreadable, starting with nothing worn: %s", e.toString());
            }
        }
        CosmeticPinner.setEquipped(slugs());
    }

    private PutEquippedCosmetics() {
        super(Match.put("/cosmetics/equipped"));
    }

    @Override
    public Res respond(Req req) {
        // { slots: { TYPE: { value: ID } } }: the whole loadout, as Dawn's API takes it.
        // Unequipping sends it without that slot, so the slots sent replace the saved ones.
        // 500 because this is a proxy issue
        Object json = req.json();
        if (!(json instanceof Map)) return Res.text(500, "expected json object, got: " + json);
        Object sent = ((Map<?, ?>) json).get("slots");
        if (!(sent instanceof Map)) return Res.text(500, "expected a slots object, got: " + json);

        String saved;
        synchronized (slots) {
            slots.clear();
            slots.putAll(Json.object(sent));
            hasLoadout = true;
            updatedAt = Instant.now();
            saved = save();
        }
        CosmeticPinner.setEquipped(slugs());
        log.info("equipped cosmetics: %d slot(s) set%s", slots().size(), saved);
        return Res.json(200, json());
    }

    /** @return what to log: ", saved" or why not */
    private static String save() {
        try {
            Path file = file();
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, Json.pretty(slots).getBytes(StandardCharsets.UTF_8));
            return ", saved";
        } catch (IOException e) {
            log.warn("equipped.json: could not save: %s", e.toString());
            return ", not saved";
        }
    }

    @Override
    public void observe(Exchange exchange) {
        Captures.record(exchange);
    }

    public static Path file() {
        return DawnFolder.resolve("equipped.json");
    }

    /** Whether a loadout was ever set through the proxy (equipped.json exists): an empty one then means nothing worn. */
    public static boolean hasLoadout() {
        return hasLoadout;
    }

    /** A copy of the saved slots, TYPE -> {"value": ID}. */
    public static Map<String, Object> slots() {
        synchronized (slots) {
            return new LinkedHashMap<>(slots);
        }
    }

    /** The worn cosmetics' ids (Dawn's slugs). */
    public static List<String> slugs() {
        List<String> slugs = new ArrayList<>();
        for (Object slot : slots().values()) {
            Object id = slot instanceof Map ? ((Map<?, ?>) slot).get("value") : null;
            if (id instanceof String) slugs.add((String) id);
        }
        return slugs;
    }

    /** The answer to GET and PUT {@code /cosmetics/equipped}. */
    static Map<String, Object> json() {
        return Json.map("equipped", Json.map(
                "userId", value(GetProfile.userId()),
                "slots", slots(),
                "updatedAt", updatedAt.toString()));
    }
}

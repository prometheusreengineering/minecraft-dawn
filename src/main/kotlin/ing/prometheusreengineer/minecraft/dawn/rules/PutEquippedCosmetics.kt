@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Captures
import ing.prometheusreengineer.jsonproxy.Http.*
import ing.prometheusreengineer.jsonproxy.Json
import ing.prometheusreengineer.minecraft.dawn.DawnFolder
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeText
import kotlin.time.Clock

@Suppress("UNCHECKED_CAST")
object PutEquippedCosmetics : BaseRule(put("/cosmetics/equipped")) {
    override fun respond(req: Req): Res {
        lastUpdated = Clock.System.now()
        // update cosmetics json
        val j = req.json()
        // 500 because this is a proxy issue
        if (j !is Map<*, *>) return Res.text(500, "expected json object, got: $j")
        // { slots: { TYPE: { value: ID } } }: the whole loadout, as Dawn's API takes it.
        // Unequipping sends it without that slot, so the slots sent replace the saved ones.
        val slots =
            j["slots"] as? Map<String, JsonObject>
                ?: return Res.text(500, "expected a slots object, got: $j")
        currentlyEquipped.clear()
        currentlyEquipped.putAll(slots)
        hasLoadout = true
        // save
        val saved = runCatching {
            EQUIPPED_FILE.createParentDirectories()
            EQUIPPED_FILE.writeText(Json.pretty(currentlyEquipped))
        }
            .onFailure { log.warn("equipped.json: could not save: %s", it.toString()) }
            .isSuccess
        // expose to in-game
        CosmeticPinner.setEquipped(slugs())
        log.info(
            "equipped cosmetics: %d slot(s) set%s",
            currentlyEquipped.size,
            if (saved) ", saved" else "",
        )
        return Res.json(200, json())
    }

    override fun observe(exchange: Exchange) {
        Captures.record(exchange)
    }

    @JvmStatic // Dawn's internal format
    fun slugs(): List<String> =
        currentlyEquipped.values.mapNotNull { (it as? Map<*, *>)?.get("value") as? String }

    fun json(): JsonObject =
        mapOf(
            "equipped" to
                mapOf(
                    "userId" to +GetProfile.userId,
                    "slots" to currentlyEquipped,
                    "updatedAt" to lastUpdated.toString(),
                ),
        )

    var lastUpdated = Clock.System.now()
        private set

    val EQUIPPED_FILE
        get() = DawnFolder.resolve("equipped.json")

    /**
     * Whether a loadout was ever set through the proxy (equipped.json exists): an empty one then
     * means nothing worn, not "ask Dawn's server".
     */
    @Volatile
    var hasLoadout = EQUIPPED_FILE.exists()
        private set

    val currentlyEquipped =
        if (!EQUIPPED_FILE.exists()) mutableMapOf()
        else
            Json.tryParse(EQUIPPED_FILE.readBytes()) as? MutableMap<String, JsonObject>
                ?: mutableMapOf()

    init {
        CosmeticPinner.setEquipped(slugs())
    }
}

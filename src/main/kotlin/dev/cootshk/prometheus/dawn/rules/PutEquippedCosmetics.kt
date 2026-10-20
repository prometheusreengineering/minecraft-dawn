@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*
import dev.cootshk.jsonproxy.Http.*
import dev.cootshk.prometheus.dawn.patch.CosmeticPinner
import kotlin.collections.forEach
import kotlin.io.path.*
import kotlin.time.Clock

object PutEquippedCosmetics : Rule.Base("PutEquippedCosmetics", Match.put("/cosmetics/equipped")) {
    override fun respond(req: Req): Res {
        lastUpdated = Clock.System.now()
        // update cosmetics json
        val j = req.json()
        // 500 because this is a proxy issue
        if (j !is Map<*, *>) return Res.text(500, "expected json object, got: $j")
        // { slots: { TYPE: { value: ID } } }
        (j as Map<String, Map<String, JsonObject>>)["slots"]!!.forEach { (k, v) ->
            if (currentlyEquipped[k] == v)
                // dawn treats unequipping as equipping a second time
                currentlyEquipped.remove(k)
            else currentlyEquipped[k] = v
        }
        // save
        runCatching { EQUIPPED_FILE.createParentDirectories() }
        runCatching { EQUIPPED_FILE.writeText(Json.pretty(currentlyEquipped)) }
        // expose to in-game
        CosmeticPinner.setEquipped(slugs())
        println("    Updated equipped cosmetics!")
        return Res.json(200, json())
    }

    override fun observe(exchange: Exchange) {
        Captures.record(exchange)
    }

    @JvmStatic // Dawn's internal format
    fun slugs(): List<String> =
        currentlyEquipped.values.mapNotNull { (it as? Map<*, *>)?.get("value") as? String }

    fun json(): JsonObject = mapOf(
        "equipped" to mapOf(
            "userId" to+ GetProfile.userId,
            "slots" to currentlyEquipped,
            "updatedAt" to lastUpdated.toString()
        )
    )
    var lastUpdated = Clock.System.now()
        private set
    val EQUIPPED_FILE = Path("prometheus", "dawn", "equipped.json")
    val currentlyEquipped =
        if (!EQUIPPED_FILE.exists()) mutableMapOf()
        else Json.tryParse(EQUIPPED_FILE.readBytes()) as? MutableMap<String, JsonObject> ?: mutableMapOf()

    // last, so currentlyEquipped is loaded first: hand the saved loadout to the pinner at
    // startup and not only on the next PUT. A no-op until the pinner has found Dawn.
    init {
        CosmeticPinner.setEquipped(slugs())
    }
}
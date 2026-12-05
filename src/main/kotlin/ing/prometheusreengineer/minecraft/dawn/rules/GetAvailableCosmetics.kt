@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Exchange
import ing.prometheusreengineer.jsonproxy.Json
import ing.prometheusreengineer.minecraft.dawn.ext.notifyAll
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner
import java.util.*
import java.util.concurrent.ConcurrentHashMap

@Suppress("UNCHECKED_CAST")
object GetAvailableCosmetics : BaseRule(get("/cosmetics/catalog")) {
    override fun observe(exchange: Exchange) {
        val json = exchange.responseJson()
        if (json is Map<*, *>) {
            val items = json["items"] as List<JsonObject>
            for (item in items) {
                val id: String = Json.get(item, "id.value") as String
                _cosmetics.add(id)
                (Json.get(item, "type") as? String)?.let { _types[id] = it }
            }
            log.info("catalog: %d cosmetic(s) received, all unlocked", items.size)
        } else log.error("catalog: not a JSON object, nothing unlocked")
        synchronized(cosmetics) { cosmetics.notifyAll() }
        CosmeticPinner.featherReady()
    }

    private val _types = ConcurrentHashMap<String, String>()

    /**
     * Each cosmetic's type (its loadout slot, such as COSMETIC_TYPE_HAT), as the catalog gives it.
     */
    val types: Map<String, String> = Collections.unmodifiableMap(_types)

    private val _cosmetics = mutableSetOf<String>()
    // immutable set
    val cosmetics: Set<String> = Collections.unmodifiableSet(_cosmetics)
}

@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Exchange
import ing.prometheusreengineer.jsonproxy.Json
import ing.prometheusreengineer.minecraft.dawn.ext.notifyAll
import ing.prometheusreengineer.minecraft.dawn.patch.CosmeticPinner
import java.util.Collections

@Suppress("UNCHECKED_CAST")
object GetAvailableCosmetics : BaseRule(get("/cosmetics/catalog")) {
    override fun observe(exchange: Exchange) {
        val json = exchange.responseJson()
        if (json is Map<*, *>) {
            val items = json["items"] as List<JsonObject>
            for (item in items) {
                val id: String = Json.get(item, "id.value") as String
                _cosmetics.add(id)
            }
            log.info("catalog: %d cosmetic(s) received, all unlocked", items.size)
        } else log.error("catalog: not a JSON object, nothing unlocked")
        synchronized(cosmetics) { cosmetics.notifyAll() }
        CosmeticPinner.featherReady()
    }

    private val _cosmetics = mutableSetOf<String>()
    // immutable set
    val cosmetics: Set<String> = Collections.unmodifiableSet(_cosmetics)
}

@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.prometheus.dawn.ext.notifyAll
import dev.cootshk.prometheus.dawn.patch.CosmeticPinner
import ing.prometheusreengineer.jsonproxy.Http.Exchange
import ing.prometheusreengineer.jsonproxy.Json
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

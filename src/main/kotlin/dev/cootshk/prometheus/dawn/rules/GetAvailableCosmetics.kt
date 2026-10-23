@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.Http.Exchange
import dev.cootshk.jsonproxy.Json
import dev.cootshk.prometheus.dawn.ext.notifyAll
import dev.cootshk.prometheus.dawn.patch.CosmeticPinner
import java.util.Collections

@Suppress("UNCHECKED_CAST", "unused")
object GetAvailableCosmetics: BaseRule(get("/cosmetics/catalog")) {
    override fun observe(exchange: Exchange) {
        val json = exchange.responseJson()
        if (json is Map<*, *>) {
            val items = json["items"] as List<JsonObject>
            for (item in items) {
                val id: String = Json.get(item, "id.value") as String
                _cosmetics.add(id)
            }
            logger.atInfo().log("Got ${items.size} cosmetics!")
        } else logger.atError().log("Response was not a map!")
        synchronized(cosmetics) { cosmetics.notifyAll() }
        CosmeticPinner.featherReady()
    }

    private val _cosmetics = mutableSetOf<String>()
    // immutable set
    val cosmetics: Set<String> = Collections.unmodifiableSet(_cosmetics)
}
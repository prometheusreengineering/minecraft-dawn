@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*
import dev.cootshk.prometheus.dawn.ext.*
import java.util.Collections

@Suppress("UNCHECKED_CAST", "unused", "PLATFORM_CLASS_MAPPED_TO_KOTLIN")
object GetAvailableCosmetics: Rule.Base("GetAvailableCosmetics", Match.get("/cosmetics/catalog")) {
    override fun observe(exchange: Http.Exchange) {
        println("    Hit available cosmetics!")
        val j = exchange.responseJson()
        if (j is Map<*, *>) {
            val items = j["items"] as List<JsonObject>
            for (item in items) {
                val id: String = Json.get(item, "id.value") as String
//                println("        id: $id")
                _cosmetics.add(id)
            }
            println("    Got ${_cosmetics.size} cosmetics!")
        } else println("    Response was not a map!")
        synchronized(cosmetics) { cosmetics.notifyAll() }
    }
    private fun handleCosmetics() {

    }
    private val _cosmetics = mutableSetOf<String>()
    // immutable set
    val cosmetics: Set<String> = Collections.unmodifiableSet(_cosmetics)
}
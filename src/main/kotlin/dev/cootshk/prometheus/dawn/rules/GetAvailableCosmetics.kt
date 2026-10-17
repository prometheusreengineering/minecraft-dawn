@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*

@Suppress("UNCHECKED_CAST", "unused")
object GetAvailableCosmetics: Rule.Base("GetAvailableCosmetics", Match.get("/cosmetics/catalog")) {
    override fun observe(exchange: Http.Exchange) {
        println("    Hit available cosmetics!")
        val j = exchange.responseJson()
        if (j is Map<*, *>) {
            val items = j["items"] as List<JsonObject>
            for (item in items) {
                val id: String = Json.get(item, "id.value") as String
                println("        id: $id")
                _cosmetics.add(id)
            }
        } else println("    Response was not a map!")
    }
    private fun handleCosmetics() {

    }
    private val _cosmetics = mutableListOf<String>()
    // immutable list
    val cosmetics: List<String> = object : List<String> by _cosmetics.toList() {}
}
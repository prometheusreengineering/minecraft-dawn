@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*

// Used to get the UID from Dawn
object GetProfile: Rule.Base("GetProfile", Match.get("/profile/me")) {
    lateinit var userId: String
        private set
    override fun observe(exchange: Http.Exchange) {
        exchange.responseJson()
        userId = Json.get(exchange.responseJson(), "profile.userId.value") as String
        println("    Got profile: $userId")
    }
}
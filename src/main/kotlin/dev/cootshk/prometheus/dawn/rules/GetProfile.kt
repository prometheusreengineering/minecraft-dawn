@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Exchange
import ing.prometheusreengineer.jsonproxy.Json

// Used to get the UID from Dawn
object GetProfile : BaseRule(get("/profile/me")) {
    lateinit var userId: String
        private set

    override fun observe(exchange: Exchange) {
        exchange.responseJson()
        userId = Json.get(exchange.responseJson(), "profile.userId.value") as String
        logger.atInfo().log("Got profile: $userId")
    }
}

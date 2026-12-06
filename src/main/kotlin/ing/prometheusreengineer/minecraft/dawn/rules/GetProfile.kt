@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Exchange
import ing.prometheusreengineer.jsonproxy.Json

// Used to get the UID from Dawn
object GetProfile : BaseRule(get("/profile/me")) {
    lateinit var userId: String
        private set

    /**
     * The signed-in user's id, or null until Dawn has fetched its profile (it does only signed in).
     */
    fun userIdOrNull(): String? = if (::userId.isInitialized) userId else null

    override fun observe(exchange: Exchange) {
        userId = Json.get(exchange.responseJson(), "profile.userId.value") as String
        log.info("profile: user %s", userId)
    }
}

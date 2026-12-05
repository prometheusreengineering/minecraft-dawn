@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Req
import ing.prometheusreengineer.jsonproxy.Http.Res
import ing.prometheusreengineer.minecraft.dawn.ext.wait

object GetOwnedCosmetics : BaseRule(get("/cosmetics/owned")) {
    /**
     * How many cosmetics the last answer said the account owns; -1 until Dawn asks, which it does
     * only signed in.
     */
    @Volatile
    var answered = -1
        private set

    override fun transform(req: Req, res: Res): Res {
        if (GetAvailableCosmetics.cosmetics.isEmpty()) {
            GetAvailableCosmetics.cosmetics.wait(14)
            if (GetAvailableCosmetics.cosmetics.isEmpty())
                log.warn(
                    "owned cosmetics: the catalog did not arrive within 14 s, answering with none",
                )
        }
        val json =
            mapOf(
                "page" to
                    mapOf(
                        "nextPageToken" to "",
                        "totalCount" to GetAvailableCosmetics.cosmetics.size,
                    ),
                "ownerships" to GetAvailableCosmetics.cosmetics.map(::generateCosmeticJson),
            )
        answered = GetAvailableCosmetics.cosmetics.size
        log.info("owned cosmetics: answered with all %d", GetAvailableCosmetics.cosmetics.size)
        return res.withJson(json)
    }

    private fun generateCosmeticJson(id: String): JsonObject {
        val json =
            mapOf(
                // to+ -> {"value": value}
                "userId" to +GetProfile.userId,
                "cosmeticId" to +id,
                "grantedAt" to "1970-01-01T00:00:00.000Z",
                "grantedBy" to "GRANT_SOURCE_PURCHASE",
                "sourceRef" to "",
                "expiresAt" to null,
            )
        return json
    }
}

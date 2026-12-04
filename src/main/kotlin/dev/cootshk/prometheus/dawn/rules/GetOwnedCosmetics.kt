@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.prometheus.dawn.ext.wait
import ing.prometheusreengineer.jsonproxy.Http.Req
import ing.prometheusreengineer.jsonproxy.Http.Res
import kotlin.collections.map

object GetOwnedCosmetics : BaseRule(get("/cosmetics/owned")) {
    override fun transform(req: Req, res: Res): Res {
        if (GetAvailableCosmetics.cosmetics.isEmpty()) {
            GetAvailableCosmetics.cosmetics.wait(14)
            logger.atInfo().log("Waited on cosmetics!")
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
        logger.atInfo().log("Returning ${GetAvailableCosmetics.cosmetics.size} cosmetics!")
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

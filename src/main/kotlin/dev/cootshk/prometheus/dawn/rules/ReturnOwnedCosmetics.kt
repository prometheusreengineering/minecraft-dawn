@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*
import dev.cootshk.prometheus.dawn.ext.*
import kotlin.collections.map

object ReturnOwnedCosmetics: Rule.Base("ReturnOwnedCosmetics", Match.get("/cosmetics/owned")) {

    override fun transform(req: Http.Req, res: Http.Res): Http.Res {
//        synchronized(GetAvailableCosmetics.cosmetics) {
            if (GetAvailableCosmetics.cosmetics.isEmpty()) {
                GetAvailableCosmetics.cosmetics.wait();
                println("    Waited on cosmetics!")
            }
//        }
        val json = mapOf(
            "page" to mapOf(
                "nextPageToken" to "",
                "totalCount" to GetAvailableCosmetics.cosmetics.size
            ),
            "ownerships" to GetAvailableCosmetics.cosmetics.map(::generateCosmeticJson)
        )
        println("    Returning ${GetAvailableCosmetics.cosmetics.size} cosmetics!")
        return res.withJson(json)
    }

    private fun generateCosmeticJson(id: String): JsonObject {
        val json = mapOf(
            // to+ -> {"value": value}
            "userId" to+ GetProfile.userId,
            "cosmeticId" to+ id,
            "grantedAt" to "1970-01-01T00:00:00.000Z",
            "grantedBy" to "GRANT_SOURCE_PURCHASE",
            "sourceRef" to "",
            "expiresAt" to null
        )
        return json
    }
}
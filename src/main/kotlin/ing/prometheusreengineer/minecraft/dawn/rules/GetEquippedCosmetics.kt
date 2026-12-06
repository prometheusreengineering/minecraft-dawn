@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Req
import ing.prometheusreengineer.jsonproxy.Http.Res

object GetEquippedCosmetics : BaseRule(get("/cosmetics/equipped")) {
    override fun respond(req: Req): Res? {
        if (PutEquippedCosmetics.currentlyEquipped.isEmpty()) {
            log.info("equipped cosmetics: none saved, passing dawn's answer through")
            // get Dawn's response
            return null
        }
        log.info(
            "equipped cosmetics: answered with %d saved slot(s)",
            PutEquippedCosmetics.currentlyEquipped.size,
        )
        return Res.json(200, PutEquippedCosmetics.json())
    }
}

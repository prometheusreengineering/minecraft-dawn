@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import ing.prometheusreengineer.jsonproxy.Http.Req
import ing.prometheusreengineer.jsonproxy.Http.Res

object GetEquippedCosmetics : BaseRule(get("/cosmetics/equipped")) {
    override fun respond(req: Req): Res? {
        if (PutEquippedCosmetics.currentlyEquipped.isEmpty()) {
            log.warn("No equipped cosmetics!")
            // get Dawn's response
            return null
        }
        log.info("Returning equipped cosmetics!")
        return Res.json(200, PutEquippedCosmetics.json())
    }
}

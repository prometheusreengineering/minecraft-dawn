@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.Http

object GetEquippedCosmetics: BaseRule(get("/cosmetics/equipped")) {
    override fun respond(req: Http.Req): Http.Res? {
        if (PutEquippedCosmetics.currentlyEquipped.isEmpty()) {
            logger.atWarn().log("No equipped cosmetics!")
            // get Dawn's response
            return null;
        }
        logger.atInfo().log("Returning equipped cosmetics!")
        return Http.Res.json(200, PutEquippedCosmetics.json())
    }
}
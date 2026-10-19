@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.Http
import dev.cootshk.jsonproxy.Match
import dev.cootshk.jsonproxy.Rule

object GetEquippedCosmetics: Rule.Base("GetEquippedCosmetics", Match.get("/cosmetics/equipped")) {
    override fun respond(req: Http.Req): Http.Res? {
        if (PutEquippedCosmetics.currentlyEquipped.isEmpty()) {
            println("    No equipped cosmetics!")
            // get Dawn's response
            return null;
        }
        println("    Returning equipped cosmetics!")
        return Http.Res.json(200, PutEquippedCosmetics.json())
    }
}
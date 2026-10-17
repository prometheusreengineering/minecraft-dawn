@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.*

object DumpAllGets: Rule.Base("DumpAllGets", Match.get("/**")) {
    override fun observe(exchange: Http.Exchange) {
        println("Dumped a get request!")
        Captures.record(exchange)
    }
}
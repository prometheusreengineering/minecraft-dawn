@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import ing.prometheusreengineer.jsonproxy.Captures
import ing.prometheusreengineer.jsonproxy.Http.Exchange

object DumpAllGets : BaseRule(get("/**")) {
    override fun observe(exchange: Exchange) {
        logger.atDebug().log("Dumped a get request!")
        Captures.record(exchange)
    }
}

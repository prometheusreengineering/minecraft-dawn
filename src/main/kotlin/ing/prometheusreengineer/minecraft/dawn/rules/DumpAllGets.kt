@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package ing.prometheusreengineer.minecraft.dawn.rules

import ing.prometheusreengineer.jsonproxy.Captures
import ing.prometheusreengineer.jsonproxy.Http.Exchange

object DumpAllGets : BaseRule(get("/**")) {
    override fun observe(exchange: Exchange) {
        log.debug("GET %s: captured", exchange.req().target())
        Captures.record(exchange)
    }
}

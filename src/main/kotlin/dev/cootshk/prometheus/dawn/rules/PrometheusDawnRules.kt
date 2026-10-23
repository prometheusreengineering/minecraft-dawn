@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.Http.Req
import dev.cootshk.jsonproxy.Match
import dev.cootshk.jsonproxy.Rule
import org.slf4j.Logger
import org.slf4j.LoggerFactory

// applied in order
val rules = listOf<Rule>(
    DumpAllGets,
    GetAvailableCosmetics,
    GetProfile,
    GetOwnedCosmetics,
    GetEquippedCosmetics,
    PutEquippedCosmetics
)

// json
typealias JsonObject = Any
operator fun <T> T?.unaryPlus() = mapOf("value" to this)

abstract class BaseRule
    internal constructor(val match: (Req) -> Boolean) : Rule {

    val name: String = this.javaClass.simpleName
    protected val logger: Logger = LoggerFactory.getLogger("PDRule_$name")

    override fun name() = name
    final override fun matches(req: Req): Boolean = match.invoke(req)

    protected companion object {
        fun get(path: String): (Req) -> Boolean = Match.get(path)::test
        fun put(path: String): (Req) -> Boolean = Match.put(path)::test
    }
}

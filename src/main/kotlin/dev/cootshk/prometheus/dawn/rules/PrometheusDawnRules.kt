@file:JvmMultifileClass
@file:JvmName("PrometheusDawnRules")

package dev.cootshk.prometheus.dawn.rules

import dev.cootshk.jsonproxy.Rule

// applied in order
val rules: List<Rule> = listOf(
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

@file:Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")

package ing.prometheusreengineer.minecraft.dawn.ext

fun Any.wait(timeout: Long) = (this as Object).wait(timeout)

fun Any.notifyAll() = (this as Object).notifyAll()

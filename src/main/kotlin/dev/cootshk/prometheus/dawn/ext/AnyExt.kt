@file:Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")

package dev.cootshk.prometheus.dawn.ext

fun Any.wait() = (this as Object).wait()
fun Any.wait(timeout: Long) = (this as Object).wait(timeout)
fun Any.notifyAll() = (this as Object).notifyAll()

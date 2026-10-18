package dev.cootshk.prometheus.dawn.ext

fun Any.wait() = (this as Object).wait()
fun Any.notifyAll() = (this as Object).notifyAll()

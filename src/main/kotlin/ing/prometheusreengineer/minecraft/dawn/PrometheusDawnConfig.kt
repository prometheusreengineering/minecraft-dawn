package ing.prometheusreengineer.minecraft.dawn

import kotlin.io.path.createParentDirectories
import kotlin.io.path.inputStream
import kotlin.io.path.isRegularFile
import kotlin.io.path.writeText
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream

// override any setting with -Dprometheus.dawn.property=value or PROMETHEUS_DAWN_PROPERTY=value
@Serializable
@OptIn(ExperimentalSerializationApi::class)
class PrometheusDawnConfig
private constructor(
    private val port: Int = 8099,
    private val url: String? = null,
    private val upstream: String = "https://api.dawn.gg",
    private val prefix: String = "/v2",
    private val verbose: Boolean = false,
    private val pin: Boolean = true,
    private val launcherIpc: Boolean = false,
) {

    fun port() = property("port", port)

    /**
     * The URL Feather is pointed at: the configured one, else the proxy on [port], where it really
     * listens.
     */
    fun url(port: Int) = property("url", url) ?: "http://localhost:$port${prefix()}"

    fun upstream() = property("upstream", upstream)

    fun prefix() = property("prefix", prefix)

    fun verbose() = property("verbose", verbose)

    fun pin() = property("pin", pin)

    /**
     * Keep the game's link to Dawn's launcher. Off by default: with it, the game hands the wardrobe
     * to the launcher, whose wardrobe talks to Dawn's servers, not the proxy.
     */
    fun launcherIpc() = property("launcherIpc", launcherIpc)

    // don't save this one
    fun enabled() = property("enabled", true)

    fun save() {
        // not all JVMs throw a FileAlreadyExistsException
        runCatching { CONFIG_FILE.createParentDirectories() }
        CONFIG_FILE.writeText(JSON.encodeToString(this))
    }

    override fun toString() =
        "PrometheusDawnConfig(port=$port, url=$url, upstream=$upstream, prefix=$prefix, verbose=$verbose, pin=$pin, launcherIpc=$launcherIpc)"

    companion object ConfigFactory {
        private inline fun <reified T> property(name: String, stored: T): T {
            val raw =
                System.getProperty("prometheus.dawn.$name")?.ifBlank { null }
                    ?: System.getenv("PROMETHEUS_DAWN_${name.uppercase()}")?.ifBlank { null }
                    ?: return stored
            return when (T::class) {
                Int::class -> raw.toIntOrNull()
                Boolean::class -> raw.lowercase().toBooleanStrictOrNull()
                else -> raw
            }
                as? T ?: stored
        }

        private val JSON = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
        private val CONFIG_FILE
            get() = DawnFolder.resolve("config.json")

        fun load(): PrometheusDawnConfig {
            runCatching { CONFIG_FILE.createParentDirectories() }
            return if (CONFIG_FILE.isRegularFile()) JSON.decodeFromStream(CONFIG_FILE.inputStream())
            else PrometheusDawnConfig().also { it.save() }
        }
    }
}

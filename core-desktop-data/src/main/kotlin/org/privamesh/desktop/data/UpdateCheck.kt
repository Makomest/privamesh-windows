package org.privamesh.desktop.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.privamesh.chain.SolanaRpcClient
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/**
 * Asking whether a newer build exists.
 *
 * The phones get this from the App Store. A downloaded Windows app has to ask
 * for itself, and that ask is the only request this client makes to anything we
 * run: it reveals an IP address and the fact that PrivaMesh is installed. So it
 * carries nothing else - no account, no install id, no version in the URL - the
 * user can switch it off, and it never downloads or runs anything by itself.
 * An update is a link the user chooses to follow.
 */
class UpdateCheck(
    private val currentVersion: String = installedVersion(),
    private val fetch: (String) -> String? = ::httpGet,
    private val prefs: Preferences = Preferences.userRoot().node("org/privamesh/desktop"),
) {
    /** Where the published version lives. A static file, served with no logging we control. */
    val manifestUrl: String = "https://privamesh.org/desktop/latest.json"

    /** Off means no request is made at all, not a request that is ignored. */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) { prefs.putBoolean(KEY_ENABLED, value); prefs.flush() }

    sealed interface Result {
        data object UpToDate : Result
        data class Available(val version: String, val downloadUrl: String) : Result
        /** The check did not happen or did not answer. Never shown to the user:
         *  a messenger that nags about an unreachable update server is noise. */
        data object Unknown : Result
    }

    fun check(): Result {
        if (!enabled) return Result.Unknown

        val body = runCatching { fetch(manifestUrl) }.getOrNull() ?: return Result.Unknown
        val manifest = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
            ?: return Result.Unknown

        val version = manifest["version"]?.jsonPrimitive?.contentOrNull() ?: return Result.Unknown
        val url = manifest["url"]?.jsonPrimitive?.contentOrNull() ?: return Result.Unknown

        // Only https, and only our own host. A manifest that could point the
        // download button anywhere would turn this into a delivery channel for
        // whoever gets between the user and the file.
        if (!url.startsWith("https://privamesh.org/")) return Result.Unknown

        return if (isNewer(version, currentVersion)) Result.Available(version, url) else Result.UpToDate
    }

    companion object {
        private const val KEY_ENABLED = "updates.enabled"

        /**
         * What is running right now.
         *
         * Set by the launcher: a jpackage image has no jar manifest to read, and
         * an unknown version must never look newer than what is published.
         */
        fun installedVersion(): String = System.getProperty("privamesh.version") ?: "0.0.0"

        /**
         * Compare two numeric versions, part by part.
         *
         * Anything non-numeric makes the comparison unsafe, so it answers "not
         * newer" - the failure mode is missing an update, not pushing a downgrade.
         */
        fun isNewer(candidate: String, installed: String): Boolean {
            val a = parts(candidate) ?: return false
            val b = parts(installed) ?: return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        private fun parts(version: String): List<Int>? =
            version.split(".").map { it.toIntOrNull() ?: return null }
                .takeIf { it.isNotEmpty() }
    }
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNull(): String? =
    content.takeIf { it.isNotBlank() }

private val http: OkHttpClient by lazy {
    SolanaRpcClient.defaultHttpClient().newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
}

private fun httpGet(url: String): String? =
    http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }

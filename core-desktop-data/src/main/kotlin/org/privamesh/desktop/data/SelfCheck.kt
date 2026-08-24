package org.privamesh.desktop.data

import org.privamesh.crypto.SecretRead
import javax.net.ssl.SSLContext
import kotlin.io.path.createTempDirectory

/**
 * What the packaged app checks about the machine it landed on.
 *
 * A jpackage build ships a stripped runtime, and the parts this client leans on
 * are exactly the ones jlink is happy to drop: JDBC for SQLite, TLS for the
 * Solana node, JNA for DPAPI. Each of those fails at the moment it is first
 * needed - which is after onboarding, holding the only copy of someone's
 * recovery phrase. Running `PrivaMesh.exe --self-check` proves the install
 * before anyone trusts an account to it.
 *
 * Nothing here touches the real account: it works in a temporary directory and
 * deletes it afterwards.
 */
object SelfCheck {

    data class Check(val name: String, val ok: Boolean, val detail: String)

    fun run(): List<Check> = listOf(
        runtime(),
        storage(),
        secrets(),
        tls(),
    )

    /** Print a report and return the exit code the launcher should use. */
    fun report(): Int {
        val checks = run()
        checks.forEach { println("${if (it.ok) "ok  " else "FAIL"}  ${it.name}: ${it.detail}") }
        val failed = checks.count { !it.ok }
        println(if (failed == 0) "\nAll checks passed." else "\n$failed check(s) failed.")
        return if (failed == 0) 0 else 1
    }

    private fun runtime() = Check(
        name = "runtime",
        ok = true,
        detail = "Java ${System.getProperty("java.version")} on " +
            "${System.getProperty("os.name")} ${System.getProperty("os.arch")}, " +
            "app version ${UpdateCheck.installedVersion()}",
    )

    /** SQLite through JDBC: needs java.sql, which jlink drops unless asked for. */
    private fun storage(): Check {
        val dir = createTempDirectory("privamesh-selfcheck")
        return try {
            DesktopStore(dir).use { store ->
                store.db.schemaQueries.contactsForOwner("selfcheck").executeAsList()
            }
            Check("storage", true, "SQLite opened and queried")
        } catch (t: Throwable) {
            Check("storage", false, "${t::class.simpleName}: ${t.message}")
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    /**
     * The secret store, round-tripped.
     *
     * On Windows this is the first time DPAPI actually runs, and it is the one
     * failure that would leave someone with an account they cannot reopen.
     */
    private fun secrets(): Check {
        val dir = createTempDirectory("privamesh-selfcheck-secrets")
        val kind = if (SecretStores.isWindows) "DPAPI" else "development store (NOT Windows)"
        return try {
            val store = SecretStores.forThisPlatform(dir)
            val value = "self-check".toByteArray()
            if (!store.write("selfcheck", value)) {
                return Check("secrets", false, "$kind refused to write")
            }
            when (val read = store.read("selfcheck")) {
                is SecretRead.Found ->
                    if (read.value.contentEquals(value)) Check("secrets", true, "$kind sealed and unsealed")
                    else Check("secrets", false, "$kind returned different bytes")
                SecretRead.Missing -> Check("secrets", false, "$kind wrote nothing")
                is SecretRead.Unavailable -> Check("secrets", false, "$kind could not unseal: ${read.reason}")
            }
        } catch (t: Throwable) {
            Check("secrets", false, "${t::class.simpleName}: ${t.message}")
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    /** TLS, without contacting anyone: the ciphers have to exist in the image. */
    private fun tls(): Check = try {
        val context = SSLContext.getInstance("TLSv1.3")
        context.init(null, null, null)
        val suites = context.socketFactory.supportedCipherSuites.size
        Check("tls", suites > 0, "TLSv1.3 available, $suites cipher suites")
    } catch (t: Throwable) {
        Check("tls", false, "${t::class.simpleName}: ${t.message}")
    }
}

/** [DesktopStore] holds a SQLite connection, so the check closes it explicitly. */
private inline fun <T> DesktopStore.use(block: (DesktopStore) -> T): T =
    try { block(this) } finally { runCatching { close() } }


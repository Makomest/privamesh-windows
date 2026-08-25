package org.privamesh.desktop.data

import com.sun.jna.platform.win32.Crypt32Util
import org.privamesh.crypto.SecretRead
import org.privamesh.crypto.SecretStore
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/**
 * Where the desktop keeps its secrets: the recovery phrase, the messaging keys,
 * the fee wallet key and the passcode hash.
 *
 * A phone has a Secure Enclave. A PC does not, and pretending otherwise would be
 * the worst option. What Windows does offer is DPAPI: the OS encrypts a blob with
 * a key derived from the logged-in Windows account, so another user on the same
 * machine cannot read it and a copied file is useless elsewhere. It does NOT stop
 * malware running as that user - that limit is real and the UI has to say so.
 *
 * The dev store below exists so the app can be built and run on a developer's
 * machine. It is deliberately loud about being unsafe rather than quietly
 * pretending to protect anything.
 */
object SecretStores {
    /** True when running on Windows, where DPAPI is available. */
    val isWindows: Boolean get() = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    /** The store to use on this machine. */
    fun forThisPlatform(root: Path): SecretStore =
        if (isWindows) DpapiSecretStore(root) else DevSecretStore(root)
}

/**
 * Windows: each value is sealed with DPAPI and written as a file.
 *
 * Sealing per value rather than per file keeps the failure contained - one
 * unreadable entry does not take the rest of the account with it.
 */
class DpapiSecretStore(private val root: Path) : SecretStore {

    private fun file(key: String): Path = root.resolve("$key.dpapi")

    override fun read(key: String): SecretRead {
        val path = file(key)
        if (!Files.exists(path)) return SecretRead.Missing
        return try {
            SecretRead.Found(Crypt32Util.cryptUnprotectData(Files.readAllBytes(path)))
        } catch (t: Throwable) {
            // Present but unreadable: a different Windows account, a restored
            // profile, or a corrupt file. NOT the same as missing, and reporting
            // it as missing is how an app offers to create a passcode over one
            // that already exists.
            SecretRead.Unavailable("DPAPI could not unseal $key", t)
        }
    }

    override fun write(key: String, value: ByteArray): Boolean = try {
        // Created on write rather than once at startup: a wipe deletes the whole
        // account directory, and this store outlives it - the next thing the user
        // does is create an account, which writes here.
        Files.createDirectories(root)
        Files.write(file(key), Crypt32Util.cryptProtectData(value))
        true
    } catch (t: Throwable) {
        false
    }

    override fun delete(key: String) {
        try { Files.deleteIfExists(file(key)) } catch (_: Throwable) {}
    }
}

/**
 * Development only: plain files with owner-only permissions.
 *
 * This is NOT protection, it is convenience for building on a machine that has no
 * DPAPI. [SecretStores.forThisPlatform] never selects it on Windows, and the
 * marker file makes it obvious what happened if one of these directories ever
 * turns up on a user's machine.
 */
class DevSecretStore(private val root: Path) : SecretStore {

    /**
     * Make the directory and drop the warning in it.
     *
     * Called on every write rather than once in `init`, because a wipe deletes the
     * account directory out from under this store and the very next thing the user
     * does is create an account.
     */
    private fun prepare() {
        Files.createDirectories(root)
        val warning = root.resolve("INSECURE-DEV-STORE.txt")
        if (!Files.exists(warning)) {
            Files.write(warning, """
                These files are NOT encrypted.

                This store is used when the app runs somewhere without DPAPI, which
                means a developer machine. On Windows the app uses DPAPI instead.
                If you are seeing this on a real installation, something is wrong:
                delete this folder and report it.
            """.trimIndent().toByteArray())
        }
    }

    private fun file(key: String): Path = root.resolve("$key.bin")

    override fun read(key: String): SecretRead {
        val path = file(key)
        if (!Files.exists(path)) return SecretRead.Missing
        return try {
            SecretRead.Found(Files.readAllBytes(path))
        } catch (t: Throwable) {
            SecretRead.Unavailable("could not read $key", t)
        }
    }

    override fun write(key: String, value: ByteArray): Boolean = try {
        prepare()
        val path = file(key)
        Files.write(path, value)
        runCatching {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
        }
        true
    } catch (t: Throwable) {
        false
    }

    override fun delete(key: String) {
        try { Files.deleteIfExists(file(key)) } catch (_: Throwable) {}
    }
}

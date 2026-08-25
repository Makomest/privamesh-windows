package org.privamesh.desktop.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import org.privamesh.crypto.AttemptStore
import org.privamesh.desktop.db.PrivaMeshDb
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.prefs.Preferences

/**
 * Everything the desktop keeps on disk, in one place.
 *
 * Windows convention is %APPDATA%\PrivaMesh; elsewhere (a developer machine) it
 * lands under the user's home so a build never scatters files across the system.
 */
class DesktopStore(val root: Path) {

    val db: PrivaMeshDb
    private val driver: SqlDriver

    /** Secrets: DPAPI on Windows, the loud dev store elsewhere. */
    val secrets = SecretStores.forThisPlatform(root.resolve("secrets"))

    /** Brute-force counters. Not secrets - they only need to survive a restart. */
    private val attemptStore = PreferencesAttemptStore(root)
    val attempts: AttemptStore = attemptStore

    init {
        Files.createDirectories(root)
        val dbFile = root.resolve("privamesh.db")
        val fresh = !Files.exists(dbFile)

        driver = JdbcSqliteDriver(
            "jdbc:sqlite:${dbFile.toAbsolutePath()}",
            Properties().apply {
                // Foreign keys are OFF by default in SQLite, which would silently
                // leave messages behind when a contact is deleted.
                put("foreign_keys", "true")
            },
        )
        if (fresh) PrivaMeshDb.Schema.create(driver)
        db = PrivaMeshDb(driver)
    }

    fun close() = driver.close()

    /**
     * Delete everything: database, secrets and counters.
     *
     * "Reset account" has to leave nothing recoverable, so this removes the whole
     * directory rather than emptying tables - a vacuumed SQLite file can still
     * hold readable pages.
     */
    fun wipe() {
        close()
        root.toFile().deleteRecursively()
        // The counters live in Preferences, outside the directory that was just
        // removed. Left behind, a wiped install would start life inside someone
        // else's cooldown - and after a duress wipe that is a tell.
        attemptStore.forget()
    }

    companion object {
        /** %APPDATA%\PrivaMesh on Windows, ~/.privamesh elsewhere. */
        fun defaultRoot(): Path {
            val appData = System.getenv("APPDATA")
            return if (SecretStores.isWindows && !appData.isNullOrBlank()) {
                Path.of(appData, "PrivaMesh")
            } else {
                Path.of(System.getProperty("user.home"), ".privamesh")
            }
        }
    }
}

/**
 * Attempt counters in the platform preference store.
 *
 * Kept out of the database on purpose: a throttle that resets when someone
 * deletes the database file is not a throttle. Kept per store rather than per
 * machine, so two accounts on one PC do not share a cooldown.
 */
private class PreferencesAttemptStore(root: Path) : AttemptStore {
    private val prefs = Preferences.userRoot()
        .node("org/privamesh/desktop/attempts")
        .node(nodeNameFor(root))

    /** Remove the counters entirely, for a wipe. */
    fun forget() {
        runCatching { prefs.removeNode() }
        runCatching { prefs.flush() }
    }

    override var failedAttempts: Int
        get() = prefs.getInt(KEY_ATTEMPTS, 0)
        set(value) { prefs.putInt(KEY_ATTEMPTS, value); prefs.flush() }

    override var lockedUntilEpochMillis: Long
        get() = prefs.getLong(KEY_LOCK_UNTIL, 0L)
        set(value) { prefs.putLong(KEY_LOCK_UNTIL, value); prefs.flush() }

    private companion object {
        const val KEY_ATTEMPTS = "passcode.failedAttempts"
        const val KEY_LOCK_UNTIL = "passcode.lockedUntil"

        /**
         * A stable, legal node name for a path.
         *
         * Preferences node names cannot contain a slash and are capped in length,
         * so the path is hashed rather than used directly.
         */
        fun nodeNameFor(root: Path): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(root.toAbsolutePath().toString().toByteArray())
            return digest.take(8).joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
        }
    }
}

package org.privamesh.desktop.data

import java.util.prefs.Preferences

/**
 * How long the app may sit untouched before it locks itself.
 *
 * A desktop is left alone far more often than a phone - someone walks away from
 * an unlocked machine in a way they never walk away from an unlocked phone - so
 * this matters more here than it does on iOS.
 *
 * The setting is only meaningful while a passcode exists. With none set there is
 * nothing to lock to, and the app says so rather than pretending to protect
 * anything.
 */
class AutoLock(
    private val prefs: Preferences = Preferences.userRoot().node("org/privamesh/desktop"),
) {
    /** The choices offered, in the order they are shown. */
    enum class After(val minutes: Int, val label: String) {
        ONE(1, "1 minute"),
        FIVE(5, "5 minutes"),
        FIFTEEN(15, "15 minutes"),
        HOUR(60, "1 hour"),
        NEVER(0, "Never"),
        ;

        val millis: Long get() = minutes * 60_000L
    }

    /**
     * Default is five minutes rather than off.
     *
     * A default of "never" means the people who most need this never find it,
     * and five minutes costs an occasional re-entry rather than a lost account.
     */
    var after: After
        get() = runCatching { After.valueOf(prefs.get(KEY, After.FIVE.name)) }.getOrDefault(After.FIVE)
        set(value) {
            prefs.put(KEY, value.name)
            prefs.flush()
        }

    val isEnabled: Boolean get() = after != After.NEVER

    /** True when [idleMillis] of no input means the app should lock now. */
    fun shouldLock(idleMillis: Long): Boolean {
        val limit = after.millis
        return limit > 0 && idleMillis >= limit
    }

    private companion object {
        const val KEY = "autoLock.after"
    }
}

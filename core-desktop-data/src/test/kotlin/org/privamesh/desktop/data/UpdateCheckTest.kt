package org.privamesh.desktop.data

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The update check, without a network.
 *
 * Two things are worth testing here and neither is "does it parse JSON": that a
 * manifest cannot point the download anywhere but our own host, and that every
 * unclear answer means "stay put" rather than "there is an update".
 */
class UpdateCheckTest {

    /** A node of its own, so a test run cannot flip the real setting. */
    private fun scratchPrefs(): Preferences =
        Preferences.userRoot().node("org/privamesh/desktop/test-${System.nanoTime()}")

    private fun check(
        installed: String = "1.0.0",
        body: String?,
    ): UpdateCheck.Result = UpdateCheck(
        currentVersion = installed,
        fetch = { body },
        prefs = scratchPrefs(),
    ).check()

    @Test
    fun `a newer published version is offered`() {
        val result = check(
            body = """{"version":"1.1.0","url":"https://privamesh.org/desktop/PrivaMesh-1.1.0.exe"}""",
        )
        assertEquals(
            UpdateCheck.Result.Available("1.1.0", "https://privamesh.org/desktop/PrivaMesh-1.1.0.exe"),
            result,
        )
    }

    @Test
    fun `the same version is not an update`() {
        val result = check(body = """{"version":"1.0.0","url":"https://privamesh.org/d.exe"}""")
        assertEquals(UpdateCheck.Result.UpToDate, result)
    }

    /** A rolled-back manifest must never walk someone down to an older build. */
    @Test
    fun `an older published version is not offered`() {
        val result = check(installed = "2.0.0", body = """{"version":"1.9.9","url":"https://privamesh.org/d.exe"}""")
        assertEquals(UpdateCheck.Result.UpToDate, result)
    }

    /**
     * The download URL comes from a file we serve, so it is still input. If it
     * could name any host, this check becomes a way to hand someone a different
     * binary than the one they think they are installing.
     */
    @Test
    fun `a download pointed anywhere else is refused`() {
        listOf(
            "http://privamesh.org/d.exe",              // no TLS
            "https://privamesh.org.evil.test/d.exe",   // lookalike host
            "https://example.com/d.exe",
            "file:///C:/Windows/System32/calc.exe",
        ).forEach { url ->
            assertEquals(
                UpdateCheck.Result.Unknown,
                check(body = """{"version":"9.9.9","url":"$url"}"""),
                "accepted a download from $url",
            )
        }
    }

    @Test
    fun `an unreachable or unreadable manifest says nothing`() {
        assertEquals(UpdateCheck.Result.Unknown, check(body = null))
        assertEquals(UpdateCheck.Result.Unknown, check(body = "not json"))
        assertEquals(UpdateCheck.Result.Unknown, check(body = """{"url":"https://privamesh.org/d.exe"}"""))
        assertEquals(UpdateCheck.Result.Unknown, check(body = """{"version":"1.1.0"}"""))
    }

    /** Off has to mean no request at all, not a request whose answer is dropped. */
    @Test
    fun `switching it off stops the request being made`() {
        var asked = false
        val update = UpdateCheck(
            currentVersion = "1.0.0",
            fetch = { asked = true; """{"version":"2.0.0","url":"https://privamesh.org/d.exe"}""" },
            prefs = scratchPrefs(),
        )
        update.enabled = false

        assertEquals(UpdateCheck.Result.Unknown, update.check())
        assertFalse(asked, "no request may leave the machine when checks are off")
    }

    @Test
    fun `version comparison handles missing and odd parts`() {
        assertTrue(UpdateCheck.isNewer("1.0.1", "1.0.0"))
        assertTrue(UpdateCheck.isNewer("1.1", "1.0.9"))
        assertTrue(UpdateCheck.isNewer("1.0.0", "0.9.9"))
        assertFalse(UpdateCheck.isNewer("1.0", "1.0.0"))
        // Windows installer versions are numeric. Anything else is unsafe to
        // compare, so it counts as "not newer".
        assertFalse(UpdateCheck.isNewer("1.1.0-beta", "1.0.0"))
        assertFalse(UpdateCheck.isNewer("latest", "1.0.0"))
    }

    /** An unknown running version must not make everything look like an update. */
    @Test
    fun `an unset version reads as the lowest possible`() {
        assertEquals("0.0.0", UpdateCheck.installedVersion())
    }
}

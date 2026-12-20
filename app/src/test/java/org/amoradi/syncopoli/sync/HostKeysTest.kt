package org.amoradi.syncopoli.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostKeysTest {
    // A known_hosts key and the fingerprint dropbear printed for the same server.
    private val key = "AAAAC3NzaC1lZDI1NTE5AAAAIAo6PxAhxfvZ/zWRMRLFKu8UtyKZy+RjBNW8a8oUnbVj"
    private val fp = "c9:3c:dd:e6:41:29:cb:de:0e:78:c9:55:52:96:84:ee:db:3d:45:fa"
    private val other = "e0:2e:92:de:1f:cc:a3:6a:5f:e0:5c:7a:27:74:3c:2b:93:e7:71:50"

    @Test
    fun fingerprintMatchesDropbear() {
        assertEquals(fp, HostKeys.fingerprintOf(key))
        assertEquals(null, HostKeys.fingerprintOf("not base64!"))
    }

    @Test
    fun newWhenHostIsUnknown() {
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(listOf("other.host ssh-ed25519 $key"), "nas", fp))
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(emptyList(), "nas", fp))
    }

    @Test
    fun trustedWhenStoredKeyMatches() {
        assertEquals(HostKeys.Status.Trusted(fp), HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", fp))
        // Case doesn't matter when comparing.
        assertTrue(HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", fp.uppercase()) is HostKeys.Status.Trusted)
    }

    @Test
    fun changedListsTheOldFingerprint() {
        assertEquals(
            HostKeys.Status.Changed(other, listOf(fp)),
            HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", other),
        )
    }

    @Test
    fun hostMatchIsExactNotPrefix() {
        // "nas" must not pick up the entry for "nas2".
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(listOf("nas2 ssh-ed25519 $key"), "nas", fp))
    }

    @Test
    fun malformedLinesAreIgnored() {
        assertEquals(emptyList<String>(), HostKeys.fingerprintsFor(listOf("nas", "nas ssh-ed25519", "nas ssh-ed25519 ***"), "nas"))
    }
}

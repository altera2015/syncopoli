package org.amoradi.syncopoli.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostKeysTest {
    // Two server keys and their fingerprints as "ssh-keygen -l" prints them.
    private val key = "AAAAC3NzaC1lZDI1NTE5AAAAIAo6PxAhxfvZ/zWRMRLFKu8UtyKZy+RjBNW8a8oUnbVj"
    private val fp = "SHA256:ks8wZFRr3uB14CU7kW/nTnI9QAgFyGwW3kQk+GDBtLE"
    private val rsaKey = "AAAAB3NzaC1yc2EAAAADAQABAAABAQCjJ1FMoPgqusIrKgePjKBp2h4rWhpfB3l4pd2pcvKnIxFDGzXzw1n18K0LKyW/lVpFs/1m64vmFxNFANyhivGpAKaoyVZehQXNFMnepEOWvMZgObo2GAZ7gYutuiE0xhCkLClj+ACdyx15vYcHxr/mSRk6iTRP2kcChxyvr3PxXVyBtKlgSgQV0egIWWxjzs+ZIGlAjc8tOJXy0YbIrHD53avjIp+rqm1EjrCC8b6gJCx0GsyNz+mEMRM+r9/Y7a9jCxgPVq04AkdmQf/ErxHkE/5L0xjuStYaPB4QJHFmTYSThXph4DGjzMWQXoICk4ARPlgkvwEUcdh2rK51KmJN"
    private val rsaFp = "SHA256:vkaTkpEQACJ50D5kgyJ8M6eaEH5rbPUE8jrvaXFdhjM"

    @Test
    fun fingerprintMatchesSshKeygen() {
        assertEquals(fp, HostKeys.fingerprintOf(key))
        assertEquals(rsaFp, HostKeys.fingerprintOf(rsaKey))
        assertNull(HostKeys.fingerprintOf("not base64!"))
    }

    @Test
    fun readsWhatDropbearPrintsForMinusC() {
        val out = "\nHost 'nas'\nFingerprint: $fp\nHostkey: $key\nExited: Got fingerprint\n"
        assertEquals(HostKeys.Result.Fingerprint(fp, key), HostKeys.parseKeyReport(out))
        assertNull(HostKeys.parseKeyReport("Exited: Error connecting: Connection refused"))
        // Without the key line the fingerprint is still reported, but there's nothing to save.
        assertEquals(HostKeys.Result.Fingerprint(fp, null), HostKeys.parseKeyReport("Fingerprint: $fp\n"))
    }

    @Test
    fun knownHostsLineUsesTheKeyTypeFromTheBlob() {
        assertEquals("nas ssh-ed25519 $key", HostKeys.knownHostsLine("nas", key))
        assertEquals("ssh-rsa", HostKeys.keyTypeOf(rsaKey))
        assertNull(HostKeys.knownHostsLine("nas", "AAAA"))
        assertNull(HostKeys.keyTypeOf("not base64!"))
    }

    @Test
    fun newWhenHostIsUnknown() {
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(listOf("other.host ssh-ed25519 $key"), "nas", fp))
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(emptyList(), "nas", fp))
    }

    @Test
    fun trustedWhenStoredKeyMatches() {
        assertEquals(HostKeys.Status.Trusted(fp), HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", fp))
        // Base64 is case-sensitive: a fingerprint differing only in case is a different key.
        assertTrue(HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", fp.lowercase()) is HostKeys.Status.Changed)
    }

    @Test
    fun changedListsTheOldFingerprint() {
        assertEquals(
            HostKeys.Status.Changed(rsaFp, listOf(fp)),
            HostKeys.statusFor(listOf("nas ssh-ed25519 $key"), "nas", rsaFp),
        )
    }

    @Test
    fun keysSavedByOlderVersionsStillCount() {
        // Older versions stored the same "host type base64" lines; only the displayed
        // fingerprint changed (SHA-1 then, SHA-256 now).
        assertEquals(HostKeys.Status.Trusted(rsaFp), HostKeys.statusFor(listOf("nas ssh-rsa $rsaKey"), "nas", rsaFp))
    }

    @Test
    fun hostMatchIsExactNotPrefix() {
        assertEquals(HostKeys.Status.New(fp), HostKeys.statusFor(listOf("nas2 ssh-ed25519 $key"), "nas", fp))
    }

    @Test
    fun malformedLinesAreIgnored() {
        assertEquals(emptyList<String>(), HostKeys.fingerprintsFor(listOf("nas", "nas ssh-ed25519", "nas ssh-ed25519 ***"), "nas"))
    }
}

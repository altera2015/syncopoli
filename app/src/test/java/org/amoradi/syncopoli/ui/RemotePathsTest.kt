package org.amoradi.syncopoli.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemotePathsTest {
    @Test
    fun childPaths() {
        assertEquals("photos", RemotePaths.child("", "photos"))
        assertEquals("/srv", RemotePaths.child("/", "srv"))
        assertEquals("/srv/my album", RemotePaths.child("/srv", "my album"))
    }

    @Test
    fun parentsOverSsh() {
        assertEquals("/srv", RemotePaths.parent("/srv/photos", ssh = true))
        assertEquals("/", RemotePaths.parent("/srv", ssh = true))
        assertNull("top of the filesystem goes back to the start choice", RemotePaths.parent("/", ssh = true))
        assertEquals("Photos", RemotePaths.parent("Photos/2024", ssh = true))
        assertEquals("", RemotePaths.parent("Photos", ssh = true))
        assertNull(RemotePaths.parent("", ssh = true))
    }

    @Test
    fun parentsForDaemonModules() {
        assertEquals("photos", RemotePaths.parent("photos/2024", ssh = false))
        assertEquals("", RemotePaths.parent("photos", ssh = false))
        assertNull("no Up above the module list", RemotePaths.parent("", ssh = false))
    }

    @Test
    fun whereTheBrowserOpensForATypedValue() {
        assertNull(RemotePaths.start("", ssh = true))
        assertEquals("", RemotePaths.start("", ssh = false))
        assertEquals("Photos", RemotePaths.start("~/Photos/", ssh = true))
        assertEquals("", RemotePaths.start("~", ssh = true))
        assertEquals("/srv/photos", RemotePaths.start("/srv/photos/", ssh = true))
    }

    @Test
    fun homeIsStoredAsDot() {
        assertEquals(".", RemotePaths.stored(""))
        assertEquals("Photos", RemotePaths.stored("Photos"))
    }

    @Test
    fun labels() {
        assertEquals("~/Photos", RemotePaths.label("Photos", ssh = true))
        assertEquals("photos/2024", RemotePaths.label("photos/2024", ssh = false))
        assertEquals("/srv/photos", RemotePaths.label("/srv/photos", ssh = true))
    }
}

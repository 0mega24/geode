package dev.omega24.geode

import dev.omega24.geode.game.ProfileFolders
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileFoldersTest {
    private val root = createTempDirectory("geode")
    private var folders = ProfileFolders(root)

    @Test
    fun `the first one keeps the folder with only the name`() {
        assertEquals("Coconut", folders.of("Coconut", ME, null))
        assertEquals("Coconut", folders.of("Coconut", ME, OLD))
        assertEquals("Coconut", folders.of("Coconut", ME, null))
    }

    @Test
    fun `another account has a folder of its own, before and after its id is known`() {
        folders.of("Coconut", ME, OLD)
        assertEquals("Coconut-bbbb2222", folders.of("Coconut", ALT, null))
        assertEquals("Coconut-bbbb2222", folders.of("Coconut", ALT, OLD))
        assertEquals("Coconut", folders.of("Coconut", ME, null))
    }

    @Test
    fun `a new profile with the name of an old one starts empty`() {
        folders.of("Coconut", ME, OLD)
        assertEquals("Coconut-dddd4444", folders.of("Coconut", ME, NEW))
        assertEquals("Coconut-dddd4444", folders.of("Coconut", ME, null))
        assertEquals("Coconut", folders.of("Coconut", ME, OLD))
    }

    @Test
    fun `it is the same after a restart`() {
        folders.of("Coconut", ME, OLD)
        folders.of("Coconut", ME, NEW)
        folders = ProfileFolders(root)
        assertEquals("Coconut-dddd4444", folders.of("Coconut", ME, null))
        assertEquals("Coconut", folders.of("Coconut", ME, OLD))
        assertEquals("Apple", folders.of("Apple", ME, null))
    }

    private companion object {
        const val ME = "aaaa1111-0000-0000-0000-000000000000"
        const val ALT = "bbbb2222-0000-0000-0000-000000000000"
        const val OLD = "cccc3333-0000-0000-0000-000000000000"
        const val NEW = "dddd4444-0000-0000-0000-000000000000"
    }
}

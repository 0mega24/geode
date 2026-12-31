package dev.omega24.geode

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Both mistakes work until the first swap in an open game, and then the old code runs on beside the new one. */
class LoaderTest {
    private fun lines(
        folder: String,
    ) = File(folder).walk().filter { it.extension in listOf("kt", "java") }.flatMap { file ->
        file.readLines().map { "${file.name}: ${it.trim()}" }
    }

    @Test
    fun `the loader and the mixins name nothing that can be swapped`() {
        val own = Regex("""dev\.omega24\.geode\.(?!loader\b|mixin\b|Geode")\w""")
        val all = lines("src/client/java")
        assertEquals(emptyList(), all.filter { own.containsMatchIn(it) }.toList())
    }

    @Test
    fun `nothing that can be swapped registers with Fabric by itself`() {
        // An event of one open screen goes with the screen, so `(screen).register` is right.
        val bare =
            Regex("""\b[A-Z]\w*\.[A-Z][A-Z_]+\.register\b|\b(HudElementRegistry|ResourceLoader|KeyMappingHelper)\.""")
        val all = lines("src/client/kotlin") + lines("modules")
        assertEquals(emptyList(), all.filter { bare.containsMatchIn(it) }.toList())
    }
}

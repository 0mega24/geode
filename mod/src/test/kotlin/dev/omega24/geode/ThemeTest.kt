package dev.omega24.geode

import dev.omega24.geode.hud.Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeTest {
    @AfterTest
    fun back() = Theme.use(Theme.DARK)

    @Test
    fun `the name of each colour can be read in every theme`() {
        for (theme in Theme.all()) {
            Theme.use(theme)
            // A dark blue and a pale yellow stand for a colour of your own.
            for (color in Theme.names.map { Theme.named(it)!! } + 0xFF101040.toInt() + 0xFFFFFFC0.toInt()) {
                val ratio = Theme.contrast(Theme.readable(color), Theme.ground)
                assertTrue(ratio >= 3f, "%08x in %s has only %.1f".format(color, theme, ratio))
            }
        }
    }

    @Test
    fun `a colour that can be read stays as it is`() {
        Theme.use(Theme.DARK)
        for (name in Theme.names) assertEquals(Theme.named(name), Theme.readable(Theme.named(name)!!), name)
    }
}

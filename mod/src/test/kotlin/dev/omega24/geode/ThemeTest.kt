package dev.omega24.geode

import dev.omega24.geode.hud.Theme
import org.junit.jupiter.api.TestFactory
import kotlin.test.AfterTest

class ThemeTest {
    @AfterTest
    fun back() = Theme.use(Theme.DARK)

    @TestFactory
    fun `the name of each colour can be read in every theme`() = each(Theme.all()) { theme ->
        Theme.use(theme)
        // A dark blue and a pale yellow stand for a colour of your own.
        val colors = Theme.names.map { Theme.named(it)!! } + 0xFF101040.toInt() + 0xFFFFFFC0.toInt()
        colors
            .filter { Theme.contrast(Theme.readable(it), Theme.ground) < 3f }
            .map { "%08x".format(it) }
            .ifEmpty { null }
            ?.toString()
    }

    @TestFactory
    fun `a colour that can be read stays as it is`() = each(Theme.names) { name ->
        Theme.use(Theme.DARK)
        name.takeIf { Theme.named(it) != Theme.readable(Theme.named(it)!!) }
    }

    @TestFactory
    fun `a colour in a file has its alpha at the end`() = table(
        "#12121670" gives 0x70121216,
        "#FFB84D" gives 0xFFFFB84D.toInt(),
        "orange" gives null,
        rule = Theme::parse,
    )
}

package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import kotlin.test.Test
import kotlin.test.assertEquals

class SignalTest {
    /** The menus and the world send hundreds of these a picture. */
    @Test
    fun `a value is made only while somebody listens`() {
        val signal = Signal<Int>()
        val heard = mutableListOf<Int>()
        var made = 0
        signal.sendIfHeard { ++made }
        val scope = Scope("test").apply { signal.listen { heard += it } }
        signal.sendIfHeard { ++made }
        scope.stop()
        signal.sendIfHeard { ++made }
        assertEquals(listOf(1), heard)
        assertEquals(1, made)
    }
}

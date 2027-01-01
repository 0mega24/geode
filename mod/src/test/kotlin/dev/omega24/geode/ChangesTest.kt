package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.module.gamehud.Changes
import org.junit.jupiter.api.TestFactory

/** What two action bars say about your health and mana. */
class ChangesTest {
    private fun bar(health: Int?, mana: Int?, most: Int = 1000) =
        ActionBar(health = health?.let { NowAndMax(it, most) }, mana = mana?.let { NowAndMax(it, 500) })

    @TestFactory
    fun `changes from five percent on count`() = table(
        Case("the first one", listOf(bar(900, 500)), null),
        Case("a hit", listOf(bar(900, 500), bar(700, 500)), "DAMAGE 20"),
        Case("healing", listOf(bar(700, 500), bar(800, 500)), "HEALING 10"),
        Case("mana for an ability", listOf(bar(900, 500), bar(900, 400)), "MANA 20"),
        Case("mana that comes back", listOf(bar(900, 400), bar(900, 500)), "MANA 20"),
        Case("a hit and mana at once", listOf(bar(900, 500), bar(700, 100)), "DAMAGE 20"),
        Case("too little", listOf(bar(900, 500), bar(880, 490)), null),
        Case("other armor", listOf(bar(900, 500), bar(1800, 500, most = 2000)), null),
        Case("a bar without health between", listOf(bar(900, 500), bar(null, 500), bar(700, 500)), "DAMAGE 20"),
        Case("nothing known", listOf(bar(null, null), bar(null, null)), null),
    ) { bars ->
        val changes = Changes()
        bars.map { changes.read(it, 5) }.last()?.let { (change, share) -> "$change ${Math.round(share * 100)}" }
    }
}

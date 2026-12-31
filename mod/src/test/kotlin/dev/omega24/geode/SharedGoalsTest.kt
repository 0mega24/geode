package dev.omega24.geode

import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.OwnedItems
import dev.omega24.geode.together.SeenChest
import dev.omega24.geode.together.SharedGoal
import dev.omega24.geode.together.SharedGoals
import org.junit.jupiter.api.TestFactory

/** What the goal line shows between two answers of the server: the sum and my part of it. */
class SharedGoalsTest {
    private val gaining = goal(GoalCounting.GAINED, 0, 0)
    private val owning = goal(GoalCounting.OWNED, 0, 0)

    private fun goal(counts: GoalCounting, have: Long, mine: Long, state: GoalMembership = GoalMembership.JOINED) =
        SharedGoal(
            "00000000-0000-4000-8000-0000000000f1",
            "00000000-0000-4000-8000-00000000000a",
            counts,
            1,
            state,
            mapOf(LEATHER to 512),
            mapOf(LEATHER to have),
            mapOf(LEATHER to mine),
            listOf(),
        )

    private fun own(at: Long, carried: Long, chest: Long) =
        OwnedItems(at, mapOf(LEATHER to carried), mapOf(CHEST to SeenChest(at, mapOf(LEATHER to chest))))

    /** The server hears my report and answers with this sum and this part of mine. */
    private fun SharedGoals.answer(have: Long, mine: Long, onTheWay: SharedGoals.() -> Unit = {}) {
        val report = reports.values.single()
        onTheWay()
        answered(report, goal(all.single().counts, have, mine))
    }

    private fun after(name: String, vararg steps: SharedGoals.() -> Unit, result: List<Long>?) =
        Case(name, steps.toList(), result)

    @TestFactory
    fun `the sum and my part`() = table(
        after("no answer yet", { hear(listOf(gaining)) }, { gained(LEATHER, 5) }, result = null),
        after("the first answer", { hear(listOf(gaining)) }, { answer(100, 0) }, result = listOf(100, 0)),
        after(
            "mine counts on without the server",
            { hear(listOf(gaining)) },
            { answer(100, 0) },
            { gained(LEATHER, 5) },
            result = listOf(105, 5),
        ),
        after(
            "gained while the report was on its way",
            { hear(listOf(gaining)) },
            { gained(LEATHER, 5) },
            { answer(105, 5) { gained(LEATHER, 2) } },
            result = listOf(107, 7),
        ),
        after(
            "the server knows more of me",
            { hear(listOf(gaining)) },
            { gained(LEATHER, 5) },
            { answer(240, 140) { gained(LEATHER, 2) } },
            { gained(LEATHER, 1) },
            result = listOf(243, 143),
        ),
        after(
            "another item",
            { hear(listOf(gaining)) },
            { answer(100, 0) },
            { gained("FEATHER", 5) },
            result = listOf(100, 0),
        ),
        after(
            "left",
            { hear(listOf(gaining)) },
            { answer(100, 0) },
            { hear(listOf(goal(GoalCounting.GAINED, 0, 0, GoalMembership.LEFT))) },
            { gained(LEATHER, 5) },
            result = null,
        ),
        after(
            "a chest that somebody else has emptied since I looked",
            { owns(own(1, 10, 64)) },
            { hear(listOf(owning)) },
            { answer(74, 10) },
            result = listOf(74, 10),
        ),
        after(
            "I own more than at the last answer",
            { owns(own(1, 10, 64)) },
            { hear(listOf(owning)) },
            { answer(174, 74) },
            { owns(own(2, 30, 64)) },
            result = listOf(194, 94),
        ),
        after(
            "what I own is not known yet",
            { hear(listOf(goal(GoalCounting.OWNED, 174, 74))) },
            result = listOf(174, 74),
        ),
        after(
            "and the first look at it is no news for the server",
            { hear(listOf(goal(GoalCounting.OWNED, 174, 74))) },
            { owns(own(1, 10, 64)) },
            result = listOf(174, 74),
        ),
    ) { steps ->
        val goals = SharedGoals({ it == LEATHER }, { 0 }).apply { steps.forEach { it() } }
        val again = SharedGoals({ it == LEATHER }, { 0 }, goals.save())
        val shown = goals.shown()
        // What I own is looked at anew after a start, so only what was gained is the same at once.
        if (goals.all.single().counts ==
            GoalCounting.GAINED
        ) {
            check(again.shown() == shown) { "another after a new start" }
        }
        shown
    }

    private fun SharedGoals.shown() = progress(gaining.id, LEATHER)?.let { listOf(it.have, it.mine) }

    @TestFactory
    fun `texts that are no item stay out`() = table(
        Case("one of two", mapOf(LEATHER to 5L, "BUY_AT_MY_SHOP" to 1L), listOf(setOf(LEATHER))),
        Case("the only one", mapOf("BUY_AT_MY_SHOP" to 1L), listOf()),
    ) { items ->
        SharedGoals({ it == LEATHER }, { 0 }).apply { hear(listOf(gaining.copy(items = items))) }.all.map {
            it.items.keys
        }
    }

    @TestFactory
    fun `a chest has the same name for a co-op only`() = table(
        Case("the same", "profile" to "chest_1_2_3", true),
        Case("another place", "profile" to "chest_1_2_4", false),
        Case("the same place on another island", "other" to "chest_1_2_3", false),
    ) { (island, place) -> OwnedItems.chestId(island, place) == OwnedItems.chestId("profile", "chest_1_2_3") }

    private companion object {
        const val LEATHER = "LEATHER"
        val CHEST = "c".repeat(32)
    }
}

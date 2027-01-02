package dev.omega24.geode

import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalMember
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.OwnedItems
import dev.omega24.geode.together.SeenChest
import dev.omega24.geode.together.SharedGoal
import dev.omega24.geode.together.SharedGoals
import org.junit.jupiter.api.TestFactory

/** What the goal line shows: the sum and my part of it, and what the server is told of my part. */
class SharedGoalsTest {
    private val joined = GoalMembership.JOINED

    private fun goal(
        counts: GoalCounting,
        vararg members: Pair<String, GoalMember>,
        state: GoalMembership = joined,
    ) = SharedGoal(ID, ANNA, counts, 1, state, mapOf(LEATHER to 512), mapOf(*members))

    private fun gained(amount: Long) = OwnedItems(0, mapOf(LEATHER to amount), mapOf())

    private fun own(at: Long, carried: Long, vararg chests: Triple<String, Long, Long>) = OwnedItems(
        at,
        mapOf(LEATHER to carried),
        chests.associate { (id, read, amount) -> id to SeenChest(read, mapOf(LEATHER to amount)) },
    )

    /** What the server tells at the start of a line: my report too, when it has one. */
    private fun gaining(mine: Long?, ben: Long, benIs: GoalMembership = joined) = goal(
        GoalCounting.GAINED,
        ANNA to GoalMember(joined, mine?.let(::gained)),
        BEN to GoalMember(benIs, gained(ben)),
    )

    private fun owning(mine: OwnedItems?, ben: OwnedItems, benIs: GoalMembership = joined) =
        goal(GoalCounting.OWNED, ANNA to GoalMember(joined, mine), BEN to GoalMember(benIs, ben))

    private fun after(name: String, vararg steps: SharedGoals.() -> Unit, result: List<Long>?) =
        Case(name, steps.toList(), result)

    private fun goals(steps: List<SharedGoals.() -> Unit>, saved: SharedGoals? = null) =
        SharedGoals(ANNA, { it == LEATHER }, { DATE }, saved?.save()).apply { steps.forEach { it() } }

    private fun SharedGoals.shown() = progress(ID, LEATHER)?.let { listOf(it.have, it.mine) }

    /** Also after a new start of the game. */
    private fun shownTwice(steps: List<SharedGoals.() -> Unit>): List<Long>? {
        val goals = goals(steps)
        val shown = goals.shown()
        check(goals(listOf(), goals).shown() == shown) { "another after a new start" }
        return shown
    }

    /** What is said now, and nothing when nothing is due. */
    private fun SharedGoals.said() = next(0, 0)
        ?.data
        ?.asJsonObject
        ?.get("totals")
        ?.asJsonObject
        ?.get(LEATHER)
        ?.asLong

    @TestFactory
    fun `the sum and my part of what is gained`() = table(
        after("nobody has anything", { hear(gaining(null, 0)) }, result = listOf(0, 0)),
        after("mine and theirs", { hear(gaining(null, 100)) }, { gained(LEATHER, 5) }, result = listOf(105, 5)),
        after("another item", { hear(gaining(null, 100)) }, { gained("FEATHER", 5) }, result = listOf(100, 0)),
        after(
            "on a new line the server has what I said",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { said() },
            { gained(LEATHER, 2) },
            { sayAllAgain() },
            { hear(gaining(5, 100)) },
            result = listOf(107, 7),
        ),
        after(
            "what I said got lost",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { said() },
            { sayAllAgain() },
            { hear(gaining(null, 100)) },
            result = listOf(105, 5),
        ),
        after(
            "I played on another PC",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { said() },
            { gained(LEATHER, 2) },
            { sayAllAgain() },
            { hear(gaining(140, 100)) },
            result = listOf(242, 142),
        ),
    ) { steps -> shownTwice(steps) }

    @TestFactory
    fun `the sum when somebody leaves`() = table(
        after(
            "a member without news keeps what they had",
            { hear(gaining(null, 100)) },
            { hear(goal(GoalCounting.GAINED, ANNA to GoalMember(joined, null), BEN to GoalMember(joined, null))) },
            result = listOf(100, 0),
        ),
        after(
            "who left has still gained it",
            { hear(gaining(null, 100, GoalMembership.LEFT)) },
            result = listOf(100, 0),
        ),
        after(
            "I left",
            { hear(gaining(null, 100)) },
            { hear(goal(GoalCounting.GAINED, state = GoalMembership.LEFT)) },
            { gained(LEATHER, 5) },
            result = null,
        ),
        after(
            "I left and came back",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { said() },
            { hear(goal(GoalCounting.GAINED, state = GoalMembership.LEFT)) },
            { hear(gaining(5, 100)) },
            result = listOf(105, 5),
        ),
        after("it ended while I was away", { hear(gaining(null, 100)) }, { keepOnly(listOf()) }, result = null),
    ) { steps -> shownTwice(steps) }

    @TestFactory
    fun `the sum and my part of what is owned`() = table(
        after("not looked at yet", { hear(owning(own(1, 10), own(1, 100))) }, result = listOf(110, 10)),
        after(
            "each carries some",
            { hear(owning(own(1, 10), own(1, 100))) },
            { owns(own(2, 30)) },
            result = listOf(130, 30),
        ),
        after(
            "one chest, seen by both",
            { owns(own(10, 100, Triple(CHEST, 10, 64))) },
            { hear(owning(null, own(11, 1, Triple(CHEST, 11, 64)))) },
            result = listOf(165, 164),
        ),
        after(
            "a chest on another island",
            { owns(own(10, 100, Triple(CHEST, 10, 64))) },
            { hear(owning(null, own(12, 0, Triple("d".repeat(32), 12, 30)))) },
            result = listOf(194, 164),
        ),
        after(
            "the other one has emptied it since I looked",
            { owns(own(10, 100, Triple(CHEST, 10, 64))) },
            { hear(owning(null, own(20, 65, Triple(CHEST, 20, 0)))) },
            result = listOf(165, 100),
        ),
        after(
            "their clock is years ahead, and then I look",
            { hear(owning(null, own(DATE * 9, 1, Triple(CHEST, DATE * 9, 64)))) },
            { owns(own(DATE + 1, 10, Triple(CHEST, DATE + 1, 5))) },
            result = listOf(16, 15),
        ),
        after(
            "who left took it along",
            { owns(own(10, 100)) },
            { hear(owning(null, own(10, 50), GoalMembership.LEFT)) },
            result = listOf(100, 100),
        ),
    ) { steps -> goals(steps).shown() }

    private fun told(name: String, vararg steps: SharedGoals.() -> Unit, result: Long?) =
        Case(name, steps.toList(), result)

    @TestFactory
    fun `what the server is told of my part`() = table(
        told("before it says what it has", { gained(LEATHER, 5) }, result = null),
        told("my first part", { hear(gaining(null, 100)) }, { gained(LEATHER, 5) }, result = 5),
        told("the same twice", { hear(gaining(null, 100)) }, { said() }, result = null),
        told("more", { hear(gaining(null, 100)) }, { said() }, { gained(LEATHER, 5) }, result = 5),
        told(
            "a new line, before it says what it has",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { sayAllAgain() },
            result = null,
        ),
        told(
            "it could not keep it",
            { hear(gaining(null, 100)) },
            { gained(LEATHER, 5) },
            { said() },
            { later(ID, 0) },
            result = 5,
        ),
        told("what I do not own yet", { hear(owning(null, own(1, 1))) }, result = null),
        told("what I own", { hear(owning(null, own(1, 1))) }, { owns(own(2, 30)) }, result = 30),
    ) { steps -> goals(steps).said() }

    @TestFactory
    fun `a wish waits until the server has it`() = table(
        told("said", { end(ID) }, result = 1),
        told("said once", { end(ID) }, { next(0, 0) }, result = 0),
        told("on a new line", { end(ID) }, { next(0, 0) }, { sayAllAgain() }, result = 1),
        told("later", { end(ID) }, { later(requireNotNull(next(0, 0)).id, 0) }, result = 1),
        told("much later", { end(ID) }, { later(requireNotNull(next(0, 0)).id, 1) }, result = 0),
        told("done", { end(ID) }, { answered(requireNotNull(next(0, 0)).id) }, { sayAllAgain() }, result = 0),
    ) { steps -> if (goals(steps).next(0, 0) == null) 0L else 1L }

    @TestFactory
    fun `texts that are no item stay out`() = table(
        Case("one of two", mapOf(LEATHER to 5L, "BUY_AT_MY_SHOP" to 1L), listOf(setOf(LEATHER))),
        Case("the only one", mapOf("BUY_AT_MY_SHOP" to 1L), listOf()),
    ) { items -> goals(listOf { hear(gaining(null, 0).copy(items = items)) }).all.map { it.items.keys } }

    @TestFactory
    fun `a chest has the same name for a co-op only`() = table(
        Case("the same", "profile" to "chest_1_2_3", true),
        Case("another place", "profile" to "chest_1_2_4", false),
        Case("the same place on another island", "other" to "chest_1_2_3", false),
    ) { (island, place) -> OwnedItems.chestId(island, place) == OwnedItems.chestId("profile", "chest_1_2_3") }

    private companion object {
        const val LEATHER = "LEATHER"
        const val ID = "00000000-0000-4000-8000-0000000000f1"
        const val ANNA = "00000000-0000-4000-8000-00000000000a"
        const val BEN = "00000000-0000-4000-8000-00000000000b"
        const val DATE = 1_798_700_000_000
        val CHEST = "c".repeat(32)
    }
}

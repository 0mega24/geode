package dev.omega24.geode

import com.google.gson.JsonObject
import dev.omega24.geode.together.GoalMembership
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Put out and left are for good, until the player says "Join". */
class LeftGoalsTest : GoalFriends() {
    @Test
    fun `put out is for good, also when the server says that the goal ended`() {
        together()
        val (old, goBack) = ben.goalKeys() to remember()
        anna.goals.putOut(GOAL, BEN)
        talk(anna)
        anna.safe.ended(GOAL)
        goBack()
        for (one in listOf(anna, anna.again())) {
            one.hears()
            one.goals.gained(ITEM, 7)
            assertEquals(listOf<String>(), one.tellsWhoHas(old))
        }
    }

    @Test
    fun `a goal that I left and forgot does not come back by itself`() {
        together()
        val (old, goBack) = anna.goalKeys() to remember()
        ben.goals.leave(GOAL, forget = true)
        ben.says()
        ben.safe.keepOnly(listOf())
        goBack()
        for (one in listOf(ben, ben.again())) {
            one.hears()
            one.goals.gained(ITEM, 7)
            assertEquals(GoalMembership.INVITED to listOf<String>(), one.state() to one.tellsWhoHas(old))
        }
        ben.goals.join(GOAL)
        talk(ben, anna)
        ben.goals.gained(ITEM, 7)
        talk(ben, anna)
        assertEquals(GoalMembership.JOINED, ben.state(), "only his own word brings him back")
        assertEquals(ben.shown()?.first(), anna.shown()?.first())
    }

    @Test
    fun `I left, and the server cannot say that I am in it`() {
        together()
        ben.goals.leave(GOAL)
        talk(anna, ben)
        server.states[BEN] = "joined"
        ben.hears()
        ben.goals.gained(ITEM, 7)
        assertEquals(GoalMembership.INVITED to listOf<String>(), ben.state() to ben.tellsWhoHas(ben.goalKeys()))
    }

    /** The real server tells a game its own report only once over a line. */
    private fun JsonObject.withoutMine(id: String) {
        this["members"].asJsonObject[id]?.asJsonObject?.remove("report")
    }

    @Test
    fun `left on one PC and joined again on the other, what I gained stays`() {
        together()
        ben.goals.leave(GOAL)
        talk(ben, anna)
        val other = Friend(BEN).signsIn()
        other.goals.join(GOAL)
        talk(other, anna)
        other.goals.gained(ITEM, 20)
        talk(other, anna)
        ben.safe.sayAllAgain()
        ben.hears()
        anna.goals.gained(ITEM, 1)
        talk(anna)
        ben.hears { it.withoutMine(BEN) }
        assertTrue(
            ben.goals.isElsewhere(ben.goals.all.single()),
            "the page shows it also without the maker in the party",
        )
        ben.goals.join(GOAL)
        ben.says()
        ben.hears { it.withoutMine(BEN) }
        ben.says()
        anna.hears()
        assertEquals(listOf(161L, 60L) to 161L, ben.shown() to anna.shown()?.first())
    }
}

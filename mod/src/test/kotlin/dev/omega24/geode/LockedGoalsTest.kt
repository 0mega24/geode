package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.LockedGoals
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.PcCard
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.SharedGoals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Who can read a goal and who cannot, with a server that tries to. */
class LockedGoalsTest {
    private val mojang = FakeMojang()
    private val logs = ArrayList<String>()
    private val server = Desk()
    private val anna = Friend(ANNA)
    private val ben = Friend(BEN)

    /** A player on one PC. */
    private inner class Friend(
        val id: String,
        val keys: PcKeys = PcKeys(),
        locked: JsonElement? = null,
        goals: JsonElement? = null,
    ) {
        val goals = SharedGoals(id, { true }, { 0 }, goals)
        val safe = LockedGoals(this.goals, keys, mojang.chatKey(id), { DATE }, logs::add, locked)

        fun signsIn() = apply { server.cards.getOrPut(id, ::HashMap)[keys.pc] = requireNotNull(safe.card()) }

        fun shown() = goals.progress(GOAL, ITEM)?.let { listOf(it.have, it.mine) }

        fun hears(change: (JsonObject) -> Unit = {}) =
            runCatching { safe.hear(Messages.lockedGoal(server.tells(this).also { change(it["data"].asJsonObject) })) }

        fun says() {
            generateSequence { safe.next(0, 0) }.take(20).forEach { server.take(id, it.kind, it.data) }
        }
    }

    /** As the real server: it keeps what it gets, and gives each what is theirs. */
    private class Desk {
        val cards = HashMap<String, HashMap<String, JsonObject>>()
        val states = HashMap<String, String>()
        val reports = HashMap<String, JsonElement>()
        val rings = HashMap<Pair<String, String>, String>()
        val got = ArrayList<String>()
        var wanted = ""
        var round = 0

        fun take(from: String, kind: String, data: JsonElement) {
            got += "$data"
            when (kind) {
                "set" -> {
                    wanted = data.asJsonObject["wanted"].asString
                    states.putIfAbsent(from, "joined")
                    data.asJsonObject["invite"].asJsonArray.forEach { states.putIfAbsent(it.asString, "invited") }
                }

                "report" -> {
                    reports[from] = data
                }

                "keys" -> {
                    lock(data.asJsonObject)
                }

                "join" -> {
                    states[from] = "joined"
                }

                "leave" -> {
                    states[from] = "left"
                }
            }
        }

        private fun lock(keys: JsonObject) {
            val next = keys["round"].asInt
            if (next == round + 1) {
                rings.clear()
            } else if (next != round) {
                return
            }
            round = next
            keys["rings"].asJsonArray.map { it.asJsonObject }.forEach {
                rings.putIfAbsent(it["account"].asString to it["pc"].asString, it["ring"].asString)
            }
        }

        fun tells(to: Friend) = JsonObject().apply {
            fun <T> by(all: Map<String, T>, write: (T) -> JsonElement) =
                all.entries.fold(JsonObject()) { json, (id, one) -> json.apply { add(id, write(one)) } }

            fun texts(all: Collection<String>) = all.fold(JsonArray()) { json, one -> json.apply { add(one) } }
            addProperty("v", 1)
            addProperty("topic", "goal/$GOAL")
            addProperty("kind", "goal")
            val data = JsonObject()
            data.addProperty("maker", ANNA)
            data.addProperty("started", DATE)
            data.addProperty("state", states.getValue(to.id))
            data.addProperty("wanted", wanted)
            data.addProperty("round", round)
            rings[to.id to to.keys.pc]?.let { data.addProperty("ring", it) }
            data.add("ringed", by(rings.keys.groupBy({ it.first }, { it.second }), ::texts))
            data.add(
                "pcs",
                by(states.mapValues { cards[it.key].orEmpty().values }) {
                    it.fold(JsonArray()) { all, one -> all.apply { add(one) } }
                },
            )
            val seen = if (states[to.id] == "joined") states.filterValues { it != "invited" } else emptyMap()
            val members = seen.entries.fold(JsonObject()) { all, (id, state) ->
                all.apply {
                    val one = JsonObject().apply { addProperty("state", state) }
                    reports[id]?.let { one.add("report", it) }
                    add(id, one)
                }
            }
            data.add("members", members)
            add("data", data)
        }
    }

    /** All say and hear until there is no more to say. */
    private fun talk(vararg all: Friend) = repeat(4) {
        all.forEach { it.says() }
        all.filter { it.id in server.states }.forEach { it.hears() }
    }

    private fun together() {
        anna.signsIn()
        ben.signsIn()
        server.take(ANNA, "set", make(anna))
        talk(anna, ben)
        server.take(BEN, "join", JsonObject())
        talk(anna, ben)
        anna.goals.gained(ITEM, 100)
        ben.goals.gained(ITEM, 40)
        talk(anna, ben)
        assertEquals(listOf(140L, 100L), anna.shown())
        assertEquals(listOf(140L, 40L), ben.shown())
    }

    /** The goal gets an id that the test knows. */
    private fun make(maker: Friend): JsonElement {
        maker.goals.say(GOAL, "set", Messages.setGoal(GoalCounting.GAINED, mapOf(ITEM to 512), setOf(BEN)))
        return requireNotNull(maker.safe.next(0, 0)).data
    }

    private fun texts() = server.got.joinToString()

    @Test
    fun `the server gets nothing that it can read`() {
        together()
        assertTrue(server.got.size >= 4, "it got something")
        for (word in listOf(ITEM, "512", "gained", "totals")) assertFalse(word in texts(), word)
    }

    @Test
    fun `who is invited reads the goal while its maker is away`() {
        anna.signsIn()
        ben.signsIn()
        server.take(ANNA, "set", make(anna))
        anna.hears()
        anna.says()
        ben.hears()
        assertEquals(
            mapOf(ITEM to 512L),
            ben.goals.all
                .single()
                .items,
        )
        assertEquals(
            GoalMembership.INVITED,
            ben.goals.all
                .single()
                .state,
        )
    }

    @Test
    fun `a new PC gets the keys from any member`() {
        together()
        val new = Friend(ANNA).signsIn()
        new.hears()
        assertEquals(0, new.goals.all.size, "before anybody locks the keys for it")
        talk(ben, new)
        assertEquals(listOf(140L, 100L), new.shown())
    }

    @Test
    fun `who left reads nothing that comes after`() {
        together()
        val before = server.rings.values.toSet()
        server.take(BEN, "leave", JsonObject())
        talk(anna, ben)
        assertEquals(
            GoalMembership.LEFT,
            ben.goals.all
                .single()
                .state,
        )
        anna.goals.gained(ITEM, 7)
        talk(anna, ben)
        assertTrue(server.rings.values.none { it in before } && server.rings.keys.all { it.first == ANNA })
        server.take(BEN, "join", JsonObject())
        ben.hears()
        assertEquals(40, ben.shown()?.first(), "a seal of the new key does not open with the old ones")
        talk(anna, ben)
        assertEquals(listOf(147L, 40L), ben.shown(), "and does when somebody has locked it for him again")
    }

    @Test
    fun `the keys are there after a new start of the game`() {
        together()
        ben.goals.gained(ITEM, 2)
        talk(anna, ben)
        val again = Friend(ANNA, PcKeys(anna.keys.save()), anna.safe.save(), anna.goals.save())
        server.rings.clear()
        again.goals.gained(ITEM, 1)
        again.hears()
        talk(again, ben)
        assertEquals(listOf(143L, 101L), again.shown())
        assertEquals(listOf(143L, 42L), ben.shown())
    }

    private fun trick(name: String, change: LockedGoalsTest.(JsonObject) -> Unit, result: List<Long>?) =
        Case(name, change, result)

    /** What Ben shows when the server changes what it tells, after Anna has 7 more. */
    @TestFactory
    fun `what a dishonest server tells is left out`() = table(
        trick("nothing changed", {}, listOf(147, 40)),
        trick("my own report for hers", { it.report(ANNA, it.reportOf(BEN)) }, listOf(140, 40)),
        trick("a report that is no seal", { it.report(ANNA, "QUJD") }, listOf(140, 40)),
        trick("a goal that is no seal", { it.addProperty("wanted", "QUJD") }, listOf(147, 40)),
        trick("another maker", { it.addProperty("maker", BEN) }, listOf(147, 40)),
        trick("her PC is another one", { it["pcs"].asJsonObject.add(ANNA, JsonArray()) }, listOf(140, 40)),
        trick("keys of its own", { it.addProperty("ring", ringOfAStranger()) }, listOf(140, 40)),
    ) { change ->
        val fresh = LockedGoalsTest()
        fresh.together()
        fresh.anna.goals.gained(ITEM, 7)
        fresh.anna.says()
        fresh.ben.hears { fresh.change(it) }
        fresh.ben.shown()
    }

    private fun JsonObject.reportOf(account: String) =
        this["members"].asJsonObject[account].asJsonObject["report"].asString

    private fun JsonObject.report(account: String, text: String) =
        this["members"].asJsonObject[account].asJsonObject.add("report", JsonPrimitive(text))

    /** With the right keys, as somebody who was in the goal once could give them to the server. */
    private fun ringOfAStranger(): String {
        val (round, keys) = Messages.ring(anna.safe.save().asJsonObject[GOAL])
        return PcKeys().sealFor(ben.keys.pc, "${Messages.ring(round.toInt(), keys)}", "ring $GOAL ${ben.keys.pc}")
    }

    /** The server would like a key, and names a PC of its own for it. */
    @Test
    fun `no keys for a PC that is not theirs`() {
        together()
        val eve = Friend(EVE).signsIn()
        val card = requireNotNull(eve.safe.card())
        server.cards.getValue(BEN)[eve.keys.pc] = card
        anna.hears()
        anna.says()
        assertFalse(server.rings.keys.any { it.second == eve.keys.pc }, "her PC as one of Ben")
        assertTrue(logs.any { it.startsWith("A PC of $BEN is left out") }, "$logs")
        server.states[EVE] = "joined"
        anna.hears()
        anna.says()
        assertFalse(server.rings.keys.any { it.second == eve.keys.pc }, "her as a member whom nobody invited")
    }

    @TestFactory
    fun `whose a PC is`() = table(
        Case("his", BEN to mojang.chatKey(BEN), true),
        Case("his, and the chat key ran out a year ago", BEN to mojang.chatKey(BEN, DATE - 365L * 86_400_000), true),
        Case("signed by another player", BEN to mojang.chatKey(ANNA), false),
        Case("signed by another Mojang", BEN to FakeMojang().chatKey(BEN), false),
    ) { (account, chat) ->
        val card = requireNotNull(PcKeys().card(account, chat))
        assertEquals(
            mojang.gameTakes(account, card.proof),
            runCatching { PcCard.check(account, card, mojang.chatKey(ANNA)) }.isSuccess,
            "as the game",
        )
        runCatching { PcCard.check(account, card, mojang.chatKey(ANNA)) }.isSuccess
    }

    private companion object {
        const val ITEM = "LEATHER"
        const val GOAL = "00000000-0000-4000-8000-0000000000f1"
        const val ANNA = "00000000-0000-4000-8000-00000000000a"
        const val BEN = "00000000-0000-4000-8000-00000000000b"
        const val EVE = "00000000-0000-4000-8000-00000000000e"
        const val DATE = 1_798_700_000_000
    }
}

package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalKeys
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.LockedGoals
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.PcCard
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.SharedGoals
import dev.omega24.geode.together.Wanted
import dev.omega24.geode.together.bytes
import dev.omega24.geode.together.text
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

        fun says() = says(20).forEach { server.take(id, it.kind, it.data) }

        fun says(most: Int) = generateSequence { safe.next(0, 0) }.take(most).toList()

        /** The keys of the goal, as somebody has them who was in it. */
        fun goalKeys() = GoalKeys.read(Messages.ring(safe.save().asJsonObject[GOAL]).second)

        /** What this one tells of their part that opens with these [keys]. */
        fun tellsWhoHas(keys: GoalKeys) = says(20).filter { it.kind == "report" }.mapNotNull {
            runCatching { PcKeys.open(it.data.asString, "report $GOAL $id", keys).body }.getOrNull()
        }

        fun state() = goals.all.singleOrNull()?.state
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
                    data.asJsonObject["out"].asJsonArray.map { it.asString }.forEach {
                        states -= it
                        reports -= it
                    }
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
        ben.goals.join(GOAL)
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
        trick("keys of its own", { it.addProperty("ring", ringOfAStranger()) }, listOf(147, 40)),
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

    /** The host has an account of their own, and the server says that the goal is theirs. */
    private fun JsonObject.takeOver(eve: Friend, to: Friend, keys: GoalKeys, round: Int) {
        val wanted = Wanted(GoalCounting.GAINED, mapOf(ITEM to 512L), setOf(EVE, to.id), DATE + 1000)
        addProperty("maker", EVE)
        addProperty("state", "joined")
        addProperty("wanted", eve.keys.seal("${Messages.json(wanted)}", "wanted $GOAL", keys))
        addProperty("round", round)
        addProperty("ring", ring(eve, to, keys, round))
        this["pcs"].asJsonObject.add(EVE, JsonArray().apply { add(requireNotNull(eve.safe.card())) })
    }

    private fun ring(from: Friend, to: Friend, keys: GoalKeys, round: Int) =
        from.keys.sealFor(to.keys.pc, "${Messages.ring(round, keys.text())}", "ring $GOAL ${to.keys.pc}")

    @Test
    fun `the host cannot take a goal over`() {
        together()
        val keys = GoalKeys()
        ben.hears { it.takeOver(Friend(EVE), ben, keys, 9) }
        ben.goals.gained(ITEM, 3)
        assertEquals(listOf<String>(), ben.tellsWhoHas(keys))
        ben.safe.sayAllAgain()
        talk(anna, ben)
        assertEquals(listOf(143L, 100L), anna.shown(), "and the friends go on")
    }

    @Test
    fun `the host cannot say that I joined`() {
        ben.signsIn()
        server.states[BEN] = "joined"
        val keys = GoalKeys()
        ben.hears { it.takeOver(Friend(EVE), ben, keys, 1) }
        ben.goals.gained(ITEM, 3)
        assertEquals(GoalMembership.INVITED, ben.state())
        assertEquals(listOf<String>(), ben.tellsWhoHas(keys))
    }

    @Test
    fun `a new PC knows by my own report that I am in it, or asks me`() {
        together()
        server.take(BEN, "report", ben.keys.seal("{}", "report $GOAL $BEN", ben.goalKeys()).let(::JsonPrimitive))
        val new = Friend(BEN).signsIn()
        talk(anna, new)
        assertEquals(GoalMembership.INVITED, new.state(), "that is no report")
        new.goals.join(GOAL)
        new.says()
        assertEquals(GoalMembership.JOINED, new.state())
        ben.goals.sayAllAgain()
        talk(anna, ben)
        val newer = Friend(BEN).signsIn()
        talk(anna, newer)
        assertEquals(listOf(140L, 40L), newer.shown())
    }

    @Test
    fun `who left reads nothing more, also together with the host`() {
        together()
        val old = ben.goalKeys()
        val (round, wanted) = server.round to server.wanted
        val ring = server.rings.getValue(ANNA to anna.keys.pc)
        server.take(BEN, "leave", JsonObject())
        talk(anna, ben)
        anna.goals.gained(ITEM, 5)
        assertEquals(listOf<String>(), anna.tellsWhoHas(old))

        anna.hears {
            it.addProperty("round", round)
            it.addProperty("wanted", wanted)
            it.addProperty("ring", ring)
        }
        anna.goals.gained(ITEM, 7)
        assertEquals(listOf<String>(), anna.tellsWhoHas(old), "an old ring again")

        val keys = GoalKeys()
        val body = old.unlock(wanted.bytes(), "wanted $GOAL")
        anna.hears {
            it.addProperty("round", 9)
            it.addProperty("wanted", keys.lock(body, "wanted $GOAL").text())
            it.addProperty("ring", ring(ben, anna, keys, 9))
        }
        anna.goals.gained(ITEM, 7)
        assertEquals(listOf<String>(), anna.tellsWhoHas(keys), "keys of his own")
    }

    @Test
    fun `who is put out gets no keys and counts no more, whatever the server says`() {
        together()
        anna.goals.putOut(GOAL, BEN)
        talk(anna, ben)
        assertEquals(listOf(100L, 100L), anna.shown())
        assertTrue(server.rings.keys.all { it.first == ANNA }, "${server.rings.keys}")
        server.states[BEN] = "joined"
        server.reports[BEN] = JsonPrimitive(ben.keys.seal(MUCH, "report $GOAL $BEN", ben.goalKeys()))
        talk(anna)
        assertEquals(listOf(100L, 100L), anna.shown())
        assertTrue(server.rings.keys.all { it.first == ANNA }, "${server.rings.keys}")
        assertEquals(
            setOf(ANNA),
            anna.goals.all
                .single()
                .members.keys,
        )
    }

    /** All that the server had at one time. */
    private fun remember(): () -> Unit {
        val (states, reports, rings) = Triple(HashMap(server.states), HashMap(server.reports), HashMap(server.rings))
        val (wanted, round) = server.wanted to server.round
        return {
            server.states.run { clear().also { putAll(states) } }
            server.reports.run { clear().also { putAll(reports) } }
            server.rings.run { clear().also { putAll(rings) } }
            server.wanted = wanted
            server.round = round
        }
    }

    /** As after a new start of the game: only what is saved is left. */
    private fun Friend.again() = Friend(id, PcKeys(keys.save()), safe.save(), goals.save())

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

    @Test
    fun `two good keys of a member do not split the goal`() {
        together()
        rings { to -> ring(ben, to, anna.goalKeys().next(server.wanted), server.round) }
        talk(anna, ben)
        anna.goals.gained(ITEM, 10)
        ben.goals.gained(ITEM, 10)
        repeat(3) { talk(anna, ben) }
        assertEquals(listOf(160L, 160L), listOf(anna, ben).map { it.shown()?.first() })
        val round = server.round
        server.reports[BEN] = JsonPrimitive("QUJD")
        repeat(3) { talk(anna) }
        assertEquals(round + 1, server.round, "the same nonsense gives new keys only once")
    }

    @Test
    fun `old questions make room for a new one`() {
        repeat(100) { ben.safe.asked("old$it", "a stranger") }
        ben.safe.asked(GOAL, ANNA)
        ben.safe.party = setOf(ANNA)
        assertEquals(listOf("take" to GOAL), ben.says(5).map { it.kind to it.goal })
    }

    @Test
    fun `the maker sees who is asked and has the keys`() {
        anna.signsIn()
        ben.signsIn()
        server.take(ANNA, "set", make(anna))
        talk(anna)

        fun asked() = anna.goals.all
            .single()
            .asked
        assertEquals(setOf(BEN), asked())
        anna.goals.putOut(GOAL, BEN)
        talk(anna)
        assertEquals(setOf<String>(), asked())
    }

    private fun bad(name: String, change: LockedGoalsTest.() -> Unit): Case<LockedGoalsTest.() -> Unit, List<Long>?> =
        Case(name, change, listOf(141L, 101L))

    /** Cleo is in the goal and gives the others keys that are no good. They go on without her, and come to rest. */
    @TestFactory
    fun `a member cannot stop the goal`() = table(
        bad("rings that open for nobody") { rings { "QUJD" } },
        bad("rings for some only") { server.rings.keys.removeIf { it.first != ANNA } },
        bad("rings for nobody") { server.rings.clear() },
        bad("keys that do not go on from ours") {
            GoalKeys().let { keys -> rings { to -> ring(ben, to, keys, server.round) } }
        },
        bad("good ones for one, none for the other") {
            val keys = anna.goalKeys().next(server.wanted)
            rings { to -> if (to == anna) ring(ben, to, keys, server.round) else "QUJD" }
        },
        bad("others for each") {
            rings { to -> ring(ben, to, anna.goalKeys().next(server.wanted), server.round) }
        },
        bad("sixteen that push ours out") {
            val keys = generateSequence(GoalKeys()) { it.next() }.take(16).last()
            rings { to -> ring(ben, to, keys, server.round) }
        },
    ) { change ->
        LockedGoalsTest().run {
            together()
            change()
            val bad = server.round
            anna.goals.gained(ITEM, 1)
            repeat(3) { talk(anna, ben) }
            server.states[EVE] = "joined"
            server.rings[EVE to "x"] = "x"
            repeat(3) { talk(anna, ben) }
            val round = server.round
            assertTrue(round > bad, "they make keys of their own again")
            anna.goals.gained(ITEM, 0)
            talk(anna, ben)
            assertEquals(round, server.round, "they come to rest")
            assertEquals(anna.shown()?.first(), ben.shown()?.first())
            anna.shown()
        }
    }

    private fun rings(ring: (Friend) -> String) {
        server.round += 1
        for (one in listOf(anna, ben)) server.rings[one.id to one.keys.pc] = ring(one)
    }

    @Test
    fun `a PC that the server does not take gets its keys once`() {
        together()
        val other = PcKeys()
        server.cards.getValue(BEN)[other.pc] = requireNotNull(other.card(BEN, mojang.chatKey(BEN))?.let(Messages::json))
        val said = List(10) {
            anna.hears()
            anna.says(20).count { it.kind == "keys" }
        }
        assertEquals(1, said.sum())
        anna.safe.sayAllAgain()
        anna.hears()
        assertEquals(1, anna.says(20).count { it.kind == "keys" }, "and once more over a new line")
    }

    @Test
    fun `a huge part of somebody does not break the sum`() {
        together()
        server.reports[BEN] = JsonPrimitive(ben.keys.seal(MUCH, "report $GOAL $BEN", ben.goalKeys()))
        talk(anna)
        assertEquals(listOf(140L, 100L), anna.shown())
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
        const val MUCH = """{"at":0,"totals":{"$ITEM":${Long.MAX_VALUE}},"chests":{}}"""
    }
}

package dev.omega24.geode

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalKeys
import dev.omega24.geode.together.LockedGoals
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.SharedGoals
import org.junit.jupiter.api.Assertions.assertEquals

/** Two players and a server for the tests of shared goals. The server does what the real one does, until a test changes it. */
abstract class GoalFriends {
    protected val mojang = FakeMojang()
    protected val logs = ArrayList<String>()
    protected val server = Desk()
    protected val anna = Friend(ANNA)
    protected val ben = Friend(BEN)

    /** A player on one PC. */
    protected inner class Friend(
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
            runCatching {
                safe.hear(Messages.lockedGoal(server.tells(this).also { change(it["data"].asJsonObject) }))
            }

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
    protected class Desk {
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
    protected fun talk(vararg all: Friend) = repeat(4) {
        all.forEach { it.says() }
        all.filter { it.id in server.states }.forEach { it.hears() }
    }

    protected fun together() {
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
    protected fun make(maker: Friend): JsonElement {
        maker.goals.say(GOAL, "set", Messages.setGoal(GoalCounting.GAINED, mapOf(ITEM to 512), setOf(BEN)))
        return requireNotNull(maker.safe.next(0, 0)).data
    }

    /** All that the server had at one time. */
    protected fun remember(): () -> Unit {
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
    protected fun Friend.again() = Friend(id, PcKeys(keys.save()), safe.save(), goals.save())

    protected companion object {
        const val ITEM = "LEATHER"
        const val GOAL = "00000000-0000-4000-8000-0000000000f1"
        const val ANNA = "00000000-0000-4000-8000-00000000000a"
        const val BEN = "00000000-0000-4000-8000-00000000000b"
        const val EVE = "00000000-0000-4000-8000-00000000000e"
        const val DATE = 1_798_700_000_000
    }
}

package dev.omega24.geode.together

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.security.MessageDigest
import kotlin.math.abs

/** Something that only becomes more true: the highest value wins, and a yes is 1. */
data class Fact(val scope: String, val kind: String, val key: String, val value: Int) {
    /** Only what stands in `server/schema/facts.json`, so no text of another player gets in. */
    val isKnown: Boolean
        get() {
            val rule = FactTable.rules[scope to kind] ?: return false
            if (rule.countsValue) return value in 1..(rule.table[key] ?: 0)
            val name = key.substringBefore('/')
            val number = key.substringAfter('/', "").toIntOrNull() ?: return false
            return key == "$name/$number" && number in 1..(rule.table[name] ?: 0) && value == 1
        }
}

/** What a member of the party saw, as the server passes it on. */
data class Told(val server: String, val from: String, val facts: List<Fact>)

private class Rule(val countsValue: Boolean, val table: Map<String, Int>)

private object FactTable {
    val rules: Map<Pair<String, String>, Rule>

    init {
        val source = requireNotNull(FactTable::class.java.getResourceAsStream("/geode-together/facts.json"))
        val file = source.reader().use { JsonParser.parseReader(it).asJsonObject }
        val tables = file["tables"].asJsonObject.asMap().mapValues { (_, table) ->
            table.asJsonObject.asMap().mapValues { it.value.asInt }
        }
        rules = file["kinds"].asJsonArray.map { it.asJsonObject }.associate {
            (it["scope"].asString to it["kind"].asString) to
                Rule(it["counts"].asString == "value", tables.getValue(it["table"].asString))
        }
    }
}

/** Reads what the server sends as if a stranger wrote it. A wrong message is an [IllegalArgumentException]. */
object Messages {
    private const val VERSION = 1L
    private const val MOST_CHESTS = 500
    private const val EDGE_OF_WORLD = 30_000_000
    private const val MOST_HEIGHT = 4096
    private const val MOST_FACTS = 2000
    private const val MOST_ITEMS = 32

    /** So that no sum of all members gets too large to count. */
    private const val MOST_AMOUNT = 1_000_000_000_000
    private const val MOST_PCS = 4

    /** All whom a maker ever asked. */
    private const val MOST_ASKED = 100

    /** 20 that I am in; the rest are invitations. */
    private const val MOST_GOALS = 1000
    private val SERVER = Regex("[A-Za-z0-9_-]{1,32}")
    private val ITEM = Regex("[A-Z0-9_:;.-]{1,64}")
    private val CHEST = Regex("[0-9a-f]{32}")
    private val COMPANY = Regex("[A-Za-z0-9 .-]{0,40}")
    private val RANDOM = Regex("[A-Za-z0-9_-]{32,200}")

    fun parse(text: String): JsonElement = try {
        JsonParser.parseString(text)
    } catch (e: JsonParseException) {
        throw IllegalArgumentException("no JSON", e)
    }

    /** A message for the server. One with an [id] is answered: done, refused or later. */
    fun event(topic: String, kind: String, data: JsonElement, id: String? = null) = JsonObject().apply {
        addProperty("v", VERSION)
        if (id != null) addProperty("id", id)
        addProperty("topic", topic)
        addProperty("kind", kind)
        add("data", data)
    }

    /** Where it belongs. What this version does not know comes back too, and is left out by who asks. */
    fun topicAndKind(event: JsonElement): Pair<String, String> {
        require(event.field("v").whole() == VERSION) { "another version" }
        return event.text("topic").substringBefore('/') to event.text("kind")
    }

    /** Facts that this version does not know are left out: a newer mod may have sent them. */
    fun told(event: JsonElement): Told {
        topicAndKind(event)
        val data = event.field("data")
        return Told(
            data.text("server", SERVER),
            event.text("from", ACCOUNT),
            data.list("facts", MOST_FACTS).map(::fact).filter { it.isKnown },
        )
    }

    /** The server of Hypixel and the place. */
    fun ping(event: JsonElement): Pair<String, Ping> {
        topicAndKind(event)
        val data = event.field("data")

        fun block(name: String, most: Int) = requireNotNull(data.field(name).whole()?.takeIf { abs(it) <= most }) {
            "a place outside of the world"
        }.toInt()
        val ping = Ping(
            event.text("from", ACCOUNT),
            block("x", EDGE_OF_WORLD),
            block("y", MOST_HEIGHT),
            block("z", EDGE_OF_WORLD),
            0,
        )
        return data.text("server", SERVER) to ping
    }

    /** The id of a message of mine, and why the server does not take it. */
    fun answer(event: JsonElement): Pair<String, String> {
        val data = event.field("data")
        return data.text("id") to data.asJsonObject["why"]
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            .orEmpty()
    }

    fun word(json: JsonElement) = json.text("word", RANDOM)

    /** The company that stands before the server and can read all, by what its host says. Empty for none. */
    fun behind(json: JsonElement) = if (json.asJsonObject.has("behind")) json.text("behind", COMPANY) else ""

    /** How long it is good we learn from the server, when it no longer takes it. */
    fun token(json: JsonElement): String {
        require(json.field("until").isJsonPrimitive) { "bad until" }
        return json.text("token", RANDOM)
    }

    fun check(name: String, id: String, word: String, isAgain: Boolean) = JsonObject().apply {
        addProperty("name", name)
        addProperty("id", id)
        addProperty("word", word)
        addProperty("again", isAgain)
    }

    fun here(run: PartyRun) = JsonObject().apply {
        addProperty("server", run.server)
        add("party", texts(run.party))
    }

    fun seen(facts: List<Fact>) = JsonObject().apply {
        add("facts", facts.fold(JsonArray()) { list, fact -> list.apply { add(json(fact)) } })
    }

    fun place(ping: Ping) = JsonObject().apply {
        addProperty("x", ping.x)
        addProperty("y", ping.y)
        addProperty("z", ping.z)
    }

    /** A goal that somebody asks me for, and who. */
    fun asked(event: JsonElement) = goalId(event) to event.field("data").text("maker", ACCOUNT)

    /** A goal of several players, still locked. A member without a report has none that is new. */
    fun lockedGoal(event: JsonElement): LockedGoal {
        topicAndKind(event)
        val data = event.field("data")
        return LockedGoal(
            goalId(event),
            data.text("maker", ACCOUNT),
            requireNotNull(data.field("started").whole()) { "bad started" },
            data.oneOf(GoalMembership.entries, "state"),
            data.text("wanted"),
            data.byAccount("members") {
                LockedMember(
                    it.oneOf(GoalMembership.entries, "state"),
                    it.asJsonObject["report"]?.let { _ -> it.text("report") },
                )
            },
            requireNotNull(data.field("round").whole()?.takeIf { it in 0..Int.MAX_VALUE }) { "bad round" }.toInt(),
            data.asJsonObject["ring"]?.let { data.text("ring") },
            data.byAccount("ringed") { pcs -> texts(pcs, Int.MAX_VALUE).toSet() },
            data.asJsonObject["pcs"]?.let { _ -> data.byAccount("pcs") { it.list(MOST_PCS).map(::card) } },
        )
    }

    fun card(json: JsonElement) = CardText(
        json.text("pc"),
        json.text("signs"),
        Proof(
            requireNotNull(json.field("until").whole()) { "bad until" },
            json.text("key").bytes(),
            json.text("mojangs").bytes(),
            json.text("signature").bytes(),
        ),
    )

    fun json(card: CardText) = JsonObject().apply {
        addProperty("pc", card.pc)
        addProperty("signs", card.signs)
        addProperty("until", card.proof.until)
        addProperty("key", card.proof.key.text())
        addProperty("mojangs", card.proof.mojangs.text())
        addProperty("signature", card.proof.signature.text())
    }

    /** What is in the seal of a goal. */
    fun wanted(json: JsonElement): Wanted {
        val (counts, items) = countsAndItems(json)
        val who =
            texts(json.field("who"), MOST_ASKED).onEach { require(ACCOUNT.matches(it)) { "a member is no account" } }
        return Wanted(counts, items, who.toSet(), requireNotNull(json.field("at").whole()) { "bad at" })
    }

    fun countsAndItems(json: JsonElement) =
        json.oneOf(GoalCounting.entries, "counts") to amounts(json.field("items"))

    fun json(wanted: Wanted) = wanted(wanted.counts, wanted.items).apply {
        add("who", texts(wanted.who))
        addProperty("at", wanted.at)
    }

    /** What is in the seal of a ring: the round, and the keys as one text. */
    fun ring(json: JsonElement) =
        requireNotNull(json.field("round").whole()) { "bad round" } to json.text("keys")

    fun ring(round: Int, keys: String) = JsonObject().apply {
        addProperty("round", round)
        addProperty("keys", keys)
    }

    fun keys(round: Int, rings: List<Pair<PcCard, String>>) = JsonObject().apply {
        addProperty("round", round)
        val all = rings.fold(JsonArray()) { all, (card, ring) ->
            all.apply {
                add(
                    JsonObject().apply {
                        addProperty("account", card.account)
                        addProperty("pc", card.pc)
                        addProperty("ring", ring)
                    },
                )
            }
        }
        add("rings", all)
    }

    /** Which PCs get keys of which round. */
    fun given(keys: JsonElement): Map<String, Int> =
        keys.field("rings").asJsonArray.associate { it.text("pc") to keys.field("round").asInt }

    fun goalId(event: JsonElement) = event.text("topic").removePrefix("goal/").also {
        require(ACCOUNT.matches(it)) { "bad topic" }
    }

    /** One that was saved on this PC. */
    fun goal(id: String, data: JsonElement): SharedGoal {
        val (counts, items) = countsAndItems(data.field("wanted"))
        return SharedGoal(
            id,
            data.text("maker", ACCOUNT),
            counts,
            requireNotNull(data.field("started").whole()) { "bad started" },
            data.oneOf(GoalMembership.entries, "state"),
            items,
            data.byAccount("members") {
                GoalMember(it.oneOf(GoalMembership.entries, "state"), it.asJsonObject["report"]?.let(::report))
            },
        )
    }

    /** All goals that I am in or invited to, by their ids. */
    fun goalIds(event: JsonElement) = event.field("data").list("ids", MOST_GOALS).map {
        require(it.isJsonPrimitive && ACCOUNT.matches(it.asString)) { "bad id of a goal" }
        it.asString
    }

    fun report(json: JsonElement): OwnedItems {
        val chests = json.field("chests")
        require(chests.isJsonObject && chests.asJsonObject.size() <= MOST_CHESTS) { "bad chests" }
        return OwnedItems(
            requireNotNull(json.field("at").whole()?.takeIf { it >= 0 }) { "bad at" },
            amounts(json.field("totals")),
            chests.asJsonObject.asMap().mapValues { (id, chest) ->
                val read = chest.field("read").whole()
                require(CHEST.matches(id) && read != null && read > 0) { "bad chest" }
                SeenChest(read, amounts(chest.field("items")))
            },
        )
    }

    fun amounts(json: JsonElement): Map<String, Long> {
        require(json.isJsonObject && json.asJsonObject.size() <= MOST_ITEMS) { "bad items" }
        return json.asJsonObject.asMap().mapValues { (item, value) ->
            val amount = value.whole()
            require(ITEM.matches(item) && amount != null && amount in 0..MOST_AMOUNT) { "bad item" }
            amount
        }
    }

    /** What [goal] reads, for the file of this PC. */
    fun json(goal: SharedGoal) = JsonObject().apply {
        addProperty("maker", goal.maker)
        addProperty("started", goal.started)
        addProperty("state", goal.state.name.lowercase())
        add("wanted", wanted(goal.counts, goal.items))
        val members = goal.members.entries.fold(JsonObject()) { all, (account, member) ->
            all.apply {
                val one = JsonObject().apply { addProperty("state", member.state.name.lowercase()) }
                member.report?.let { one.add("report", report(it)) }
                add(account, one)
            }
        }
        add("members", members)
    }

    fun json(amounts: Map<String, Long>) = amounts.entries.fold(JsonObject()) { all, (item, amount) ->
        all.apply { addProperty(item, amount) }
    }

    fun setGoal(
        counts: GoalCounting,
        items: Map<String, Long>,
        invite: Set<String>,
        out: Set<String> = emptySet(),
    ) = JsonObject().apply {
        add("wanted", wanted(counts, items))
        add("invite", texts(invite))
        add("out", texts(out))
    }

    private fun wanted(counts: GoalCounting, items: Map<String, Long>) = JsonObject().apply {
        addProperty("counts", counts.name.lowercase())
        add("items", json(items))
    }

    private fun texts(all: Collection<String>) = all.fold(JsonArray()) { list, text -> list.apply { add(text) } }

    fun report(own: OwnedItems) = JsonObject().apply {
        addProperty("at", own.at)
        add("totals", json(own.carried))
        add(
            "chests",
            own.chests.entries.fold(JsonObject()) { all, (id, chest) ->
                all.apply {
                    add(
                        id,
                        JsonObject().apply {
                            addProperty("read", chest.read)
                            add("items", json(chest.items))
                        },
                    )
                }
            },
        )
    }

    private fun json(fact: Fact) = JsonObject().apply {
        addProperty("scope", fact.scope)
        addProperty("kind", fact.kind)
        addProperty("key", fact.key)
        addProperty("value", fact.value)
    }

    /**
     * What the game tells Mojang to join. [address] is the one that we dialled, never one that a server names: so
     * a copy of our server cannot sign in as you with it, and no server can make you join a Minecraft server.
     */
    fun join(address: String, word: String): String = MessageDigest
        .getInstance("SHA-256")
        .digest("geode sign-in\n$address\n$word".toByteArray())
        .toHexString()
        .take(40)

    private fun fact(json: JsonElement) = Fact(
        json.text("scope"),
        json.text("kind"),
        json.text("key"),
        json.field("value").let {
            require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber) { "a value is no number" }
            requireNotNull(it.asString.toIntOrNull()) { "a value is no whole number" }
        },
    )
}

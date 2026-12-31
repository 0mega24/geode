package dev.omega24.geode.together

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.security.MessageDigest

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
    private const val VERSION = 1
    private const val MOST_FACTS = 2000
    private const val MOST_ITEMS = 32
    private const val MOST_MEMBERS = 8

    /** 20 that I am in; the rest are invitations. */
    private const val MOST_GOALS = 1000
    private val SERVER = Regex("[A-Za-z0-9_-]{1,32}")
    private val ACCOUNT = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    private val ITEM = Regex("[A-Z0-9_:;.-]{1,64}")
    private val RANDOM = Regex("[A-Za-z0-9_-]{32,200}")

    fun parse(text: String): JsonElement = try {
        JsonParser.parseString(text)
    } catch (e: JsonParseException) {
        throw IllegalArgumentException("no JSON", e)
    }

    /** Facts that this version does not know are left out: a newer mod may have sent them. */
    fun told(json: JsonElement): Told {
        val facts = json.field("facts")
        require(facts.isJsonArray && facts.asJsonArray.size() <= MOST_FACTS) { "bad facts" }
        return Told(
            json.text("server", SERVER),
            json.text("from", ACCOUNT),
            facts.asJsonArray.map(::fact).filter { it.isKnown },
        )
    }

    fun word(json: JsonElement) = json.text("word", RANDOM)

    /** How long it is good we learn from the server, when it no longer takes it. */
    fun token(json: JsonElement): String {
        require(json.field("until").isJsonPrimitive) { "bad until" }
        return json.text("token", RANDOM)
    }

    fun check(name: String, id: String, word: String) = JsonObject().apply {
        addProperty("name", name)
        addProperty("id", id)
        addProperty("word", word)
    }

    fun say(say: Say) = JsonObject().apply {
        addProperty("schema", VERSION)
        addProperty("server", say.run.server)
        add("party", say.run.party.fold(JsonArray()) { list, id -> list.apply { add(id) } })
        add("facts", say.facts.fold(JsonArray()) { list, fact -> list.apply { add(json(fact)) } })
    }

    /** What a goal of several players looks like now. */
    fun shared(json: JsonElement) = SharedGoal(
        json.text("id", ACCOUNT),
        json.text("maker", ACCOUNT),
        json.oneOf(GoalCounting.entries, "counts"),
        requireNotNull(json.field("started").whole()) { "bad started" },
        json.oneOf(GoalMembership.entries, "state"),
        amounts(json.field("items")),
        amounts(json.field("have")),
        amounts(json.field("mine")),
        json.list("members", MOST_MEMBERS).map {
            require(it.isJsonPrimitive && ACCOUNT.matches(it.asString)) { "a member is no account" }
            it.asString
        },
    )

    fun sharedGoals(json: JsonElement) = json.list("goals", MOST_GOALS).map(::shared)

    fun amounts(json: JsonElement): Map<String, Long> {
        require(json.isJsonObject && json.asJsonObject.size() <= MOST_ITEMS) { "bad items" }
        return json.asJsonObject.asMap().mapValues { (item, value) ->
            val amount = value.whole()
            require(ITEM.matches(item) && amount != null && amount >= 0) { "bad item" }
            amount
        }
    }

    fun json(goal: SharedGoal) = JsonObject().apply {
        addProperty("id", goal.id)
        addProperty("maker", goal.maker)
        addProperty("counts", goal.counts.name.lowercase())
        addProperty("started", goal.started)
        addProperty("state", goal.state.name.lowercase())
        add("items", json(goal.items))
        add("have", json(goal.have))
        add("mine", json(goal.mine))
        add("members", goal.members.fold(JsonArray()) { list, id -> list.apply { add(id) } })
    }

    fun json(amounts: Map<String, Long>) = amounts.entries.fold(JsonObject()) { all, (item, amount) ->
        all.apply { addProperty(item, amount) }
    }

    fun goal(counts: GoalCounting, items: Map<String, Long>, invite: Set<String>) = JsonObject().apply {
        addProperty("schema", VERSION)
        addProperty("counts", counts.name.lowercase())
        add("items", json(items))
        add("invite", invite.fold(JsonArray()) { list, id -> list.apply { add(id) } })
    }

    fun report(own: OwnedItems) = JsonObject().apply {
        addProperty("schema", VERSION)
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

    private fun JsonElement.whole() =
        takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asString?.toLongOrNull()

    private fun JsonElement.list(name: String, most: Int): JsonArray {
        val list = field(name)
        require(list.isJsonArray && list.asJsonArray.size() <= most) { "bad $name" }
        return list.asJsonArray
    }

    private fun <E : Enum<E>> JsonElement.oneOf(all: List<E>, name: String): E {
        val word = text(name)
        return requireNotNull(all.find { it.name.lowercase() == word }) { "bad $name" }
    }

    private fun JsonElement.field(name: String): JsonElement {
        require(isJsonObject) { "no object" }
        return requireNotNull(asJsonObject[name]) { "$name is missing" }
    }

    private fun JsonElement.text(name: String, form: Regex? = null): String {
        val value = field(name)
        require(value.isJsonPrimitive && value.asJsonPrimitive.isString) { "$name is no text" }
        return value.asString.also { require(form == null || form.matches(it)) { "bad $name" } }
    }
}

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
    private val SERVER = Regex("[A-Za-z0-9_-]{1,32}")
    private val ACCOUNT = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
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

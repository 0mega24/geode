package dev.omega24.geode.game

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.util.Base64

/** Takes other people out of a recording before it is written: their names, their ids and what they said. */
class Privacy(ownName: String) {
    private val names = hashMapOf(ownName.lowercase() to "Me")
    private val ids = HashMap<String, String>()
    private val lobbies = HashMap<String, String>()
    private var players = 0

    fun online(name: String) {
        // Hypixel fills the tab list with made-up players such as "!A-a"; those are lines of text, not people.
        if (NAME.matches(name) && name.lowercase() !in names) names[name.lowercase()] = "Player${++players}"
    }

    /** True for what a player typed, in any channel. */
    fun isChat(line: String): Boolean {
        if (CHANNEL.containsMatchIn(line)) return true
        val said = SAID.find(line) ?: return false
        val (level, rank, name) = said.destructured
        return level.isNotEmpty() || rank.isNotEmpty() || names.containsKey(name.lowercase())
    }

    fun learn(line: String) = ranked(line).forEach(::online)

    fun hide(text: String): String {
        if (text.length > 200 && BASE64.matches(text)) return hideSkin(text)
        return text
            .replace(ID) { ids.getOrPut(it.value.replace("-", "").lowercase()) { "uuid-${ids.size + 1}" } }
            .replace(LOBBY) { lobbies.getOrPut(it.value) { "lobby-${lobbies.size + 1}" } }
            .replace(WORD) { names[it.value.lowercase()] ?: it.value }
    }

    /** Hides in all texts of a JSON tree; the keys belong to the game and stay. */
    fun hide(json: JsonElement): JsonElement =
        when {
            json is JsonObject -> {
                JsonObject().also { out ->
                    json.entrySet().forEach { (key, value) -> out.add(key, hide(value)) }
                }
            }

            json is JsonArray -> {
                JsonArray().also { out -> json.forEach { out.add(hide(it)) } }
            }

            json is JsonPrimitive && json.isString -> {
                JsonPrimitive(hide(json.asString))
            }

            else -> {
                json
            }
        }

    /** A skin holds the name and id of the player who uploaded it. Only the address of the picture is kept. */
    private fun hideSkin(text: String): String =
        try {
            val skin = JsonParser.parseString(String(Base64.getDecoder().decode(text))).asJsonObject
            val kept = JsonObject().apply { add("textures", skin.get("textures")) }
            Base64.getEncoder().encodeToString(kept.toString().toByteArray())
        } catch (_: RuntimeException) {
            "signature"
        }

    companion object {
        /** The names behind a rank or a level, such as in "[MVP+] Name found a chest". */
        fun ranked(line: String) = RANKED.findAll(line).map { it.groupValues[1] }

        fun isName(text: String) = NAME.matches(text)

        fun isLobby(word: String) = LOBBY.matches(word)

        // A word may stand right behind an old colour code: in "§bName" the b is not part of the name.
        private const val START = """(?:(?<=§.)|(?<![\w§]))"""
        private val NAME = Regex("""\w{3,16}""")
        private val WORD = Regex("""$START\w{3,16}\b""")
        private val ID =
            Regex("""$START[0-9a-fA-F]{8}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{12}\b""")
        private val LOBBY = Regex("""$START(?:m|M|L|mini|mega)\d+[A-Z]{1,3}\b""")
        private val BASE64 = Regex("""[A-Za-z0-9+/]+=*""")
        private const val RANK =
            """\[(?:VIP|MVP|YOUTUBE|YT|ADMIN|GM|MOD|HELPER|OWNER|MOJANG|EVENTS|MCP|PIG|INNIT)\+*]"""
        private val RANKED = Regex("""(?:$RANK|\[\d{1,3}]) (?:\S )?(\w{3,16})\b""")
        private val CHANNEL =
            Regex("""^(?:From|To) (?:$RANK )?\w{3,16}: |^(?:Party|P|Guild|G|Officer|O|Co-op|Friend|Staff) > """)
        private val SAID = Regex("""^(\[\d{1,3}] )?(?:\S )?($RANK )?(\w{3,16})(?: \[[^]]{1,6}]| \S)?: """)
    }
}

package dev.omega24.geode.module.keys

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * One key, or a key while another is held down, and what it sends. Keys have the names of the game. The rules are
 * those of CommandKeys (Apache-2.0), without its repeats and lists: Hypixel wants one press for each command.
 */
data class Bind(
    val key: String = "",
    val with: String = "",
    /** A command with `/`, or a chat line. With ` | ` between several, each press sends the next one. */
    val line: String = "",
    val place: Place = Place.ANYWHERE,
    val isWritten: Boolean = false,
    val winner: Winner = Winner.GAME,
) {
    enum class Place(val title: String) {
        ANYWHERE("anywhere"),
        NOT_DUNGEONS("not in dungeons"),
        DUNGEONS("in dungeons"),
        ;

        fun has(inDungeons: Boolean) = this == ANYWHERE || (this == DUNGEONS) == inDungeons
    }

    /** Who gets the key when the game uses it too. */
    enum class Winner(val title: String) { GAME("the game"), BOTH("both"), MINE("only this") }

    val lines get() = line.split(" | ").map { it.trim() }.filter { it.isNotEmpty() }
}

/** Your keys and short words, in `keys.json` beside the other settings. */
class Binds(private val file: Path) {
    var keys = emptyList<Bind>()
        private set
    var words = emptyMap<String, String>()
        private set

    init {
        load()
    }

    fun load() {
        if (!file.exists()) return
        try {
            val json = JsonParser.parseString(file.readText()).asJsonObject
            keys = json["keys"]
                ?.asJsonArray
                ?.toList()
                .orEmpty()
                .map { bind(it.asJsonObject) }
            words = json["words"]
                ?.asJsonObject
                ?.entrySet()
                .orEmpty()
                .associate { it.key to it.value.asString }
        } catch (e: RuntimeException) {
            log.error("{} cannot be read; the old keys stay", file, e)
        }
    }

    fun set(keys: List<Bind> = this.keys, words: Map<String, String> = this.words) {
        if (keys == this.keys && words == this.words) return
        this.keys = keys
        this.words = words
        val json = JsonObject()
        json.add("keys", JsonArray().also { all -> keys.map(::json).forEach(all::add) })
        json.add("words", JsonObject().also { all -> words.forEach(all::addProperty) })
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        part.writeText(GSON.toJson(json) + "\n")
        part.moveTo(file, overwrite = true)
    }

    /** The one that [key] starts. A key with another one held down goes before the same key alone. */
    fun find(key: String, inDungeons: Boolean, isHeld: (String) -> Boolean): Bind? {
        val fit = keys.filter { it.key == key && it.lines.isNotEmpty() && it.place.has(inDungeons) }
        return fit.firstOrNull { it.with.isNotEmpty() && isHeld(it.with) } ?: fit.firstOrNull { it.with.isEmpty() }
    }

    companion object {
        private val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

        private fun bind(json: JsonObject): Bind {
            fun text(name: String) = json[name]?.asString.orEmpty()
            return Bind(
                text("key"),
                text("with"),
                text("line"),
                Bind.Place.entries.firstOrNull { it.title == text("where") } ?: Bind.Place.ANYWHERE,
                text("does") == "write",
                Bind.Winner.entries.firstOrNull { it.title == text("winner") } ?: Bind.Winner.GAME,
            )
        }

        private fun json(bind: Bind) = JsonObject().apply {
            addProperty("key", bind.key)
            if (bind.with.isNotEmpty()) addProperty("with", bind.with)
            addProperty("line", bind.line)
            if (bind.place != Bind.Place.ANYWHERE) addProperty("where", bind.place.title)
            if (bind.isWritten) addProperty("does", "write")
            if (bind.winner != Bind.Winner.GAME) addProperty("winner", bind.winner.title)
        }

        /** `alt+c` is the key C with the left Alt held down. */
        fun keys(text: String): Pair<String, String> {
            val names = text
                .split('+')
                .map { it.trim().lowercase() }
                .map { NAMES[it] ?: it }
                .map { if (it.startsWith("key.")) it else "key.keyboard.$it" }
            return names.last() to if (names.size > 1) names.first() else ""
        }

        private val NAMES = listOf("alt", "shift", "control").associateWith { "left.$it" } +
            mapOf("ctrl" to "left.control")

        /** The keys in a `commandkeys.json`. What sends more than one line at once, or repeats, stays out. */
        fun commandKeys(text: String): List<Bind> {
            val macros = JsonParser
                .parseString(text)
                .asJsonObject["profiles"]
                .asJsonArray
                .flatMap {
                    it.asJsonObject["macros"]
                        ?.asJsonArray
                        ?.toList()
                        .orEmpty()
                }.map { it.asJsonObject }
            return macros.flatMap { macro ->
                fun text(name: String) = macro[name]?.asString.orEmpty()
                val lines = macro["messages"]
                    ?.asJsonArray
                    ?.toList()
                    .orEmpty()
                    .map { it.asJsonObject["string"].asString }
                    .filter { it.isNotBlank() }
                val mode = text("sendMode")
                val isOne = lines.size == 1 || mode == "CYCLE"
                if (!isOne || lines.isEmpty() || mode in REPEATING) return@flatMap emptyList()
                listOf("keybind", "altKeybind").mapNotNull { macro[it]?.asJsonObject }.mapNotNull { keys ->
                    fun key(name: String) = keys[name]
                        ?.asString
                        .orEmpty()
                        .takeIf { it != UNKNOWN }
                        .orEmpty()
                    val winner = when (text("conflictStrategy")) {
                        "ASSERT" -> Bind.Winner.BOTH
                        "VETO" -> Bind.Winner.MINE
                        else -> Bind.Winner.GAME
                    }
                    Bind(
                        key("keyName"),
                        key("limitKeyName"),
                        lines.joinToString(" | "),
                        isWritten = mode == "TYPE",
                        winner = winner,
                    ).takeIf { it.key.isNotEmpty() }
                }
            }
        }

        private const val UNKNOWN = "key.keyboard.unknown"
        private val REPEATING = setOf("REPEAT", "RANDOM")
    }
}

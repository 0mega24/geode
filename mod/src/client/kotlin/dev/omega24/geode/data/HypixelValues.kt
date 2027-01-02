package dev.omega24.geode.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.reflect.KProperty

/**
 * What Hypixel can change without us: the texts it writes, slots and numbers. They are in `data/values/<topic>.json`
 * and not in the code. A file with the same name in `geode/values` or `config/geode/values` changes single values of
 * it while the game runs; yours in `config` come last. A value that does not fit is left out, and the one that came
 * with Geode counts.
 */
object HypixelValues {
    /** Reads as the value that counts now, so ask it each time and do not keep the answer. */
    class Live<T : Any> internal constructor(private val key: String, private val read: (JsonElement) -> T) {
        private val own = ownOf(key)?.let(read)

        @Volatile
        lateinit var now: T
            private set

        init {
            renew()
        }

        operator fun getValue(owner: Any?, property: KProperty<*>) = now

        internal fun renew() {
            now = try {
                read(find(key))
            } catch (e: RuntimeException) {
                problems[key] = e.message ?: e.toString()
                log.warn("The value {} does not fit and is left out: {}", key, e.message)
                own ?: throw e
            }
        }
    }

    private val own = ConcurrentHashMap<String, Map<String, JsonElement>>()
    private val live = ConcurrentHashMap<String, Live<*>>()

    @Volatile
    private var changes = emptyMap<String, JsonElement>()

    /** Why a changed value is left out, by its key. */
    val problems = ConcurrentHashMap<String, String>()

    fun report(): String {
        val used = (changes.keys - problems.keys).sorted().map { "§a$it" }
        val left = problems.toSortedMap().map { (key, why) -> "§c$key §7$why" }
        return (used + left).joinToString("\n").ifEmpty { "§7No values changed" }
    }

    /** The first group and so on are read by number, so a new pattern needs as many of them as the old one. */
    fun pattern(key: String): Live<Regex> = live(key) { patternsOf(key, it).single() }

    /** Several that mean the same. */
    fun patterns(key: String): Live<List<Regex>> = live(key, "$key as a list") { patternsOf(key, it) }

    /** A table: each row is one text with its [columns] between commas, such as `Wolf, Sven Packmaster, 9`. */
    fun <T : Any> rows(key: String, columns: Int, read: (List<String>) -> T): Live<List<T>> =
        live(key, "$key as rows") { all ->
            all.asJsonArray.map { row ->
                val cells = row.asString.split(", ")
                require(cells.size == columns) { "it needs $columns columns: $row" }
                read(cells)
            }
        }

    /** Files that change what came with Geode: single values, with the same keys. The last folder wins. */
    fun load(folders: List<Path>) {
        val found = HashMap<String, JsonElement>()
        problems.clear()
        for (file in folders.filter { it.exists() }.flatMap { it.listDirectoryEntries("*.json").sorted() }) {
            val topic = file.nameWithoutExtension
            try {
                found += keys(topic, file.readText())
            } catch (e: RuntimeException) {
                problems[topic] = e.message ?: e.toString()
                log.warn("{} can not be read and is left out", file, e)
            }
        }
        // `make live` copies all of them, also those that are the same.
        changes = found.filter { (key, value) -> ownOf(key) != value }
        live.values.forEach { it.renew() }
    }

    /** All that ask for a key in the same form ([id]) get the same one, also a module that starts again. */
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> live(
        key: String,
        id: String = key,
        read: (JsonElement) -> T,
    ) = live.getOrPut(id) { Live(key, read) } as Live<T>

    /** A module that is newer than Geode can bring values of its own in one of the folders. */
    private fun find(key: String) = requireNotNull(changes[key] ?: ownOf(key)) { "there is no value $key" }

    private fun ownOf(key: String): JsonElement? {
        val topic = key.substringBefore('.')
        return own.getOrPut(topic) {
            val file = HypixelValues::class.java.getResourceAsStream("/geode-values/$topic.json")
            file?.use { keys(topic, it.readBytes().decodeToString()) }.orEmpty()
        }[key]
    }

    /** `{"done": 1}` in `daily.json` is `daily.done`. */
    fun keys(topic: String, text: String): Map<String, JsonElement> =
        JsonParser
            .parseString(text)
            .asJsonObject
            .entrySet()
            .associate { "$topic.${it.key}" to it.value }

    /**
     * A pattern alone, a list of them, or `{"match": "^Yum!", "yes": ["Yum! Cake"], "no": ["Somebody: Yum!"]}` with
     * lines that it must and must not find. `{words.ranks}` in a pattern is another value.
     */
    fun patternsOf(key: String, json: JsonElement): List<Regex> {
        val match = if (json.isJsonObject) json.asJsonObject["match"] else json
        val all =
            (if (match.isJsonArray) match.asJsonArray.toList() else listOf(match)).map { Regex(whole(it.asString)) }

        fun lines(name: String) = (json as? JsonObject)?.get(name)?.asJsonArray?.map { it.asString }

        fun isFound(line: String) = all.any { it.containsMatchIn(line) }
        lines("yes")?.firstOrNull { !isFound(it) }?.let { error("it must find: $it") }
        lines("no")?.firstOrNull(::isFound)?.let { error("it must not find: $it") }
        val first = ownOf(key)?.takeIf { it != json }?.let { patternsOf(key, it) } ?: return all
        val groups = first.maxOf(::groups)
        require(all.maxOf(::groups) == groups) { "it needs $groups groups" }
        return all
    }

    private fun whole(pattern: String): String =
        PART.replace(pattern) { whole(find(it.groupValues[1]).asString) }

    private fun groups(regex: Regex) = regex.toPattern().matcher("").groupCount()

    private val PART = Regex("""\{([a-z_]+\.[a-z_]+)}""")
}

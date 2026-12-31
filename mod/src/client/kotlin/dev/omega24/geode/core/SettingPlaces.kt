package dev.omega24.geode.core

/** Where a player finds a setting. [isMore]: only behind More. [name] is empty when it keeps the one of its module. */
class SettingPlace(val key: String, val topic: String, val group: String, val isMore: Boolean, val name: String)

/**
 * The order of the settings, apart from the modules that make them. It stands in `data/settings`: `places.txt` has the
 * topics and groups, `words.txt` what a player also calls a setting. Neither changes a key or a value of the player.
 */
object SettingPlaces {
    /** A name may have a plus too, so the one before More is known by the key behind it. */
    private val MORE = Regex("""\s\+\s(?=\w+\.\w)""")

    /** All places in their order. */
    val all: List<SettingPlace> by lazy { read(file("places")) }

    /** What a player also types for a setting, by its key. */
    val words: Map<String, String> by lazy {
        file("words").filter(String::isNotBlank).associate {
            it.substringBefore('=').trim() to it.substringAfter('=').trim()
        }
    }

    private val found by lazy {
        all.associate { it.key to listOf(it.name, it.group, it.topic, words[it.key].orEmpty()).joinToString(" ") }
    }

    /** All that a search finds the setting [key] by, beside what its module calls it. */
    fun search(key: String) = found[key].orEmpty()

    /** The same for each setting of [module], also while it is off and has made none. */
    fun searchAll(module: String) = found.filterKeys { it.startsWith("$module.") }.values

    /**
     * `# Topic | icon | what is in it`, `## Group`, and settings with `|` between them. `> Group` names a group that
     * stands elsewhere and `@keys` a list that is made: neither gives a setting a place.
     */
    fun read(lines: List<String>): List<SettingPlace> {
        var topic = ""
        var group = ""
        return buildList {
            for (line in lines) {
                when {
                    line.startsWith("## ") -> group = line.removePrefix("## ").trim()
                    line.startsWith("# ") -> topic = line.removePrefix("# ").substringBefore('|').trim()
                    !line.startsWith(">") && !line.startsWith("@") -> addAll(row(line, topic, group))
                }
            }
        }
    }

    private fun row(line: String, topic: String, group: String) = line.split(MORE, 2).flatMapIndexed { part, text ->
        text.split(" | ").filter(String::isNotBlank).map {
            SettingPlace(it.substringBefore('=').trim(), topic, group, part == 1, it.substringAfter('=', "").trim())
        }
    }

    private fun file(name: String) =
        checkNotNull(SettingPlaces::class.java.getResource("/geode-settings/$name.txt")) { "no order called $name" }
            .readText()
            .lines()
}

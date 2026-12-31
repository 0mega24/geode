package dev.omega24.geode.core

/**
 * Where a player finds a setting. A [key] without a dot is the switch of that module. [isMore]: only behind More.
 * [name] is empty when it keeps the one of its module.
 */
class SettingPlace(val key: String, val topic: String, val group: String, val isMore: Boolean, val name: String)

/**
 * The order of the settings, apart from the modules that make them. It stands in `data/settings`: `places.txt` has the
 * topics and groups, `words.txt` what a player also calls a setting. Neither changes a key or a value of the player.
 */
object SettingPlaces {
    /** A name may have a plus too, so the one before More is known by the key behind it. */
    private val MORE = Regex("""\s\+\s(?=\w+\.\w)""")

    /** How many rows a search shows. */
    private const val BEST = 8

    /** One word more counts more than any place where the others stand. */
    private const val WORD = 100

    private val NO_LETTERS = Regex("""\W+""")
    private val ENDING = Regex("(ing|ed|es|s)$")

    /** Without their ending such words would fit too much. */
    private const val SHORT = 4
    private val SMALL =
        "a an the my of to in on for is it i me and with when that this be".split(' ').toSet()

    /** All places in their order. */
    val all: List<SettingPlace> by lazy { read(file("places")) }

    /** What a player also types for a setting, by its key. */
    val words: Map<String, String> by lazy {
        file("words").filter(String::isNotBlank).associate {
            it.substringBefore('=').trim() to it.substringAfter('=').trim()
        }
    }

    /** What the search knows of a setting without its module: the new name, the words, and where it stands. */
    private class Known(val key: String, val name: List<String>, val words: List<String>, val group: List<String>)

    private val known by lazy {
        all.map { Known(it.key, split(it.name), split(words[it.key].orEmpty()), split("${it.group} ${it.topic}")) }
    }

    /**
     * The keys that fit [text] best, the best one first. Any word of it counts, from the start of a word: most words
     * first, then a name before other words before a group. [titles] is what the modules call their settings; one that
     * is off has made none, and is found by the rest.
     */
    fun search(text: String, titles: Map<String, String>): List<String> {
        val asked = split(text).filter { it !in SMALL }.map { if (it.length > SHORT) it.replace(ENDING, "") else it }
        return known
            .map { it.key to score(asked, listOf(it.group, it.words, it.name + split(titles[it.key].orEmpty()))) }
            .filter { (_, score) -> score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(BEST)
            .map { (key) -> key }
    }

    /** [places] has the one that counts most last. */
    private fun score(asked: List<String>, places: List<List<String>>) = asked.sumOf { word ->
        val at = places.indexOfLast { place -> place.any { it.startsWith(word) } }
        if (at < 0) 0 else WORD + at
    }

    private fun split(text: String) = text.lowercase().split(NO_LETTERS).filter(String::isNotEmpty)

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

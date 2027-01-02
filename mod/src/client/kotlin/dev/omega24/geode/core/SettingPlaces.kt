package dev.omega24.geode.core

/**
 * Where a player finds a setting. A [key] without a dot is the switch of that module. [isMore]: only behind More.
 * [name] is empty when it keeps the one of its module.
 */
class SettingPlace(val key: String, val topic: String, val group: String, val isMore: Boolean, val name: String)

/** What stands together. [links] are the titles of groups elsewhere; [hasKeys]: it shows each setting that is a key. */
class SettingGroup(val title: String) {
    val places = mutableListOf<SettingPlace>()
    val links = mutableListOf<String>()
    var hasKeys = false
        internal set

    /** The module whose switch stands beside the title. */
    val module get() = places.firstOrNull()?.key?.takeIf { '.' !in it }
}

/** [icon] is the name of its picture, and [about] what is in it. */
class SettingTopic(val title: String, val icon: String, val about: String) {
    val groups = mutableListOf<SettingGroup>()
}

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
    private val ENDING = Regex("(ing|ed|ies|es|s|y)$")

    /** Without their ending such words would fit too much. */
    private const val SHORT = 4
    private val SMALL =
        "a an the my of to in on for is it i me and with when that this be".split(' ').toSet()

    val topics: List<SettingTopic> by lazy { read(file("places")) }

    /** All places in their order. */
    val all: List<SettingPlace> by lazy { topics.flatMap { it.groups }.flatMap { it.places } }
    private val byKey by lazy { all.associateBy { it.key } }

    fun of(key: String) = byKey[key]

    /** The first place of each group that has the switch of a module beside its title, by that module. */
    private val leads by lazy {
        topics
            .flatMap { it.groups }
            .filter { it.module != null }
            .map { it.places.first() }
            .associateBy { it.key }
    }

    /** The first group that [isIt], with its topic. */
    fun find(isIt: (SettingGroup) -> Boolean) = topics.firstNotNullOfOrNull { topic ->
        topic.groups.firstOrNull(isIt)?.let { topic to it }
    }

    /** What a player reads for [setting] everywhere; the switch of a module stands alone, so it says its topic too. */
    fun title(setting: Setting<*>) =
        nameOf(setting.key) ?: of(setting.key)?.name.orEmpty().ifEmpty { setting.title }

    /** What [key] is called; for one without a name here its own word. */
    fun name(key: String) = of(key)?.name.orEmpty().ifEmpty { key.substringAfter('.') }

    /** The group with the switch of [module] beside its title, which is then the name of the module there. */
    fun groupOf(module: String) = leads[module]?.group

    /** The name of [module] where its topic is not to be seen. */
    fun nameOf(module: String) = leads[module]?.run { if (topic == group) group else "$topic: $group" }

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
    fun read(lines: List<String>): List<SettingTopic> {
        val topics = mutableListOf<SettingTopic>()

        fun group() = topics.last().groups.last()
        for (line in lines.filter(String::isNotBlank)) {
            when {
                line.startsWith("## ") -> topics.last().groups += SettingGroup(line.removePrefix("## ").trim())
                line.startsWith("# ") -> topics += topic(line.removePrefix("# ").split('|').map(String::trim))
                line.startsWith(">") -> group().links += line.drop(1).split(" | ").map(String::trim)
                line.startsWith("@") -> group().hasKeys = true
                else -> group().places += row(line, topics.last().title, group().title)
            }
        }
        return topics
    }

    private fun topic(parts: List<String>) =
        SettingTopic(parts[0], parts.getOrElse(1) { "" }, parts.getOrElse(2) { "" })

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

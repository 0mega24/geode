package dev.omega24.geode.module.rules

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.game.Weight
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime

enum class Action(val weight: Weight = Weight.OFF) {
    HIDE,

    /** Another text in its place. */
    TEXT,

    /** A small card. */
    NOTE(Weight.SMALL),

    /** Large, with a sound. */
    ALERT(Weight.BIG),
    ;

    val word = name.lowercase()
}

/**
 * [find] is a part of the message, or a pattern when it stands between slashes. `$1` in [text] is its first group.
 * [where] is an island or area; empty is everywhere. With a source to come [from], `*` is all that comes from there.
 */
class Rule(
    val find: String,
    val action: Action,
    val text: String = "",
    val where: String = "",
    val from: ChatSource? = null,
) {
    private val pattern =
        if (find == ALL && from != null) {
            Regex("^")
        } else if (find.length > 2 && find.startsWith("/") && find.endsWith("/")) {
            Regex(find.substring(1, find.length - 1))
        } else {
            Regex(Regex.escape(find), RegexOption.IGNORE_CASE)
        }

    /** The text with its groups filled in; null when the rule is not about this message. */
    fun read(plain: String, island: String, area: String): String? {
        if (where.isNotEmpty() && where != island && where != area) return null
        val found = pattern.find(plain) ?: return null
        if (from != null && from != ChatSource.of(plain)) return null
        return found.groupValues.drop(1).foldIndexed(text) { i, out, group -> out.replace("$${i + 1}", group) }
    }

    override fun toString() =
        "§f$find §8> §e${action.word}" + (if (text.isEmpty()) "" else " §r$text") +
            (if (from == null) "" else " §7from ${from.word}") + if (where.isEmpty()) "" else " §7in $where"

    companion object {
        const val ALL = "*"

        /** The server never sends the lines of mods, so a rule never hears one. */
        private val HEARD = (ChatSource.entries - ChatSource.MODS).joinToString("|") { it.word }
        private val LINE =
            Regex("""^(.+?) > (hide|text|note|alert)(?: (.+?))?(?: from ($HEARD))?(?: in "([^"]+)")?$""")

        /** `slain by > hide`, `/^(\w+) is ready/ > alert §a$1!`, `* > hide from guild` or `Boop > note in "Dungeon Hub"`. */
        fun parse(line: String): Rule? {
            val (find, action, text, from, where) = LINE.find(line.trim())?.destructured ?: return null
            if (action == "text" && text.isEmpty()) return null
            return Rule(find, Action.valueOf(action.uppercase()), text.replace('&', '§'), where, ChatSource.named(from))
        }
    }
}

/** The rules and their file. The first one that fits a message counts. */
class Rules(private val path: Path) {
    private val file = SafeFile(path)
    var all = emptyList<Rule>()
        private set
    private var read: FileTime? = null

    init {
        refresh()
    }

    /** Reads the file when it is new. With a broken file the old rules stay. */
    fun refresh() {
        if (!path.exists()) return
        val time = path.getLastModifiedTime()
        if (time == read) return
        read = time
        all = file.read(::parse) ?: return
    }

    private fun parse(text: String) = JsonParser.parseString(text).asJsonArray.map {
        val json = it.asJsonObject

        fun text(name: String) = json.get(name)?.asString.orEmpty()
        val action = Action.valueOf(text("do").uppercase())
        Rule(text("find"), action, text("text"), text("where"), ChatSource.named(text("from")))
    }

    fun report() =
        if (all.isEmpty()) {
            "§7No rules yet. Such as: §f/geode rule add slain by > hide"
        } else {
            all.withIndex().joinToString("\n") { (i, rule) -> "§7${i + 1}. $rule" }
        }

    fun add(line: String): String {
        val rule = try {
            Rule.parse(line)
        } catch (e: java.util.regex.PatternSyntaxException) {
            return "§cThat pattern is broken: ${e.description}"
        }
        if (rule ==
            null
        ) {
            return "§cSay it like this: slain by > hide. Also: > text <new text>, > note, > alert, and at the end: from guild"
        }
        save(all + rule)
        return "§7Rule ${all.size}: $rule"
    }

    fun remove(number: Int?): String {
        val rule = all.getOrNull((number ?: 0) - 1) ?: return "§cThere is no such rule"
        save(all - rule)
        return "§7Gone: $rule"
    }

    private fun save(new: List<Rule>) {
        all = new
        val json = JsonArray()
        for (rule in new) {
            json.add(
                JsonObject().apply {
                    addProperty("find", rule.find)
                    addProperty("do", rule.action.word)
                    if (rule.text.isNotEmpty()) addProperty("text", rule.text)
                    if (rule.where.isNotEmpty()) addProperty("where", rule.where)
                    if (rule.from != null) addProperty("from", rule.from.word)
                },
            )
        }
        file.write(GSON.toJson(json) + "\n")
        read = path.getLastModifiedTime()
    }

    private companion object {
        val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()!!
    }
}

package dev.omega24.geode.module.wiki

/** A piece of text in one style. [color] is a `§` code; [link] is the page that a click opens. */
data class Span(val text: String, val color: Char = 'f', val link: String? = null)

/** An item in a grid. [lore] has `§` codes; [picture] is the item that the wiki shows for it. */
data class Cell(val name: String, val count: Int, val lore: List<String> = emptyList(), val picture: String? = null)

sealed interface Block {
    /** [level] 2 is a chapter, 3 a part of it. */
    data class Heading(val text: String, val level: Int) : Block

    /** [icon] is the item whose picture stands before it. */
    data class Text(val spans: List<Span>, val depth: Int = 0, val icon: String? = null) : Block

    /** One line of the box with the facts. */
    data class Fact(val name: String, val value: List<Span>) : Block

    /** The rows of the grid; null is an empty place. */
    data class Grid(val rows: List<List<Cell?>>, val result: Cell?) : Block

    /** The slots of a menu of the game. */
    data class Menu(val rows: List<List<Cell?>>) : Block

    data class Table(val rows: List<List<Field>>) : Block
}

/** A place in a table, [across] columns wide and [down] rows high. */
data class Field(val blocks: List<Block>, val isHead: Boolean = false, val across: Int = 1, val down: Int = 1)

/** A page of the SkyBlock Wiki without what only a browser can show. [facts] is the box at its side. */
class WikiPage(val title: String, val facts: List<Block>, val body: List<Block>) {
    companion object {
        fun read(title: String, html: String) = Reader().read(title, html)
    }
}

/** Reads the HTML that MediaWiki makes. It is not for any other HTML. */
private class Reader {
    private class Open(
        val tag: String,
        val color: Char?,
        val link: String?,
        val isIcon: Boolean,
        val end: () -> Unit,
    )

    private val facts = mutableListOf<Block>()
    private val body = mutableListOf<Block>()
    private val open = ArrayDeque<Open>()
    private var spans = mutableListOf<Span>()
    private var lists = 0
    private var isInBox = false

    private var isLabel = false

    /** The name of the fact whose value is being read. */
    private var fact: String? = null

    // The grid that is being read.
    private var rows: MutableList<MutableList<Cell?>>? = null
    private var result: Cell? = null
    private var isResult = false

    /** Inside of a page of a menu that you would have to click for. */
    private var isHidden = false

    /** The table of levels of the last menu; its next pages go on with it. */
    private var levels: MutableList<List<Field>>? = null

    // The table that is being read, and what is in the place of it that is open.
    private var table: MutableList<MutableList<Field>>? = null
    private var field: MutableList<Block>? = null

    /** The item in the picture before the text. */
    private var icon: String? = null

    fun read(title: String, html: String): WikiPage {
        var skipped = 0
        for (token in TOKEN.findAll(html)) {
            val (slash, name, attributes, text) = token.destructured
            val tag = name.lowercase()
            when {
                token.value.startsWith("<!--") -> {}

                // Inside of something that we leave out only the depth counts.
                skipped > 0 -> {
                    if (tag.isNotEmpty() && tag !in ALONE) skipped += if (slash.isEmpty()) 1 else -1
                }

                tag.isEmpty() -> {
                    text(decode(text))
                }

                slash.isNotEmpty() -> {
                    close(tag)
                }

                else -> {
                    val classes = decode(attribute(attributes, "class")).split(' ')
                    if (classes.any { it in LEFT_OUT } || tag in CODE || isOtherTab(classes)) {
                        if (tag !in ALONE) skipped = 1
                    } else {
                        open(tag, classes, attributes)
                    }
                }
            }
        }
        flush()
        // A headline whose facts were all left out says nothing.
        val used = facts.filterIndexed { i, block -> block !is Block.Heading || facts.getOrNull(i + 1) is Block.Fact }
        return WikiPage(title, used, body)
    }

    /** An item with several rarities has a tab for each; the first is enough. */
    private fun isOtherTab(classes: List<String>) = "section" in classes && "active" !in classes

    private fun open(tag: String, classes: List<String>, attributes: String) {
        if (tag == "br") {
            return when {
                isLabel -> text(" ")
                fact != null -> comma()
                else -> flush()
            }
        }
        if (tag == "img" && rows != null) picture(decode(attribute(attributes, "alt")).removeSuffix(".png"))
        if (tag in ALONE) return
        val color = classes.firstNotNullOfOrNull { COLORS[it.removePrefix("color-")] }
        val link = if (tag == "a") link(decode(attribute(attributes, "href"))) else null
        val isIcon = "spriteicon" in classes
        if (link != null && spans.isEmpty() && open.any { it.isIcon }) icon = link
        var end = {}
        when {
            "wikitable" in classes && table == null && !isInBox && fact == null -> {
                flush()
                table = mutableListOf()
                end = {
                    flush()
                    val rows = table.orEmpty().filter { it.isNotEmpty() }
                    table = null
                    if (rows.isNotEmpty()) out(Block.Table(rows))
                }
            }

            // A table inside of another one is only text.
            table != null && field == null && tag == "tr" -> {
                flush()
                table?.add(mutableListOf())
            }

            table != null && field == null && (tag == "td" || tag == "th") -> {
                flush()
                val blocks = mutableListOf<Block>()
                field = blocks
                end = {
                    flush()
                    field = null
                    val across = span(attributes, "colspan")
                    table?.lastOrNull()?.add(Field(blocks, tag == "th", across, span(attributes, "rowspan")))
                }
            }

            "infobox" in classes -> {
                flush()
                isInBox = true
                end = {
                    flush()
                    isInBox = false
                }
            }

            "infobox-title" in classes || "infobox-header" in classes || tag in HEADINGS -> {
                flush()
                val level = tag.removePrefix("h").toIntOrNull() ?: 3
                end = {
                    val text = take().joinToString("") { it.text }
                    // The title of the box is the title of the page.
                    if (text.isNotEmpty() && "infobox-title" !in classes) out(Block.Heading(text, level))
                }
            }

            "infobox-row-label" in classes -> {
                flush()
                isLabel = true
                end = {
                    isLabel = false
                    fact = take().joinToString("") { it.text }
                }
            }

            "infobox-row-value" in classes -> {
                fact = fact ?: ""
                end = {
                    val value = take()
                    if (value.isNotEmpty() && value.none { "???" in it.text }) out(Block.Fact(fact.orEmpty(), value))
                    fact = null
                }
            }

            "sbw-ui-tab-content" in classes && "display: none" in attributes && !isHidden -> {
                flush()
                isHidden = true
                end = {
                    flush()
                    isHidden = false
                }
            }

            "mcui" in classes -> {
                flush()
                rows = mutableListOf()
                result = null
                val isMenu = "mcui-Chest" in classes
                end = {
                    flush()
                    val all = rows.orEmpty().filter { it.isNotEmpty() }
                    rows = null
                    if (all.any { row -> row.any { it != null } }) {
                        if (isMenu) menu(all) else out(Block.Grid(all, result))
                    }
                }
            }

            "mcui-row" in classes -> {
                rows?.add(mutableListOf())
            }

            "mcui-output" in classes -> {
                isResult = true
                end = { isResult = false }
            }

            "invslot" in classes -> {
                // A slot without an item stays empty.
                if (!isResult) rows?.lastOrNull()?.add(null)
                end = { take(rows != null) }
            }

            "invslot-item" in classes -> {
                cell(
                    decode(attribute(attributes, "data-minetip-title")),
                    decode(attribute(attributes, "data-minetip-text")),
                )
            }

            "invslot-stacksize" in classes -> {
                end = { count(take(true).joinToString("") { it.text }) }
            }

            tag == "ul" || tag == "ol" -> {
                if (fact == null) flush()
                lists++
                end = { lists-- }
            }

            tag in BLOCKS -> {
                if (fact != null) comma() else flush()
                end = { if (fact == null) flush() }
            }

            tag == "td" || tag == "th" -> {
                if (spans.isNotEmpty()) {
                    spans[spans.lastIndex] = spans.last().let { it.copy(text = it.text.trimEnd()) }
                    spans += Span("  |  ", '8')
                }
            }
        }
        open.addLast(Open(tag, color ?: if (tag == "th") 'e' else null, link, isIcon, end))
    }

    private fun span(attributes: String, name: String) =
        attribute(attributes, name).toIntOrNull()?.coerceIn(1, MOST_SPAN) ?: 1

    private fun close(tag: String) {
        // Something that was never opened, or a tag that HTML lets you leave open.
        val index = open.indexOfLast { it.tag == tag }
        if (index < 0) return
        while (open.size > index) open.removeLast().end()
    }

    private fun text(raw: String) {
        val text = raw.replace(PRIVATE, "").replace(SPACE, " ")
        if (text.isEmpty() || (text == " " && spans.isEmpty())) return
        val link = open.lastOrNull { it.link != null }?.link
        val color = open.lastOrNull { it.color != null }?.color ?: if (link != null) 'b' else 'f'
        val last = spans.lastOrNull()
        val clean = if (last == null || last.text.endsWith(" ")) text.trimStart() else text
        if (clean.isEmpty()) return
        if (last != null && last.color == color && last.link == link) {
            spans[spans.lastIndex] = last.copy(text = last.text + clean)
        } else {
            spans += Span(clean, color, link)
        }
    }

    /** The steps of a collection or a skill as a table; any other menu keeps its slots. */
    private fun menu(rows: List<List<Cell?>>) {
        val steps = rows.flatten().filterNotNull().mapNotNull(::step)
        val old = levels
        if (steps.size < 2) return out(Block.Menu(rows))
        if (isHidden && old != null) {
            old += steps
            return
        }
        val head =
            listOf("Level", "Needs", "Rewards").map { Field(listOf(Block.Text(listOf(Span(it, 'e')))), isHead = true) }
        levels = (listOf(head) + steps).toMutableList().also { out(Block.Table(it)) }
    }

    /** `Oak Log IX` with `0/25k` and its rewards as one line of a table. */
    private fun step(cell: Cell): List<Field>? {
        val plain = cell.lore.map { it.replace(CODES, "").replace('\u00A0', ' ').trim() }
        val from = plain.indexOf("Rewards:").takeIf { it >= 0 } ?: return null
        val level = cell.name.substringAfterLast(' ').takeIf(LEVEL::matches) ?: return null
        val needs = plain
            .firstNotNullOfOrNull { NEEDS.find(it) }
            ?.groupValues
            ?.get(1)
            .orEmpty()
        val rewards = mutableListOf<Span>()
        for (line in cell.lore.drop(from + 1).takeWhile { it.replace(CODES, "").isNotBlank() }) {
            if (rewards.isNotEmpty()) rewards += Span(", ", '7')
            rewards += reward(line)
        }

        fun field(vararg spans: Span) = Field(listOf(Block.Text(spans.toList())))
        return listOf(field(Span(level)), field(Span(needs, '6')), field(*rewards.toTypedArray()))
    }

    /** What a recipe or a trade is for has a page of its own. */
    private fun reward(line: String): List<Span> {
        val plain = line.replace(CODES, "").replace(SPACE, " ").trim()
        val page = GIVES.find(plain)?.groupValues?.get(1)
        val color = COLORED.findAll(line).map { it.groupValues[1][0] }.firstOrNull { it != '7' } ?: 'f'
        if (page == null) return listOf(Span(plain, color))
        return listOf(Span(page, color, page), Span(plain.removePrefix(page), '7'))
    }

    private fun cell(title: String, text: String) {
        val rows = rows ?: return
        val name = title.replace(MINETIP, "").trim().ifEmpty { return }
        val lore = if (text.isEmpty()) {
            emptyList()
        } else {
            decode(text).replace(CODE_SIGN, "§").split(LINE_END).map {
                it.replace("\\/", "/")
            }
        }
        val cell = Cell(name, 1, lore)
        // A slot that changes has several items; the first stands for all.
        if (isResult) {
            result = result ?: cell
        } else {
            rows.lastOrNull()?.let { if (it.isNotEmpty() && it.last() == null) it[it.lastIndex] = cell }
        }
    }

    private fun picture(name: String) {
        if (isResult) {
            result = result?.let { it.copy(picture = it.picture ?: name) }
        } else {
            rows?.lastOrNull()?.let { row ->
                row.lastOrNull()?.let { row[row.lastIndex] = it.copy(picture = it.picture ?: name) }
            }
        }
    }

    private fun count(text: String) {
        val count = text.trim().toIntOrNull() ?: return
        if (isResult) {
            result = result?.copy(count = count)
        } else {
            rows?.lastOrNull()?.let { row -> row.lastOrNull()?.let { row[row.lastIndex] = it.copy(count = count) } }
        }
    }

    private fun comma() {
        val last = spans.lastOrNull() ?: return
        if (!last.text.trimEnd().endsWith(",")) spans += Span(", ", '7')
    }

    /** What was read since the last time. */
    private fun take(isDropped: Boolean = false): List<Span> {
        val all = spans
        spans = mutableListOf()
        if (isDropped) return all
        while (all.isNotEmpty() && all.last().text.trim() in EMPTY) all.removeLast()
        if (all.isNotEmpty()) all[all.lastIndex] = all.last().let { it.copy(text = it.text.trimEnd()) }
        return all
    }

    private fun flush() {
        if (fact != null) return
        val text = take()
        if (text.isNotEmpty()) out(Block.Text(text, lists, icon))
        icon = null
    }

    private fun out(block: Block) {
        if (isHidden) return
        (field ?: if (isInBox) facts else body) += block
    }

    private companion object {
        val TOKEN =
            Regex(
                """<!--.*?-->|<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:[^">]++|"[^"]*+")*+)>|([^<]+)""",
                RegexOption.DOT_MATCHES_ALL,
            )
        val ALONE = setOf("br", "img", "hr", "input", "wbr", "link", "meta", "col")
        val BLOCKS = setOf("p", "div", "li", "tr", "table", "dt", "dd", "pre", "blockquote", "caption")
        val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5")
        val CODE = setOf("style", "script")
        val EMPTY = setOf("", ",", "|")
        const val MOST_SPAN = 40
        val LEFT_OUT =
            setOf(
                "navbox",
                "toc",
                "mw-editsection",
                "machine-metadata",
                "noexcerpt",
                "infobox-section-labels",
                "auction-house-info-icon",
                "plainlinks",
                "mw-empty-elt",
                "reference",
                "gallery",
            )
        val COLORS =
            mapOf(
                "black" to '8',
                "dark_blue" to '9',
                "dark_green" to '2',
                "dark_aqua" to '3',
                "dark_red" to '4',
                "dark_purple" to '5',
                "gold" to '6',
                "gray" to '7',
                "dark_gray" to '8',
                "blue" to '9',
                "green" to 'a',
                "aqua" to 'b',
                "red" to 'c',
                "light_purple" to 'd',
                "yellow" to 'e',
                "white" to 'f',
            )

        /** Signs that only the font of the wiki or the pack of Hypixel has. */
        val PRIVATE = Regex("[\uE000-\uF8FF]")
        val SPACE = Regex("""[\s\u00A0]+""")
        val MINETIP = Regex("&.")

        /** The tooltips of the wiki have `&` for `§`, a `/` between two lines, and are escaped once more. */
        val CODE_SIGN = Regex("&(?=[0-9a-fk-or])")
        val LINE_END = Regex("""(?<!\\)/""")
        val CODES = Regex("§.")
        val COLORED = Regex("§([0-9a-f])(?=[^§\\s\u00A0])")
        val LEVEL = Regex("[IVXLC]+|\\d+")
        val NEEDS = Regex("""/([\d,.]+[kM]?)$""")
        val GIVES = Regex("^(.+?) (?:Recipes?|Trade)$")
        val ENTITY = Regex("""&(#x?)?(\w+);""")
        val NAMES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "nbsp" to " ", "apos" to "'")

        fun attribute(all: String, name: String) =
            Regex("""(?:^|\s)$name="([^"]*)"""")
                .find(all)
                ?.groupValues
                ?.get(1)
                .orEmpty()

        fun decode(text: String) = if ('&' !in text) {
            text
        } else {
            text.replace(ENTITY) { found ->
                val (kind, name) = found.destructured
                when (kind) {
                    "#x" -> name.toIntOrNull(16)?.let(Character::toString)
                    "#" -> name.toIntOrNull()?.let(Character::toString)
                    else -> NAMES[name]
                } ?: found.value
            }
        }

        /** The name of a page of the wiki; null for a file or another site. */
        fun link(href: String): String? {
            if (!href.startsWith("/w/")) return null
            val name =
                java.net.URLDecoder
                    .decode(
                        href
                            .removePrefix("/w/")
                            .substringBefore('#')
                            .substringBefore('?')
                            .replace("+", "%2B"),
                        Charsets.UTF_8,
                    )
            return name.replace('_', ' ').takeIf { it.isNotEmpty() && ':' !in it }
        }
    }
}

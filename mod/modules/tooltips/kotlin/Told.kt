package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.HypixelValues

/** Where an item is from and in which year stand out in a quiet text. The shape of the sentence says it, no name does. */
object Told {
    private val START by HypixelValues.pattern("tooltips.source_start")
    private val SOURCE by HypixelValues.pattern("tooltips.source")
    private val YEAR by HypixelValues.pattern("tooltips.year")
    private val PIECES = Regex("(§x(?:§.){6}|§.)|[^§]+")
    private const val FROM = "§b"
    private const val WHEN = "§e"

    /** The same for the texts of a card. */
    fun mark(line: Line) = if (line is Line.Words && line.size == Size.TEXT) line.copy(text = mark(line.text)) else line

    /** What Hypixel gave a colour keeps it. */
    fun mark(coded: String): String {
        val plain = StringBuilder()
        val codes = mutableListOf<String>()
        var now = ""
        for (piece in PIECES.findAll(coded)) {
            val code = piece.groupValues[1]
            if (code.isEmpty()) {
                plain.append(piece.value)
                repeat(piece.value.length) { codes += now }
            } else {
                now = if (code[1] in "klmno") now + code else code
            }
        }
        val marks = arrayOfNulls<String>(plain.length)
        for (start in START.findAll(plain)) {
            var at = start.range.last + 1
            while (true) {
                val found = SOURCE.matchAt(plain, at) ?: break
                marks.fill(FROM, found.groups[1]!!.range.first, found.range.last + 1)
                at = found.range.last + 1
            }
        }
        for (year in YEAR.findAll(plain)) marks.fill(WHEN, year.range.first, year.range.last + 1)
        if (marks.all { it == null }) return coded
        val out = StringBuilder()
        var last = ""
        for (i in plain.indices) {
            val isQuiet = codes[i].startsWith("§7") || codes[i].startsWith("§8")
            val code = marks[i]?.takeIf { isQuiet }?.let { it + codes[i].drop(2) } ?: codes[i]
            if (code != last) out.append(code.ifEmpty { "§r" })
            last = code
            out.append(plain[i])
        }
        return "$out"
    }
}

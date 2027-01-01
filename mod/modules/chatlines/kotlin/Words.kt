package dev.omega24.geode.module.chatlines

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

/** What a player wrote, as it was meant. Only for what you read: what is sent is never changed. */
object Words {
    private val FORMATS = mapOf("*" to "§o", "**" to "§l", "***" to "§l§o", "~~" to "§m")

    /** A mark touches its words, and no other word from the outside: `2*3*4` is none. */
    private val MARKED =
        Regex("""(?:(?<=§.)|(?<![\w*~]))(\*{1,3}|~~)(?![\s*~])(.*?[^\s*~])\1(?![\w*~])""")
    private val CODE = Regex("""(?:(?<=§.)|(?<!\S))(?:[oh]/|\^[_-]\^)(?!\S)|<3(?!\d)|:[a-z\d]+:""")

    /**
     * The emotes that Hypixel makes of these for ranks that have them. The list is ported from ChatEmojis by RMJTromp,
     * https://github.com/RMJTromp/ChatEmojis (GPL-3.0).
     */
    private val EMOTES = mapOf(
        "<3" to "§c❤",
        ":star:" to "§6✮",
        ":yes:" to "§a✔",
        ":no:" to "§c✖",
        ":java:" to "§b☕",
        ":arrow:" to "§e➜",
        ":shrug:" to "§e¯\\_(ツ)_/¯",
        ":tableflip:" to "§c(╯°□°）╯§f︵ §7┻━┻",
        "o/" to "§d( ﾟ◡ﾟ)/",
        ":123:" to "§a1§e2§c3",
        ":totem:" to "§b☉§e_§b☉",
        ":typing:" to "§e✎§6...",
        ":maths:" to "§a√§e§l(§aπ§a§l+x§e§l)§a§l=§c§lL",
        ":snail:" to "§e@§a'§e-§a'",
        ":thinking:" to "§6(§a0§6.§ao§c?§6)",
        ":gimme:" to "§b༼つ◕_◕༽つ",
        ":wizard:" to "§e(§b'§e-§b'§e)⊃§c━§d☆ﾟ.*･｡ﾟ",
        ":pvp:" to "§e⚔",
        ":peace:" to "§a✌",
        ":oof:" to "§c§lOOF",
        ":puffer:" to "§e§l<('O')>",
        ":snow:" to "§b☃",
        ":yey:" to "§aヽ (◕◡◕) ﾉ",
        ":sloth:" to "§6(§8・§6⊝§8・§6)",
        "h/" to "§eヽ(^◇^*)/",
        ":cat:" to "§e= §b＾● ⋏ ●＾§e =",
        ":dab:" to "§d<§eo§d/",
        ":dog:" to "§6(ᵔᴥᵔ)",
        "^_^" to "§a^_^",
        "^-^" to "§a^-^",
        ":dj:" to "§9ヽ§5(§d⌐§c■§6_§e■§b)§3ノ§9♬",
        ":cute:" to "§e(§a✿§e◠‿◠)",
    )

    /** `**bold**`, `*italic*` and `~~struck~~`, also one in the other. */
    fun markdown(text: String): String {
        var out = text
        var at = 0
        while (true) {
            val found = MARKED.find(out, at) ?: return out
            val (mark, inner) = found.destructured
            val format = FORMATS.getValue(mark)
            out = out.replaceRange(found.range, format + inner + after(out, found.range.first))
            at = found.range.first + format.length
        }
    }

    fun emotes(text: String): String =
        CODE.replace(text) { found -> EMOTES[found.value]?.plus(after(text, found.range.first)) ?: found.value }

    /** Back to what [text] looked like at the letter [at]. */
    private fun after(text: String, at: Int) =
        text.take(at).zipWithNext().filter { it.first == '§' }.fold("§r") { now, (_, code) ->
            when (code) {
                'r' -> "§r"
                in '0'..'9', in 'a'..'f' -> "§r§$code"
                else -> "$now§$code"
            }
        }

    /** The line with another text from the letter [from] on. Each piece keeps its color, click and hover. */
    fun change(line: Component, from: Int, by: (String) -> String): Component {
        val out = Component.empty()
        var at = 0
        line.visit(
            { style, text ->
                val head = (from - at).coerceIn(0, text.length)
                at += text.length
                out.append(Component.literal(text.take(head) + by(text.drop(head))).setStyle(style))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return out
    }
}

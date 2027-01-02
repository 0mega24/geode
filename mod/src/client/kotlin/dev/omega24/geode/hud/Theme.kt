package dev.omega24.geode.hud

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.pow

/**
 * Every colour that Geode draws with. They come from one file, as `#RRGGBB` or `#RRGGBBAA`, and a save
 * in an editor shows in the running game. No module has a colour of its own.
 */
object Theme {
    private class Color(val name: String, val default: Long) {
        var argb = default.toInt()
    }

    private val colors = mutableListOf<Color>()

    private fun color(name: String, default: Long) = Color(name, default).also(colors::add)

    private val cardColor = color("card", 0xB0121216)
    private val panelColor = color("panel", 0xC4121216)
    private val cardEdgeColor = color("cardEdge", 0x4CCECED6)
    private val meterColor = color("meter", 0x99000000)
    private val stripColor = color("strip", 0xA80C0C10)
    private val slotColor = color("slot", 0x6116161C)

    /** What is chosen or worn, and what the eye should find first. */
    private val accentColor = color("accent", 0xFF7FE8FF)
    private val selectedColor = color("selected", 0x1AFFFFFF)
    private val selectedTopColor = color("selectedTop", 0xFFF0F0F0)
    private val selectedBottomColor = color("selectedBottom", 0xFFB8B8BC)

    /** Over what you can not use now; [hideColor] is for what a search does not find. */
    private val shadeColor = color("shade", 0x70101014)
    private val hideColor = color("hide", 0xA0101014)
    private val cooldownColor = color("cooldown", 0x4DFFFFFF)

    private val textColor = color("text", 0xFFFFFFFF)
    private val quietColor = color("quiet", 0xFFB4B4BA)
    private val titleColor = color("title", 0xFFFFE97A)
    private val healthColor = color("health", 0xFFC23A48)
    private val defenseColor = color("defense", 0xFF3F8A4A)
    private val manaColor = color("mana", 0xFF2F78B4)
    private val coinsColor = color("coins", 0xFFFFB84D)
    private val experienceColor = color("experience", 0xFF8EE04E)

    private val greenColor = color("green", 0xFF8EF08E)
    private val aquaColor = color("aqua", 0xFF7FE8FF)
    private val redColor = color("red", 0xFFFF7474)
    private val pinkColor = color("pink", 0xFFFF8CF5)
    private val yellowColor = color("yellow", 0xFFFFE97A)
    private val darkColor = color("dark", 0xFF85858D)
    private val blueColor = color("blue", 0xFF86A8FF)
    private val purpleColor = color("purple", 0xFFC88CFF)
    private val crimsonColor = color("crimson", 0xFFE0525C)

    /** What Hypixel's own colour codes look like. The rest stay as in the game. */
    private val codes =
        mapOf(
            '2' to greenColor,
            '4' to crimsonColor,
            '5' to purpleColor,
            '6' to coinsColor,
            '7' to quietColor,
            '8' to darkColor,
            '9' to blueColor,
            'a' to greenColor,
            'b' to aquaColor,
            'c' to redColor,
            'd' to pinkColor,
            'e' to yellowColor,
            'f' to textColor,
        )

    /** Text that was made with [paint] has to be made again. */
    val changed = Signal<Unit>()

    /** Turns `§` codes into the colours of the theme; what is white there has the color [plain]. */
    fun paint(coded: String, plain: Int = text): Component {
        val out = Component.empty()
        var style = Style.EMPTY
        var from = 0

        fun add(to: Int) {
            if (to > from) out.append(Component.literal(coded.substring(from, to)).withStyle(style))
        }
        for (i in 0 until coded.length - 1) {
            if (coded[i] != '§') continue
            add(i)
            from = i + 2
            val code = coded[i + 1].lowercaseChar()
            val color = codes[code]
            style =
                if (color != null) {
                    Style.EMPTY.withColor((if (color === textColor) plain else color.argb) and 0xFFFFFF)
                } else {
                    ChatFormatting.getByCode(code)?.let(style::applyLegacyFormat) ?: style
                }
        }
        add(coded.length)
        return out
    }

    /** The colours that a setting can name. */
    private val named =
        linkedMapOf(
            "pink" to pinkColor,
            "aqua" to aquaColor,
            "green" to greenColor,
            "yellow" to yellowColor,
            "gold" to coinsColor,
            "red" to redColor,
            "blue" to blueColor,
            "purple" to purpleColor,
            "white" to textColor,
        )
    val names get() = named.keys.toList()

    /** The colour with this name, or of a text such as `#FF88CC`; null for anything else. */
    fun named(name: String) = named[name]?.argb ?: if (name.startsWith("#")) parse(name) else null

    /** Ready ones for a name, from the first letter to the last. */
    val gradients = linkedMapOf(
        "Rainbow" to "FF6B6B FFD166 8EF08E 7FE8FF 86A8FF C88CFF",
        "Sunset" to "FFD166 FF8C5A E0529C",
        "Fire" to "FFE97A FF8A3D D63A2F",
        "Gold" to "FFF3B0 FFB84D B8792A",
        "Forest" to "D4F29B 5FC46B 2B8A6B",
        "Ocean" to "9FF5E4 3FB6E8 3F66D6",
        "Ice" to "FFFFFF BFEFFF 7FC4FF",
        "Galaxy" to "7FB4FF A66BFF FF7BD5",
        "Candy" to "FF8CF5 FFC9E8 8CE6FF",
    ).mapValues { (_, colors) -> colors.split(' ').mapNotNull(::parse) }

    /** What a card or a page is filled with. */
    val ground get() = ARGB.opaque(panel)

    /** The lowest that WCAG allows for large letters. */
    private const val CONTRAST = 3f

    fun canRead(color: Int) = contrast(color, ground) >= CONTRAST

    /** [color], or as near to it as letters on [ground] can be. */
    fun readable(color: Int): Int {
        val away = if (hasShadow) ARGB.opaque(0xFFFFFF) else ARGB.opaque(0)
        return (0..10).map { ARGB.srgbLerp(it / 10f, color, away) }.first(::canRead)
    }

    fun contrast(one: Int, other: Int): Float {
        val (low, high) = listOf(light(one), light(other)).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }

    private fun light(argb: Int): Float {
        fun part(value: Int) =
            (value / 255f).let { if (it <= 0.04f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) }
        return 0.2126f * part(ARGB.red(argb)) + 0.7152f * part(ARGB.green(argb)) + 0.0722f * part(ARGB.blue(argb))
    }

    /** All colours after each other, slow and pale, so it does not flicker. */
    fun rainbow(ahead: Float = 0f): Int {
        val turn = Dates.now() % RAINBOW_MILLIS / RAINBOW_MILLIS.toFloat() + ahead
        return java.awt.Color.HSBtoRGB(turn, 0.45f, 1f)
    }

    /** Each letter in a colour of its own. The idea is the rainbow action bar of SkyHanni (LGPL-2.1). */
    fun rainbow(text: String): Component = Component.empty().apply {
        text.forEachIndexed { i, letter ->
            append(Component.literal("$letter").withColor(rainbow(i / RAINBOW_LETTERS) and 0xFFFFFF))
        }
    }

    /** Each letter a little nearer to pink, from the accent color on. */
    fun fade(text: String): Component = Component.empty().apply {
        text.forEachIndexed { i, letter ->
            val color = ARGB.srgbLerp(i / (text.length - 1).coerceAtLeast(1).toFloat(), accent, pink)
            append(Component.literal("$letter").withColor(color and 0xFFFFFF))
        }
    }

    private const val RAINBOW_MILLIS = 9000L
    private const val RAINBOW_LETTERS = 40f

    const val BLACK = 0xFF000000.toInt()

    /** The sky of the game by day, above and at the horizon. */
    const val SKY_HIGH = 0xFF78A7FF.toInt()
    const val SKY_LOW = 0xFFC0D8FF.toInt()

    val card get() = cardColor.argb
    val panel get() = panelColor.argb
    val cardEdge get() = cardEdgeColor.argb
    val meter get() = meterColor.argb
    val strip get() = stripColor.argb
    val slot get() = slotColor.argb
    val accent get() = named[accentName]?.argb ?: accentColor.argb

    /** One of [names] in place of what the theme has for it. */
    var accentName = ""
    val selected get() = selectedColor.argb

    /** The ground of a slot, also of an empty one: lighter than a dark card, or it would be gone over dark ground. */
    val cell get() = selected
    val selectedTop get() = selectedTopColor.argb
    val selectedBottom get() = selectedBottomColor.argb
    val shade get() = shadeColor.argb
    val hide get() = hideColor.argb
    val cooldown get() = cooldownColor.argb
    val text get() = textColor.argb
    val quiet get() = quietColor.argb

    /** Dark letters on a light card are hard to read with one. */
    val hasShadow get() = ARGB.green(text) > 0x7F

    /** [color] as letters that stand out from the card: lighter on a dark one, and as it is on a light one. */
    fun letters(color: Int) = if (hasShadow) lighter(color) else color

    val title get() = titleColor.argb
    val health get() = healthColor.argb
    val defense get() = defenseColor.argb
    val mana get() = manaColor.argb
    val pink get() = pinkColor.argb
    val aqua get() = aquaColor.argb
    val coins get() = coinsColor.argb
    val green get() = greenColor.argb
    val blue get() = blueColor.argb
    val red get() = redColor.argb
    val purple get() = purpleColor.argb
    val yellow get() = yellowColor.argb
    val dark get() = darkColor.argb
    val experience get() = experienceColor.argb

    /**
     * Reads the file, which holds only the colours that were changed. All names and defaults are written
     * beside it, so there is something to copy from and a better default still arrives with an update.
     */
    fun load(file: Path) {
        val all = JsonObject().also { out ->
            colors.forEach { out.addProperty(it.name, write(it.default.toInt())) }
        }
        file.parent.createDirectories()
        val text = GsonBuilder().setPrettyPrinting().create().toJson(all) + "\n"
        file.resolveSibling("theme-defaults.json").writeText(text)
        if (!file.exists()) file.writeText("{}\n")
        own = read(file.readText(), "$file") ?: return
        themes = file.resolveSibling("themes").createDirectories()
        paint()
        (own.keySet() - colors.map { it.name }.toSet() - LOOK).forEach {
            log.warn("The theme has no colour called {}", it)
        }
    }

    private fun read(text: String, name: String) = try {
        JsonParser.parseString(text).asJsonObject
    } catch (e: RuntimeException) {
        log.error("{} is not valid JSON; the old colours stay", name, e)
        null
    }

    /** What you wrote into the file; it counts more than [picked]. */
    private var own = JsonObject()
    private var picked = JsonObject()
    private var themes: Path? = null

    /** What the theme says about the [Trait] with this [id], from `"look": {"corners": 1}` in its file. */
    fun look(id: String) = listOf(own, picked).firstNotNullOfOrNull { file ->
        (file.get(LOOK) as? JsonObject)?.get(id)?.takeIf { it.isJsonPrimitive }?.asString
    }

    private const val LOOK = "look"

    /** The themes that come with Geode, and yours from the folder `themes`. */
    fun all() = OURS + themes
        ?.listDirectoryEntries("*.json")
        .orEmpty()
        .map { it.nameWithoutExtension }
        .filter { it !in OURS }
        .sorted()

    fun use(name: String) {
        val file = themes?.resolve("$name.json")
        val text = when {
            name == DARK -> "{}"
            name in OURS -> Theme::class.java.getResource("/geode-themes/$name.json")?.readText()
            file?.exists() == true -> file.readText()
            else -> null
        }
        picked = read(text ?: return log.warn("There is no theme called {}", name), name) ?: return
        paint()
    }

    private fun paint() {
        for (color in colors) {
            val text = listOf(own, picked).firstNotNullOfOrNull { it.get(color.name) }?.takeIf { it.isJsonPrimitive }
            color.argb = text?.asString?.let {
                parse(it) ?: log.warn("{} is not a colour: {}", color.name, it).let { null }
            } ?: color.default.toInt()
        }
        changed.send(Unit)
    }

    const val DARK = "dark"
    private val OURS = listOf(DARK, "light", "black", "cyan", "pink", "orange")

    fun parse(text: String): Int? {
        val digits = text.removePrefix("#")
        val value = digits.toLongOrNull(16) ?: return null
        return when (digits.length) {
            6 -> (0xFF000000 or value).toInt()
            8 -> ((value and 0xFF shl 24) or (value ushr 8)).toInt()
            else -> null
        }
    }

    fun write(argb: Int): String {
        val rgb = "#%06X".format(argb and 0xFFFFFF)
        val alpha = argb ushr 24
        return if (alpha == 0xFF) rgb else rgb + "%02X".format(alpha)
    }
}

/** Three quarters as bright, for the lower half of a bar. */
fun darker(argb: Int) = (argb and 0xFF000000.toInt()) or (argb ushr 1 and 0x7F7F7F) + (argb ushr 2 and 0x3F3F3F)

/** Halfway to white, for edges that catch the light. */
fun lighter(argb: Int) = (argb and 0xFF000000.toInt()) or (argb ushr 1 and 0x7F7F7F) + 0x7F7F7F

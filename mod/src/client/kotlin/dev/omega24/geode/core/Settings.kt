package dev.omega24.geode.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Keys
import org.lwjgl.sdl.SDLScancode
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import kotlin.reflect.KProperty

/** Defaults that are others since [version], as they were. Whoever has settings without the mark keeps [values]. */
class OldDefaults(val version: String, private val values: Map<String, JsonElement>) {
    private val mark = "defaults.$version"

    /** All of [settings] and what counted beside them; null when they are from after the change. */
    fun keep(settings: JsonObject): JsonObject? {
        if (settings.has(mark)) return null
        return settings.deepCopy().also { new ->
            for ((key, value) in values) if (!new.has(key)) new.add(key, value)
            new.addProperty(mark, true)
        }
    }

    /** For somebody who has none yet. */
    fun start() = JsonObject().apply { addProperty(mark, true) }
}

/**
 * All settings, in one file. A setting has one owner and one name; making the same one twice is an error.
 * The file holds only what the player set, and saving it in an editor changes the running game.
 */
class Settings(
    private val path: Path,
    private val old: OldDefaults? = null,
    private val moved: List<MovedSettings> = emptyList(),
) {
    private val file = SafeFile(path)
    private var values = JsonObject()

    private val known = LinkedHashMap<String, Setting<*>>()

    /** The file was read again, or another one took its place. */
    val loaded = Signal<Unit>()

    /** Whether some setting is for one island only; its key ends with `@Hub`. */
    val hasIslands get() = isFor("")

    fun isFor(island: String) = values.keySet().any { "@$island" in it }

    init {
        val isNew = !path.exists()
        read()
        if (old != null) {
            if (isNew) values = old.start() else keep(old)
        }
        if (move()) save()
    }

    /** A file from before is kept beside, and then holds what counted without a word in it. */
    private fun keep(old: OldDefaults) {
        val new = old.keep(values) ?: return
        values = new
        // One that could not even be moved aside is the only place where the player's settings are.
        if (file.isBroken) return
        val copy = path.resolveSibling("${path.nameWithoutExtension}-before-${old.version}.${path.extension}")
        if (path.exists() && !copy.exists()) path.copyTo(copy)
        save()
    }

    /** Reads the file again. A broken file changes nothing. */
    fun load() {
        if (!read()) return
        if (move()) save()
        known.values.toList().forEach { it.reload() }
        loaded.send(Unit)
    }

    /** All of them take their turn; true when one found something old. */
    private fun move() = moved.count { it.move(values) } > 0

    private fun read(): Boolean {
        values = file.read { JsonParser.parseString(it).asJsonObject } ?: return false
        return true
    }

    /** [title] is what the settings screen calls it. */
    fun <T : Any> add(
        key: String,
        title: String,
        default: T,
        kind: Kind<T>,
        changed: (T) -> Unit = {},
    ): Setting<T> {
        val setting = Setting(this, key, title, default, kind, changed)
        require(known.putIfAbsent(key, setting) == null) { "the setting $key exists already" }
        if (kind is Kind.Key) Keys.changed()
        return setting
    }

    /** The settings of a module that runs, in the order in which it made them. */
    fun of(module: String) = known.values.filter { it.key.startsWith("$module.") }

    /** What the settings screen calls [module]. */
    fun title(module: String) = known[module]?.title

    /** What the player set for [key], also while its module is off; null when it is as it came. */
    fun <T : Any> chosen(key: String, kind: Kind<T>): T? =
        values[key]?.takeIf { it.isJsonPrimitive }?.let { kind.parse(it.asString) }

    /** All that the player set. */
    fun all(): JsonObject = values.deepCopy()

    /** Takes [new] for all that is there. False when a value that is new does not fit; nothing changes then. */
    fun replace(new: JsonObject): Boolean {
        val isRight = new.entrySet().all { (key, value) ->
            value == values[key] ||
                (value.isJsonPrimitive && known[key].let { it == null || it.kind.parse(value.asString) != null })
        }
        if (!isRight) return false
        // From a friend, or a copy of a day before.
        values = old?.keep(new) ?: new.deepCopy()
        move()
        save()
        known.values.toList().forEach { it.reload() }
        loaded.send(Unit)
        return true
    }

    internal fun forget(key: String) {
        known.remove(key)
    }

    internal fun read(key: String): JsonElement? = values.get(key)

    internal fun write(key: String, value: JsonElement?) {
        if (values.get(key) == value) return
        if (value == null) values.remove(key) else values.add(key, value)
        save()
    }

    private fun save() {
        val sorted =
            JsonObject().also { out -> values.entrySet().sortedBy { it.key }.forEach { out.add(it.key, it.value) } }
        file.write(GSON.toJson(sorted) + "\n")
    }

    private companion object {
        val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()!!
    }
}

/** The one word, in each choice, for what the game or Hypixel has itself. */
const val VANILLA = "vanilla"

/** What a setting can hold, how you type it and what stands in the file. */
sealed class Kind<T : Any> {
    /** All values, when there are only a few. */
    open val choices: List<T> get() = emptyList()

    /** Null when the text does not fit. */
    abstract fun parse(text: String): T?

    /** What counts when the text in the file does not fit; null for the default. */
    open val forWrong: T? get() = null

    open fun show(value: T) = value.toString()

    open fun json(value: T): JsonElement = JsonPrimitive(show(value))

    data object Switch : Kind<Boolean>() {
        override val choices = listOf(true, false)

        override fun parse(text: String) = when (text) {
            "on", "true" -> true
            "off", "false" -> false
            else -> null
        }

        override fun show(value: Boolean) = if (value) "on" else "off"

        override fun json(value: Boolean) = JsonPrimitive(value)
    }

    /**
     * One of [choices], or what you can only write and [also] takes. [old] has what they were called before,
     * and [names] what you read where the value itself says too little.
     */
    class Choice(
        override val choices: List<String>,
        private val old: Map<String, String> = emptyMap(),
        private val names: Map<String, String> = emptyMap(),
        private val also: (String) -> Boolean = { false },
    ) : Kind<String>() {
        override fun parse(text: String) = (old[text] ?: text).takeIf { it in choices || also(it) }

        fun name(value: String) = names[value] ?: value
    }

    class Number(val range: IntRange, val step: Int = 1, val unit: String = "") : Kind<Int>() {
        override fun parse(text: String) = text.removeSuffix(unit).toIntOrNull()?.takeIf { it in range }

        override fun json(value: Int) = JsonPrimitive(value)
    }

    /**
     * All of [items] in an order of your own; each id has the name that you see. In the file it is `one,two,three`.
     * One that is missing there keeps its usual place, behind the one that usually stands before it, and a word that
     * nobody knows is left out: no item is ever lost.
     */
    class Order(val items: Map<String, String>) : Kind<List<String>>() {
        override fun parse(text: String): List<String> {
            val usual = items.keys.toList()
            val out = text
                .split(',')
                .map(String::trim)
                .filter { it in items }
                .distinct()
                .toMutableList()
            usual.forEachIndexed { i, id ->
                if (id !in out) out.add(if (i == 0) 0 else out.indexOf(usual[i - 1]) + 1, id)
            }
            return out
        }

        override fun show(value: List<String>) = value.joinToString(",")
    }

    /** A key as the game names it, such as `key.keyboard.f9`; empty for none. [inMenus] acts only in an open menu. */
    open class Key(val inMenus: Boolean) : Kind<String>() {
        /** Another key than the one you wrote would be a surprise. */
        override val forWrong = ""

        override fun parse(text: String) = text.takeIf { it.isEmpty() || find(it) != null }

        companion object : Key(false) {
            val MENU = Key(true)

            /** Null for a name that the game does not know, or that no keyboard has. */
            fun find(name: String): InputConstants.Key? = try {
                InputConstants.getKey(name).takeIf {
                    it.type == InputConstants.Type.MOUSE || it.value in 1 until SDLScancode.SDL_SCANCODE_COUNT
                }
            } catch (_: RuntimeException) {
                null
            }
        }
    }

    /** A colour: `theme` for what the theme has there, which [usual] says, one of its [names], or `#RRGGBB`. */
    class Tint(private val names: List<String>, val usual: () -> Int) : Kind<String>() {
        override fun parse(text: String) =
            text.takeIf { it == OF_THEME || it in names } ?: text.uppercase().takeIf(HEX::matches)

        companion object {
            const val OF_THEME = "theme"
            private val HEX = Regex("#[0-9A-F]{6}")
        }
    }

    data object Text : Kind<String>() {
        override fun parse(text: String) = text
    }

    /** What [of] can hold, or empty for what counts without it, which [now] says. In the file it is as [of] has it. */
    class Own<T : Any>(val of: Kind<T>, val now: () -> String) : Kind<String>() {
        override val choices = of.choices.map(of::show)

        override fun parse(text: String) = if (text.isEmpty()) text else of.parse(text)?.let(of::show)

        override fun json(value: String) = of.parse(value)?.let(of::json) ?: super.json(value)
    }

    /** One row in place of many: those of [all], or the same ones for one island. Nothing of it stands in the file. */
    class Fold(val all: List<Setting<*>>, val on: ((island: String) -> List<Setting<*>>)? = null) : Kind<String>() {
        override fun parse(text: String): String? = null

        override fun show(value: String): String {
            val own = all.count { it.isChanged }
            return if (own == 0) "Shared" else "$own custom"
        }
    }
}

class Setting<T : Any> internal constructor(
    private val owner: Settings,
    val key: String,
    val title: String,
    val default: T,
    val kind: Kind<T>,
    private val changed: (T) -> Unit,
) {
    private var current = parse()

    /** Of a part of the HUD, so it stands below what the module itself has. */
    var isLayout = false
        internal set

    /** The heading that it stands under on the page of the module; empty for none. */
    var group = ""
        internal set

    /** As you type it behind the name of the module. */
    val name get() = key.substringAfter('.')

    var value: T
        get() = current
        set(new) {
            if (new != current) pick(new)
        }

    /** Whether it stands in a [Kind.Fold] and not in a row of its own. */
    var isFolded = false
        internal set

    val shown get() = kind.show(current)

    /** What you set it with: also for one that can leave it to others. */
    internal val control: Kind<*> get() = (kind as? Kind.Own<*>)?.of ?: kind

    /** What counts now, when this one leaves it to others. */
    fun now() = (kind as? Kind.Own<*>)?.now?.invoke() ?: shown

    val isChanged: Boolean get() = (kind as? Kind.Fold)?.all?.any { it.isChanged } ?: (current != default)

    operator fun getValue(self: Any?, property: KProperty<*>) = current

    /** False when the text does not fit; nothing changes then. `reset` is the default again. */
    fun set(text: String): Boolean {
        if (text == "reset") {
            (kind as? Kind.Fold)?.all?.forEach { it.set(text) }
            owner.write(key, null)
            take(default)
            return true
        }
        pick(kind.parse(text) ?: return false)
        return true
    }

    /** It stands in the file also when it is the default now: an update may change that, but not what you picked. */
    private fun pick(new: T) {
        owner.write(key, if (kind is Kind.Own<*> && new == default) null else kind.json(new))
        take(new)
    }

    fun forget() = owner.forget(key)

    internal fun reload() = take(parse())

    private fun take(new: T) {
        if (new == current) return
        current = new
        tell(new)
    }

    private fun tell(new: T) {
        changed(new)
        if (kind is Kind.Key) Keys.changed()
    }

    private fun parse(): T {
        val json = owner.read(key) ?: return default
        val value = if (json.isJsonPrimitive) kind.parse(json.asString) else null
        if (value == null) log.warn("{} has a value that does not fit: {}", key, json)
        return value ?: kind.forWrong ?: default
    }
}

/** What you wrote as `Name = /command, Other = /other`. */
fun pairs(text: String) = text
    .split(',')
    .filter { '=' in it }
    .map { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    .filter { (name, what) -> name.isNotEmpty() && what.isNotEmpty() }

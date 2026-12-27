package dev.omega24.geode.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.reflect.KProperty

/**
 * All settings, in one file. A setting has one owner and one name; making the same one twice is an error.
 * The file holds only what differs from the default, and saving it in an editor changes the running game.
 */
class Settings(private val file: Path) {
    private var values = JsonObject()
    private val known = HashMap<String, Setting<*>>()

    init {
        load()
    }

    /** Reads the file again. A broken file is reported and changes nothing. */
    fun load() {
        if (!file.exists()) return
        try {
            values = JsonParser.parseString(file.readText()).asJsonObject
        } catch (e: RuntimeException) {
            log.error("{} is not valid JSON; the old settings stay", file, e)
            return
        }
        known.values.toList().forEach { it.reload() }
    }

    fun switch(key: String, default: Boolean, changed: (Boolean) -> Unit = {}) =
        add(Setting(this, key, default, { it.asBoolean }, ::JsonPrimitive, changed))

    fun text(key: String, default: String, changed: (String) -> Unit = {}) =
        add(Setting(this, key, default, { it.asString }, ::JsonPrimitive, changed))

    private fun <T : Any> add(setting: Setting<T>): Setting<T> {
        require(known.putIfAbsent(setting.key, setting) == null) { "the setting ${setting.key} exists already" }
        return setting
    }

    internal fun forget(key: String) {
        known.remove(key)
    }

    internal fun read(key: String): JsonElement? = values.get(key)

    internal fun write(key: String, value: JsonElement?) {
        if (value == null) values.remove(key) else values.add(key, value)
        val sorted =
            JsonObject().also { out -> values.entrySet().sortedBy { it.key }.forEach { out.add(it.key, it.value) } }
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        part.writeText(GSON.toJson(sorted) + "\n")
        part.moveTo(file, overwrite = true)
    }

    private companion object {
        val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()!!
    }
}

class Setting<T : Any> internal constructor(
    private val owner: Settings,
    val key: String,
    val default: T,
    private val fromJson: (JsonElement) -> T,
    private val toJson: (T) -> JsonElement,
    private val changed: (T) -> Unit,
) {
    private var current = parse()

    var value: T
        get() = current
        set(new) {
            if (new == current) return
            current = new
            owner.write(key, if (new == default) null else toJson(new))
            changed(new)
        }

    operator fun getValue(self: Any?, property: KProperty<*>) = current

    fun forget() = owner.forget(key)

    internal fun reload() {
        val new = parse()
        if (new == current) return
        current = new
        changed(new)
    }

    private fun parse(): T {
        val json = owner.read(key) ?: return default
        return try {
            fromJson(json)
        } catch (_: RuntimeException) {
            log.warn("{} has a value that does not fit: {}", key, json)
            default
        }
    }
}

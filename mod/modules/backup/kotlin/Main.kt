package dev.omega24.geode.module.backup

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import net.minecraft.client.Minecraft
import java.nio.file.Path
import java.time.format.DateTimeFormatter

/** Keeps copies of all that you set and collected, and puts your settings in the clipboard for a friend. */
class Main : Module() {
    override val title = "Backup and sharing"
    override val help = "Once a day. /geode share copies your settings"

    override fun Scope.start() {
        val keep by setting("keep", "Days kept", 14, Kind.Number(1..60))
        val copies = Copies(dataDir.resolve("backups"), mapOf("config" to configDir, "data" to dataDir))
        val today = Dates.local().format(DAY)
        if (copies.names().none { it.startsWith(today) }) copies.make(today, keep)
        command(
            "restore",
            "the settings of an earlier day; without a day it lists them",
            { if (it.isEmpty()) copies.names() else emptyList() },
        ) { name ->
            if (name.isEmpty()) {
                "§7Copies: §f${copies.names().joinToString().ifEmpty { "none yet" }}§7. All files are in geode/backups"
            } else {
                val old = copies.settings(name)
                if (old == null) "§cNo copy $name with settings that can be read" else take(old, copies, keep, name)
            }
        }
        command(
            "share",
            "your settings to the clipboard; share take uses those in the clipboard",
            { if (it.isEmpty()) listOf("take") else emptyList() },
        ) { word ->
            val keyboard = Minecraft.getInstance().keyboardHandler
            if (word == "take") {
                val new = Shared.read(keyboard.clipboard)
                if (new ==
                    null
                ) {
                    "§cNo settings of Geode in your clipboard"
                } else {
                    take(new, copies, keep, "the clipboard")
                }
            } else {
                keyboard.clipboard = Shared.write(settings.all())
                "§7Your settings are in the clipboard. A friend copies them and uses §f/geode share take"
            }
        }
    }

    private fun take(new: JsonObject, copies: Copies, keep: Int, from: String): String {
        val before = Dates.local().format(TIME)
        copies.make(before, keep)
        Shared.keepOwn(new, settings.all())
        if (!settings.replace(new)) return "§cA value in $from does not fit this version. Nothing is changed"
        val commands = new.entrySet().filter { '/' in it.value.asString }.map { it.key }
        return "§7Settings are from §f$from§7. Back: §f/geode restore $before" +
            if (commands.isEmpty()) "" else "\n§eThese hold commands, so look at them: §f${commands.joinToString()}"
    }

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}

/** Settings as text for a friend. */
object Shared {
    private const val VERSION = 1
    private val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    /** Also the mark without which the recorder would go on, as for somebody who had Geode before it was off. */
    private fun isOwn(key: String) = key.removePrefix("defaults.").substringBefore('.') in setOf("privacy", "recorder")

    /** What is about you and not about taste is in [new] as in [mine], also when it is as it came. */
    fun keepOwn(new: JsonObject, mine: JsonObject) {
        new.keySet().filter(::isOwn).forEach(new::remove)
        for ((key, value) in mine.entrySet()) if (isOwn(key)) new.add(key, value)
    }

    fun write(settings: JsonObject): String = GSON.toJson(
        JsonObject().apply {
            addProperty("geode", VERSION)
            add("settings", settings.deepCopy().apply { keySet().filter(::isOwn).forEach(::remove) })
        },
    )

    /** Null for all that is not whole. */
    fun read(text: String): JsonObject? = try {
        val json = JsonParser.parseString(text).asJsonObject
        json.getAsJsonObject("settings")?.takeIf { new ->
            json["geode"]?.asInt == VERSION && new.entrySet().all { it.value.isJsonPrimitive }
        }
    } catch (_: RuntimeException) {
        null
    }
}

/** Folders with a day as their name. */
class Copies(private val folder: Path, private val from: Map<String, Path>) {
    fun names(): List<String> = folder
        .toFile()
        .list()
        ?.filter(NAME::matches)
        ?.sorted()
        .orEmpty()

    /** The small files that hold what you set or collected, and never what can be loaded again. */
    fun make(name: String, keep: Int) {
        val target = folder.resolve(name).toFile()
        for ((part, path) in from) {
            val source = path.toFile()
            source.listFiles { file -> file.extension == "json" && file.name !in AGAIN }?.forEach {
                it.copyTo(target.resolve(part).resolve(it.name), overwrite = true)
            }
            source
                .resolve("stock")
                .takeIf { it.isDirectory }
                ?.copyRecursively(target.resolve("stock"), overwrite = true)
        }
        // Only folders that this made; the name says so.
        names().dropLast(keep).forEach { folder.resolve(it).toFile().deleteRecursively() }
    }

    /** Without the file all was as it comes, so that is what you get back. */
    fun settings(name: String): JsonObject? {
        if (name !in names()) return null
        val file = folder.resolve(name).resolve("config/settings.json").toFile()
        return try {
            if (file.exists()) JsonParser.parseString(file.readText()).asJsonObject else JsonObject()
        } catch (_: RuntimeException) {
            null
        }
    }

    private companion object {
        val NAME = Regex("""\d{4}-\d\d-\d\d(_\d\d-\d\d-\d\d)?""")
        val AGAIN = setOf("unknown.json", "theme-defaults.json")
    }
}

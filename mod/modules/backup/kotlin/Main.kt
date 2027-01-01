package dev.omega24.geode.module.backup

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.configDir
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.StorageContents
import net.minecraft.client.Minecraft
import java.io.IOException
import java.nio.file.Path
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.name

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
                if (old == null) "§cNo copy $name with settings that can be read" else take(old, copies.now(keep), name)
            }
        }
        transfer(copies) { keep }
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
                    take(new, copies.now(keep), "the clipboard")
                }
            } else {
                keyboard.clipboard = Shared.write(settings.all())
                "§7Your settings are in the clipboard. A friend copies them and uses §f/geode share take"
            }
        }
    }

    private fun Scope.transfer(copies: Copies, keep: () -> Int) {
        val folder = dataDir.resolve("export")
        command(
            "export",
            "one file with your progress; export settings has those in it too",
            { if (it.isEmpty()) listOf("settings") else emptyList() },
        ) { word ->
            val to = folder.createDirectories().resolve("${Dates.local().format(TIME)}.zip")
            Goals.save()
            val files = ProgressFile.files(StorageContents.profiles(), dataDir) + ProgressFile.storage()
            val mine = if (word ==
                "settings"
            ) {
                mapOf(ProgressFile.SETTINGS to Shared.write(settings.all()))
            } else {
                emptyMap()
            }
            ProgressFile.write(to, files + mine, ScreenTextReader.version)
            "§7Your progress is in §fgeode/export/${to.name}"
        }
        command(
            "import",
            "takes a file of export from geode/export; without a name it lists them",
            { if (it.isEmpty()) ProgressFile.names(folder) else emptyList() },
        ) { name ->
            val names = ProgressFile.names(folder)
            when (name) {
                "" -> "§7Files: §f${names.joinToString().ifEmpty { "none yet" }}§7. Put one into geode/export first"
                in names -> import(folder.resolve(name), copies, keep())
                else -> "§cNo file $name in geode/export"
            }
        }
    }

    /** One copy for progress and settings: a second one in the same second would take its name, and hold what came in. */
    private fun import(file: Path, copies: Copies, keep: Int): String {
        val files = try {
            ProgressFile.read(file)
        } catch (e: IOException) {
            return "§c${file.name}: ${e.message.orEmpty()}. Nothing is changed"
        }
        val before = Modules.pausedFor(id) {
            val name = copies.now(keep)
            ProgressFile.put(files, dataDir, StorageContents::folderOf)
            ProfileFile.readAgain()
            name
        }
        StorageContents.changed.send(Unit)
        val from = "§7Your progress is from §f${file.name}§7. What was there before is in §fgeode/backups/$before"
        val new = files[ProgressFile.SETTINGS]?.let(Shared::read) ?: return from
        return from + "\n" + take(new, before, file.name)
    }

    private fun Copies.now(keep: Int) = Dates.local().format(TIME).also { make(it, keep) }

    /** [before] is the copy to go back to. */
    private fun take(new: JsonObject, before: String, from: String): String {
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
